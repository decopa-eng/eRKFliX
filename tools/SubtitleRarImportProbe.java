import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;
import com.github.junrar.exception.RarException;

/** Research-only single-entry strict RAR-to-SRT composition.
 * Caller-owned immutable private file; no publication or player mutation.
 * Cancellation checkpoints do not interrupt a blocked decoder operation.
 */
public final class SubtitleRarImportProbe {
    static SubtitleImportProbe.Result read(File staged,String name,SubtitleTextProbe.Encoding enc,
                                            long runtime,BooleanSupplier stop)throws Exception{
        SubtitleZip32Probe.checkCancel(stop);
        SubtitleRarPreflightProbe.Result result=SubtitleRarPreflightProbe.scan(staged,true);
        SubtitleZip32Probe.require(result.files==1&&result.entries.size()==1,"single RAR entry");
        SubtitleRarPreflightProbe.Metadata e=result.entries.get(0);
        SubtitleZip32Probe.require(e.name.equals(name),"selected RAR identity");
        SubtitleZip32Probe.checkCancel(stop);
        byte[] raw=SubtitleJunrarProbe.verify(staged,name,false);
        try{
            SubtitleZip32Probe.checkCancel(stop);
            CRC32 crc=new CRC32();crc.update(raw);
            SubtitleZip32Probe.require(raw.length==e.decoded&&crc.getValue()==e.crc,"preflight and decoder integrity");
            String text=SubtitleTextProbe.normalize(raw,enc);
            SubtitleZip32Probe.checkCancel(stop);
            int cues=SubtitleTextProbe.validate(text,runtime);
            SubtitleZip32Probe.checkCancel(stop);
            return new SubtitleImportProbe.Result(e.name,text,cues);
        }finally{Arrays.fill(raw,(byte)0);}
    }
    interface Case{void run()throws Exception;}
    static void reject(Case c)throws Exception{
        try{c.run();}catch(IOException|RarException expected){return;}
        throw new AssertionError("unexpected acceptance");
    }
    static SubtitleImportProbe.Result auto(File f)throws Exception{
        return read(f,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,()->false);
    }
    public static void main(String[] args)throws Exception{
        File root=new File(args[0]);
        String expected="1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ.\n";
        int checks=0;
        for(int version:new int[]{4,5}){
            File good=new File(root,version+"-valid.rar");
            SubtitleImportProbe.Result text=auto(good);
            if(!expected.equals(text.text)||text.cues!=1||!text.name.equals("test.srt"))throw new AssertionError("RAR SRT oracle");
            checks++;
            for(String label:new String[]{"bad-crc","traversal","truncated","symlink","bad-srt","bad-utf8"}){
                reject(()->auto(new File(root,version+"-"+label+".rar")));checks++;
            }
            reject(()->read(good,"wrong.srt",SubtitleTextProbe.Encoding.AUTO,2000,()->false));checks++;
            reject(()->read(good,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,()->true));checks++;
            int[] polls={0};
            reject(()->read(good,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,()->++polls[0]>=3));checks++;
        }
        for(String label:new String[]{"solid-main","volume-main","next-volume","missing-end"}){
            reject(()->auto(new File(root,"5-"+label+".rar")));checks++;
        }
        File zip=File.createTempFile("erk-zip-", ".bin",root);
        try{
            Files.write(zip.toPath(),SubtitleImportProbe.archive("test.srt",expected.getBytes(StandardCharsets.UTF_8),false));
            reject(()->auto(zip));checks++;
            SubtitleImportProbe.Result text=SubtitleImportProbe.read(zip,0,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,()->false);
            if(!expected.equals(text.text)||text.cues!=1)throw new AssertionError("ZIP/RAR normalization parity");
            checks++;
        }finally{Files.delete(zip.toPath());}
        System.out.println("PASS RAR-to-SRT composition checks="+checks);
    }
}
