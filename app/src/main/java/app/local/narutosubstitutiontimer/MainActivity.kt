package app.local.narutosubstitutiontimer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import app.local.narutosubstitutiontimer.engine.Side
import app.local.narutosubstitutiontimer.engine.SideState
import android.provider.Settings as SystemSettings

/** Two steps to start, a live status, and the few choices there are. */
class MainActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var settings: Settings
    private lateinit var statusText: TextView
    private lateinit var overlayButton: Button
    private lateinit var startButton: Button
    private lateinit var cooldownText: TextView
    private lateinit var lockSwitch: Switch
    private lateinit var reportButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(32))
        }
        page.text(getString(R.string.intro))
        statusText = page.text("", 16f)
        overlayButton = page.button(R.string.step_overlay, ::askForOverlay)
        startButton = page.button(R.string.start, ::toggle)
        page.text(getString(R.string.start_hint))

        page.text(getString(R.string.show_title), 16f)
        page.addView(shownChoice())
        cooldownText = page.text("", 16f)
        val row = LinearLayout(this)
        row.button(R.string.cooldown_less) { changeCooldown(-1) }
        row.button(R.string.cooldown_more) { changeCooldown(1) }
        page.addView(row)
        lockSwitch = Switch(this).apply {
            text = getString(R.string.lock)
            setPadding(0, dp(12), 0, dp(4))
            setOnCheckedChangeListener { _, checked -> if (settings.locked != checked) settings.locked = checked }
        }
        page.addView(lockSwitch, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        page.text(getString(R.string.lock_hint))
        page.button(R.string.reset_position) { settings.resetPositions() }
        reportButton = page.button(R.string.report) { startService(TimerService.intent(this, TimerService.REPORT)) }
        page.text(getString(R.string.report_hint))
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(page)
        })
    }

    override fun onResume() {
        super.onResume()
        tick.run()
    }

    override fun onPause() {
        main.removeCallbacks(tick)
        super.onPause()
    }

    private val tick = object : Runnable {
        override fun run() {
            render()
            main.postDelayed(this, 500)
        }
    }

    private fun render() {
        val status = TimerService.status
        val allowed = SystemSettings.canDrawOverlays(this)
        overlayButton.isEnabled = !allowed
        overlayButton.setText(if (allowed) R.string.overlay_granted else R.string.step_overlay)
        startButton.setText(if (status.running) R.string.stop else R.string.start)
        reportButton.isEnabled = status.running
        lockSwitch.isChecked = settings.locked
        cooldownText.text = getString(R.string.cooldown, settings.cooldownSeconds)
        statusText.text = when {
            !status.running -> listOfNotNull(getString(R.string.status_stopped), status.message).joinToString("\n")
            !status.landscape && status.sides.values.none { it.located } -> getString(R.string.status_waiting)
            else -> buildString {
                append(getString(R.string.status_running, status.framesPerSecond))
                Side.entries.forEach { side ->
                    val name = getString(if (side == Side.LEFT) R.string.side_left else R.string.side_right)
                    append('\n').append(getString(R.string.status_side, name, describe(status.sides[side])))
                }
            }
        }
    }

    private fun describe(state: SideState?): String = when {
        state == null || !state.located -> getString(R.string.side_searching)
        state.beans == null -> getString(R.string.side_unknown)
        else -> getString(R.string.side_beans, state.beans, state.note)
    }

    private fun shownChoice() = RadioGroup(this).apply {
        orientation = RadioGroup.HORIZONTAL
        val labels = mapOf(ShownSides.BOTH to R.string.show_both, ShownSides.LEFT to R.string.show_left,
            ShownSides.RIGHT to R.string.show_right)
        ShownSides.entries.forEach { choice ->
            addView(RadioButton(context).apply {
                id = choice.ordinal + 1
                setText(labels.getValue(choice))
            })
        }
        check(settings.shown.ordinal + 1)
        setOnCheckedChangeListener { _, id -> settings.shown = ShownSides.entries[id - 1] }
    }

    private fun changeCooldown(by: Int) {
        settings.cooldownSeconds += by
        render()
    }

    private fun askForOverlay() =
        startActivity(Intent(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))

    private fun toggle() {
        if (TimerService.status.running) {
            startService(TimerService.intent(this, TimerService.STOP))
            return
        }
        if (!SystemSettings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.need_overlay, Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // Recognition works without it too; the notification only carries the stop and report buttons.
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), ASK_NOTIFICATIONS)
            return
        }
        askForScreen()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == ASK_NOTIFICATIONS) askForScreen()
    }

    @Suppress("DEPRECATION")
    private fun askForScreen() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        startActivityForResult(intent, ASK_SCREEN)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != ASK_SCREEN) return
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, R.string.share_refused, Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(TimerService.intent(this, TimerService.START).putExtra(TimerService.CONSENT, data))
    }

    private fun LinearLayout.text(value: String, size: Float = 14f) = TextView(context).also {
        it.text = value
        it.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        it.setPadding(0, dp(8), 0, dp(4))
        addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }

    private fun LinearLayout.button(label: Int, action: () -> Unit) = Button(context).also {
        it.setText(label)
        it.isAllCaps = false
        it.setOnClickListener { action() }
        val width = if (orientation == LinearLayout.VERTICAL) MATCH_PARENT else WRAP_CONTENT
        addView(it, LinearLayout.LayoutParams(width, WRAP_CONTENT))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val ASK_SCREEN = 1
        const val ASK_NOTIFICATIONS = 2
    }
}
