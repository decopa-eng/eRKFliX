import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;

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
    static final class Result {
        final int family,files;final long headerBytes;
        Result(int f,int n,long h){family=f;files=n;headerBytes=h;}
    }
    static Result scan(File input)throws IOException{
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
                        files++;
                    }else if(type==0x7b){
                        need(blocks>1&&files>0&&flags==0x4000&&size==7&&f.getFilePointer()==end,"end policy");
                        return new Result(family,files,budget);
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
                        need(v.pos<body.length,"file metadata");files++;
                    }else if(type==5){
                        need(blocks>1&&files>0&&flags==0&&v.vint()==0&&v.pos==body.length&&f.getFilePointer()==end,"end policy");
                        return new Result(family,files,budget);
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
    }
}
