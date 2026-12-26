package androidx.media3.decoder.ffmpeg;

import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Real pinned JNI/FFmpeg functions, host-only Java contract model. */
public final class FfmpegAudioDecoder {
    static { System.loadLibrary("ffmpegJNI"); }
    private native long ffmpegInitialize(String codec, byte[] extra, boolean floats, int rate, int channels);
    private native int ffmpegDecode(long context, ByteBuffer input, int length,
        SimpleDecoderOutputBuffer holder, ByteBuffer output, int size);
    private native void ffmpegRelease(long context);
    private native long ffmpegReset(long context, byte[] extra);
    private ByteBuffer growOutputBuffer(SimpleDecoderOutputBuffer holder, int size) {
        return holder.grow(size);
    }
    private static void require(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    private static ByteBuffer buffer(int n, byte fill) {
        ByteBuffer b = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
        for (int i=0;i<n;i++) b.put(i,fill);
        return b;
    }
    private static short muLaw(byte value) {
        int u = (~value) & 255;
        int magnitude = (((u & 15) << 3) + 132) << ((u & 112) >> 4);
        return (short)((u & 128) != 0 ? 132 - magnitude : magnitude - 132);
    }
    private static void untouched(ByteBuffer b, int begin) {
        for (int i=begin;i<b.capacity();i++) require(b.get(i)==(byte)0x5a,"sentinel");
    }
    private void invalid(long c, String label, ByteBuffer in, int size, ByteBuffer out, int n) {
        int result = ffmpegDecode(c,in,size,new SimpleDecoderOutputBuffer(out),out,n);
        require(result==-1,label+" result "+result);
        untouched(out,0);
        System.out.println("PASS boundary "+label);
    }
    private void valid(long c, String label, byte[] data, int available) {
        ByteBuffer in=buffer(data.length,(byte)0);
        for(int i=0;i<data.length;i++) in.put(i,data[i]);
        int bytes=data.length*2;
        ByteBuffer out=buffer(available,(byte)0x5a);
        SimpleDecoderOutputBuffer holder=new SimpleDecoderOutputBuffer(out);
        int result=ffmpegDecode(c,in,data.length,holder,out,available);
        require(result==bytes,label+" length "+result);
        for(int i=0;i<data.length;i++) require(holder.data.getShort(2*i)==muLaw(data[i]),label+" PCM "+i);
        untouched(holder.data,bytes);
        if(available<bytes) require(holder.data!=out,label+" growth");
        for(int i=0;i<data.length;i++) require(in.get(i)==data[i],label+" input changed");
        System.out.println("PASS PCM "+label+" samples="+data.length);
    }
    public static void run() {
        FfmpegAudioDecoder d=new FfmpegAudioDecoder();
        long c=d.ffmpegInitialize("pcm_mulaw",null,false,8000,1);
        require(c!=0,"initialize");
        try {
            ByteBuffer in=buffer(16,(byte)0);
            d.invalid(c,"negative_input",in,-1,buffer(32,(byte)0x5a),32);
            d.invalid(c,"negative_output",in,16,buffer(32,(byte)0x5a),-1);
            d.invalid(c,"heap_input",ByteBuffer.allocate(16),16,buffer(32,(byte)0x5a),32);
            ByteBuffer heap=ByteBuffer.allocate(32); for(int i=0;i<32;i++) heap.put(i,(byte)0x5a);
            d.invalid(c,"heap_output",in,16,heap,32);
            d.invalid(c,"input_capacity",in,17,buffer(32,(byte)0x5a),32);
            d.invalid(c,"output_capacity",in,16,buffer(32,(byte)0x5a),33);
            byte[] all=new byte[256]; for(int i=0;i<all.length;i++) all[i]=(byte)i;
            d.valid(c,"exact",all,512);
            d.valid(c,"grow",all,4);
            d.valid(c,"tail",all,528);
            d.valid(c,"one",new byte[]{(byte)0x80},8);
            long reset=d.ffmpegReset(c,null);
            require(reset==c,"same PCM context reset");
            d.valid(c,"after_reset",Arrays.copyOf(all,31),64);
        } finally { d.ffmpegRelease(c); }
        System.out.println("PASS real JNI host sanitizer boundary and exact G.711 PCM");
    }
}
