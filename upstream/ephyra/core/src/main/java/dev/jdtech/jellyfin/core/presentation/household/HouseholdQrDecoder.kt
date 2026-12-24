package dev.jdtech.jellyfin.core.presentation.household

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.nio.ByteBuffer
import java.util.Base64

/** In-memory QR decoding only. The enrollment controller separately validates
 * invitation version, expiry, endpoint, scope, consent and mutual proofs. */
internal object HouseholdQrDecoder {
    fun luminance(buffer:ByteBuffer,width:Int,height:Int,rowStride:Int,pixelStride:Int):ByteArray? {
        if(width !in 1..1280 || height !in 1..1280 || pixelStride !in 1..4 || rowStride<=0)return null
        val rowBytes=(width-1).toLong()*pixelStride+1
        val needed=(height-1).toLong()*rowStride+rowBytes
        if(rowStride<rowBytes || needed>buffer.remaining())return null
        val view=buffer.duplicate()
        val start=view.position()
        return ByteArray(width*height).also{out->
            for(y in 0 until height){
                if(pixelStride==1){
                    view.position(start+y*rowStride)
                    view.get(out,y*width,width)
                }else for(x in 0 until width)out[y*width+x]=view.get(start+y*rowStride+x*pixelStride)
            }
        }
    }
    fun decode(luma:ByteArray,width:Int,height:Int):String? {
        if(width !in 1..1280 || height !in 1..1280 || luma.size!=width*height)return null
        val source=PlanarYUVLuminanceSource(luma,width,height,0,0,width,height,false)
        val result=try{QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)),
            mapOf(DecodeHintType.TRY_HARDER to true)).text}catch(_:ReaderException){return null}
        if(result.length!=170 || !result.matches(Regex("[A-Za-z0-9_-]{170}")))return null
        val bytes=try{Base64.getUrlDecoder().decode(result)}catch(_:IllegalArgumentException){return null}
        return try{
            result.takeIf{bytes.size==127 && bytes[0]==1.toByte() &&
                Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)==result}
        }finally{bytes.fill(0)}
    }
}
