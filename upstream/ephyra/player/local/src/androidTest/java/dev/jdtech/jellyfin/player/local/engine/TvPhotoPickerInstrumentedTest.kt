package dev.jdtech.jellyfin.player.local.engine

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.OptIn
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith

/** Isolated test component, never a product URI ingress. */
class TvPhotoPickerFixtureActivity : DisplayFixtureActivity() {
    var completed = false
        private set
    var resultCodeValue = RESULT_CANCELED
        private set
    var resultData: Intent? = null
        private set

    fun launchPicker(useGetContent: Boolean) {
        check(lifecycle.currentState == Lifecycle.State.RESUMED && hasWindowFocus())
        completed = false
        resultCodeValue = RESULT_CANCELED
        resultData = null
        val intent = if (useGetContent) Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
            else Intent("android.provider.action.PICK_IMAGES")
        startActivityForResult(intent.setType("video/*"), 71)
    }

    @Deprecated("Test-only Activity result observer")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 71) {
            resultCodeValue = resultCode
            resultData = data
            completed = true
        }
    }
}

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class TvPhotoPickerInstrumentedTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun main(action: () -> Unit) = inst.runOnMainSync { action() }
    private fun await(label: String, seconds: Long = 30, predicate: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + seconds * 1000
        while (SystemClock.elapsedRealtime() < end) {
            if (predicate()) return
            Thread.sleep(200)
        }
        val root = inst.uiAutomation.rootInActiveWindow
        Log.i(TAG, "TIMEOUT stage=$label root_package=${root?.packageName} root_class=${root?.className}")
        error("Timeout: $label")
    }
    private fun key(code: Int) {
        inst.uiAutomation.executeShellCommand("input keyevent $code").use { fd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
        }
        Thread.sleep(400)
    }
    private fun done(activity: TvPhotoPickerFixtureActivity): Boolean {
        var result = false
        main { result = activity.completed }
        return result
    }
    // The platform resolver can forward to a separate system picker UI.
    // Both exact packages were observed on this disposable Android TV image.
    private fun pickerRoot(): AccessibilityNodeInfo? = inst.uiAutomation.rootInActiveWindow
        ?.takeIf { it.packageName?.toString() in PICKER_PACKAGES }

    private fun awaitPicker(stage: String) {
        await(stage) { pickerRoot() != null }
        val owner = requireNotNull(pickerRoot()).packageName.toString()
        Log.i(TAG, "PASS actual picker window stage=$stage owner=$owner")
    }

    private fun awaitForeground(activity: TvPhotoPickerFixtureActivity, stage: String) {
        // A delivered onActivityResult does not establish that the caller's
        // window has regained focus or that the provider's exit is complete.
        var stableSince = 0L
        await(stage) {
            var ready = false
            main { ready = activity.lifecycle.currentState == Lifecycle.State.RESUMED && activity.hasWindowFocus() }
            if (ready && inst.uiAutomation.rootInActiveWindow?.packageName?.toString() == activity.packageName) {
                if (stableSince == 0L) stableSince = SystemClock.elapsedRealtime()
                SystemClock.elapsedRealtime() - stableSince >= 800
            } else {
                stableSince = 0L
                false
            }
        }
        Log.i(TAG, "PASS stable caller foreground stage=$stage")
    }

    private fun nodeLabel(node: AccessibilityNodeInfo): String =
        listOfNotNull(node.text?.toString(), node.contentDescription?.toString(), node.viewIdResourceName)
            .joinToString(" ").lowercase(java.util.Locale.ROOT)

    // Only activate a focused provider-owned media item or explicit selection confirmation.
    // The fresh disposable system has one host-generated video and no personal media.
    private fun selectableFocus(root: AccessibilityNodeInfo): String? {
        val owner = root.packageName?.toString() ?: return null
        if (owner !in PICKER_PACKAGES) return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return null
        var current: AccessibilityNodeInfo? = focused
        repeat(4) {
            val item = current ?: return null
            if (item.packageName?.toString() != owner) return null
            val label = nodeLabel(item)
            if (item.isClickable && (
                    label.contains("erkvision-picker") ||
                    label.contains("video") && !label.contains("videos") && !label.contains("album") ||
                    label.contains("add button") || label.contains("done button") ||
                    label.trim() == "add" || label.trim() == "done")) return label.take(180)
            current = item.parent
        }
        return null
    }

    @Test fun actualTvPhotoPickerReadGrantAndPlayback() {
        val args = InstrumentationRegistry.getArguments()
        val route = args.getString("picker_route") ?: "pick_images"
        check(route in setOf("pick_images", "get_content"))
        val useGetContent = route == "get_content"
        Log.i(TAG, "PICKER_ROUTE=$route")
        val expected = requireNotNull(args.getString("fixture_sha256"))
        val expectedBytes = requireNotNull(args.getString("fixture_bytes")).toLong()
        check(expected.matches(Regex("[a-f0-9]{64}")) && expectedBytes in 1..20_000_000)
        check(inst.targetContext.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK))
        val activity = inst.startActivitySync(Intent(inst.targetContext, TvPhotoPickerFixtureActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as TvPhotoPickerFixtureActivity
        var player: ExoPlayer? = null
        var reader: ImageReader? = null
        val thread = HandlerThread("tv-picker-frames").apply { start() }
        val frames = AtomicInteger()
        try {
            awaitForeground(activity, "initial")
            main { activity.launchPicker(useGetContent) }
            awaitPicker("initial")
            key(4)
            await("actual cancel result") { done(activity) }
            main {
                check(activity.resultCodeValue == Activity.RESULT_CANCELED && activity.resultData?.data == null)
            }
            Log.i(TAG, "PASS actual picker cancellation without URI")
            awaitForeground(activity, "after_cancel")
            main { activity.launchPicker(useGetContent) }
            awaitPicker("after_cancel")
            // Bounded D-pad exploration. No taps or synthetic result delivery.
            val directions = intArrayOf(20, 22, 20, 21, 19, 22, 22, 20, 21, 21, 19, 19)
            repeat(48) { i ->
                if (done(activity)) return@repeat
                val root = pickerRoot()
                if (root == null) {
                    Thread.sleep(500)
                    return@repeat
                }
                val label = selectableFocus(root)
                if (label != null) {
                    Log.i(TAG, "DPAD_ACTIVATE provider focus=$label")
                    key(23)
                    Thread.sleep(700)
                } else {
                    val focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    Log.i(TAG, "DPAD_EXPLORE step=$i focus=${focus?.let(::nodeLabel)?.take(180)}")
                    key(directions[i % directions.size])
                }
            }
            if (!done(activity)) {
                // Bounded diagnostic of synthetic fixture UI; no personal data in this test.
                inst.uiAutomation.takeScreenshot()?.let { bitmap ->
                    try {
                        val file = java.io.File(inst.targetContext.filesDir, "picker-failure.png")
                        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    } finally { bitmap.recycle() }
                }
                val pending = java.util.ArrayDeque<AccessibilityNodeInfo>()
                pickerRoot()?.let { pending.add(it) }
                repeat(80) {
                    val node = pending.poll() ?: return@repeat
                    Log.i(TAG, "PICKER_NODE class=${node.className} focusable=${node.isFocusable} focused=${node.isFocused} clickable=${node.isClickable} label=${nodeLabel(node).take(180)}")
                    for (i in 0 until node.childCount.coerceAtMost(20)) {
                        node.getChild(i)?.let { if (pending.size < 100) pending.add(it) }
                    }
                }
            }
            await("user-selected picker result", 15) { done(activity) }
            var uri: Uri? = null
            main {
                check(activity.resultCodeValue == Activity.RESULT_OK)
                uri = activity.resultData?.data
            }
            val selected = requireNotNull(uri)
            check(selected.scheme == "content")
            check(activity.checkUriPermission(selected, Process.myPid(), Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED)
            check(activity.contentResolver.persistedUriPermissions.none { it.uri == selected })
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0L
            requireNotNull(activity.contentResolver.openInputStream(selected)).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    count += n
                    check(count <= expectedBytes)
                    digest.update(buffer, 0, n)
                }
            }
            check(count == expectedBytes && digest.digest().joinToString("") { "%02x".format(it) } == expected)
            Log.i(TAG, "PASS actual picker transient read grant and exact fixture bytes=$count")
            val sink = ImageReader.newInstance(640, 360, ImageFormat.PRIVATE, 4).also { reader = it }
            sink.setOnImageAvailableListener({ it.acquireLatestImage()?.use { frames.incrementAndGet() } }, Handler(thread.looper))
            main {
                player = ExoPlayer.Builder(activity).build().apply {
                    setVideoSurface(sink.surface)
                    setMediaItem(MediaItem.fromUri(selected))
                    playWhenReady = true
                    prepare()
                }
            }
            var progress = 0L
            await("actual content URI playback") {
                var ready = false
                main {
                    val engine = requireNotNull(player)
                    check(engine.playerError == null)
                    progress = engine.currentPosition
                    ready = engine.playbackState == Player.STATE_READY && engine.isPlaying &&
                        progress >= 2000 && frames.get() >= 5
                }
                ready
            }
            Log.i(TAG, "PASS actual picker URI video frames=${frames.get()} progress_ms=$progress")
        } finally {
            main { player?.release(); activity.finish() }
            reader?.close()
            thread.quitSafely()
            thread.join(2000)
        }
    }
    private companion object {
        const val TAG = "eRKVISION.TvPicker"
        val PICKER_PACKAGES = setOf("com.google.android.providers.media.module", "com.google.android.photopicker")
    }
}
