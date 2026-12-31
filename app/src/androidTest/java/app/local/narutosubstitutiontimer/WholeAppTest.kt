package app.local.narutosubstitutiontimer

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.local.narutosubstitutiontimer.engine.Hud
import app.local.narutosubstitutiontimer.engine.Side
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.regex.Pattern

/**
 * The whole way on a real Android system: tap start, agree to share the screen, show a painted match,
 * spend a bean behind a cover, and see the countdown.
 */
class WholeAppTest {
    private val test = InstrumentationRegistry.getInstrumentation()
    private val context: Context = test.targetContext
    private val device = UiDevice.getInstance(test)
    private var hud: Hud? = null

    @After fun stop() {
        context.stopService(Intent(context, TimerService::class.java))
    }

    @Test fun aSubstitutionBehindACoverStartsTheCountdown() {
        device.executeShellCommand("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        if (Build.VERSION.SDK_INT >= 33) device.executeShellCommand("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        // Otherwise the system explains full screen mode on top of the painted beans.
        device.executeShellCommand("settings put secure immersive_mode_confirmations confirmed")
        device.setOrientationNatural()
        device.unfreezeRotation()
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val start = device.wait(Until.findObject(By.text(context.getString(R.string.start))), 60_000)
        if (start == null) logScreen()
        assertNotNull("start button", start)
        shot("home")
        start.click()
        // The consent dialog belongs to the system, and its button has a different text on each version.
        val agree = device.wait(Until.findObject(By.res("android:id/button1")), 15_000)
            ?: device.wait(Until.findObject(By.text(Pattern.compile("(?i)start now|start|share screen"))), 5_000)
        assertNotNull("consent button", agree)
        log("consent button says ${agree.text}")
        agree.click()
        await("service runs") { TimerService.status.running }

        SystemClock.sleep(2_500)
        shot("running")
        showMatch()
        log("match on screen")
        await("both sides read", 60_000) { beans(Side.LEFT) == 3 && beans(Side.RIGHT) == 3 }
        log("status ${TimerService.status}")
        SystemClock.sleep(1_500)
        shot("ready")
        assertNull(readyAt(Side.LEFT))
        assertNull(readyAt(Side.RIGHT))
        assertTrue("frames per second ${TimerService.status.framesPerSecond}", TimerService.status.framesPerSecond > 2)

        // An emulator without a graphics card manages only a few pictures per second, so be patient below.
        val hud = hud!!
        hud.covered = mapOf(Side.RIGHT to 0..3)
        SystemClock.sleep(600)
        val spentAt = SystemClock.elapsedRealtime()
        hud.beans[1] = 2
        SystemClock.sleep(600)
        hud.covered = emptyMap()
        await("countdown on the right") { readyAt(Side.RIGHT) != null }
        val left = readyAt(Side.RIGHT)!! - spentAt
        log("ready ${left} ms after the bean was spent, ${TimerService.status}")
        assertTrue("ready after $left ms", left in 13_500..15_400)
        assertNull(readyAt(Side.LEFT))
        assertEquals(2, beans(Side.RIGHT))

        hud.beans[0] = 2
        await("countdown on the left") { readyAt(Side.LEFT) != null }
        SystemClock.sleep(700)
        shot("countdown")
        overlayIsOnScreen()

        // An ultimate must not count.
        hud.beans[0] = 4
        await("four beans") { beans(Side.LEFT) == 4 }
        val before = readyAt(Side.LEFT)
        hud.beans[0] = 0
        await("no beans") { beans(Side.LEFT) == 0 }
        SystemClock.sleep(800)
        assertEquals(before, readyAt(Side.LEFT))

        saveReport()
        log("frames per second ${TimerService.status.framesPerSecond}")
        await("countdown over", 20_000) { readyAt(Side.LEFT) == null && readyAt(Side.RIGHT) == null }
        val last = resumed()
        test.runOnMainSync { last.setContentView(View(last)) }
        SystemClock.sleep(1_000)
        val stopAt = SystemClock.elapsedRealtime()
        context.startService(TimerService.intent(context, TimerService.STOP))
        await("service stopped") { !TimerService.status.running }
        log("stopped after ${SystemClock.elapsedRealtime() - stopAt} ms")
    }

    private fun overlayIsOnScreen() {
        val windows = device.executeShellCommand("dumpsys window windows").lines()
        val mine = windows.count { it.contains("Window #") && it.contains(context.packageName) }
        log("windows of the app: $mine")
        assertTrue("activity and two countdowns, found $mine", mine >= 3)
    }

    private fun saveReport() {
        context.startService(TimerService.intent(context, TimerService.REPORT))
        await("report in the album") {
            device.executeShellCommand("ls /sdcard/Pictures/替身计时").contains("timer-")
        }
        SystemClock.sleep(1_000)
        // The app may read back what it saved itself.
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = context.contentResolver.query(images, arrayOf("_id"), "_display_name LIKE 'timer-%'", null, "_id DESC")!!.use {
            assertTrue("report is listed", it.moveToFirst())
            ContentUris.withAppendedId(images, it.getLong(0))
        }
        val sheet = context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }
        logPicture("WholeAppReport", sheet, sheet.width)
    }

    private fun showMatch() {
        resumed().let { a -> test.runOnMainSync { a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE } }
        await("landscape") { device.displayWidth > device.displayHeight }
        SystemClock.sleep(1_500)
        val activity = resumed()
        test.runOnMainSync {
            val view = MatchView(activity)
            activity.actionBar?.hide()
            activity.window.attributes = activity.window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            activity.setContentView(view)
            @Suppress("DEPRECATION")
            activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private fun resumed(): Activity {
        var found: Activity? = null
        await("activity") {
            test.runOnMainSync {
                found = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
            }
            found != null
        }
        return found!!
    }

    /** Paints the made-up match over the whole screen and keeps it moving. */
    private inner class MatchView(context: Context) : View(context) {
        private var bitmap: Bitmap? = null
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        override fun onDraw(canvas: Canvas) {
            val h = 720
            val w = width * h / height / 2 * 2
            val match = hud?.takeIf { it.width == w } ?: Hud(w, h).also { it.beans = intArrayOf(3, 3); hud = it }
            val image = bitmap?.takeIf { it.width == w } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap = it }
            image.copyPixelsFromBuffer(ByteBuffer.wrap(match.frame().data))
            canvas.drawBitmap(image, null, Rect(0, 0, width, height), paint)
            postInvalidateDelayed(50)
        }
    }

    private fun beans(side: Side) = TimerService.status.sides[side]?.beans
    private fun readyAt(side: Side) = TimerService.status.sides[side]?.readyAtMs

    private fun await(what: String, timeoutMs: Long = 25_000, done: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (!done()) {
            if (SystemClock.elapsedRealtime() >= end) {
                logScreen()
                if (TimerService.status.running && "report" !in what) saveReport()
                fail("$what did not happen: ${TimerService.status}")
            }
            SystemClock.sleep(50)
        }
    }

    /** Puts a small picture of the screen into the log, because that is all a failed run leaves behind. */
    private fun logScreen() = logPicture("WholeAppShot", test.uiAutomation.takeScreenshot(), 800)

    private fun logPicture(tag: String, picture: Bitmap?, width: Int) {
        if (picture == null) return
        val small = Bitmap.createScaledBitmap(picture, width, width * picture.height / picture.width, true)
        val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 60, it) }.toByteArray()
        Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(3000).forEach { Log.i(tag, it) }
    }

    private fun shot(name: String) {
        val file = java.io.File(context.getExternalFilesDir(null), "$name.png")
        file.outputStream().use { test.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun log(text: String) = Log.i("WholeAppTest", text)
}
