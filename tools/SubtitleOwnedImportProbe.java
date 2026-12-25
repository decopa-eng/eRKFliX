import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;
import com.github.junrar.exception.RarException;

/** Research composition, explicit format/selection, no provider or publication. */
public final class SubtitleOwnedImportProbe {
    enum Format { ZIP, RAR }
    static SubtitleImportProbe.Result read(SubtitleStageOwnerProbe.Owner owner,Format format,
        int index,String name,SubtitleTextProbe.Encoding enc,long runtime,BooleanSupplier stop)throws Exception{
        SubtitleZip32Probe.require(format!=null&&name!=null,"explicit format and name");
        return owner.withVerifiedArchive(stop,f->{
            if(format==Format.ZIP)return SubtitleImportProbe.read(f,index,name,enc,runtime,stop);
            SubtitleZip32Probe.require(index==0,"single RAR selection");
            return SubtitleRarImportProbe.read(f,name,enc,runtime,stop);
        });
    }
    interface Case{void run()throws Exception;}
    static void reject(Case c)throws Exception{
        try{c.run();}catch(IOException|RarException expected){return;}
        throw new AssertionError("unexpected acceptance");
    }
    static final BooleanSupplier NEVER=()->false;
    static final String TEXT="1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ.\n";
    static SubtitleImportProbe.Result auto(SubtitleStageOwnerProbe.Owner owner,Format format)throws Exception{
        return read(owner,format,0,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,NEVER);
    }
    static void oracle(SubtitleImportProbe.Result text)throws IOException{
        SubtitleZip32Probe.require(TEXT.equals(text.text)&&text.cues==1&&"test.srt".equals(text.name),"same normalized subtitle");
    }
    public static void main(String[] args)throws Exception{
        Path fixtures=Paths.get(args[0]);
        Path root=Files.createTempDirectory(fixtures,"owned-import-",PosixFilePermissions.asFileAttribute(SubtitlePrivateStageProbe.DIR));
        int checks=0;
        try{
            try(SubtitleStageOwnerProbe.Owner owner=SubtitleStageOwnerProbe.Owner.open(root)){
                reject(()->auto(owner,Format.ZIP));checks++;
                byte[] zip=SubtitleImportProbe.archive("test.srt",TEXT.getBytes(StandardCharsets.UTF_8),false);
                owner.stage(new ByteArrayInputStream(zip),NEVER);
                oracle(auto(owner,Format.ZIP));checks++;
                reject(()->auto(owner,Format.RAR));checks++;
                reject(()->read(owner,Format.ZIP,1,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,NEVER));checks++;
                owner.clear();
                for(int v:new int[]{4,5}){
                    owner.stage(Files.newInputStream(fixtures.resolve(v+"-valid.rar")),NEVER);
                    oracle(auto(owner,Format.RAR));checks++;
                    reject(()->auto(owner,Format.ZIP));checks++;
                    reject(()->read(owner,Format.RAR,1,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,NEVER));checks++;
                    reject(()->read(owner,Format.RAR,0,"wrong.srt",SubtitleTextProbe.Encoding.AUTO,2000,NEVER));checks++;
                    reject(()->read(owner,Format.RAR,0,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,()->true));checks++;
                    oracle(auto(owner,Format.RAR));checks++;
                    owner.clear();
                    owner.stage(Files.newInputStream(fixtures.resolve(v+"-bad-crc.rar")),NEVER);
                    reject(()->auto(owner,Format.RAR));checks++;owner.clear();
                }
                // Deliberately violate trusted immutable input in a test callback:
                // the post-read verification must suppress the returned result.
                owner.stage(new ByteArrayInputStream(zip),NEVER);
                reject(()->owner.withVerifiedArchive(NEVER,f->{
                    SubtitleImportProbe.Result text=SubtitleImportProbe.read(f,0,"test.srt",SubtitleTextProbe.Encoding.AUTO,2000,NEVER);
                    try(RandomAccessFile file=new RandomAccessFile(f,"rw")){int x=file.read();file.seek(0);file.write(x^1);}
                    return text;
                }));checks++;
                reject(()->auto(owner,Format.ZIP));checks++;
                owner.clear();
                owner.stage(new ByteArrayInputStream(zip),NEVER);
                oracle(auto(owner,Format.ZIP));checks++;
                owner.clear();
            }
            try(SubtitleStageOwnerProbe.Owner reopened=SubtitleStageOwnerProbe.Owner.open(root)){
                SubtitleZip32Probe.require(reopened.recovered==0,"normal cleanup");checks++;
            }
            System.out.println("PASS owned ZIP/RAR import checks="+checks);
        }finally{Files.deleteIfExists(root.resolve(SubtitleStageOwnerProbe.LOCK));Files.deleteIfExists(root);}
    }
}
