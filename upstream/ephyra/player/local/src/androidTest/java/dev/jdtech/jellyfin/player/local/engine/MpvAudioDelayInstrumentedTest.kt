package dev.jdtech.jellyfin.player.local.engine

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.jdtech.mpv.MPVLib
import java.io.File
import kotlin.math.abs
import org.junit.Test
import org.junit.runner.RunWith

/** Native property feasibility only: null outputs, no product adapter, no physical lip-sync claim. */
@RunWith(AndroidJUnit4::class)
class MpvAudioDelayInstrumentedTest {
    private fun await(stage: String, predicate: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 30_000
        while (SystemClock.elapsedRealtime() < end) {
            if (predicate()) return
            Thread.sleep(100)
        }
        error("Timeout: $stage")
    }

    @Test fun actualSignedDelayReadbackAndFileReset() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = File.createTempFile("delay-first-", ".mp4", context.cacheDir)
        val second = File.createTempFile("delay-second-", ".mp4", context.cacheDir)
        try {
            context.assets.open("mpv-delay.mp4").use { source ->
                first.outputStream().use { source.copyTo(it) }
            }
            first.copyTo(second, overwrite = true)
            val core = requireNotNull(MPVLib.create(context))
            try {
                mapOf("config" to "no", "vo" to "null", "ao" to "null",
                    "hwdec" to "no", "pause" to "yes", "keep-open" to "yes",
                    "save-position-on-quit" to "no", "audio-delay" to "0.0",
                    "reset-on-next-file" to "audio-delay").forEach { (key, value) ->
                    core.setOptionString(key, value)
                }
                core.init()
                fun readDelay() = core.getPropertyDouble("audio-delay")
                fun matches(expected: Double) = readDelay()?.let {
                    it.isFinite() && abs(it - expected) < 0.001
                } == true
                fun load(file: File) {
                    core.command(arrayOf("loadfile", file.absolutePath, "replace"))
                    await("new file loaded") {
                        core.getPropertyString("path") == file.absolutePath &&
                            core.getPropertyDouble("duration")?.let { it >= 19.0 } == true &&
                            core.getPropertyBoolean("pause") == true &&
                            core.getPropertyDouble("time-pos")?.let { it in 0.0..1.0 } == true
                    }
                }
                fun verify(stage: String, expected: Double) {
                    await(stage) { matches(expected) }
                    Log.i(TAG, "PASS stage=$stage expected=$expected readback=${readDelay()}")
                }
                load(first)
                verify("initial_zero", 0.0)
                core.setPropertyDouble("audio-delay", 0.35)
                verify("positive", 0.35)
                core.setPropertyDouble("audio-delay", -0.25)
                verify("negative", -0.25)
                core.command(arrayOf("seek", "5", "absolute+exact"))
                await("paused exact seek") {
                    core.getPropertyDouble("time-pos")?.let { abs(it - 5.0) <= 0.5 } == true &&
                        core.getPropertyBoolean("pause") == true
                }
                verify("same_file_seek", -0.25)
                core.setPropertyBoolean("pause", false)
                await("native playback advances") {
                    core.getPropertyDouble("time-pos")?.let { it >= 7.0 } == true
                }
                core.setPropertyBoolean("pause", true)
                verify("after_resume", -0.25)
                core.setPropertyDouble("audio-delay", 0.0)
                verify("manual_zero", 0.0)
                core.setPropertyDouble("audio-delay", 0.5)
                verify("before_new_file", 0.5)
                load(second)
                verify("new_file_zero", 0.0)
            } finally {
                core.destroy()
            }
            val fresh = requireNotNull(MPVLib.create(context))
            try {
                fresh.setOptionString("config", "no")
                fresh.setOptionString("vo", "null")
                fresh.setOptionString("ao", "null")
                fresh.init()
                await("fresh core zero") {
                    fresh.getPropertyDouble("audio-delay")?.let { abs(it) < 0.001 } == true
                }
                Log.i(TAG, "PASS stage=fresh_core_zero expected=0.0 readback=${fresh.getPropertyDouble("audio-delay")}")
            } finally {
                fresh.destroy()
            }
        } finally {
            first.delete()
            second.delete()
        }
    }
    private companion object { const val TAG = "eRKVISION.MpvDelay" }
}
