package dev.jdtech.jellyfin.player.local.archive;

import java.io.*;
import java.nio.charset.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Bounded archive implementation; package-private. No network or player access. */
final class SelectedSrt {
    static final class Result {
        final String name, text;
        final int cues;
        Result(String name,String text,int cues){this.name=name;this.text=text;this.cues=cues;}
    }
    /** Exact-size, private sink; never exposes partial content. */
    static final class Buffer extends OutputStream {
        final byte[] bytes; int written;
        Buffer(long size)throws IOException{
            BoundedZip32.require(size>0&&size<=StrictSrt.MAX_BYTES,"subtitle size");
            bytes=new byte[(int)size];
        }
        @Override public void write(int b)throws IOException{
            BoundedZip32.require(written<bytes.length,"sink limit");bytes[written++]=(byte)b;
        }
        @Override public void write(byte[] b,int off,int len)throws IOException{
            BoundedZip32.require(off>=0&&len>=0&&off<=b.length-len&&len<=bytes.length-written,"sink limit");
            System.arraycopy(b,off,bytes,written,len);written+=len;
        }
        void clear(){Arrays.fill(bytes,(byte)0);written=0;}
    }
    /** Only caller-owned immutable staged file. Index and expected exact normalized name
     * must both match current inventory; identity/release verification remains external.
     */
    static Result read(File staged,int index,String expectedName,StrictSrt.Encoding encoding,
                       long runtime,BooleanSupplier cancelled)throws Exception{
        BoundedZip32.checkCancel(cancelled);
        try(BoundedZip32.FileSource source=new BoundedZip32.FileSource(staged)){
            return read(source,index,expectedName,encoding,runtime,cancelled);
        }
    }
    /** Descriptor-backed immutable source; ownership remains with the worker caller. */
    static Result read(BoundedZip32.Source source,int index,String expectedName,StrictSrt.Encoding encoding,
                       long runtime,BooleanSupplier cancelled)throws Exception{
            BoundedZip32.checkCancel(cancelled);
            List<BoundedZip32.Entry> items=BoundedZip32.inspect(source,cancelled);
            BoundedZip32.require(index>=0&&index<items.size(),"selection");
            BoundedZip32.Entry e=items.get(index);
            BoundedZip32.require(e.name.equals(expectedName)&&e.name.toLowerCase(Locale.ROOT).endsWith(".srt"),"selected SRT identity");
            BoundedZip32.checkCancel(cancelled);
            Buffer sink=new Buffer(e.size);
            try{
                long n=BoundedZip32.verifyEntry(source,e,cancelled,sink);
                BoundedZip32.require(n==e.size&&sink.written==e.size,"verified sink extent");
                BoundedZip32.checkCancel(cancelled);
                String normalized=StrictSrt.normalize(sink.bytes,encoding);
                BoundedZip32.checkCancel(cancelled);
                int cues=StrictSrt.validate(normalized,runtime);
                BoundedZip32.checkCancel(cancelled);
                source.length(); // detects length changes only, not same-size mutations
                return new Result(e.name,normalized,cues);
            }finally{sink.clear();}
    }
}
