package dev.jdtech.jellyfin.player.local.archive;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.nio.charset.StandardCharsets;

/** Bounded archive implementation; package-private. No network or player access. */
final class PrivateArchiveStage {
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
        String digestHex(){
            if(closed)throw new IllegalStateException("lease closed");
            StringBuilder out=new StringBuilder(64);
            for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b&255));
            return out.toString();
        }
        <T> T withVerifiedFile(BooleanSupplier stop,VerifiedReader<T> reader)throws Exception{
            verify(stop);
            T result=reader.read(file.toFile());
            verify(stop);cancel(stop);
            return result; // No publication or player mutation.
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
}
