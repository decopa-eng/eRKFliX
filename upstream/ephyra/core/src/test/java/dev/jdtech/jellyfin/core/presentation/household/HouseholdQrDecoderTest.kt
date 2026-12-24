package dev.jdtech.jellyfin.core.presentation.household

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.ByteBuffer
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class HouseholdQrDecoderTest {
    private fun code()=Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(127){if(it==0)1 else it.toByte()})
    private fun image(text:String):ByteArray {
        val m=QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,480,480)
        return ByteArray(480*480){if(m[it%480,it/480])0 else 255.toByte()}
    }
    @Test fun decodesCanonicalInvitationAndRotatedFrame() {
        val raw=image(code())
        assertEquals(code(),HouseholdQrDecoder.decode(raw,480,480))
        val rotated=ByteArray(raw.size){i->raw[(479-i%480)*480+i/480]}
        assertEquals(code(),HouseholdQrDecoder.decode(rotated,480,480))
    }
    @Test fun rejectsNonInvitationAndInvalidFrame() {
        assertNull(HouseholdQrDecoder.decode(image("https://example.invalid"),480,480))
        val wrongVersion=Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(127))
        assertNull(HouseholdQrDecoder.decode(image(wrongVersion),480,480))
        assertNull(HouseholdQrDecoder.decode(ByteArray(1),480,480))
        assertNull(HouseholdQrDecoder.decode(ByteArray(480*480),480,480))
    }
    @Test fun readsPaddedAndInterleavedCameraLuminanceWithoutMutatingBuffer() {
        val buffer=ByteBuffer.wrap(byteArrayOf(9,1,2,3,0,4,5,6,0)).apply{position(1)}
        assertArrayEquals(byteArrayOf(1,2,3,4,5,6),HouseholdQrDecoder.luminance(buffer,3,2,4,1))
        assertEquals(1,buffer.position())
        val interleaved=ByteBuffer.wrap(byteArrayOf(1,9,2,9,3,9,4,9))
        assertArrayEquals(byteArrayOf(1,2,3,4),HouseholdQrDecoder.luminance(interleaved,2,2,4,2))
        assertNull(HouseholdQrDecoder.luminance(buffer,3,3,4,1))
        assertNull(HouseholdQrDecoder.luminance(buffer,1281,1,1281,1))
    }
}
