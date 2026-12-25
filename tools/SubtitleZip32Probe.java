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
        require(!s.contains("\\")&&!s.contains(":")&&!s.startsWith("/"),"path");
        boolean directory=s.endsWith("/");
        String[] parts=(directory?s.substring(0,s.length()-1):s).split("/",-1);
        require(parts.length<=8,"depth");
        for(String part:parts) require(!part.isEmpty()&&!part.equals(".")&&!part.equals("..")&&
                !part.endsWith(".")&&!part.endsWith(" "),"path segment");
        require(directory||s.toLowerCase(Locale.ROOT).matches(".*\\.(srt|ass|ssa|vtt|ttml|dfxp|sub|idx|nfo|txt)"),"entry type");
        return s;
    }
    /** Narrow, explicitly supported ZIP extra field: extended timestamp 0x5455.
     * Central header carries mtime only; flags can describe local extra timestamps.
     * Unknown/duplicate fields and malformed lengths are unsupported, not parsed as paths.
     */
    static void timestampExtra(ByteBuffer b,long start,int length,boolean central) throws IOException {
        require(length>=0&&length<=1024&&start>=0&&start<=b.limit()-(long)length,"extra bounds");
        if(length==0)return;
        require(length>=5&&u16(b,start)==0x5455,"unsupported extra");
        int n=u16(b,start+2),flags=b.get((int)start+4)&255;
        require(n+4==length&&(flags&~7)==0,"extra length/flags");
        int expected=1+4*Integer.bitCount(central?flags&1:flags);
        require(n==expected,"timestamp extent");
        // Timestamp is deliberately ignored. No file timestamps or permissions restored.
    }
    static String identity(String name){
        return Normalizer.normalize((name.endsWith("/")?name.substring(0,name.length()-1):name)
                .toLowerCase(Locale.ROOT),Normalizer.Form.NFC);
    }
    interface Source {
        long length() throws IOException;
        void read(long offset,byte[] target,int start,int count) throws IOException;
    }
    static final class ArraySource implements Source {
        final byte[] bytes;
        ArraySource(byte[] bytes){this.bytes=Objects.requireNonNull(bytes);}
        public long length(){return bytes.length;}
        public void read(long offset,byte[] target,int start,int count) throws IOException {
            require(offset>=0&&count>=0&&offset<=bytes.length-(long)count,"array read bounds");
            System.arraycopy(bytes,(int)offset,target,start,count);
        }
    }
    static final class FileSource implements Source, Closeable {
        final RandomAccessFile file;
        final long size;
        FileSource(File path) throws IOException {
            file=new RandomAccessFile(path,"r");
            try {size=file.length();require(size>=22&&size<=MAX_ARCHIVE,"staged archive size");}
            catch(IOException | RuntimeException e){file.close();throw e;}
        }
        public long length() throws IOException {
            require(file.length()==size,"staged archive length changed");return size;
        }
        public void read(long offset,byte[] target,int start,int count) throws IOException {
            require(offset>=0&&count>=0&&offset<=length()-count,"file read bounds");
            file.seek(offset);file.readFully(target,start,count);
        }
        public void close() throws IOException {file.close();}
    }
    static ByteBuffer block(Source src,long offset,int count) throws IOException {
        require(count>=0&&count<=1024*1024&&offset>=0&&offset<=src.length()-count,"metadata block bounds");
        byte[] a=new byte[count];src.read(offset,a,0,count);
        return ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN);
    }
    static void checkCancel(BooleanSupplier cancelled) throws InterruptedIOException {
        if(cancelled.getAsBoolean())throw new InterruptedIOException("cancelled");
    }
    static List<Entry> inspect(byte[] a) throws IOException {
        require(a!=null,"archive null");
        return inspect(new ArraySource(a),()->false);
    }
    static List<Entry> inspect(Source src,BooleanSupplier cancelled) throws IOException {
        checkCancel(cancelled);
        long length=src.length();
        require(length>=22&&length<=MAX_ARCHIVE,"archive size");
        long end=length-22;
        ByteBuffer eocd=block(src,end,22);
        require(u32(eocd,0)==0x06054b50L&&u16(eocd,20)==0,"EOCD/comment unsupported");
        int count=u16(eocd,10);
        long cs=u32(eocd,12),co=u32(eocd,16);
        require(u16(eocd,4)==0&&u16(eocd,6)==0&&u16(eocd,8)==count&&count>0&&count<=512&&
                cs<=1024*1024&&co+cs==end,"central bounds");
        // Read only the bounded central metadata, never the whole archive.
        ByteBuffer b=block(src,co,(int)cs);
        byte[] central=b.array();
        List<Entry> entries=new ArrayList<>();Map<String,Boolean> keys=new HashMap<>();long p=0,total=0;
        for(int i=0;i<count;i++) {
            checkCancel(cancelled);
            require(p+46<=cs&&u32(b,p)==0x02014b50L,"central header");
            int host=u16(b,p+4)>>>8,need=u16(b,p+6),flags=u16(b,p+8),method=u16(b,p+10);
            long crc=u32(b,p+16),packed=u32(b,p+20),size=u32(b,p+24),attr=u32(b,p+38),off=u32(b,p+42);
            int nl=u16(b,p+28),xl=u16(b,p+30),cl=u16(b,p+32);
            require((host==0||host==3)&&need<=20&&u16(b,p+34)==0&&xl<=1024&&cl==0&&nl>0&&nl<=512&&p+46+nl+xl<=cs,"unsupported metadata");
            require((method==0||method==8)&&(flags&~(method==8?0x80e:0x808))==0,"method/flags");
            require(method!=0||packed==size,"stored extent");
            require(method!=8||packed>0,"empty compressed extent");
            total+=size;
            require(packed<=MAX_ARCHIVE&&size<=MAX_ENTRY&&size<=Math.max(1,packed)*200&&total<=MAX_TOTAL,"budget");
            int type=(int)((attr>>>16)&0xf000);
            String name=name(central,(int)p+46,nl,flags);
            boolean directory=name.endsWith("/");
            require((attr&8)==0,"volume label");
            if(directory){
                require((type==0||type==0x4000)&&method==0&&packed==0&&size==0&&crc==0&&(flags&8)==0,"directory extent/type");
            }else require((type==0||type==0x8000)&&(attr&0x10)==0,"file type");
            require(keys.putIfAbsent(identity(name),directory)==null,"duplicate or file/directory alias");
            timestampExtra(b,p+46+nl,xl,true);
            require(off+30<=co,"local bounds");
            ByteBuffer header=block(src,off,30);
            int localExtra=u16(header,28);
            require(localExtra<=1024&&off+30+nl+localExtra<=co,"local extra bounds");
            ByteBuffer local=block(src,off,30+nl+localExtra);
            require(u32(local,0)==0x04034b50L,"local header");
            require(u16(local,4)==need&&u16(local,6)==flags&&u16(local,8)==method&&
                    u16(local,26)==nl&&u16(local,28)==localExtra,"local mismatch");
            for(int k=0;k<nl;k++)require(local.get(30+k)==central[(int)p+46+k],"local name");
            timestampExtra(local,30+nl,localExtra,false);
            long data=off+30+nl+localExtra,after=data+packed;
            require(after<=co,"data bounds");
            long[] actual={u32(local,14),u32(local,18),u32(local,22)},expected={crc,packed,size};
            for(int k=0;k<3;k++)require(actual[k]==expected[k]||((flags&8)!=0&&actual[k]==0),"local sizes/CRC");
            entries.add(new Entry(name,off,data,after,packed,size,crc,method,flags));p+=46+nl+xl;
        }
        require(p==cs,"central exact extent");
        for(String key:keys.keySet()){
            for(int i=key.indexOf('/');i>=0;i=key.indexOf('/',i+1))
                require(!Boolean.FALSE.equals(keys.get(key.substring(0,i))),"file used as directory");
        }
        List<Entry> ordered=new ArrayList<>(entries);ordered.sort(Comparator.comparingLong(e->e.off));
        require(ordered.get(0).off==0,"prefix");
        for(int i=0;i<ordered.size();i++){
            checkCancel(cancelled);
            Entry e=ordered.get(i);long next=i+1<ordered.size()?ordered.get(i+1).off:co;
            if((e.flags&8)!=0){
                long n=next-e.end;
                require(n==12||n==16,"descriptor extent");
                ByteBuffer d=block(src,e.end,(int)n);int q=n==16?4:0;
                require((n!=16||u32(d,0)==0x08074b50L)&&u32(d,q)==e.crc&&
                        u32(d,q+4)==e.packed&&u32(d,q+8)==e.size,"descriptor values");
            }else require(e.end==next,"gap/overlap");
        }
        checkCancel(cancelled);
        require(src.length()==length,"archive length changed");
        return Collections.unmodifiableList(entries);
    }
    static InputStream extent(Source src,Entry entry,BooleanSupplier cancelled) {
        return new InputStream(){
            long position=0;
            final byte[] one=new byte[1];
            @Override public int read() throws IOException {return read(one,0,1)==-1?-1:one[0]&255;}
            @Override public int read(byte[] b,int off,int len) throws IOException {
                Objects.requireNonNull(b);
                if(off<0||len<0||off>b.length-len)throw new IndexOutOfBoundsException();
                if(len==0)return 0;
                checkCancel(cancelled);
                if(position==entry.packed)return -1;
                int n=(int)Math.min(len,entry.packed-position);
                src.read(entry.data+position,b,off,n);position+=n;return n;
            }
        };
    }
    /** Re-inspect an owned immutable snapshot; selected payload only. No bytes published. */
    static long verifySelected(byte[] input,int selected,BooleanSupplier cancelled) throws Exception {
        require(input!=null&&input.length<=MAX_ARCHIVE,"input size");
        if(cancelled.getAsBoolean())throw new InterruptedIOException("cancelled");
        return verifySelected(new ArraySource(input.clone()),selected,cancelled);
    }
    /** Caller must exclusively own an immutable, private staged file. No path from an archive. */
    static long verifyStaged(File path,int selected,BooleanSupplier cancelled) throws Exception {
        checkCancel(cancelled);
        try(FileSource source=new FileSource(path)){
            return verifySelected(source,selected,cancelled);
        }
    }
    private static long verifySelected(Source source,int selected,BooleanSupplier cancelled) throws Exception {
        List<Entry> list=inspect(source,cancelled);
        require(selected>=0&&selected<list.size(),"selection");
        return verifyEntry(source,list.get(selected),cancelled,null);
    }
    // Entry must originate from inspect() on the same exclusively owned source.
    static long verifyEntry(Source source,Entry e,BooleanSupplier cancelled,OutputStream privateSink) throws Exception {
        require(!e.name.endsWith("/"),"directory not selectable");
        InputStream stream=extent(source,e,cancelled);
        if(e.method==8)return SubtitleInflateProbe.verify(stream,e.packed,e.size,e.crc,cancelled,privateSink);
        CRC32 crc=new CRC32();byte[] buffer=new byte[32768];long count=0;int n;
        while((n=stream.read(buffer))!=-1){
            if(cancelled.getAsBoolean())throw new InterruptedIOException("cancelled");
            count+=n;require(count<=e.size,"output limit");crc.update(buffer,0,n);
            if(privateSink!=null)privateSink.write(buffer,0,n);
        }
        if(cancelled.getAsBoolean())throw new InterruptedIOException("cancelled");
        require(count==e.size&&crc.getValue()==e.crc,"payload integrity");
        return count;
    }
    static byte[] zip(String[] names,boolean stored) throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream z=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){
            for(int i=0;i<names.length;i++){
                byte[] data=names[i].endsWith("/")?new byte[0]:("1\n00:00:01,000 --> 00:00:02,000\nİstanbul çığ "+i+"\n").getBytes(StandardCharsets.UTF_8);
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
    /** Independent minimal ZIP32 fixture with raw extra fields, not library-generated metadata. */
    static byte[] timestampFixture(byte[] localExtra,byte[] centralExtra){
        byte[] name="test.srt".getBytes(StandardCharsets.US_ASCII),data="text".getBytes(StandardCharsets.US_ASCII);
        int crc=(int)SubtitleInflateProbe.crc(data);
        int localLength=30+name.length+localExtra.length+data.length;
        int centralLength=46+name.length+centralExtra.length;
        ByteBuffer b=ByteBuffer.allocate(localLength+centralLength+22).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x04034b50).putShort((short)20).putShort((short)0).putShort((short)0)
                .putInt(0).putInt(crc).putInt(data.length).putInt(data.length)
                .putShort((short)name.length).putShort((short)localExtra.length).put(name).put(localExtra).put(data);
        b.putInt(0x02014b50).putShort((short)0x0314).putShort((short)20).putShort((short)0).putShort((short)0)
                .putInt(0).putInt(crc).putInt(data.length).putInt(data.length)
                .putShort((short)name.length).putShort((short)centralExtra.length).putShort((short)0)
                .putShort((short)0).putShort((short)0).putInt(0x81a40000).putInt(0).put(name).put(centralExtra);
        b.putInt(0x06054b50).putShort((short)0).putShort((short)0).putShort((short)1).putShort((short)1)
                .putInt(centralLength).putInt(localLength).putShort((short)0);
        return b.array();
    }
    static void compatibility() throws Exception {
        int count=0;
        byte[] timestamp={0x55,0x54,5,0,1,0,0,0,0};
        byte[] both={0x55,0x54,9,0,3,0,0,0,0,0,0,0,0};
        byte[] central={0x55,0x54,5,0,3,0,0,0,0};
        verifySelected(timestampFixture(timestamp,timestamp),0,()->false);count++;
        verifySelected(timestampFixture(both,central),0,()->false);count++;
        verifySelected(timestampFixture(timestamp,new byte[0]),0,()->false);count++;
        reject(()->inspect(timestampFixture(new byte[]{0x55,0x54,5,0,1},timestamp)));count++;
        reject(()->inspect(timestampFixture(timestamp,new byte[]{0x55,0x54,1,0,8})));count++;
        reject(()->inspect(timestampFixture(new byte[]{1,0,1,0,0},timestamp)));count++;
        reject(()->inspect(timestampFixture(timestamp,both)));count++;
        byte[] duplicate=new byte[timestamp.length*2];System.arraycopy(timestamp,0,duplicate,0,timestamp.length);System.arraycopy(timestamp,0,duplicate,timestamp.length,timestamp.length);
        reject(()->inspect(timestampFixture(duplicate,timestamp)));count++;
        byte[] directory=zip(new String[]{"Türkçe/","Türkçe/S01E04.srt"},true);
        if(inspect(directory).size()!=2)throw new AssertionError("directory inventory");count++;
        verifySelected(directory,1,()->false);count++;
        reject(()->verifySelected(directory,0,()->false));count++;
        reject(()->inspect(zip(new String[]{"a.srt","a.srt/"},true)));count++;
        reject(()->inspect(zip(new String[]{"A.srt","a.srt/b.srt"},true)));count++;
        reject(()->inspect(zip(new String[]{"a.srt/b.srt","A.srt"},true)));count++;
        reject(()->inspect(zip(new String[]{"../","x.srt"},true)));count++;
        reject(()->inspect(zip(new String[]{"dir/","x.srt"},false)));count++;
        System.out.println("PASS ZIP32 compatibility checks="+count);
    }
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
        int staged=0;
        File dir=args.length==1?new File(args[0]):new File(System.getProperty("java.io.tmpdir"));
        File temp=File.createTempFile("erkvision-research-", ".zip",dir);
        try{
            for(byte[] a:new byte[][]{stored,deflated}){
                try(FileOutputStream out=new FileOutputStream(temp)){out.write(a);}
                for(int i=0;i<2;i++){
                    long expected=inspect(a).get(i).size;
                    if(verifyStaged(temp,i,()->false)!=expected)throw new AssertionError("staged size");
                    staged++;
                }
            }
            try(FileOutputStream out=new FileOutputStream(temp)){out.write(damaged);}
            reject(()->verifyStaged(temp,0,()->false));staged++;
            verifyStaged(temp,1,()->false);staged++;
            reject(()->verifyStaged(temp,2,()->false));staged++;
            reject(()->verifyStaged(temp,0,()->true));staged++;
            int[] calls={0};reject(()->verifyStaged(temp,1,()->++calls[0]>=3));staged++;
            try(FileSource fs=new FileSource(temp)){
                try(RandomAccessFile edit=new RandomAccessFile(temp,"rw")){edit.setLength(22);}
                reject(()->inspect(fs,()->false));staged++;
            }
            reject(()->verifyStaged(temp,0,()->false));staged++;
        }finally{
            if(!temp.delete())throw new IOException("fixture cleanup");
        }
        System.out.println("PASS staged ZIP32 checks="+staged);
        compatibility();
    }
}
