import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.nio.charset.StandardCharsets;

/** Research only. Single-owner staging lease in caller-owned private internal storage.
 * No URI permission acquisition, production cache, publication, or process isolation.
 */
public final class SubtitlePrivateStageProbe {
    static final int LIMIT=16*1024*1024, CHUNK=32768;
    static final Set<PosixFilePermission> DIR=PosixFilePermissions.fromString("rwx------");
    static final Set<PosixFilePermission> FILE=PosixFilePermissions.fromString("rw-------");
    static void need(boolean ok,String why)throws IOException{if(!ok)throw new IOException(why);}
    static void cancel(BooleanSupplier stop)throws InterruptedIOException{
        if(stop.getAsBoolean())throw new InterruptedIOException("cancelled");
    }
    static MessageDigest sha()throws NoSuchAlgorithmException{return MessageDigest.getInstance("SHA-256");}
    static void privateDirectory(Path path)throws IOException{
        need(Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS),"private directory");
        need(Files.getPosixFilePermissions(path,LinkOption.NOFOLLOW_LINKS).equals(DIR),"directory permissions");
    }
    static void delete(Path file,Path dir)throws IOException{
        try{Files.deleteIfExists(file);}finally{Files.deleteIfExists(dir);}
    }
    /** Trusted synchronous research reader; must not retain the path or publish content. */
    interface VerifiedReader<T>{T read(File file)throws Exception;}
    static final class Lease implements AutoCloseable {
        private final Path dir,file;
        private final long length;
        private final byte[] digest;
        private boolean closed;
        Lease(Path dir,Path file,long length,byte[] digest){
            this.dir=dir;this.file=file;this.length=length;this.digest=digest;
        }
        void verify(BooleanSupplier stop)throws Exception{
            need(!closed,"lease closed");cancel(stop);privateDirectory(dir);
            need(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS),"stage regular file");
            need(Files.getPosixFilePermissions(file,LinkOption.NOFOLLOW_LINKS).equals(FILE),"stage permissions");
            need(Files.size(file)==length,"stage length");
            byte[] buf=new byte[CHUNK];MessageDigest md=sha();long seen=0;
            try(InputStream in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){
                while(true){
                    cancel(stop);int n=in.read(buf);
                    if(n<0)break;
                    need(n>0&&n<=length-seen,"stage read extent");
                    md.update(buf,0,n);seen+=n;
                }
            }finally{Arrays.fill(buf,(byte)0);}
            cancel(stop);need(seen==length&&MessageDigest.isEqual(digest,md.digest()),"stage digest");
        }
        <T> T withVerifiedFile(BooleanSupplier stop,VerifiedReader<T> reader)throws Exception{
            verify(stop);
            T result=reader.read(file.toFile());
            verify(stop);cancel(stop);
            return result; // No publication or player mutation.
        }
        SubtitleImportProbe.Result readZip(int index,String name,SubtitleTextProbe.Encoding enc,long runtime,BooleanSupplier stop)throws Exception{
            return withVerifiedFile(stop,f->SubtitleImportProbe.read(f,index,name,enc,runtime,stop));
        }
        @Override public void close()throws IOException{
            if(!closed){closed=true;Arrays.fill(digest,(byte)0);}
            delete(file,dir); // allow retry if cleanup failed
        }
    }
    /** Caller transfers ownership of input. Root must be private, trusted, existing,
     * and exclusively controlled by this application. A hostile same-UID writer is
     * outside this prototype's threat model; hashes are not provenance or a lock.
     */
    static Lease stage(Path root,InputStream input,BooleanSupplier stop)throws Exception{
        Path dir=null,file=null;byte[] buf=new byte[CHUNK];long count=0;MessageDigest md=sha();
        boolean completed=false;
        try{
            try(InputStream in=input){
                cancel(stop);privateDirectory(root);
                dir=Files.createTempDirectory(root,"stage-",PosixFilePermissions.asFileAttribute(DIR));
                file=dir.resolve("archive.bin");
                Files.createFile(file,PosixFilePermissions.asFileAttribute(FILE));
                try(FileOutputStream out=new FileOutputStream(file.toFile())){
                    while(true){
                        cancel(stop);int n=in.read(buf);
                        if(n<0)break;
                        need(n>0&&n<=buf.length&&n<=LIMIT-count,"input extent");
                        cancel(stop);out.write(buf,0,n);md.update(buf,0,n);count+=n;
                    }
                    need(count>0,"empty archive");
                    cancel(stop);out.getFD().sync();
                }
            } // Close source before publishing any lease.
            Lease lease=new Lease(dir,file,count,md.digest());
            lease.verify(stop);cancel(stop);completed=true;return lease;
        }finally{
            Arrays.fill(buf,(byte)0);
            if(!completed&&dir!=null)delete(dir.resolve("archive.bin"),dir);
        }
    }
    interface Case{void run()throws Exception;}
    static void reject(Case c)throws Exception{
        try{c.run();}catch(IOException expected){return;}
        throw new AssertionError("unexpected acceptance");
    }
    static void empty(Path root)throws IOException{
        try(DirectoryStream<Path> children=Files.newDirectoryStream(root)){
            if(children.iterator().hasNext())throw new AssertionError("staging residue");
        }
    }
    static final class Generated extends InputStream {
        long remaining;boolean closed;
        Generated(long size){remaining=size;}
        @Override public int read(){throw new AssertionError("bulk reads required");}
        @Override public int read(byte[] b,int off,int len){
            if(remaining==0)return -1;
            int n=(int)Math.min(remaining,len);
            Arrays.fill(b,off,off+n,(byte)42);remaining-=n;return n;
        }
        @Override public void close(){closed=true;}
    }
    static final BooleanSupplier NEVER=()->false;
    public static void main(String[] args)throws Exception{
        Path base=Paths.get(args.length==1?args[0]:System.getProperty("java.io.tmpdir"));
        Path root=Files.createTempDirectory(base,"erk-stage-",PosixFilePermissions.asFileAttribute(DIR));
        int checks=0;
        try{
            String name="test.srt",text=SubtitleImportProbe.TEXT;
            byte[] zip=SubtitleImportProbe.archive(name,text.getBytes(StandardCharsets.UTF_8),false);
            for(boolean store:new boolean[]{false,true}){
                byte[] data=SubtitleImportProbe.archive(name,text.getBytes(StandardCharsets.UTF_8),store);
                try(Lease lease=stage(root,new ByteArrayInputStream(data),NEVER)){
                    SubtitleImportProbe.Result result=lease.readZip(0,name,SubtitleTextProbe.Encoding.AUTO,2000,NEVER);
                    if(!text.equals(result.text)||result.cues!=1)throw new AssertionError("roundtrip");checks++;
                }empty(root);
            }
            try(Lease lease=stage(root,new ByteArrayInputStream(zip),NEVER)){
                try(RandomAccessFile f=new RandomAccessFile(lease.file.toFile(),"rw")){int v=f.read();f.seek(0);f.write(v^1);}
                reject(()->lease.verify(NEVER));checks++;
            }empty(root);
            try(Lease lease=stage(root,new ByteArrayInputStream(zip),NEVER)){
                try(RandomAccessFile f=new RandomAccessFile(lease.file.toFile(),"rw")){f.setLength(zip.length-1);}
                reject(()->lease.verify(NEVER));checks++;
            }empty(root);
            try(Lease lease=stage(root,new ByteArrayInputStream(zip),NEVER)){
                Files.delete(lease.file);Files.createSymbolicLink(lease.file,root.resolve("missing"));
                reject(()->lease.verify(NEVER));checks++;
            }empty(root);
            Generated exact=new Generated(LIMIT);
            try(Lease lease=stage(root,exact,NEVER)){lease.verify(NEVER);if(!exact.closed)throw new AssertionError("source ownership");checks++;}
            empty(root);
            Generated tooLarge=new Generated((long)LIMIT+1);
            reject(()->stage(root,tooLarge,NEVER));if(!tooLarge.closed)throw new AssertionError("source leak");checks++;empty(root);
            reject(()->stage(root,new ByteArrayInputStream(new byte[0]),NEVER));checks++;empty(root);
            Generated early=new Generated(100);
            reject(()->stage(root,early,()->true));if(!early.closed)throw new AssertionError("cancel close");checks++;empty(root);
            int[] polls={0};Generated mid=new Generated(4*CHUNK);
            reject(()->stage(root,mid,()->++polls[0]>=4));if(!mid.closed||mid.remaining==4*CHUNK)throw new AssertionError("mid cancel");checks++;empty(root);
            reject(()->stage(root,new InputStream(){
                public int read()throws IOException{throw new IOException("read fault");}
            },NEVER));checks++;empty(root);
            reject(()->stage(root,new InputStream(){
                public int read(){return 0;}
                public int read(byte[] b,int off,int n){return 0;}
            },NEVER));checks++;empty(root);
            reject(()->stage(root,new ByteArrayInputStream(zip){
                public void close()throws IOException{throw new IOException("source close fault");}
            },NEVER));checks++;empty(root);
            Files.setPosixFilePermissions(root,PosixFilePermissions.fromString("rwxr-x---"));
            try{reject(()->stage(root,new ByteArrayInputStream(zip),NEVER));checks++;}
            finally{Files.setPosixFilePermissions(root,DIR);}empty(root);
            Lease closed=stage(root,new ByteArrayInputStream(zip),NEVER);
            closed.close();closed.close();reject(()->closed.verify(NEVER));checks++;empty(root);
            try(Lease lease=stage(root,new ByteArrayInputStream(zip),NEVER)){
                reject(()->lease.readZip(0,"wrong.srt",SubtitleTextProbe.Encoding.AUTO,2000,NEVER));checks++;
                reject(()->lease.readZip(0,name,SubtitleTextProbe.Encoding.AUTO,2000,()->true));checks++;
                if(!text.equals(lease.readZip(0,name,SubtitleTextProbe.Encoding.AUTO,2000,NEVER).text))throw new AssertionError("recovery");checks++;
            }empty(root);
            System.out.println("PASS private staging checks="+checks);
        }finally{Files.deleteIfExists(root);}
    }
}
