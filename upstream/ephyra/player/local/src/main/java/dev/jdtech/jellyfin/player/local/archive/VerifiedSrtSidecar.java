package dev.jdtech.jellyfin.player.local.archive;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Prepare a separate UTF-8 SRT sidecar from a validated archive result.
 * Caller owns an existing dedicated private playback session root and
 * serializes its lifecycle. No path is derived from the archived entry name.
 * This is not player attachment: the caller must recheck its session immediately
 * before attachment and remove the file after player release or a lost handoff.
 */
final class VerifiedSrtSidecar {
    static final int MAX_NORMALIZED_BYTES=4*1024*1024;
    private static void active(BooleanSupplier current)throws IOException{
        if(!current.getAsBoolean())throw new InterruptedIOException("subtitle session inactive");
    }

    static Path write(Path root,ManualZipSubtitleSession.Subtitle subtitle,BooleanSupplier current)throws IOException{
        Objects.requireNonNull(subtitle,"validated subtitle");
        return writeText(root,subtitle.getText(),current);
    }
    // Package-private: only for already independently validated UTF-8 worker output.
    static Path writeText(Path root,String text,BooleanSupplier current)throws IOException{
        Objects.requireNonNull(text,"validated text");
        Objects.requireNonNull(current,"session guard");
        active(current);
        PrivateArchiveStage.privateDirectory(root);
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
        Path output=null;
        boolean complete=false;
        try{
            BoundedZip32.require(bytes.length>0&&bytes.length<=MAX_NORMALIZED_BYTES,"normalized output extent");
            active(current);
            // Unique exclusive creation. Nothing refers to this file before
            // the complete write, sync and final session guard succeed.
            output=Files.createTempFile(root,"archive-srt-",".srt",PosixFilePermissions.asFileAttribute(PrivateArchiveStage.FILE));
            try(FileChannel channel=FileChannel.open(output,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)){
                for(int off=0;off<bytes.length;){
                    active(current);
                    int n=Math.min(PrivateArchiveStage.CHUNK,bytes.length-off);
                    ByteBuffer part=ByteBuffer.wrap(bytes,off,n);
                    while(part.hasRemaining()){
                        active(current);
                        BoundedZip32.require(channel.write(part)>0,"sidecar write progress");
                    }
                    off+=n;
                }
                channel.force(true);
                BoundedZip32.require(channel.size()==bytes.length,"sidecar extent");
            }
            active(current);
            BoundedZip32.require(Files.isRegularFile(output,LinkOption.NOFOLLOW_LINKS)&&
                Files.getPosixFilePermissions(output,LinkOption.NOFOLLOW_LINKS).equals(PrivateArchiveStage.FILE),"sidecar permissions");
            active(current);
            complete=true;
            return output;
        }finally{
            Arrays.fill(bytes,(byte)0);
            if(!complete&&output!=null)Files.deleteIfExists(output);
        }
    }
}
