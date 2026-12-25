import com.github.junrar.Archive;
import com.github.junrar.ArchiveOptions;
import com.github.junrar.rarfile.FileHeader;
import java.io.*;
import java.util.*;

/** Research-only compressed RAR3 independent libarchive regression fixture. */
public final class SubtitleJunrarLegacyProbe {
    public static void main(String[] args)throws Exception {
        SubtitleJunrarProbe.require(args.length==1,"fixture path");
        File f=new File(args[0]);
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
        byte[] actual=SubtitleJunrarProbe.verify(f,"lowdist-reset.bin",false);
        SubtitleJunrarProbe.require(Arrays.equals(expected,actual),"independent byte oracle");
        System.out.println("PASS legacy compressed RAR3 checks=2");
    }
}
