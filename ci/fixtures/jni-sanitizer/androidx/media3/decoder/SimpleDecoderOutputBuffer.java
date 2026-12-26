package androidx.media3.decoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
/** Host-only model of the retained Java growth contract; not the product class. */
public final class SimpleDecoderOutputBuffer {
    public ByteBuffer data;
    public SimpleDecoderOutputBuffer(ByteBuffer data) { this.data = data; }
    public ByteBuffer grow(int size) {
        if (size < data.limit()) throw new IllegalArgumentException("shrink");
        ByteBuffer result = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
        ByteBuffer copy = data.duplicate();
        copy.position(0);
        result.put(copy);
        result.position(data.position());
        data = result;
        return data;
    }
}
