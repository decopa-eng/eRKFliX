import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.text.Normalizer;

/** Research-only RAR framing preflight, before invoking any decoder.
 * Deliberately narrow RAR4/5 subset: main, ordinary file headers, end.
 * Not an entry admission policy or a decoder. Immutable private input required.
 */
public final class SubtitleRarPreflightProbe {
    static final long MAX_ARCHIVE=16L*1024*1024, MAX_HEADER_BYTES=1024L*1024;
    static final int MAX_HEADER=65536, MAX_BLOCKS=514;
    static void need(boolean ok,String why)throws IOException{if(!ok)throw new IOException(why);}
    static int u16(byte[] b,int p){return (b[p]&255)|((b[p+1]&255)<<8);}
    static long u32(byte[] b,int p){return (b[p]&255L)|((b[p+1]&255L)<<8)|((b[p+2]&255L)<<16)|((b[p+3]&255L)<<24);}
    static long crc(byte[] b,int p,int n){CRC32 c=new CRC32();c.update(b,p,n);return c.getValue();}
    static byte[] read(RandomAccessFile f,int n,long end)throws IOException{
        need(n>=0&&n<=MAX_HEADER&&f.getFilePointer()<=end-n,"header extent");
        byte[] b=new byte[n];f.readFully(b);return b;
    }
    static final class Cursor {
        final byte[] b;int pos;
        Cursor(byte[] b){this.b=b;}
        long vint()throws IOException{
            long v=0;
            for(int i=0;i<9;i++){
                need(pos<b.length,"vint extent");int x=b[pos++]&255;
                v|=(long)(x&127)<<(7*i);
                if((x&128)==0){need(i==0||x!=0,"noncanonical vint");return v;}
            }
            throw new IOException("vint overflow");
        }
    }
    static final class Metadata {
        final String name;
        final long packed,decoded,crc;
        Metadata(String name,long packed,long decoded,long crc){
            this.name=name;this.packed=packed;this.decoded=decoded;this.crc=crc;
        }
    }
    static final class Result {
        final int family,files;final long headerBytes;
        final List<Metadata> entries;
        Result(int f,int n,long h,EntryPolicy policy){
            family=f;files=n;headerBytes=h;
            entries=policy==null?Collections.emptyList():Collections.unmodifiableList(new ArrayList<>(policy.entries));
        }
    }
    static final class EntryPolicy {
        final Set<String> names=new HashSet<>();
        final List<Metadata> entries=new ArrayList<>();
        long total;
        void entry(long packed,long decoded,long attr,long host,long method,long crc,byte[] raw,boolean utf8)throws IOException{
            need(host==1&&attr<=0xffff&&(attr&0xf000)==0x8000,"regular Unix file");
            need(decoded>0&&decoded<=4L*1024*1024&&decoded<=packed*200&&decoded<=64L*1024*1024-total,"decoded budget");
            need(method!=0||packed==decoded,"STORE extent");
            need(raw.length>0&&raw.length<=512,"name extent");
            if(!utf8)for(byte v:raw)need((v&255)>=32&&(v&255)<=126,"legacy name");
            String name=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString();
            need(Normalizer.isNormalized(name,Normalizer.Form.NFC),"name normalization");
            for(int i=0;i<name.length();){
                int cp=name.codePointAt(i),type=Character.getType(cp);
                need(type!=Character.CONTROL&&type!=Character.FORMAT&&type!=Character.SURROGATE&&
                    type!=Character.PRIVATE_USE&&type!=Character.UNASSIGNED&&type!=Character.LINE_SEPARATOR&&
                    type!=Character.PARAGRAPH_SEPARATOR&&(cp&0xffff)!=0xfffe&&(cp&0xffff)!=0xffff,"name character");
                i+=Character.charCount(cp);
            }
            need(!name.contains("\\")&&!name.contains(":")&&!name.startsWith("/"),"path");
            String[] parts=name.split("/",-1);
            need(parts.length<=8,"path depth");
            for(String part:parts)need(!part.isEmpty()&&!part.equals(".")&&!part.equals("..")&&!part.endsWith(".")&&!part.endsWith(" "),"path segment");
            String key=Normalizer.normalize(name.toLowerCase(Locale.ROOT),Normalizer.Form.NFC);
            need(key.endsWith(".srt"),"SRT-only subset");
            for(String other:names)need(!key.equals(other)&&!key.startsWith(other+"/")&&!other.startsWith(key+"/"),"name collision");
            names.add(key);total+=decoded;
            entries.add(new Metadata(name,packed,decoded,crc));
        }
        void rar4(byte[] h,long packed)throws IOException{
            int version=h[24]&255,method=h[25]&255;
            need(version==29&&method>=0x30&&method<=0x35,"legacy method/version");
            entry(packed,u32(h,11),u32(h,28),(h[15]&255)==3?1:0,method-0x30,u32(h,16),Arrays.copyOfRange(h,32,h.length),false);
        }
        void rar5(Cursor v,long packed)throws IOException{
            long flags=v.vint();
            need(flags==4||flags==6,"file CRC/size flags");
            long decoded=v.vint(),attr=v.vint();
            if((flags&2)!=0){need(v.pos<=v.b.length-4,"mtime extent");v.pos+=4;}
            need(v.pos<=v.b.length-4,"data CRC extent");long crc=u32(v.b,v.pos);v.pos+=4;
            long comp=v.vint();
            // Version 0 only, no solid, no reserved/RAR7-specific bits.
            long method=(comp>>>7)&7,dict=(comp>>>10)&31;
            need((comp&~0x7f80L)==0&&method<=5,"compression flags");
            need(dict<=7,"dictionary budget");
            long host=v.vint(),length=v.vint();
            need(length>0&&length<=512&&length==v.b.length-v.pos,"name extent");
            entry(packed,decoded,attr,host,method,crc,Arrays.copyOfRange(v.b,v.pos,v.b.length),true);
        }
    }
    static Result scan(File input)throws IOException{return scan(input,false);}
    static Result scan(File input,boolean strict)throws IOException{
        EntryPolicy policy=strict?new EntryPolicy():null;
        try(RandomAccessFile f=new RandomAccessFile(input,"r")){
            long end=f.length(),budget=0;int blocks=0,files=0,family;
            need(end>=14&&end<=MAX_ARCHIVE,"archive length");
            byte[] magic=read(f,7,end);
            need(Arrays.equals(Arrays.copyOf(magic,6),new byte[]{82,97,114,33,26,7}),"signature");
            if(magic[6]==0)family=4;
            else{need(magic[6]==1&&f.read()==0,"signature");family=5;}
            while(f.getFilePointer()<end){
                need(++blocks<=MAX_BLOCKS,"block limit");
                int type;long data=0;
                if(family==4){
                    byte[] fixed=read(f,7,end);
                    type=fixed[2]&255;int flags=u16(fixed,3),size=u16(fixed,5);
                    need(size>=7&&size<=MAX_HEADER&&size<=MAX_HEADER_BYTES-budget,"header budget");
                    byte[] header=Arrays.copyOf(fixed,size);
                    f.readFully(header,7,size-7);budget+=size;
                    need((crc(header,2,size-2)&65535)==u16(header,0),"header crc");
                    if(type==0x73){
                        need(blocks==1&&flags==0&&size==13,"main policy");
                    }else if(type==0x74){
                        // Long-block, ordinary unencrypted nonsolid file; no LARGE or Unicode flags.
                        need(blocks>1&&flags==0x8000&&size>=32,"file flags");
                        data=u32(header,7);int names=u16(header,26);
                        need(names>0&&names<=512&&size==32+names,"file metadata");
                        need(data>0&&data<=MAX_ARCHIVE,"packed size");
                        if(policy!=null)policy.rar4(header,data);
                        files++;
                    }else if(type==0x7b){
                        need(blocks>1&&files>0&&flags==0x4000&&size==7&&f.getFilePointer()==end,"end policy");
                        return new Result(family,files,budget,policy);
                    }else throw new IOException("unknown block");
                }else{
                    byte[] sum=read(f,4,end);
                    ByteArrayOutputStream prefix=new ByteArrayOutputStream(3);
                    long size=0;boolean complete=false;
                    for(int i=0;i<3;i++){
                        int x=f.read();need(x>=0,"header length extent");prefix.write(x);
                        size|=(long)(x&127)<<(7*i);
                        if((x&128)==0){need(i==0||x!=0,"noncanonical header length");complete=true;break;}
                    }
                    need(complete&&size>0&&size<=MAX_HEADER&&size+4+prefix.size()<=MAX_HEADER_BYTES-budget,"header budget");
                    byte[] body=read(f,(int)size,end);
                    CRC32 c=new CRC32();c.update(prefix.toByteArray());c.update(body);
                    need(c.getValue()==u32(sum,0),"header crc");
                    budget+=size+4+prefix.size();
                    Cursor v=new Cursor(body);
                    long kind=v.vint(),flags=v.vint();
                    need(kind<=Integer.MAX_VALUE,"block type");type=(int)kind;
                    if(type==1){
                        need(blocks==1&&flags==0&&v.vint()==0&&v.pos==body.length,"main policy");
                    }else if(type==2){
                        // Data only; no extras, encryption, continuation or service blocks.
                        need(blocks>1&&flags==2,"file flags");
                        data=v.vint();need(data>0&&data<=MAX_ARCHIVE,"packed size");
                        need(v.pos<body.length,"file metadata");
                        if(policy!=null)policy.rar5(v,data);
                        files++;
                    }else if(type==5){
                        need(blocks>1&&files>0&&flags==0&&v.vint()==0&&v.pos==body.length&&f.getFilePointer()==end,"end policy");
                        return new Result(family,files,budget,policy);
                    }else throw new IOException("unknown block");
                }
                need(files<=512&&data<=end-f.getFilePointer(),"data extent");
                f.seek(f.getFilePointer()+data);
            }
            throw new IOException("missing end");
        }
    }
    static void reject(File f)throws Exception{
        try{scan(f);}catch(IOException e){return;}
        throw new AssertionError("unexpected framing acceptance");
    }
    static void vint(ByteArrayOutputStream out,long value){
        do{int b=(int)(value&127);value>>>=7;out.write(b|(value==0?0:128));}while(value!=0);
    }
    static void frame5(ByteArrayOutputStream out,byte[] body)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        vint(b,body.length);b.write(body);byte[] raw=b.toByteArray();
        long c=crc(raw,0,raw.length);
        for(int i=0;i<4;i++)out.write((int)(c>>>(8*i))&255);
        out.write(raw);
    }
    // Framing-only synthetic body, not a valid semantic RAR entry or decoder fixture.
    static byte[] framed5(int... lengths)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        out.write(new byte[]{82,97,114,33,26,7,1,0});
        frame5(out,new byte[]{1,0,0});
        for(int n:lengths){
            byte[] b=new byte[n];b[0]=2;b[1]=2;b[2]=1;
            frame5(out,b);out.write(42);
        }
        frame5(out,new byte[]{5,0,0});return out.toByteArray();
    }
    static void expect(File f,byte[] bytes,String reason)throws Exception{
        Files.write(f.toPath(),bytes);
        try{scan(f);}catch(IOException e){need(reason.equals(e.getMessage()),"wrong rejection: "+e.getMessage());return;}
        throw new AssertionError("unexpected framing acceptance: "+reason);
    }
    static int budgets(File root)throws Exception{
        File f=File.createTempFile("rar-budget-", ".bin",root);
        try{
            int[] counts=new int[512];Arrays.fill(counts,4);
            Files.write(f.toPath(),framed5(counts));
            need(scan(f).files==512,"512 files accepted");
            int[] tooMany=new int[513];Arrays.fill(tooMany,4);
            expect(f,framed5(tooMany),"data extent");
            Files.write(f.toPath(),framed5(MAX_HEADER));
            need(scan(f).files==1,"64KiB header accepted");
            expect(f,framed5(MAX_HEADER+1),"header budget");
            // main/end = 8 bytes each; each 64KiB body carries 7 bytes
            // of framing. 15 full headers and a final smaller body.
            int[] total=new int[16];Arrays.fill(total,MAX_HEADER);
            total[15]=(int)(MAX_HEADER_BYTES-16-15L*(MAX_HEADER+7)-7);
            Files.write(f.toPath(),framed5(total));
            need(scan(f).headerBytes==MAX_HEADER_BYTES,"exact aggregate metadata budget");
            total[15]++;
            expect(f,framed5(total),"header budget");
            // 512 repeated actual RAR4 file frames, with explicit terminal block.
            byte[] raw=Files.readAllBytes(new File(root,"4-valid.rar").toPath());
            int mainEnd=7+u16(raw,12),endStart=raw.length-7;
            ByteArrayOutputStream four=new ByteArrayOutputStream();
            four.write(raw,0,mainEnd);
            for(int i=0;i<512;i++)four.write(raw,mainEnd,endStart-mainEnd);
            four.write(raw,endStart,7);
            Files.write(f.toPath(),four.toByteArray());
            need(scan(f).files==512,"RAR4 file count at limit");
            four.reset();four.write(raw,0,mainEnd);
            for(int i=0;i<513;i++)four.write(raw,mainEnd,endStart-mainEnd);
            four.write(raw,endStart,7);
            expect(f,four.toByteArray(),"data extent");
            System.out.println("PASS RAR framing budget checks=8");
            return 8;
        }finally{Files.delete(f.toPath());}
    }
    static byte[] file5(long packed,long decoded,long attr,long flags,long comp,long host,byte[] name)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        for(long x:new long[]{2,2,packed,flags,decoded,attr})vint(b,x);
        if((flags&2)!=0)b.write(new byte[4]);
        if((flags&4)!=0)b.write(new byte[4]);
        vint(b,comp);vint(b,host);vint(b,name.length);b.write(name);return b.toByteArray();
    }
    static byte[] synthetic5(byte[]... bodies)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(new byte[]{82,97,114,33,26,7,1,0});
        frame5(out,new byte[]{1,0,0});
        for(byte[] body:bodies){frame5(out,body);out.write(new byte[32]);}
        frame5(out,new byte[]{5,0,0});return out.toByteArray();
    }
    static void strictExpect(File f,byte[] bytes,String reason)throws Exception{
        Files.write(f.toPath(),bytes);
        if(reason==null){scan(f,true);return;}
        try{scan(f,true);}catch(IOException e){need(reason.equals(e.getMessage()),"wrong rejection: "+e.getMessage());return;}
        throw new AssertionError("unexpected metadata acceptance: "+reason);
    }
    static byte[] utf(String name){return name.getBytes(StandardCharsets.UTF_8);}
    static void metadata(File root)throws Exception{
        int checks=0;
        for(int family:new int[]{4,5}){
            need(scan(new File(root,family+"-valid.rar"),true).files==1,"strict valid");checks++;
            // Header CRC is valid even when declared data CRC is wrong.
            need(scan(new File(root,family+"-bad-crc.rar"),true).files==1,"CRC deferred to decoder");checks++;
            for(String label:new String[]{"traversal","symlink"}){
                boolean rejected=false;
                try{scan(new File(root,family+"-"+label+".rar"),true);}catch(IOException e){rejected=true;}
                need(rejected,"strict reject "+label);checks++;
            }
        }
        File f=File.createTempFile("rar-metadata-", ".bin",root);
        try{
            byte[] ok=file5(32,64,0100644,4,3L<<7,1,utf("Türkçe/test.srt"));
            strictExpect(f,synthetic5(ok),null);checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,6,(3L<<7)|(7L<<10),1,utf("test.srt"))),null);checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,(3L<<7)|(8L<<10),1,utf("test.srt"))),"dictionary budget");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,(3L<<7)|64,1,utf("test.srt"))),"compression flags");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,(3L<<7)|1,1,utf("test.srt"))),"compression flags");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,6L<<7,1,utf("test.srt"))),"compression flags");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,0,3L<<7,1,utf("test.srt"))),"file CRC/size flags");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,12,3L<<7,1,utf("test.srt"))),"file CRC/size flags");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,3L<<7,0,utf("test.srt"))),"regular Unix file");checks++;
            strictExpect(f,synthetic5(file5(32,6401,0100644,4,3L<<7,1,utf("test.srt"))),"decoded budget");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,0,1,utf("test.srt"))),"STORE extent");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,3L<<7,1,utf("test.exe"))),"SRT-only subset");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,3L<<7,1,utf("a/../test.srt"))),"path segment");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,3L<<7,1,utf("a\u202etest.srt"))),"name character");checks++;
            strictExpect(f,synthetic5(file5(32,64,0100644,4,3L<<7,1,utf("e\u0301.srt"))),"name normalization");checks++;
            strictExpect(f,synthetic5(ok,file5(32,64,0100644,4,3L<<7,1,utf("TÜRKÇE/TEST.SRT"))),"name collision");checks++;
            strictExpect(f,synthetic5(ok,file5(32,64,0100644,4,3L<<7,1,utf("Türkçe/test.srt/next.srt"))),"name collision");checks++;
            strictExpect(f,synthetic5(ok,file5(32,64,0100644,4,3L<<7,1,utf("next.srt"))),null);checks++;
        }finally{Files.delete(f.toPath());}
        System.out.println("PASS RAR entry metadata checks="+checks);
    }
    public static void main(String[] args)throws Exception{
        File root=new File(args[0]);int checks=0;
        for(int v:new int[]{4,5}){
            File valid=new File(root,v+"-valid.rar");
            Result r=scan(valid);need(r.family==v&&r.files==1&&r.headerBytes>0,"valid framing");checks++;
            // CRC of extracted bytes and file name/type belong to the later admission gate.
            for(String label:new String[]{"bad-crc","traversal","symlink"}){
                r=scan(new File(root,v+"-"+label+".rar"));need(r.files==1,"framing only");checks++;
            }
            reject(new File(root,v+"-truncated.rar"));checks++;
            byte[] bytes=Files.readAllBytes(valid.toPath());
            File tmp=File.createTempFile("rar-frame-", ".bin",root);
            try{
                for(int n=0;n<bytes.length;n++){
                    Files.write(tmp.toPath(),Arrays.copyOf(bytes,n));reject(tmp);checks++;
                }
                byte[] bad=bytes.clone();bad[v==4?7:8]^=1;Files.write(tmp.toPath(),bad);reject(tmp);checks++;
                Files.write(tmp.toPath(),Arrays.copyOf(bytes,bytes.length+1));reject(tmp);checks++;
                try(RandomAccessFile f=new RandomAccessFile(tmp,"rw")){f.setLength(MAX_ARCHIVE+1);}
                reject(tmp);checks++;
            }finally{Files.delete(tmp.toPath());}
        }
        for(String label:new String[]{"solid-main","volume-main","next-volume","missing-end"}){
            reject(new File(root,"5-"+label+".rar"));checks++;
        }
        System.out.println("PASS RAR framing research checks="+checks);
        budgets(root);
        metadata(root);
    }
}
