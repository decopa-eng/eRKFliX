import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;
import com.github.junrar.Archive;
import com.github.junrar.ArchiveOptions;
import com.github.junrar.exception.RarException;
import com.github.junrar.rarfile.FileHeader;
import com.github.junrar.rarfile.HostSystem;
import com.github.junrar.rarfile.BaseBlock;
import com.github.junrar.rarfile.rar5.Rar5MainHeader;
import com.github.junrar.rarfile.rar5.Rar5BlockType;

/** Research only. Exact selected-entry extraction from a strictly preflighted RAR.
 * Entire inventory must agree; no filesystem extraction or automatic episode matching.
 */
public final class SubtitleRarSelectionProbe {
    static void need(boolean ok,String reason)throws IOException{
        SubtitleZip32Probe.require(ok,reason);
    }
    static void cancel(BooleanSupplier stop)throws InterruptedIOException{
        SubtitleZip32Probe.checkCancel(stop);
    }
    static SubtitleImportProbe.Result read(File file,int index,String name,
            SubtitleTextProbe.Encoding enc,long runtime,BooleanSupplier stop)throws Exception{
        cancel(stop);
        SubtitleRarPreflightProbe.Result meta=SubtitleRarPreflightProbe.scan(file,true);
        need(meta.entries.size()==meta.files&&index>=0&&index<meta.files,"selection index");
        SubtitleRarPreflightProbe.Metadata selected=meta.entries.get(index);
        need(selected.name.equals(name),"selected exact name");
        cancel(stop);
        ArchiveOptions options=ArchiveOptions.builder().maxDictionarySize(SubtitleJunrarProbe.DICTIONARY).build();
        try(Archive a=new Archive(file,options)){
            need(a.getMaxDictionarySize()==SubtitleJunrarProbe.DICTIONARY,"dictionary configuration");
            need(!a.isEncrypted()&&!a.isPasswordProtected()&&!a.isOldFormat()&&!a.hasBrokenHeaders(),"archive mode");
            int main=0,end=0;
            for(BaseBlock block:a.getHeaders()){
                cancel(stop);
                if(block instanceof Rar5MainHeader){
                    Rar5MainHeader m=(Rar5MainHeader)block;
                    if(m.getRar5Type()==Rar5BlockType.MAIN){
                        main++;need(!m.isVolume()&&!m.isSolid()&&m.getVolumeNumber()==0,"RAR5 main");
                    }else if(m.getRar5Type()==Rar5BlockType.ENDARC){
                        end++;need(!m.isNextVolume(),"RAR5 end");
                    }else throw new IOException("unsupported RAR5 main header");
                }
            }
            if(meta.family==4){
                need(main==0&&end==0&&a.getMainHeader()!=null&&!a.getMainHeader().isSolid()&&!a.getMainHeader().isMultiVolume(),"RAR4 main");
            }else need(meta.family==5&&a.getMainHeader()==null&&main==1&&end==1,"RAR5 main/end");
            List<FileHeader> entries=a.getFileHeaders();
            need(entries.size()==meta.files,"decoder inventory count");
            for(int i=0;i<entries.size();i++){
                cancel(stop);
                FileHeader e=entries.get(i);SubtitleRarPreflightProbe.Metadata m=meta.entries.get(i);
                need(e.isRar5Container()==(meta.family==5)&&e.isFileHeader()&&!e.isDirectory()&&!e.isSolid()&&
                    !e.isEncrypted()&&!e.isSplitBefore()&&!e.isSplitAfter()&&!e.isUnpSizeUnknown()&&e.getRedirection()==null,"entry flags");
                need(e.getHostOS()==HostSystem.unix&&(e.getFileAttr()&0xf000)==0x8000,"entry type");
                if(e.isRar5Container())need(e.getRar5WinSize()<=SubtitleJunrarProbe.DICTIONARY,"dictionary");
                need(e.hasFileCrc()&&!e.isUseHashKey()&&m.name.equals(e.getFileName())&&
                    m.packed==e.getFullPackSize()&&m.decoded==e.getFullUnpackSize()&&
                    m.crc==Integer.toUnsignedLong(e.getFileCRC()),"decoder inventory mismatch");
            }
            cancel(stop);
            // Private bounded buffer, no disk extraction. Check cancellation on
            // actual output callbacks as well as before/after decoder invocation.
            byte[] raw=new byte[(int)selected.decoded];
            CRC32 crc=new CRC32();
            int[] count={0};
            OutputStream sink=new OutputStream(){
                @Override public void write(int x)throws IOException{
                    cancel(stop);need(count[0]<raw.length,"output limit");
                    raw[count[0]++]=(byte)x;crc.update(x);
                }
                @Override public void write(byte[] b,int off,int n)throws IOException{
                    cancel(stop);need(off>=0&&n>=0&&off<=b.length-n&&n<=raw.length-count[0],"output extent");
                    System.arraycopy(b,off,raw,count[0],n);crc.update(b,off,n);count[0]+=n;
                }
            };
            try{
                a.extractFile(entries.get(index),sink);
                cancel(stop);need(count[0]==raw.length&&crc.getValue()==selected.crc,"selected data integrity");
                String text=SubtitleTextProbe.normalize(raw,enc);
                int cues=SubtitleTextProbe.validate(text,runtime);
                cancel(stop);
                return new SubtitleImportProbe.Result(name,text,cues);
            }finally{Arrays.fill(raw,(byte)0);}
        }
    }
    static SubtitleImportProbe.Result readOwned(SubtitleStageOwnerProbe.Owner owner,int index,String name,BooleanSupplier stop)throws Exception{
        return owner.withVerifiedArchive(stop,f->read(f,index,name,SubtitleTextProbe.Encoding.AUTO,2000,stop));
    }
    static final BooleanSupplier NEVER=()->false;
    static final String FIRST="1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ.\n";
    static final String SECOND="1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n";
    interface Case{void run()throws Exception;}
    static void reject(Case c)throws Exception{
        try{c.run();}catch(IOException|RarException expected){return;}
        throw new AssertionError("unexpected acceptance");
    }
    static void oracle(SubtitleImportProbe.Result r,String name,String text)throws IOException{
        need(name.equals(r.name)&&text.equals(r.text)&&r.cues==1,"selected subtitle oracle");
    }
    public static void main(String[] args)throws Exception{
        Path fixtures=Paths.get(args[0]);int checks=0;
        Path root=Files.createTempDirectory(fixtures,"rar-selection-",PosixFilePermissions.asFileAttribute(SubtitlePrivateStageProbe.DIR));
        try{
            for(int v:new int[]{4,5}){
                try(SubtitleStageOwnerProbe.Owner owner=SubtitleStageOwnerProbe.Owner.open(root)){
                    owner.stage(Files.newInputStream(fixtures.resolve(v+"-multi.rar")),NEVER);
                    oracle(readOwned(owner,0,"episode1.srt",NEVER),"episode1.srt",FIRST);checks++;
                    oracle(readOwned(owner,1,"episode2.srt",NEVER),"episode2.srt",SECOND);checks++;
                    reject(()->readOwned(owner,0,"episode2.srt",NEVER));checks++;
                    reject(()->readOwned(owner,1,"EPISODE2.srt",NEVER));checks++;
                    reject(()->readOwned(owner,2,"episode2.srt",NEVER));checks++;
                    reject(()->readOwned(owner,1,"episode2.srt",()->true));checks++;
                    oracle(readOwned(owner,1,"episode2.srt",NEVER),"episode2.srt",SECOND);checks++;
                    owner.clear();
                    for(String label:new String[]{"multi-duplicate","multi-unsafe","multi-bad-crc","multi-bad-srt"}){
                        owner.stage(Files.newInputStream(fixtures.resolve(v+"-"+label+".rar")),NEVER);
                        reject(()->readOwned(owner,1,"episode2.srt",NEVER));checks++;
                        owner.clear();
                    }
                }
                try(SubtitleStageOwnerProbe.Owner owner=SubtitleStageOwnerProbe.Owner.open(root)){
                    need(owner.recovered==0,"stage cleanup");checks++;
                }
            }
            System.out.println("PASS owned multi-entry RAR selection checks="+checks);
        }finally{Files.deleteIfExists(root.resolve(SubtitleStageOwnerProbe.LOCK));Files.deleteIfExists(root);}
    }
}
