package dev.jdtech.jellyfin.player.local.archive;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Bounded archive implementation; package-private. No network or player access. */
final class BoundedDeflate {
    static final int CHUNK = 32768, MAX_OUTPUT = 4 * 1024 * 1024, MAX_INPUT = 16 * 1024 * 1024;
    static long verify(InputStream source, long packed, long expected, long crc, BooleanSupplier cancelled)
            throws IOException, DataFormatException {
        return verify(source,packed,expected,crc,cancelled,null);
    }
    // Sink must be private and unpublished until this method and all downstream checks succeed.
    static long verify(InputStream source, long packed, long expected, long crc, BooleanSupplier cancelled, OutputStream privateSink)
            throws IOException, DataFormatException {
        if (packed < 1 || packed > MAX_INPUT || expected < 0 || expected > MAX_OUTPUT ||
                expected > packed * 200 || crc < 0 || crc > 0xffffffffL) throw new IOException("limits");
        Inflater decoder = new Inflater(true);
        CRC32 checksum = new CRC32();
        byte[] in = new byte[CHUNK], out = new byte[CHUNK];
        long fed = 0, decoded = 0;
        try {
            while (!decoder.finished()) {
                if (cancelled.getAsBoolean()) throw new InterruptedIOException("cancelled");
                if (decoder.needsDictionary()) throw new IOException("dictionary");
                if (decoder.needsInput()) {
                    if (fed == packed) throw new EOFException("truncated stream");
                    int n = source.read(in, 0, (int)Math.min(in.length, packed - fed));
                    if (n <= 0) throw new EOFException("missing input");
                    decoder.setInput(in, 0, n); fed += n;
                }
                int n = decoder.inflate(out, 0, (int)Math.min(out.length, expected - decoded + 1));
                if (n > 0) {
                    decoded += n;
                    if (decoded > expected) throw new IOException("output limit");
                    checksum.update(out, 0, n);
                    if(privateSink!=null)privateSink.write(out,0,n);
                } else if (!decoder.finished() && !decoder.needsInput()) {
                    throw new IOException("no progress or dictionary");
                }
            }
            if (cancelled.getAsBoolean()) throw new InterruptedIOException("cancelled");
            if (fed != packed || decoder.getBytesRead() != packed || decoder.getRemaining() != 0 ||
                    decoded != expected || checksum.getValue() != crc) throw new IOException("integrity/extent");
            return decoded;
        } finally { decoder.end(); Arrays.fill(in,(byte)0); Arrays.fill(out,(byte)0); }
    }
}
