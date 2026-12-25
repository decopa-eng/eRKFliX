package dev.jdtech.jellyfin.player.local.archive;

import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;

/** Bounded archive implementation; package-private. No network or player access. */
final class ArchiveStageOwner {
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
            Files.getPosixFilePermissions(p,LinkOption.NOFOLLOW_LINKS).equals(PrivateArchiveStage.FILE);
    }
    static void space(long available)throws IOException{
        need(available>=RESERVE+PrivateArchiveStage.LIMIT,"space reserve");
    }
    static void checkSpace(Path root)throws IOException{
        // java.io.File reports usable space for the path directly. Avoid
        // java.nio FileStore enumeration on Android. Zero/unknown fails closed.

        space(root.toFile().getUsableSpace());

    }
    /** Called only with the exclusive root lock held. Validate entire bounded inventory
     * before deleting any known orphan. No recursive deletion or following links.
     */
    static int sweep(Path root)throws IOException{return sweep(root,false);}
    static int sweep(Path root,boolean worker)throws IOException{
        List<Path> dirs=new ArrayList<>();long total=0;int seen=0;
        try(DirectoryStream<Path> stream=Files.newDirectoryStream(root)){
            for(Path dir:stream){
                need(++seen<=MAX_ORPHANS+1,"root entry limit");
                String name=dir.getFileName().toString();
                if(name.equals(LOCK)){need(regularPrivate(dir)&&Files.size(dir)==0,"lock file");continue;}
                need(name.matches("stage-[0-9]{1,20}"),"unknown root entry");
                PrivateArchiveStage.privateDirectory(dir);
                Path data=dir.resolve("archive.bin");int children=0;
                try(DirectoryStream<Path> entries=Files.newDirectoryStream(dir)){
                    for(Path child:entries){
                        String childName=child.getFileName().toString();
                        need(++children<=(worker?3:1)&&regularPrivate(child)&&
                            (child.equals(data)||(worker&&childName.matches("worker-[0-9]{1,20}\\.private"))),"unknown stage entry");
                        long n=Files.size(child);
                        need(n>=0&&n<=PrivateArchiveStage.LIMIT&&n<=QUOTA-total,"orphan quota");
                        total+=n;
                    }
                }
                dirs.add(dir);need(dirs.size()<=MAX_ORPHANS,"orphan count");
            }
        }
        for(Path dir:dirs){
            if(worker){
                try(DirectoryStream<Path> entries=Files.newDirectoryStream(dir)){
                    for(Path child:entries)Files.delete(child);
                }
                Files.delete(dir);
            }else PrivateArchiveStage.delete(dir.resolve("archive.bin"),dir);
        }
        return dirs.size();
    }
    static final class Owner implements AutoCloseable{
        private final Path root;
        private final FileChannel channel;
        private final FileLock lock;
        private PrivateArchiveStage.Lease active;
        private boolean closed;
        final int recovered;
        Owner(Path root,FileChannel channel,FileLock lock,int recovered){
            this.root=root;this.channel=channel;this.lock=lock;this.recovered=recovered;
        }
        static Owner open(Path root)throws Exception{return open(root,false);}
        static Owner openWorker(Path root)throws Exception{return open(root,true);}
        private static Owner open(Path root,boolean worker)throws Exception{

            PrivateArchiveStage.privateDirectory(root);
            root=root.toRealPath();

            claim(root);
            FileChannel c=null;
            boolean transferred=false;
            try{
                Path path=root.resolve(LOCK);
                try{Files.createFile(path,PosixFilePermissions.asFileAttribute(PrivateArchiveStage.FILE));}
                catch(FileAlreadyExistsException expected){}
                need(regularPrivate(path)&&Files.size(path)==0,"invalid lock file");

                c=FileChannel.open(path,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);

                FileLock lock;
                try{lock=c.tryLock();}catch(OverlappingFileLockException busy){throw new IOException("owner busy",busy);}
                need(lock!=null,"owner busy");

                int n=sweep(root,worker);

                checkSpace(root);
                Owner owner=new Owner(root,c,lock,n);transferred=true;return owner;
            }finally{
                if(!transferred){
                    try{if(c!=null)c.close();}
                    finally{if(c==null||!c.isOpen())unclaim(root);}
                }
            }
        }
        synchronized Path createWorkerStage()throws IOException{
            need(!closed&&lock.isValid()&&active==null,"owner state");
            need(root.toFile().getUsableSpace()>=RESERVE+PrivateArchiveStage.LIMIT+1024L*1024+4L*1024*1024,"worker space reserve");
            return Files.createTempDirectory(root,"stage-",PosixFilePermissions.asFileAttribute(PrivateArchiveStage.DIR));
        }
        synchronized void clearWorkerStage()throws IOException{
            need(!closed&&lock.isValid()&&active==null,"owner state");
            sweep(root,true);
        }
        synchronized void stage(InputStream input,java.util.function.BooleanSupplier stop)throws Exception{
            try{
                need(!closed&&lock.isValid()&&active==null,"owner state");
                checkSpace(root);
            }catch(Exception e){try{input.close();}catch(IOException close){e.addSuppressed(close);}throw e;}

            active=PrivateArchiveStage.stage(root,input,stop);

        }
        synchronized String digestHex()throws IOException{
            need(!closed&&lock.isValid()&&active!=null,"owner state");
            return active.digestHex();
        }
        synchronized <T> T withVerifiedArchive(java.util.function.BooleanSupplier stop,PrivateArchiveStage.VerifiedReader<T> reader)throws Exception{
            need(!closed&&lock.isValid()&&active!=null,"owner state");
            return active.withVerifiedFile(stop,reader);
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
}
