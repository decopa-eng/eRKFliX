import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;

/** Research only. Cooperative exclusive staging owner, not a production cache.
 * Root is private, dedicated, trusted, and never used by a non-cooperating writer.
 */
public final class SubtitleStageOwnerProbe {
    static final long RESERVE=32L*1024*1024, QUOTA=96L*1024*1024;
    static final int MAX_ORPHANS=6;
    static final String LOCK="owner.lock";
    // On POSIX, closing a second FD for the same inode can release process locks
    // even if Java rejected the overlapping lock. Never open that second FD.
    private static final Set<Path> JVM_OWNERS=new HashSet<>();
    private static synchronized void claim(Path root)throws IOException{
        need(JVM_OWNERS.add(root),"owner busy");
    }
    private static synchronized void unclaim(Path root){JVM_OWNERS.remove(root);}
    static void need(boolean ok,String why)throws IOException{if(!ok)throw new IOException(why);}
    static boolean regularPrivate(Path p)throws IOException{
        return Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&
            Files.getPosixFilePermissions(p,LinkOption.NOFOLLOW_LINKS).equals(SubtitlePrivateStageProbe.FILE);
    }
    static void space(long available)throws IOException{
        need(available>=RESERVE+SubtitlePrivateStageProbe.LIMIT,"space reserve");
    }
    static void trace(String phase){
        System.out.println("STAGE_OWNER "+phase);System.out.flush();
    }
    static void checkSpace(Path root)throws IOException{
        // java.io.File reports usable space for the path directly. Avoid
        // java.nio FileStore enumeration on Android. Zero/unknown fails closed.
        trace("space begin");
        space(root.toFile().getUsableSpace());
        trace("space ok");
    }
    /** Called only with the exclusive root lock held. Validate entire bounded inventory
     * before deleting any known orphan. No recursive deletion or following links.
     */
    static int sweep(Path root)throws IOException{
        List<Path> dirs=new ArrayList<>();long total=0;int seen=0;
        try(DirectoryStream<Path> stream=Files.newDirectoryStream(root)){
            for(Path dir:stream){
                need(++seen<=MAX_ORPHANS+1,"root entry limit");
                String name=dir.getFileName().toString();
                if(name.equals(LOCK)){need(regularPrivate(dir)&&Files.size(dir)==0,"lock file");continue;}
                need(name.matches("stage-[0-9]{1,20}"),"unknown root entry");
                SubtitlePrivateStageProbe.privateDirectory(dir);
                Path data=dir.resolve("archive.bin");int children=0;
                try(DirectoryStream<Path> entries=Files.newDirectoryStream(dir)){
                    for(Path child:entries){
                        need(++children==1&&child.equals(data)&&regularPrivate(child),"unknown stage entry");
                        long n=Files.size(child);
                        need(n>=0&&n<=SubtitlePrivateStageProbe.LIMIT&&n<=QUOTA-total,"orphan quota");
                        total+=n;
                    }
                }
                dirs.add(dir);need(dirs.size()<=MAX_ORPHANS,"orphan count");
            }
        }
        for(Path dir:dirs)SubtitlePrivateStageProbe.delete(dir.resolve("archive.bin"),dir);
        return dirs.size();
    }
    static final class Owner implements AutoCloseable{
        private final Path root;
        private final FileChannel channel;
        private final FileLock lock;
        private SubtitlePrivateStageProbe.Lease active;
        private boolean closed;
        final int recovered;
        Owner(Path root,FileChannel channel,FileLock lock,int recovered){
            this.root=root;this.channel=channel;this.lock=lock;this.recovered=recovered;
        }
        static Owner open(Path root)throws Exception{
            trace("open private root");
            SubtitlePrivateStageProbe.privateDirectory(root);
            root=root.toRealPath();
            trace("open canonical root");
            claim(root);
            FileChannel c=null;
            boolean transferred=false;
            try{
                Path path=root.resolve(LOCK);
                try{Files.createFile(path,PosixFilePermissions.asFileAttribute(SubtitlePrivateStageProbe.FILE));}
                catch(FileAlreadyExistsException expected){}
                need(regularPrivate(path)&&Files.size(path)==0,"invalid lock file");
                trace("open channel begin");
                c=FileChannel.open(path,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
                trace("open channel ok");
                FileLock lock;
                try{lock=c.tryLock();}catch(OverlappingFileLockException busy){throw new IOException("owner busy",busy);}
                need(lock!=null,"owner busy");
                trace("lock acquired");
                int n=sweep(root);
                trace("inventory swept");
                checkSpace(root);
                Owner owner=new Owner(root,c,lock,n);transferred=true;return owner;
            }finally{
                if(!transferred){
                    try{if(c!=null)c.close();}
                    finally{if(c==null||!c.isOpen())unclaim(root);}
                }
            }
        }
        synchronized void stage(InputStream input,java.util.function.BooleanSupplier stop)throws Exception{
            try{
                need(!closed&&lock.isValid()&&active==null,"owner state");
                checkSpace(root);
            }catch(Exception e){try{input.close();}catch(IOException close){e.addSuppressed(close);}throw e;}
            trace("stage begin");
            active=SubtitlePrivateStageProbe.stage(root,input,stop);
            trace("stage ok");
        }
        synchronized <T> T withVerifiedArchive(java.util.function.BooleanSupplier stop,SubtitlePrivateStageProbe.VerifiedReader<T> reader)throws Exception{
            need(!closed&&lock.isValid()&&active!=null,"owner state");
            return active.withVerifiedFile(stop,reader);
        }
        synchronized SubtitleImportProbe.Result read(String name)throws Exception{
            need(!closed&&lock.isValid()&&active!=null,"owner state");
            trace("read begin");
            SubtitleImportProbe.Result result=active.readZip(0,name,SubtitleTextProbe.Encoding.AUTO,2000,SubtitlePrivateStageProbe.NEVER);
            trace("read ok");return result;
        }
        synchronized void clear()throws IOException{
            need(!closed&&lock.isValid(),"owner state");
            if(active!=null){active.close();active=null;}
        }
        @Override public synchronized void close()throws IOException{
            if(closed)return;
            try{clear();}finally{
                closed=true;
                try{lock.release();}
                finally{
                    try{channel.close();}
                    finally{if(!channel.isOpen())unclaim(root);}
                }
            }
            // Lock inode persists; never unlink it during owner lifetime.
        }
    }
    interface Case{void run()throws Exception;}
    static void reject(Case c,String why)throws Exception{
        try{c.run();}catch(IOException e){if(why.equals(e.getMessage()))return;throw e;}
        throw new AssertionError("unexpected acceptance");
    }
    static Path orphan(Path root,String name,boolean content)throws IOException{
        Path dir=Files.createDirectory(root.resolve(name),PosixFilePermissions.asFileAttribute(SubtitlePrivateStageProbe.DIR));
        if(content)Files.createFile(dir.resolve("archive.bin"),PosixFilePermissions.asFileAttribute(SubtitlePrivateStageProbe.FILE));
        return dir;
    }
    static void remove(Path dir)throws IOException{SubtitlePrivateStageProbe.delete(dir.resolve("archive.bin"),dir);}
    static void test(Path root)throws Exception{
        int checks=0;
        trace("fixture creation begin");
        byte[] zip=SubtitleImportProbe.archive("test.srt",SubtitleImportProbe.TEXT.getBytes(java.nio.charset.StandardCharsets.UTF_8),false);
        trace("fixture creation ok");
        Path old=orphan(root,"stage-1",true),empty=orphan(root,"stage-2",false);
        trace("initial orphans created");
        try(Owner o=Owner.open(root)){
            need(o.recovered==2&&!Files.exists(old)&&!Files.exists(empty),"orphan recovery");checks++;
            reject(()->Owner.open(root.resolve(".")),"owner busy");checks++;
            o.stage(new ByteArrayInputStream(zip),SubtitlePrivateStageProbe.NEVER);
            need(SubtitleImportProbe.TEXT.equals(o.read("test.srt").text),"staged content");checks++;
            SubtitlePrivateStageProbe.Generated blocked=new SubtitlePrivateStageProbe.Generated(1);
            reject(()->o.stage(blocked,SubtitlePrivateStageProbe.NEVER),"owner state");need(blocked.closed,"source closed");checks++;
            reject(()->Owner.open(root),"owner busy");need(SubtitleImportProbe.TEXT.equals(o.read("test.srt").text),"active stage retained");checks++;
            o.clear();o.stage(new ByteArrayInputStream(zip),SubtitlePrivateStageProbe.NEVER);checks++;
        }
        try(Owner o=Owner.open(root)){need(o.recovered==0,"normal close cleanup");checks++;}
        old=orphan(root,"stage-3",true);
        Path unknown=Files.createFile(root.resolve("unknown"));
        reject(()->Owner.open(root),"unknown root entry");need(Files.exists(old)&&Files.exists(unknown),"preflight non-destructive");checks++;
        Files.delete(unknown);remove(old);
        Path invalid=orphan(root,"stage-4",false);
        Path extra=Files.createFile(invalid.resolve("other"));
        reject(()->Owner.open(root),"unknown stage entry");need(Files.exists(extra),"unknown child preserved");checks++;
        Files.delete(extra);remove(invalid);
        Path link=orphan(root,"stage-5",false);
        Files.createSymbolicLink(link.resolve("archive.bin"),root.resolve("missing"));
        reject(()->Owner.open(root),"unknown stage entry");need(Files.isSymbolicLink(link.resolve("archive.bin")),"link preserved");checks++;
        remove(link);
        Path large=orphan(root,"stage-6",true);
        try(RandomAccessFile f=new RandomAccessFile(large.resolve("archive.bin").toFile(),"rw")){f.setLength((long)SubtitlePrivateStageProbe.LIMIT+1);}
        reject(()->Owner.open(root),"orphan quota");need(Files.exists(large),"oversized orphan preserved");checks++;
        remove(large);
        List<Path> excess=new ArrayList<>();
        for(int i=10;i<17;i++)excess.add(orphan(root,"stage-"+i,false));
        // Either bounded root-entry or orphan-count guard may fire depending on iteration order.
        boolean countRejected=false;
        try(Owner o=Owner.open(root)){}catch(IOException e){
            if(!Arrays.asList("root entry limit","orphan count").contains(e.getMessage()))throw e;
            countRejected=true;
        }
        need(countRejected,"bounded inventory");for(Path d:excess)need(Files.exists(d),"preflight preserved");
        for(Path d:excess)remove(d);checks++;
        reject(()->space(RESERVE+SubtitlePrivateStageProbe.LIMIT-1),"space reserve");checks++;
        space(RESERVE+SubtitlePrivateStageProbe.LIMIT);checks++;
        try(Owner o=Owner.open(root)){need(o.recovered==0,"reopen after rejected sweep");checks++;}
        System.out.println("PASS stage owner checks="+checks);
    }
    public static void main(String[] args)throws Exception{
        if(args.length==2){
            Path root=Paths.get(args[1]);
            if("hold".equals(args[0])){
                try(Owner o=Owner.open(root)){
                    o.stage(new ByteArrayInputStream(new byte[]{1,2,3}),SubtitlePrivateStageProbe.NEVER);
                    reject(()->Owner.open(root),"owner busy");
                    reject(()->Owner.open(root.resolve(".")),"owner busy");
                    System.out.println("PASS same JVM duplicate owner blocked before cross-process check");
                    System.out.println("READY owner holds staged archive");System.out.flush();
                    Thread.sleep(120000);
                }
            }else if("busy".equals(args[0])){
                reject(()->Owner.open(root),"owner busy");
                System.out.println("PASS independent owner blocked");
            }else if("recover".equals(args[0])){
                try(Owner o=Owner.open(root)){need(o.recovered==1,"crash orphan recovery");}
                System.out.println("PASS killed owner orphan recovered");
            }else throw new IOException("unknown mode");
            return;
        }
        need(args.length==1,"test directory");
        trace("test start");
        Path root=Files.createTempDirectory(Paths.get(args[0]),"erk-owner-",PosixFilePermissions.asFileAttribute(SubtitlePrivateStageProbe.DIR));
        trace("test root created");
        try{test(root);}finally{Files.deleteIfExists(root.resolve(LOCK));Files.deleteIfExists(root);}
        trace("test cleanup ok");
    }
}
