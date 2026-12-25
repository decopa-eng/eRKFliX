package dev.jdtech.jellyfin.player.local.archive;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.text.Normalizer;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Bounded archive implementation; package-private. No network or player access. */
final class BoundedZip32 {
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
    // Entry must originate from inspect() on the same exclusively owned source.
    static long verifyEntry(Source source,Entry e,BooleanSupplier cancelled,OutputStream privateSink) throws Exception {
        require(!e.name.endsWith("/"),"directory not selectable");
        InputStream stream=extent(source,e,cancelled);
        if(e.method==8)return BoundedDeflate.verify(stream,e.packed,e.size,e.crc,cancelled,privateSink);
        CRC32 crc=new CRC32();byte[] buffer=new byte[32768];long count=0;int n;
        try{
            while((n=stream.read(buffer))!=-1){
                checkCancel(cancelled);
                count+=n;require(count<=e.size,"output limit");crc.update(buffer,0,n);
                if(privateSink!=null)privateSink.write(buffer,0,n);
            }
            checkCancel(cancelled);
            require(count==e.size&&crc.getValue()==e.crc,"payload integrity");
            return count;
        }finally{Arrays.fill(buffer,(byte)0);}
    }
}
