import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Research only: selected raw DEFLATE extent, not a ZIP parser or player. */
public final class SubtitleInflateProbe {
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
        } finally { decoder.end(); }
    }
    static byte[] deflate(byte[] raw) throws IOException {
        Deflater d = new Deflater(6, true);
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] chunk = new byte[CHUNK];
            d.setInput(raw); d.finish();
            while (!d.finished()) { int n = d.deflate(chunk); if (n <= 0) throw new IOException("fixture"); b.write(chunk, 0, n); }
            return b.toByteArray();
        } finally { d.end(); }
    }
    static long crc(byte[] raw) { CRC32 c = new CRC32(); c.update(raw); return c.getValue(); }
    static void good(byte[] raw) throws Exception {
        byte[] packed = deflate(raw);
        if (verify(new ByteArrayInputStream(packed), packed.length, raw.length, crc(raw), () -> false) != raw.length)
            throw new AssertionError("valid fixture");
    }
    interface Case { void run() throws Exception; }
    static void reject(String name, Case c) throws Exception {
        try { c.run(); } catch (IOException | DataFormatException expected) { return; }
        throw new AssertionError("accepted " + name);
    }
    static void check(byte[] data, long packed, long size, long crc) throws Exception {
        verify(new ByteArrayInputStream(data), packed, size, crc, () -> false);
    }
    public static void main(String[] args) throws Exception {
        byte[] raw = "1\n00:00:01,000 --> 00:00:02,000\nİstanbul, çığ, şüphe.\n".getBytes("UTF-8");
        byte[] random = new byte[100000]; new Random(12345).nextBytes(random);
        good(raw); good(new byte[0]); good(random);
        byte[] p = deflate(raw); long c = crc(raw);
        reject("trailing", () -> check(Arrays.copyOf(p, p.length + 1), p.length + 1, raw.length, c));
        byte[] both = Arrays.copyOf(p, p.length * 2); System.arraycopy(p, 0, both, p.length, p.length);
        reject("concatenated", () -> check(both, both.length, raw.length, c));
        reject("truncated", () -> check(Arrays.copyOf(p, p.length - 1), p.length - 1, raw.length, c));
        reject("short source", () -> check(p, p.length + 1, raw.length, c));
        reject("wrong CRC", () -> check(p, p.length, raw.length, c ^ 1));
        reject("output too large", () -> check(p, p.length, raw.length - 1, c));
        reject("output too short", () -> check(p, p.length, raw.length + 1, c));
        reject("invalid block", () -> check(new byte[]{-1,-1,-1}, 3, 1, 0));
        reject("limit", () -> check(p, p.length, MAX_OUTPUT + 1L, c));
        reject("ratio", () -> check(p, p.length, p.length * 200L + 1, c));
        reject("cancel before", () -> verify(new ByteArrayInputStream(p), p.length, raw.length, c, () -> true));
        byte[] large = deflate(random); int[] calls = {0};
        reject("cancel during", () -> verify(new ByteArrayInputStream(large), large.length, random.length, crc(random), () -> ++calls[0] >= 2));
        System.out.println("PASS 15 selected DEFLATE extent checks (research only)");
    }
}
