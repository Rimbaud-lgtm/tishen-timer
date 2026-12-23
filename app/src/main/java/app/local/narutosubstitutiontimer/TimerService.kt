package app.local.narutosubstitutiontimer

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import app.local.narutosubstitutiontimer.engine.DuelEngine
import app.local.narutosubstitutiontimer.engine.Side
import app.local.narutosubstitutiontimer.engine.SideState
import app.local.narutosubstitutiontimer.engine.Substitution
import app.local.narutosubstitutiontimer.overlay.CountdownOverlay
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/** What the main screen shows. Replaced as a whole, so it can be read from any thread. */
data class TimerStatus(
    val running: Boolean = false,
    val landscape: Boolean = false,
    val framesPerSecond: Float = 0f,
    val sides: Map<Side, SideState> = emptyMap(),
    val message: String? = null
)

/** Reads the screen while the player fights and keeps the countdowns on top of the game. */
class TimerService : Service(), SharedPreferences.OnSharedPreferenceChangeListener {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("bean-reader")
    private lateinit var work: Handler
    private lateinit var settings: Settings
    private lateinit var overlay: CountdownOverlay
    private var projection: MediaProjection? = null
    @Volatile private var closing = false

    // Capture thread only.
    private val engine = DuelEngine()
    private val history = StripHistory()
    private val notes = ArrayDeque<String>()
    private var source: ScreenSource? = null
    private var landscape = false
    private var frames = 0
    private var framesSince = 0L
    private var rate = 0f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        thread.start()
        work = Handler(thread.looper)
        settings = Settings(this)
        overlay = CountdownOverlay(this, settings,
            onTap = { side -> work.post { engine.startManually(side, SystemClock.elapsedRealtime()); publish() } },
            onLongPress = { side -> work.post { engine.clear(side); publish() } })
        settings.store.registerOnSharedPreferenceChangeListener(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW))
        getSystemService(DisplayManager::class.java).registerDisplayListener(rotation, main)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> if (projection == null) begin(intent)
            REPORT -> if (projection != null) work.post(::saveReport) else stopSelf()
            LOCK -> if (projection != null) settings.locked = !settings.locked else stopSelf()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(intent: Intent) {
        try {
            startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            val consent = requireNotNull(consentOf(intent)) { "no consent" }
            val session = requireNotNull(getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(Activity.RESULT_OK, consent)) { "no projection" }
            projection = session
            session.registerCallback(projectionCallback, work)
            engine.cooldownMs = settings.cooldownSeconds * 1000L
            overlay.refresh()
            status = TimerStatus(running = true)
            work.post {
                try {
                    source = ScreenSource(this, session, work).also { it.start() }
                    framesSince = SystemClock.elapsedRealtime()
                    poll.run()
                } catch (e: RuntimeException) {
                    main.post { fail(e) }
                }
            }
        } catch (e: RuntimeException) {
            fail(e)
        }
    }

    @Suppress("DEPRECATION")
    private fun consentOf(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) intent.getParcelableExtra(CONSENT, Intent::class.java)
        else intent.getParcelableExtra(CONSENT)

    private fun fail(e: RuntimeException) {
        Log.e(TAG, "Capture did not work", e)
        finish(getString(R.string.capture_failed, e.message ?: e.javaClass.simpleName))
    }

    private fun finish(message: String) {
        if (closing) return
        closing = true
        status = TimerStatus(message = message)
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        stopSelf()
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            main.post { finish(getString(R.string.capture_ended)) }
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            source?.resize(width, height)
        }
    }

    private val rotation = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) = scheduleRefresh()
    }

    override fun onConfigurationChanged(newConfig: Configuration) = scheduleRefresh()

    /** Size and rotation change in several steps, so wait until they have settled. */
    private fun scheduleRefresh() {
        main.removeCallbacks(refresh)
        main.postDelayed(refresh, SETTLE_MS)
    }

    private val refresh = Runnable {
        if (closing || projection == null) return@Runnable
        overlay.refreshIfNeeded()
        work.post { source?.followScreen(); publish() }
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        // A finished drag has already moved its window, so rebuilding it would only make it flash.
        if (key != null && settings.isPosition(key) && settings.store.contains(key)) return
        overlay.settingsChanged()
        scheduleRefresh()
        val cooldown = settings.cooldownSeconds * 1000L
        work.post { engine.cooldownMs = cooldown }
    }

    private val poll = object : Runnable {
        override fun run() {
            val screen = source ?: return
            val now = SystemClock.elapsedRealtime()
            try {
                val fresh = screen.latest(now) { frame ->
                    landscape = frame.width > frame.height
                    note(engine.process(frame, now), now)
                    history.add(frame, engine, now)
                }
                if (fresh) frames++ else note(engine.unchanged(now), now)
            } catch (e: IllegalStateException) {
                // A frame can vanish in the middle of a rotation. The next one is fine.
                Log.w(TAG, "Skipped a frame", e)
            }
            if (now - framesSince >= 1_000) {
                rate = frames * 1000f / (now - framesSince)
                frames = 0
                framesSince = now
            }
            publish()
            work.postDelayed(this, (POLL_MS - (SystemClock.elapsedRealtime() - now)).coerceAtLeast(10))
        }
    }

    private fun note(events: List<Substitution>, now: Long) {
        for (e in events) {
            if (notes.size >= 12) notes.removeFirst()
            notes.addLast("${e.side} ${e.from}->${e.to} at=${e.atMs} seen=$now covered=${e.uncertainMs}ms")
        }
    }

    private fun publish() {
        if (closing) return
        val now = SystemClock.elapsedRealtime()
        val sides = Side.entries.associateWith { engine.side(it, now) }
        status = TimerStatus(true, landscape, rate, sides)
        main.post { if (!closing) overlay.show(sides) }
    }

    private fun saveReport() {
        val now = SystemClock.elapsedRealtime()
        val header = buildList {
            add("${Build.MANUFACTURER} ${Build.MODEL} Android ${Build.VERSION.RELEASE}  app ${versionName()}  now=$now  ${rate.toInt()}/s")
            Side.entries.forEach { add("$it place=${engine.place(it)}  ${engine.side(it, now)}") }
            addAll(notes)
        }
        val message = try {
            val sheet = history.draw(header, now)
            if (sheet == null) {
                getString(R.string.report_empty)
            } else {
                store(sheet)
                getString(R.string.report_saved)
            }
        } catch (e: IOException) {
            getString(R.string.report_failed, e.message ?: "")
        }
        main.post { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
    }

    private fun store(sheet: Bitmap) {
        val name = "timer-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) + ".png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/替身计时")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("no place")
        contentResolver.openOutputStream(uri).use { out ->
            if (out == null || !sheet.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("cannot write")
        }
        sheet.recycle()
    }

    private fun versionName() = packageManager.getPackageInfo(packageName, 0).versionName

    private fun notification(): Notification {
        fun action(name: String, code: Int, label: Int) = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_recent_history), getString(label),
            PendingIntent.getService(this, code, intent(this, name), PendingIntent.FLAG_IMMUTABLE)).build()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(action(REPORT, 1, R.string.action_report))
            .addAction(action(LOCK, 2, R.string.action_lock))
            .addAction(action(STOP, 3, R.string.action_stop))
            .build()
    }

    override fun onDestroy() {
        closing = true
        if (status.running) status = TimerStatus()
        settings.store.unregisterOnSharedPreferenceChangeListener(this)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(rotation)
        main.removeCallbacksAndMessages(null)
        overlay.hide()
        val session = projection
        projection = null
        work.removeCallbacksAndMessages(null)
        work.post {
            source?.close()
            source = null
            session?.unregisterCallback(projectionCallback)
            session?.stop()
            thread.quitSafely()
        }
        super.onDestroy()
    }

    companion object {
        @Volatile
        var status = TimerStatus()
            private set

        const val START = "start"
        const val STOP = "stop"
        const val REPORT = "report"
        const val LOCK = "lock"
        const val CONSENT = "consent"
        private const val TAG = "TimerService"
        private const val CHANNEL = "timer"
        private const val NOTIFICATION = 1
        private const val SETTLE_MS = 250L
        /** About 16 looks per second. A drop needs two of them, so it is confirmed in roughly 0.1 s. */
        private const val POLL_MS = 60L

        fun intent(context: Context, action: String): Intent = Intent(context, TimerService::class.java).setAction(action)
    }
}
