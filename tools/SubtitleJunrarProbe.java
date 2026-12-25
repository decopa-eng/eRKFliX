import com.github.junrar.Archive;
import com.github.junrar.ArchiveOptions;
import com.github.junrar.exception.RarException;
import com.github.junrar.rarfile.FileHeader;
import com.github.junrar.rarfile.HostSystem;
import com.github.junrar.rarfile.BaseBlock;
import com.github.junrar.rarfile.rar5.Rar5MainHeader;
import com.github.junrar.rarfile.rar5.Rar5BlockType;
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
    static byte[] verify(File file)throws Exception{return verify(file,"test.srt",false);}
    static byte[] verify(File file,String expectedName,boolean compressed)throws Exception{
        require(file.length()>0&&file.length()<=16*1024*1024,"archive size");
        ArchiveOptions options=ArchiveOptions.builder().maxDictionarySize(DICTIONARY).build();
        try(Archive a=new Archive(file,options)){
            require(a.getMaxDictionarySize()==DICTIONARY,"dictionary configuration");
            require(!a.isEncrypted()&&!a.isPasswordProtected()&&!a.isOldFormat(),"archive mode");
            // RAR5 has no legacy MainHeader. Require its typed MAIN and ENDARC.
            // Fail closed on duplicate, crypt or multi-volume blocks.
            int main5=0,end5=0;
            for(BaseBlock block:a.getHeaders()){
                if(block instanceof Rar5MainHeader){
                    Rar5MainHeader header=(Rar5MainHeader)block;
                    if(header.getRar5Type()==Rar5BlockType.MAIN){
                        main5++;
                        require(!header.isVolume()&&!header.isSolid()&&header.getVolumeNumber()==0,"RAR5 main flags");
                    }else if(header.getRar5Type()==Rar5BlockType.ENDARC){
                        end5++;
                        require(!header.isNextVolume(),"RAR5 next volume");
                    }else throw new IOException("RAR5 crypt/unsupported main block");
                }
            }
            if(a.getMainHeader()!=null){
                require(main5==0&&end5==0&&!a.getMainHeader().isMultiVolume()&&!a.getMainHeader().isSolid(),"RAR4 archive flags");
            }else require(main5==1&&end5==1,"RAR5 required main/end blocks");
            if(a.hasBrokenHeaders()){
                System.out.println("Synthetic header diagnostics: "+a.getHeaderFailures());
                throw new IOException("broken headers");
            }
            List<FileHeader> entries=a.getFileHeaders();
            require(entries.size()==1,"single fixture entry");
            FileHeader e=entries.get(0);
            require(e.isRar5Container()==(main5==1),"container family");
            require(e.isFileHeader()&&!e.isDirectory()&&!e.isSolid()&&!e.isEncrypted()&&
                !e.isSplitBefore()&&!e.isSplitAfter()&&!e.isUnpSizeUnknown()&&e.getRedirection()==null,"entry flags");
            require(e.getHostOS()==HostSystem.unix&&(e.getFileAttr()&0xf000)==0x8000,"regular Unix file");
            if(e.isRar5Container())require(e.getRar5WinSize()<=DICTIONARY,"dictionary claim");
            require(expectedName.equals(e.getFileName()),"fixture name");
            require(e.hasFileCrc()&&!e.isUseHashKey(),"CRC required");
            long n=e.getFullUnpackSize(),packed=e.getFullPackSize();
            require(n>0&&n<=LIMIT&&packed>0&&packed<=16*1024*1024&&n<=packed*200,"limits");
            if(compressed)require(e.isRar5Container()&&packed<n&&e.getRar5WinSize()==131072L,"actual compressed RAR5 fixture");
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
        for(String label:new String[]{"solid-main","volume-main","next-volume","missing-end"}){
            File input=Paths.get(args[0],"5-"+label+".rar").toFile();
            require(input.isFile(),"fixture missing");
            boolean rejected=false;
            try{verify(input);}catch(IOException|RarException failure){
                rejected=true;System.out.println("5 "+label+" rejected "+failure.getClass().getSimpleName());
            }
            require(rejected,"unsupported RAR5 archive accepted");count++;
        }
        System.out.println("PASS Junrar STORE policy checks="+count);
    }
}
