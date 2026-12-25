import java.io.*;
import java.nio.charset.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Research only. No publish, player, provider, auto-match or filesystem extraction. */
public final class SubtitleImportProbe {
    static final class Result {
        final String name, text;
        final int cues;
        Result(String name,String text,int cues){this.name=name;this.text=text;this.cues=cues;}
    }
    /** Exact-size, private sink; never exposes partial content. */
    static final class Buffer extends OutputStream {
        final byte[] bytes; int written;
        Buffer(long size)throws IOException{
            SubtitleZip32Probe.require(size>0&&size<=SubtitleTextProbe.MAX_BYTES,"subtitle size");
            bytes=new byte[(int)size];
        }
        @Override public void write(int b)throws IOException{
            SubtitleZip32Probe.require(written<bytes.length,"sink limit");bytes[written++]=(byte)b;
        }
        @Override public void write(byte[] b,int off,int len)throws IOException{
            SubtitleZip32Probe.require(off>=0&&len>=0&&off<=b.length-len&&len<=bytes.length-written,"sink limit");
            System.arraycopy(b,off,bytes,written,len);written+=len;
        }
        void clear(){Arrays.fill(bytes,(byte)0);written=0;}
    }
    /** Only caller-owned immutable staged file. Index and expected exact normalized name
     * must both match current inventory; identity/release verification remains external.
     */
    static Result read(File staged,int index,String expectedName,SubtitleTextProbe.Encoding encoding,
                       long runtime,BooleanSupplier cancelled)throws Exception{
        SubtitleZip32Probe.checkCancel(cancelled);
        try(SubtitleZip32Probe.FileSource source=new SubtitleZip32Probe.FileSource(staged)){
            List<SubtitleZip32Probe.Entry> items=SubtitleZip32Probe.inspect(source,cancelled);
            SubtitleZip32Probe.require(index>=0&&index<items.size(),"selection");
            SubtitleZip32Probe.Entry e=items.get(index);
            SubtitleZip32Probe.require(e.name.equals(expectedName)&&e.name.toLowerCase(Locale.ROOT).endsWith(".srt"),"selected SRT identity");
            SubtitleZip32Probe.checkCancel(cancelled);
            Buffer sink=new Buffer(e.size);
            try{
                long n=SubtitleZip32Probe.verifyEntry(source,e,cancelled,sink);
                SubtitleZip32Probe.require(n==e.size&&sink.written==e.size,"verified sink extent");
                SubtitleZip32Probe.checkCancel(cancelled);
                String normalized=SubtitleTextProbe.normalize(sink.bytes,encoding);
                SubtitleZip32Probe.checkCancel(cancelled);
                int cues=SubtitleTextProbe.validate(normalized,runtime);
                SubtitleZip32Probe.checkCancel(cancelled);
                source.length(); // detects length changes only, not same-size mutations
                return new Result(e.name,normalized,cues);
            }finally{sink.clear();}
        }
    }
    static final String TEXT="1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ, şüphe.\n";
    static byte[] archive(String name,byte[] data,boolean stored)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(b,StandardCharsets.UTF_8)){
            ZipEntry e=new ZipEntry(name);e.setTime(1609459200000L);
            if(stored){e.setMethod(ZipEntry.STORED);e.setSize(data.length);e.setCompressedSize(data.length);e.setCrc(SubtitleInflateProbe.crc(data));}
            zip.putNextEntry(e);zip.write(data);zip.closeEntry();
        }return b.toByteArray();
    }
    static void stage(File f,byte[] b)throws IOException{try(FileOutputStream out=new FileOutputStream(f)){out.write(b);}}
    interface Case{void run()throws Exception;}
    static void reject(Case c)throws Exception{try{c.run();}catch(IOException|DataFormatException expected){return;}throw new AssertionError("unexpected acceptance");}
    static Result auto(File f,int index,String name)throws Exception{return read(f,index,name,SubtitleTextProbe.Encoding.AUTO,2000,()->false);}
    public static void main(String[] args)throws Exception{
        File dir=args.length==1?new File(args[0]):new File(System.getProperty("java.io.tmpdir"));
        File f=File.createTempFile("erkvision-import-", ".zip",dir);
        int checks=0;
        try{
            byte[] utf8=TEXT.getBytes(StandardCharsets.UTF_8);
            String name="Türkçe/S01E01.srt";
            for(boolean stored:new boolean[]{true,false}){
                stage(f,archive(name,utf8,stored));
                Result result=auto(f,0,name);
                if(!result.text.equals(TEXT)||result.cues!=1||!result.name.equals(name))throw new AssertionError("result");checks++;
            }
            byte[] legacy=TEXT.getBytes(Charset.forName("windows-1254"));
            stage(f,archive(name,legacy,false));
            reject(()->auto(f,0,name));checks++;
            if(!read(f,0,name,SubtitleTextProbe.Encoding.WINDOWS_1254,2000,()->false).text.equals(TEXT))throw new AssertionError("legacy");checks++;
            stage(f,archive(name,SubtitleTextProbe.withBom(new byte[]{(byte)0xff,(byte)0xfe},TEXT.getBytes(StandardCharsets.UTF_16LE)),false));
            if(!auto(f,0,name).text.equals(TEXT))throw new AssertionError("UTF16");checks++;
            byte[] good=archive(name,utf8,true);stage(f,good);
            reject(()->auto(f,1,name));checks++;
            reject(()->auto(f,0,"S01E02.srt"));checks++;
            reject(()->read(f,0,name,SubtitleTextProbe.Encoding.AUTO,2000,()->true));checks++;
            int[] calls={0};
            reject(()->read(f,0,name,SubtitleTextProbe.Encoding.AUTO,2000,()->++calls[0]>=5));checks++;
            byte[] bad=good.clone();bad[(int)SubtitleZip32Probe.inspect(good).get(0).data]^=1;
            stage(f,bad);reject(()->auto(f,0,name));checks++;
            stage(f,archive("test.ass",utf8,false));reject(()->auto(f,0,"test.ass"));checks++;
            stage(f,archive(name,new byte[]{(byte)0xc0,(byte)0xaf},true));reject(()->auto(f,0,name));checks++;
            stage(f,archive(name,TEXT.replace("00:00:02,000","00:00:00,000").getBytes(StandardCharsets.UTF_8),false));reject(()->auto(f,0,name));checks++;
            stage(f,archive(name,(TEXT+"2\n00:00:03,000 --> 00:00:04,000\nNext\n").getBytes(StandardCharsets.UTF_8),false));reject(()->auto(f,0,name));checks++;
            stage(f,archive(name,new byte[0],true));reject(()->auto(f,0,name));checks++;
            stage(f,Arrays.copyOf(good,good.length-1));reject(()->auto(f,0,name));checks++;
            stage(f,good);if(!auto(f,0,name).text.equals(TEXT))throw new AssertionError("recovery");checks++;
        }finally{if(!f.delete())throw new IOException("fixture cleanup");}
        System.out.println("PASS selected ZIP-to-SRT checks="+checks);
    }
}
