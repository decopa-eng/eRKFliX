package dev.jdtech.jellyfin.player.local.archive;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * First local ZIP/SRT integration component. Caller supplies a dedicated existing
 * 0700 internal app directory and transfers stream ownership. One cooperative
 * owner; no network, URI handling, player mutation, or output publication.
 * Use off the main thread. Close the session after selection or cancellation.
 */
public final class ManualZipSubtitleSession implements AutoCloseable {
    public enum Encoding { AUTO, WINDOWS_1254, ISO_8859_9 }
    public static final class Choice {
        private final int index;
        private final String name;
        private Choice(int index,String name){this.index=index;this.name=name;}
        public int getIndex(){return index;}
        public String getName(){return name;}
    }
    public static final class Subtitle {
        private final String text, name, archiveSha256;
        private final int cues;
        private Subtitle(SelectedSrt.Result value,String archiveSha256){
            this.name=value.name;this.text=value.text;this.cues=value.cues;this.archiveSha256=archiveSha256;
        }
        public String getText(){return text;}
        public String getName(){return name;}
        public String getArchiveSha256(){return archiveSha256;}
        public int getCues(){return cues;}
    }
    private final ArchiveStageOwner.Owner owner;
    private final List<Choice> choices;
    private final String digest;
    private boolean closed;
    private ManualZipSubtitleSession(ArchiveStageOwner.Owner owner,List<Choice> choices,String digest){
        this.owner=owner;this.choices=Collections.unmodifiableList(new ArrayList<>(choices));this.digest=digest;
    }
    public static ManualZipSubtitleSession open(Path privateRoot,InputStream input,BooleanSupplier cancelled)throws Exception{
        Objects.requireNonNull(input,"input");
        ArchiveStageOwner.Owner owner;
        try{
            Objects.requireNonNull(cancelled,"cancelled");
            BoundedZip32.checkCancel(cancelled);
            owner=ArchiveStageOwner.Owner.open(privateRoot);
        }catch(Exception|Error e){
            try{input.close();}catch(Exception close){e.addSuppressed(close);}
            throw e;
        }
        try{
            owner.stage(input,cancelled);
            List<Choice> choices=owner.withVerifiedArchive(cancelled,f->{
                try(BoundedZip32.FileSource source=new BoundedZip32.FileSource(f)){
                    List<BoundedZip32.Entry> entries=BoundedZip32.inspect(source,cancelled);
                    List<Choice> visible=new ArrayList<>();
                    for(int i=0;i<entries.size();i++){
                        BoundedZip32.Entry e=entries.get(i);
                        if(e.size>0&&e.name.toLowerCase(Locale.ROOT).endsWith(".srt"))
                            visible.add(new Choice(i,e.name));
                    }
                    BoundedZip32.require(!visible.isEmpty(),"no selectable SRT");
                    return visible;
                }
            });
            BoundedZip32.checkCancel(cancelled);
            return new ManualZipSubtitleSession(owner,choices,owner.digestHex());
        }catch(Exception|Error e){
            try{owner.close();}catch(Exception close){e.addSuppressed(close);}
            throw e;
        }
    }
    public synchronized List<Choice> getChoices()throws IOException{
        BoundedZip32.require(!closed,"session closed");return choices;
    }
    public synchronized Subtitle read(Choice choice,Encoding encoding,long runtimeMs,BooleanSupplier cancelled)throws Exception{
        BoundedZip32.require(!closed&&choices.contains(choice)&&encoding!=null&&cancelled!=null,"selection/session");
        SelectedSrt.Result value=owner.withVerifiedArchive(cancelled,f->SelectedSrt.read(f,choice.index,choice.name,
            StrictSrt.Encoding.valueOf(encoding.name()),runtimeMs,cancelled));
        BoundedZip32.checkCancel(cancelled);
        return new Subtitle(value,digest);
    }
    @Override public synchronized void close()throws IOException{
        if(!closed){closed=true;owner.close();}
    }
}
