import com.github.junrar.Archive;
import com.github.junrar.ArchiveOptions;
import com.github.junrar.exception.RarException;
import com.github.junrar.rarfile.FileHeader;
import com.github.junrar.rarfile.HostSystem;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;

/** Research-only exact-version STORE probe. No library filesystem extraction API. */
public final class SubtitleJunrarProbe {
    static final long DICTIONARY=16L*1024*1024, LIMIT=4L*1024*1024;
    static void require(boolean value,String reason)throws IOException{if(!value)throw new IOException(reason);}
    static final class Sink extends OutputStream {
        final long expected; long count; final CRC32 crc=new CRC32();
        final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        Sink(long expected){this.expected=expected;}
        public void write(int b)throws IOException{
            require(count<expected,"output limit");count++;crc.update(b);bytes.write(b);
        }
        public void write(byte[] b,int off,int n)throws IOException{
            require(off>=0&&n>=0&&off<=b.length-n&&count+n<=expected,"output extent");
            count+=n;crc.update(b,off,n);bytes.write(b,off,n);
        }
    }
    static byte[] verify(File file)throws Exception{
        require(file.length()>0&&file.length()<=16*1024*1024,"archive size");
        ArchiveOptions options=ArchiveOptions.builder().maxDictionarySize(DICTIONARY).build();
        try(Archive a=new Archive(file,options)){
            require(a.getMaxDictionarySize()==DICTIONARY,"dictionary configuration");
            require(!a.isEncrypted()&&!a.isPasswordProtected()&&!a.isOldFormat(),"archive mode");
            require(a.getMainHeader()!=null&&!a.getMainHeader().isMultiVolume()&&!a.getMainHeader().isSolid(),"archive flags");
            if(a.hasBrokenHeaders()){
                System.out.println("Synthetic header diagnostics: "+a.getHeaderFailures());
                throw new IOException("broken headers");
            }
            List<FileHeader> entries=a.getFileHeaders();
            require(entries.size()==1,"single fixture entry");
            FileHeader e=entries.get(0);
            require(e.isFileHeader()&&!e.isDirectory()&&!e.isSolid()&&!e.isEncrypted()&&
                !e.isSplitBefore()&&!e.isSplitAfter()&&!e.isUnpSizeUnknown()&&e.getRedirection()==null,"entry flags");
            require(e.getHostOS()==HostSystem.unix&&(e.getFileAttr()&0xf000)==0x8000,"regular Unix file");
            require("test.srt".equals(e.getFileName()),"fixture name");
            require(e.hasFileCrc()&&!e.isUseHashKey(),"CRC required");
            long n=e.getFullUnpackSize(),packed=e.getFullPackSize();
            require(n>0&&n<=LIMIT&&packed>0&&packed<=16*1024*1024&&n<=packed*200,"limits");
            Sink sink=new Sink(n);
            a.extractFile(e,sink);
            require(sink.count==n&&sink.crc.getValue()==Integer.toUnsignedLong(e.getFileCRC()),"independent integrity");
            return sink.bytes.toByteArray();
        }
    }
    public static void main(String[] args)throws Exception{
        require(args.length==1,"fixture directory required");
        byte[] expected="1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ.\n".getBytes(StandardCharsets.UTF_8);
        int count=0;
        for(int version:new int[]{4,5}){
            for(String label:new String[]{"valid","bad-crc","traversal","truncated","symlink"}){
                File input=Paths.get(args[0],version+"-"+label+".rar").toFile();
                require(input.isFile(),"fixture missing");
                if(label.equals("valid")){
                    require(Arrays.equals(expected,verify(input)),"valid content");count++;
                    System.out.println(version+" "+label+" verified");
                }else{
                    boolean rejected=false;
                    try{verify(input);}catch(IOException|RarException failure){
                        // Don't treat JVM crashes, errors, or missing dependencies as rejects.
                        rejected=true;
                        System.out.println(version+" "+label+" rejected "+failure.getClass().getSimpleName());
                    }
                    require(rejected,"invalid fixture accepted");count++;
                }
            }
        }
        System.out.println("PASS Junrar STORE policy checks="+count);
    }
}
