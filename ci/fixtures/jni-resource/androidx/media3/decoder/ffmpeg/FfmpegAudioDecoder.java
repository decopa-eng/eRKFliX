package androidx.media3.decoder.ffmpeg;

import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Matched valid-input host benchmark; not a product Java class or Android performance test. */
public final class FfmpegAudioDecoder {
    static { System.loadLibrary("ffmpegJNI"); }
    private native long ffmpegInitialize(String codec, byte[] extra, boolean floats, int rate, int channels);
    private native int ffmpegDecode(long context, ByteBuffer input, int length,
        SimpleDecoderOutputBuffer holder, ByteBuffer output, int size);
    private native void ffmpegRelease(long context);
    private ByteBuffer growOutputBuffer(SimpleDecoderOutputBuffer holder, int size) {
        throw new AssertionError("Unexpected growth in preallocated benchmark");
    }
    private static void require(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    private static short muLaw(byte value) {
        int u = (~value) & 255;
        int magnitude = (((u & 15) << 3) + 132) << ((u & 112) >> 4);
        return (short)((u & 128) != 0 ? 132 - magnitude : magnitude - 132);
    }
    private static void verify(ByteBuffer input, ByteBuffer output, int samples) {
        for (int i=0;i<samples;i++) {
            require(input.get(i)==(byte)i,"input changed");
            require(output.getShort(2*i)==muLaw((byte)i),"PCM mismatch");
        }
        for (int i=samples;i<input.capacity();i++) require(input.get(i)==0,"padding changed");
        for (int i=samples*2;i<output.capacity();i++) require(output.get(i)==(byte)0x5a,"tail changed");
    }
    public static void run() {
        FfmpegAudioDecoder d=new FfmpegAudioDecoder();
        ThreadMXBean cpu=ManagementFactory.getThreadMXBean();
        require(cpu.isCurrentThreadCpuTimeSupported(),"thread CPU clock");
        if(!cpu.isThreadCpuTimeEnabled()) cpu.setThreadCpuTimeEnabled(true);
        for(int samples:new int[]{160,1024,4096}) {
            long c=d.ffmpegInitialize("pcm_mulaw",null,false,8000,1);
            require(c!=0,"initialize");
            try {
                // Both variants receive valid explicitly zero-padded buffers.
                ByteBuffer in=ByteBuffer.allocateDirect(samples+64).order(ByteOrder.nativeOrder());
                ByteBuffer out=ByteBuffer.allocateDirect(samples*2+64).order(ByteOrder.nativeOrder());
                for(int i=0;i<samples;i++) in.put(i,(byte)i);
                for(int i=samples*2;i<out.capacity();i++) out.put(i,(byte)0x5a);
                SimpleDecoderOutputBuffer holder=new SimpleDecoderOutputBuffer(out);
                int rounds=20000;
                for(int i=0;i<2000;i++) require(d.ffmpegDecode(c,in,samples,holder,out,samples*2)==samples*2,"warmup");
                verify(in,out,samples);
                long startCpu=cpu.getCurrentThreadCpuTime();
                long startWall=System.nanoTime();
                for(int i=0;i<rounds;i++) require(d.ffmpegDecode(c,in,samples,holder,out,samples*2)==samples*2,"decode");
                long wall=System.nanoTime()-startWall;
                long cpuNs=cpu.getCurrentThreadCpuTime()-startCpu;
                verify(in,out,samples);
                require(holder.data==out,"output identity");
                require(wall>0 && cpuNs>0,"clock");
                System.out.printf("PASS resource samples=%d rounds=%d cpu_ns=%d wall_ns=%d%n",samples,rounds,cpuNs,wall);
            } finally { d.ffmpegRelease(c); }
        }
    }
}
