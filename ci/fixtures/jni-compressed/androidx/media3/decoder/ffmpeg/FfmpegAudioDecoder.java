package androidx.media3.decoder.ffmpeg;

import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Host-only JNI contract model. All inputs are synthetic audio or their bounded prefixes. */
public final class FfmpegAudioDecoder {
    static { System.loadLibrary("ffmpegJNI"); }
    private native long ffmpegInitialize(String codec, byte[] extra, boolean floats, int rate, int channels);
    private native int ffmpegDecode(long context, ByteBuffer input, int length,
        SimpleDecoderOutputBuffer holder, ByteBuffer output, int size);
    private native void ffmpegRelease(long context);
    private ByteBuffer growOutputBuffer(SimpleDecoderOutputBuffer holder, int size) {
        throw new AssertionError("Unexpected growth beyond bounded PCM capacity");
    }
    private static void require(boolean ok, String label) {
        if(!ok) throw new AssertionError(label);
    }
    private static final int CAP=32768;
    private int decode(long ctx, byte[] data, int channels, int samples, boolean valid) {
        ByteBuffer in=ByteBuffer.allocateDirect(data.length).order(ByteOrder.nativeOrder());
        in.put(data).rewind();
        ByteBuffer out=ByteBuffer.allocateDirect(CAP+64).order(ByteOrder.nativeOrder());
        for(int i=0;i<out.capacity();i++) out.put(i,(byte)0x5a);
        SimpleDecoderOutputBuffer holder=new SimpleDecoderOutputBuffer(out);
        int result=ffmpegDecode(ctx,in,data.length,holder,out,CAP);
        require(holder.data==out,"output unexpectedly replaced");
        for(int i=0;i<data.length;i++) require(in.get(i)==data[i],"input changed");
        for(int i=CAP;i<out.capacity();i++) require(out.get(i)==(byte)0x5a,"tail canary changed");
        if(valid) {
            require(result==samples*channels*2,"valid PCM byte count "+result);
            boolean nonzero=false;
            for(int i=0;i<result;i++) nonzero |= out.get(i)!=0;
            // Some initial codec frames can be silent; count/limits are required.
            for(int i=result;i<out.capacity();i++) require(out.get(i)==(byte)0x5a,"valid tail changed");
            return nonzero?1:0;
        }
        // Incomplete packet may be rejected, concealed, or yield no output.
        // Never require a particular error when error concealment is permitted.
        require(result==-1 || result==-2 || (result>=0 && result<=CAP && result%(channels*2)==0),
            "bounded truncated result "+result);
        if(result>=0) for(int i=result;i<out.capacity();i++) require(out.get(i)==(byte)0x5a,"truncated tail changed");
        return 0;
    }
    private long open(String codec, int channels, byte[] extra) {
        long ctx=ffmpegInitialize(codec,extra,false,48000,channels);
        require(ctx!=0,"initialize "+codec);
        return ctx;
    }
    private void sequence(Path root,String name,String codec,int channels,int samples) throws Exception {
        byte[][] packets=new byte[6][];
        for(int i=0;i<6;i++) packets[i]=Files.readAllBytes(root.resolve(name+"-"+i+".bin"));
        byte[] extra="alac".equals(codec)?Files.readAllBytes(root.resolve(name+"-extra.bin")):null;
        require(extra==null || extra.length==36,"ALAC atom size");
        long ctx=open(codec,channels,extra);
        int nonzero=0;
        try {
            for(byte[] packet:packets) nonzero+=decode(ctx,packet,channels,samples,true);
            require(nonzero>0,"all valid output silent");
        } finally {ffmpegRelease(ctx);}
        for(int length:new int[]{packets[0].length/2,packets[0].length-1}) {
            ctx=open(codec,channels,extra);
            try {decode(ctx,Arrays.copyOf(packets[0],length),channels,samples,false);}
            finally {ffmpegRelease(ctx);}
            ctx=open(codec,channels,extra);
            try {decode(ctx,packets[0],channels,samples,true);}
            finally {ffmpegRelease(ctx);}
        }
        System.out.printf("PASS compressed %s valid=6 truncated=2 recovery=2%n",name);
    }
    public static void run() throws Exception {
        Path root=Path.of(System.getenv("ERKVISION_CORPUS"));
        FfmpegAudioDecoder d=new FfmpegAudioDecoder();
        d.sequence(root,"ac3-stereo","ac3",2,1536);
        d.sequence(root,"ac3-surround","ac3",6,1536);
        d.sequence(root,"eac3-stereo","eac3",2,1536);
        d.sequence(root,"eac3-surround","eac3",6,1536);
        d.sequence(root,"mp3-stereo","mp3",2,1152);
        d.sequence(root,"aac-stereo","aac",2,1024);
        d.sequence(root,"flac-stereo","flac",2,1024);
        d.sequence(root,"dts-stereo","dca",2,512);
        d.sequence(root,"alac-stereo","alac",2,4096);
        d.sequence(root,"mlp-stereo","mlp",2,40);
        d.sequence(root,"truehd-stereo","truehd",2,40);
        System.out.println("PASS compressed corpus completed");
    }
}
