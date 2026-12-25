import com.github.junrar.Archive;
import com.github.junrar.ArchiveOptions;
import com.github.junrar.rarfile.FileHeader;
import java.io.*;
import java.util.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import com.github.junrar.rarfile.HostSystem;

/** Research-only compressed RAR3 independent libarchive regression fixture. */
public final class SubtitleJunrarLegacyProbe {
    public static void main(String[] args)throws Exception {
        SubtitleJunrarProbe.require(args.length==1,"fixture path");
        File f=new File(args[0]);
        SubtitleJunrarProbe.require(f.length()==566,"exact trusted fixture length");
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f.toPath()));
        StringBuilder hex=new StringBuilder();
        for(byte v:hash)hex.append(String.format(Locale.ROOT,"%02x",v&255));
        SubtitleJunrarProbe.require(hex.toString().equals("45ca17d52b91a6f24c48fe5d79b04cb26052f7e1d732d8bf8e459c433540f916"),"exact trusted fixture digest");
        // Header metadata must describe real legacy compression, not STORE.
        try(Archive a=new Archive(f,ArchiveOptions.builder().maxDictionarySize(SubtitleJunrarProbe.DICTIONARY).build())){
            SubtitleJunrarProbe.require(!a.hasBrokenHeaders()&&a.getFileHeaders().size()==1,"legacy inventory");
            FileHeader e=a.getFileHeaders().get(0);
            int method=e.getUnpMethod()&255,version=e.getUnpVersion()&255;
            SubtitleJunrarProbe.require(!e.isRar5Container()&&method>=0x31&&method<=0x35&&version==29,"legacy compression method/version");
            System.out.println("Legacy compressed header method="+method+" unpackVersion="+version+" packed="+e.getFullPackSize()+" decoded="+e.getFullUnpackSize());
        }
        // Expected bytes are the independent libarchive v3.8.9 test oracle:
        // 0..39, selected back-references, then 40..54.
        byte[] expected=new byte[64];int n=0;
        for(int i=0;i<40;i++)expected[n++]=(byte)i;
        for(int i:new int[]{2,3,4,5,6,7,13,14,15})expected[n++]=(byte)i;
        for(int i=40;i<=54;i++)expected[n++]=(byte)i;
        SubtitleJunrarProbe.require(n==64,"oracle construction");
        // This exact generated fixture has Unix host but attr=0x20, no type bits.
        // Keep the general strict regular-file policy unchanged and prove rejection.
        boolean rejected=false;
        try{SubtitleJunrarProbe.verify(f,"lowdist-reset.bin",false);}
        catch(IOException e){if(!"regular Unix file".equals(e.getMessage()))throw e;rejected=true;}
        SubtitleJunrarProbe.require(rejected,"strict type gate");
        // Separately observe the decoder only on the hash-pinned 566-byte corpus.
        // Do not export this exception to general user/archive admission.
        try(Archive a=new Archive(f,ArchiveOptions.builder().maxDictionarySize(SubtitleJunrarProbe.DICTIONARY).build())){
            SubtitleJunrarProbe.require(!a.hasBrokenHeaders()&&!a.isEncrypted()&&!a.isPasswordProtected()&&a.getMainHeader()!=null&&!a.getMainHeader().isSolid()&&!a.getMainHeader().isMultiVolume()&&a.getFileHeaders().size()==1,"fixture archive policy");
            FileHeader e=a.getFileHeaders().get(0);
            SubtitleJunrarProbe.require(e.getHostOS()==HostSystem.unix&&e.getFileAttr()==0x20&&"lowdist-reset.bin".equals(e.getFileName())&&e.isFileHeader()&&!e.isDirectory()&&!e.isEncrypted()&&!e.isSolid()&&!e.isSplitBefore()&&!e.isSplitAfter()&&e.getRedirection()==null&&e.hasFileCrc()&&e.getFullUnpackSize()==64&&e.getFullPackSize()==490,"fixture entry");
            SubtitleJunrarProbe.Sink sink=new SubtitleJunrarProbe.Sink(64);
            a.extractFile(e,sink);
            SubtitleJunrarProbe.require(sink.count==64&&sink.crc.getValue()==Integer.toUnsignedLong(e.getFileCRC()),"independent CRC");
            SubtitleJunrarProbe.require(Arrays.equals(expected,sink.bytes.toByteArray()),"independent byte oracle");
        }
        System.out.println("PASS legacy compressed RAR3 checks=3");
    }
}
