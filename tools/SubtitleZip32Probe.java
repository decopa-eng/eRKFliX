import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.text.Normalizer;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Research-only strict ZIP32 subset. No extraction to disk, network or app integration. */
public final class SubtitleZip32Probe {
    static final int MAX_ARCHIVE=16*1024*1024, MAX_ENTRY=4*1024*1024;
    static final long MAX_TOTAL=64L*1024*1024;
    static final class Entry {
        final String name;
        final long off, data, end, packed, size, crc;
        final int method, flags;
        Entry(String name,long off,long data,long end,long packed,long size,long crc,int method,int flags) {
            this.name=name;this.off=off;this.data=data;this.end=end;this.packed=packed;
            this.size=size;this.crc=crc;this.method=method;this.flags=flags;
        }
    }
    static void require(boolean ok,String why) throws IOException { if(!ok)throw new IOException(why); }
    static int u16(ByteBuffer b,long p) throws IOException {
        require(p>=0&&p<=b.limit()-2L,"u16 bounds");return b.getShort((int)p)&0xffff;
    }
    static long u32(ByteBuffer b,long p) throws IOException {
        require(p>=0&&p<=b.limit()-4L,"u32 bounds");return b.getInt((int)p)&0xffffffffL;
    }
    static String name(byte[] a,int off,int n,int flags) throws IOException {
        if((flags&0x800)==0)for(int i=off;i<off+n;i++)require((a[i]&255)>=32&&(a[i]&255)<=126,"legacy name");
        String s=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(a,off,n)).toString();
        for(int i=0;i<s.length();) {
            int cp=s.codePointAt(i),t=Character.getType(cp);
            require(t!=Character.CONTROL&&t!=Character.FORMAT&&t!=Character.SURROGATE&&
                    t!=Character.LINE_SEPARATOR&&t!=Character.PARAGRAPH_SEPARATOR,"name controls");
            i+=Character.charCount(cp);
        }
        s=Normalizer.normalize(s,Normalizer.Form.NFC);
        require(!s.contains("\\")&&!s.contains(":")&&!s.startsWith("/")&&!s.endsWith("/"),"path");
        String[] parts=s.split("/",-1);
        require(parts.length<=8,"depth");
        for(String part:parts) require(!part.isEmpty()&&!part.equals(".")&&!part.equals("..")&&
                !part.endsWith(".")&&!part.endsWith(" "),"path segment");
        require(s.toLowerCase(Locale.ROOT).matches(".*\\.(srt|ass|ssa|vtt|ttml|dfxp|sub|idx|nfo|txt)"),"entry type");
        return s;
    }
    static List<Entry> inspect(byte[] a) throws IOException {
        require(a!=null&&a.length>=22&&a.length<=MAX_ARCHIVE,"archive size");
        ByteBuffer b=ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN);
        long end=a.length-22L;
        require(u32(b,end)==0x06054b50L&&u16(b,end+20)==0,"EOCD/comment unsupported");
        int count=u16(b,end+10);
        long cs=u32(b,end+12),co=u32(b,end+16);
        require(u16(b,end+4)==0&&u16(b,end+6)==0&&u16(b,end+8)==count&&count>0&&count<=512&&
                cs<=1024*1024&&co+cs==end,"central bounds");
        List<Entry> entries=new ArrayList<>();Set<String> keys=new HashSet<>();long p=co,total=0;
        for(int i=0;i<count;i++) {
            require(p+46<=end&&u32(b,p)==0x02014b50L,"central header");
            int host=u16(b,p+4)>>>8,need=u16(b,p+6),flags=u16(b,p+8),method=u16(b,p+10);
            long crc=u32(b,p+16),packed=u32(b,p+20),size=u32(b,p+24),attr=u32(b,p+38),off=u32(b,p+42);
            int nl=u16(b,p+28),xl=u16(b,p+30),cl=u16(b,p+32);
            require((host==0||host==3)&&need<=20&&u16(b,p+34)==0&&xl==0&&cl==0&&nl>0&&nl<=512&&p+46+nl<=end,"unsupported metadata");
            require((method==0||method==8)&&(flags&~(method==8?0x80e:0x808))==0,"method/flags");
            require(method!=0||packed==size,"stored extent");
            require(method!=8||packed>0,"empty compressed extent");
            total+=size;
            require(packed<=MAX_ARCHIVE&&size<=MAX_ENTRY&&size<=Math.max(1,packed)*200&&total<=MAX_TOTAL,"budget");
            int type=(int)((attr>>>16)&0xf000);
            require((type==0||type==0x8000)&&(attr&0x18)==0,"file type");
            String name=name(a,(int)p+46,nl,flags);
            require(keys.add(Normalizer.normalize(name.toLowerCase(Locale.ROOT),Normalizer.Form.NFC)),"duplicate");
            require(off+30<=co&&u32(b,off)==0x04034b50L,"local header");
            require(u16(b,off+4)==need&&u16(b,off+6)==flags&&u16(b,off+8)==method&&
                    u16(b,off+26)==nl&&u16(b,off+28)==0&&off+30+nl<=co,"local mismatch");
            for(int k=0;k<nl;k++)require(a[(int)off+30+k]==a[(int)p+46+k],"local name");
            long data=off+30+nl,after=data+packed;
            require(after<=co,"data bounds");
            long[] local={u32(b,off+14),u32(b,off+18),u32(b,off+22)},expected={crc,packed,size};
            for(int k=0;k<3;k++)require(local[k]==expected[k]||((flags&8)!=0&&local[k]==0),"local sizes/CRC");
            entries.add(new Entry(name,off,data,after,packed,size,crc,method,flags));p+=46+nl;
        }
        require(p==end,"central exact extent");
        List<Entry> ordered=new ArrayList<>(entries);ordered.sort(Comparator.comparingLong(e->e.off));
        require(ordered.get(0).off==0,"prefix");
        for(int i=0;i<ordered.size();i++){
            Entry e=ordered.get(i);long next=i+1<ordered.size()?ordered.get(i+1).off:co;
            if((e.flags&8)!=0){
                long n=next-e.end;
                require(n==12||n==16,"descriptor extent");
                long q=e.end+(n==16?4:0);
                require((n!=16||u32(b,e.end)==0x08074b50L)&&u32(b,q)==e.crc&&
                        u32(b,q+4)==e.packed&&u32(b,q+8)==e.size,"descriptor values");
            }else require(e.end==next,"gap/overlap");
        }
        return Collections.unmodifiableList(entries);
    }
    /** Re-inspect an owned immutable snapshot; selected payload only. No bytes published. */
    static long verifySelected(byte[] input,int selected,BooleanSupplier cancelled) throws Exception {
        require(input!=null&&input.length<=MAX_ARCHIVE,"input size");
        if(cancelled.getAsBoolean())throw new InterruptedIOException("cancelled");
        byte[] a=input.clone();
        List<Entry> list=inspect(a);
        require(selected>=0&&selected<list.size(),"selection");
        Entry e=list.get(selected);
        InputStream stream=new ByteArrayInputStream(a,(int)e.data,(int)e.packed);
        if(e.method==8)return SubtitleInflateProbe.verify(stream,e.packed,e.size,e.crc,cancelled);
        CRC32 crc=new CRC32();byte[] buffer=new byte[32768];long count=0;int n;
        while((n=stream.read(buffer))!=-1){
            if(cancelled.getAsBoolean())throw new InterruptedIOException("cancelled");
            count+=n;require(count<=e.size,"output limit");crc.update(buffer,0,n);
        }
        if(cancelled.getAsBoolean())throw new InterruptedIOException("cancelled");
        require(count==e.size&&crc.getValue()==e.crc,"payload integrity");
        return count;
    }
    static byte[] zip(String[] names,boolean stored) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){
            for(int i=0;i<names.length;i++){
                byte[] data=("1\n00:00:01,000 --> 00:00:02,000\nİstanbul çığ "+i+"\n").getBytes(StandardCharsets.UTF_8);
                ZipEntry e=new ZipEntry(names[i]);
                // DOS-compatible fixed time avoids extended time metadata.
                e.setTime(1609459200000L);
                if(stored){e.setMethod(ZipEntry.STORED);e.setSize(data.length);e.setCompressedSize(data.length);e.setCrc(SubtitleInflateProbe.crc(data));}
                z.putNextEntry(e);z.write(data);z.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
    interface Case { void run() throws Exception; }
    static void reject(Case c) throws Exception {
        try{c.run();}catch(IOException|DataFormatException expected){return;}
        throw new AssertionError("unexpected acceptance");
    }
    static byte[] change(byte[] src,int offset,int v){byte[] b=src.clone();b[offset]=(byte)v;return b;}
    public static void main(String[] args) throws Exception {
        int checks=0;
        byte[] stored=zip(new String[]{"Türkçe/S01E04.srt","S01E05.srt"},true);
        byte[] deflated=zip(new String[]{"Türkçe/S01E04.srt","S01E05.srt"},false);
        for(byte[] a:new byte[][]{stored,deflated}){
            List<Entry> entries=inspect(a);
            if(entries.size()!=2||!entries.get(0).name.equals("Türkçe/S01E04.srt"))throw new AssertionError("inventory");
            for(int i=0;i<2;i++)if(verifySelected(a,i,()->false)!=entries.get(i).size)throw new AssertionError("size");else checks++;
        }
        reject(()->inspect(zip(new String[]{"../x.srt"},true)));checks++;
        reject(()->inspect(zip(new String[]{"C:/x.srt"},true)));checks++;
        reject(()->inspect(zip(new String[]{"a\\x.srt"},true)));checks++;
        reject(()->inspect(zip(new String[]{"a.zip"},true)));checks++;
        reject(()->inspect(zip(new String[]{"A.srt","a.SRT"},true)));checks++;
        reject(()->inspect(zip(new String[]{"ş.srt","s\u0327.srt"},true)));checks++;
        reject(()->inspect(zip(new String[]{"x\u202e.srt"},true)));checks++;
        int co=(int)u32(ByteBuffer.wrap(stored).order(ByteOrder.LITTLE_ENDIAN),stored.length-6);
        reject(()->inspect(change(stored,30,'X')));checks++;
        reject(()->inspect(change(stored,co+34,1)));checks++;
        reject(()->inspect(change(stored,co+42,1)));checks++;
        reject(()->inspect(change(stored,co+30,1)));checks++;
        reject(()->inspect(change(stored,6,1)));checks++;
        reject(()->inspect(change(stored,co+41,0xa0)));checks++;
        // Corrupt the selected payload but preserve structural headers.
        byte[] damaged=stored.clone();damaged[(int)inspect(stored).get(0).data]^=1;
        inspect(damaged);reject(()->verifySelected(damaged,0,()->false));checks++;
        // The other valid entry is independent, no whole-archive content claim.
        verifySelected(damaged,1,()->false);checks++;
        reject(()->verifySelected(stored,-1,()->false));checks++;
        reject(()->verifySelected(stored,2,()->false));checks++;
        reject(()->verifySelected(stored,0,()->true));checks++;
        for(int i=0;i<stored.length;i++){
            final byte[] shortZip=Arrays.copyOf(stored,i);reject(()->inspect(shortZip));checks++;
        }
        System.out.println("PASS ZIP32 selected-entry research checks="+checks+" truncations="+stored.length);
    }
}
