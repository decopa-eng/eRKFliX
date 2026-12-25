package dev.jdtech.jellyfin.player.local.archive;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class ManualZipSubtitleSessionTest {
    @TempDir Path temporary;
    static final String FIRST="1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ.\n";
    static final String SECOND="1\n00:00:01,000 --> 00:00:02,000\nİkinci bölüm.\n";
    Path root()throws IOException{
        return Files.createTempDirectory(temporary,"owner-",PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR));
    }
    static byte[] zip(String[] names,String[] texts,boolean store)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(ZipOutputStream out=new ZipOutputStream(bytes,StandardCharsets.UTF_8)){
            for(int i=0;i<names.length;i++){
                ZipEntry e=new ZipEntry(names[i]);byte[] data=texts[i].getBytes(StandardCharsets.UTF_8);
                if(store){CRC32 crc=new CRC32();crc.update(data);e.setMethod(ZipEntry.STORED);e.setSize(data.length);e.setCompressedSize(data.length);e.setCrc(crc.getValue());}
                out.putNextEntry(e);out.write(data);out.closeEntry();
            }
        }return bytes.toByteArray();
    }
    static ManualZipSubtitleSession open(Path root,byte[] data)throws Exception{
        return ManualZipSubtitleSession.open(root,new ByteArrayInputStream(data),()->false);
    }
    static String digest(byte[] b)throws Exception{
        StringBuilder hex=new StringBuilder();for(byte v:MessageDigest.getInstance("SHA-256").digest(b))hex.append(String.format(Locale.ROOT,"%02x",v&255));
        return hex.toString();
    }
    static void clean(Path root)throws IOException{
        try(DirectoryStream<Path> files=Files.newDirectoryStream(root)){
            List<String> names=new ArrayList<>();for(Path p:files)names.add(p.getFileName().toString());
            assertEquals(Collections.singletonList("owner.lock"),names);
        }
    }
    @Test void explicitSelectionAndDigestForBothMethods()throws Exception{
        for(boolean store:new boolean[]{true,false}){
            Path root=root();byte[] archive=zip(new String[]{"episode1.srt","readme.txt","episode2.srt"},new String[]{FIRST,"info",SECOND},store);
            try(ManualZipSubtitleSession s=open(root,archive)){
                assertEquals(2,s.getChoices().size());assertEquals(2,s.getChoices().get(1).getIndex());
                assertThrows(UnsupportedOperationException.class,()->s.getChoices().clear());
                ManualZipSubtitleSession.Subtitle value=s.read(s.getChoices().get(1),ManualZipSubtitleSession.Encoding.AUTO,2000,()->false);
                assertEquals("episode2.srt",value.getName());assertEquals(SECOND,value.getText());assertEquals(1,value.getCues());assertEquals(digest(archive),value.getArchiveSha256());
                assertEquals(FIRST,s.read(s.getChoices().get(0),ManualZipSubtitleSession.Encoding.AUTO,2000,()->false).getText());
            }clean(root);
        }
    }
    @Test void rejectsForeignChoiceAndDuplicateOwner()throws Exception{
        Path a=root(),b=root();byte[] archive=zip(new String[]{"a.srt"},new String[]{FIRST},false);
        try(ManualZipSubtitleSession x=open(a,archive);ManualZipSubtitleSession y=open(b,archive)){
            assertThrows(IOException.class,()->open(a,archive));
            assertThrows(IOException.class,()->x.read(y.getChoices().get(0),ManualZipSubtitleSession.Encoding.AUTO,0,()->false));
            assertThrows(IOException.class,()->x.read(x.getChoices().get(0),ManualZipSubtitleSession.Encoding.AUTO,0,()->true));
            assertEquals(FIRST,x.read(x.getChoices().get(0),ManualZipSubtitleSession.Encoding.AUTO,0,()->false).getText());
        }clean(a);clean(b);
    }
    @Test void rejectsInvalidInventoryAndContent()throws Exception{
        for(String name:new String[]{"../bad.srt","x.exe","readme.txt"}){
            Path root=root();assertThrows(IOException.class,()->open(root,zip(new String[]{name},new String[]{FIRST},true)));clean(root);
        }
        Path root=root();try(ManualZipSubtitleSession s=open(root,zip(new String[]{"bad.srt"},new String[]{"not SRT"},false))){
            assertThrows(IOException.class,()->s.read(s.getChoices().get(0),ManualZipSubtitleSession.Encoding.AUTO,0,()->false));
        }clean(root);
    }
    @Test void detectsSameSizeMutationBeforeRead()throws Exception{
        Path root=root();
        try(ManualZipSubtitleSession s=open(root,zip(new String[]{"a.srt"},new String[]{FIRST},false))){
            try(DirectoryStream<Path> dirs=Files.newDirectoryStream(root,"stage-*")){
                Path file=dirs.iterator().next().resolve("archive.bin");
                try(RandomAccessFile f=new RandomAccessFile(file.toFile(),"rw")){int v=f.read();f.seek(0);f.write(v^1);}
            }
            assertThrows(IOException.class,()->s.read(s.getChoices().get(0),ManualZipSubtitleSession.Encoding.AUTO,0,()->false));
        }clean(root);
    }
    @Test void cancellationClosesInputAndClosedSessionRejects()throws Exception{
        Path root=root();boolean[] closed={false};
        byte[] archive=zip(new String[]{"a.srt"},new String[]{FIRST},false);
        InputStream in=new ByteArrayInputStream(archive){public void close(){closed[0]=true;}};
        assertThrows(InterruptedIOException.class,()->ManualZipSubtitleSession.open(root,in,()->true));assertTrue(closed[0]);
        ManualZipSubtitleSession session=open(root,archive);
        ManualZipSubtitleSession.Choice choice=session.getChoices().get(0);
        session.close();session.close();
        assertThrows(IOException.class,session::getChoices);
        assertThrows(IOException.class,()->session.read(choice,ManualZipSubtitleSession.Encoding.AUTO,0,()->false));clean(root);
    }

    private ManualZipSubtitleSession.Subtitle verified(Path archiveRoot)throws Exception{
        try(ManualZipSubtitleSession session=open(archiveRoot,zip(new String[]{"season/episode2.srt"},new String[]{SECOND},false))){
            return session.read(session.getChoices().get(0),ManualZipSubtitleSession.Encoding.AUTO,2000,()->false);
        }
    }
    @Test void preparesOpaquePrivateSidecarWithoutOverwritingExistingSubtitle()throws Exception{
        ManualZipSubtitleSession.Subtitle value=verified(root());
        Path outputRoot=root();
        Path existing=Files.write(outputRoot.resolve("original.srt"),FIRST.getBytes(StandardCharsets.UTF_8));
        Path one=VerifiedSrtSidecar.write(outputRoot,value,()->true);
        Path two=VerifiedSrtSidecar.write(outputRoot,value,()->true);
        assertNotEquals(one,two);
        assertEquals(outputRoot,one.getParent());
        assertTrue(one.getFileName().toString().matches("archive-srt-[0-9]+\\.srt"));
        assertEquals(PrivateArchiveStage.FILE,Files.getPosixFilePermissions(one));
        assertEquals(SECOND,new String(Files.readAllBytes(one),StandardCharsets.UTF_8));
        assertEquals(FIRST,new String(Files.readAllBytes(existing),StandardCharsets.UTF_8));
    }
    @Test void staleSessionBeforeOrAfterWriteLeavesNoSidecar()throws Exception{
        ManualZipSubtitleSession.Subtitle value=verified(root());
        Path outputRoot=root();
        assertThrows(InterruptedIOException.class,()->VerifiedSrtSidecar.write(outputRoot,value,()->false));
        // Initial, pre-create, before chunk, before write, after sync:
        // reject at final post-write checkpoint, not merely before creation.
        int[] calls={0};
        assertThrows(InterruptedIOException.class,()->VerifiedSrtSidecar.write(outputRoot,value,()->++calls[0]<5));
        assertEquals(5,calls[0]);
        try(DirectoryStream<Path> children=Files.newDirectoryStream(outputRoot)){
            assertFalse(children.iterator().hasNext());
        }
    }
    @Test void refusesInsecureOrLinkedOutputDirectory()throws Exception{
        ManualZipSubtitleSession.Subtitle value=verified(root());
        Path outputRoot=root();
        Path link=temporary.resolve("linked-output");
        Files.createSymbolicLink(link,outputRoot);
        assertThrows(IOException.class,()->VerifiedSrtSidecar.write(link,value,()->true));
        Files.setPosixFilePermissions(outputRoot,PosixFilePermissions.fromString("rwxr-x---"));
        try{
            assertThrows(IOException.class,()->VerifiedSrtSidecar.write(outputRoot,value,()->true));
            try(DirectoryStream<Path> children=Files.newDirectoryStream(outputRoot)){
                assertFalse(children.iterator().hasNext());
            }
        }finally{Files.setPosixFilePermissions(outputRoot,PrivateArchiveStage.DIR);}
    }
}

