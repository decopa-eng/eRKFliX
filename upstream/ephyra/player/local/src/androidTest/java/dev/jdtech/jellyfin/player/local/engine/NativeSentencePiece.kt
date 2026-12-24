package dev.jdtech.jellyfin.player.local.engine

/** Test APK only; subtitle text uses standard UTF-8 bytes. */
internal object NativeSentencePiece {
    init { System.loadLibrary("erkvision_sentencepiece_test") }
    external fun encode(path: String, text: ByteArray): Array<ByteArray>
    external fun decode(path: String, pieces: Array<ByteArray>): ByteArray
}
