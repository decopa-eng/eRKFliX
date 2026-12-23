package dev.jdtech.jellyfin.player.local.engine.mpv

import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.util.Base64
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Bridges the platform default X.509 trust anchors to the native TLS backend. */
internal object MpvTlsTrust {
    @Synchronized
    fun caFile(cacheDir: File): File {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        val anchors = factory.trustManagers.filterIsInstance<X509TrustManager>()
            .flatMap { it.acceptedIssuers.asList() }
            .map { it.encoded }
        val pem = encodeCaBundle(anchors)
        val path = File(cacheDir, "erkvision-ca-bundle.pem")
        val atomic = AtomicFile(path)
        val stream = atomic.startWrite()
        try {
            stream.write(pem.toByteArray(Charsets.US_ASCII))
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
        return path
    }
}

/** Only public certificate DER bytes are serialized. Empty trust stores fail closed. */
internal fun encodeCaBundle(certificates: List<ByteArray>): String {
    require(certificates.isNotEmpty()) { "No platform trust anchors" }
    require(certificates.all { it.isNotEmpty() }) { "Empty trust anchor" }
    val encoder = Base64.getMimeEncoder(64, byteArrayOf(10))
    return buildString {
        certificates.map { encoder.encodeToString(it) }.distinct().forEach { encoded ->
            append("-----BEGIN CERTIFICATE-----\n")
            append(encoded)
            append("\n-----END CERTIFICATE-----\n")
        }
    }
}
