package com.sza.deviceinfo.ui.displaycheck

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import com.sza.deviceinfo.R
import com.sza.deviceinfo.databinding.ViewDisplayCheckCardBinding
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.InterfaceScale
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.util.applySystemBarInsetPadding

/**
 * Display & Touch check (DEVINF-0112): an offline, zero-permission screen test. A starter card offers two checks:
 * Screen colors (full-screen solid panels for dead pixels, burn-in and uniformity) and Touch test (a multi-touch grid
 * for dead zones). Nothing is saved and nothing leaves the device. Back always leaves a running check at once; on
 * Android TV the Touch test is not offered and the remote's Select, D-pad and Next keys change the color.
 *
 * The Touch test has no on-screen exit control, so every grid cell stays testable: Back leaves it, and the badge says
 * so while no finger is down.
 *
 * Deliberate difference from upstream: upstream FastMediaSorter has no such tool; it is a DeviceInfo addition
 * (PARITY_MATRIX).
 */
class DisplayTouchCheckActivity : AppCompatActivity() {

    private enum class Mode { CARD, COLORS, TOUCH }

    private lateinit var root: FrameLayout
    private var mode = Mode.CARD
    private var panel = 0
    private var maxBrightness = false
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = showCard()
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(InterfaceScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ColorThemePrefs.applyThemeOverlay(this)
        root = FrameLayout(this)
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, backCallback)
        maxBrightness = savedInstanceState?.getBoolean(STATE_MAX_BRIGHTNESS) ?: false
        showCard()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_MAX_BRIGHTNESS, maxBrightness)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (mode == Mode.COLORS && event.repeatCount == 0 && keyCode in NEXT_KEYS) {
            nextPanel()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun isTv() = TvDevice.isTelevision(this)

    private fun touchOffered() = DisplayCheckLogic.touchTestOffered(
        hasTouchscreen = packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN),
        isTelevision = isTv(),
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun setMode(newMode: Mode, content: View) {
        mode = newMode
        backCallback.isEnabled = newMode != Mode.CARD
        root.removeAllViews()
        root.addView(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val immersive = newMode != Mode.CARD
        val controller = WindowInsetsControllerCompat(window, root)
        if (immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val lp = window.attributes
        lp.screenBrightness = if (newMode == Mode.COLORS && maxBrightness) {
            1f
        } else {
            android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        window.attributes = lp
    }

    private fun showCard() {
        val offersTouch = touchOffered()
        val card = ViewDisplayCheckCardBinding.inflate(layoutInflater, root, false)
        if (isTv()) {
            val h = resources.getDimensionPixelSize(R.dimen.tv_overscan_horizontal)
            val v = resources.getDimensionPixelSize(R.dimen.tv_overscan_vertical)
            card.root.setPadding(h, v, h, v)
        }
        card.root.applySystemBarInsetPadding()
        card.displayCheckToolbar.setUpNavigation(this)
        card.displayCheckToolbar.applyFocusHighlights()
        card.displayCheckIntroText.setText(
            DisplayCheckLogic.introTextRes(
                touchOffered = offersTouch,
                withTouchResId = R.string.display_check_intro,
                screenOnlyResId = R.string.display_check_intro_screen_only,
            ),
        )
        card.displayCheckColorsButton.setOnClickListener { showColors() }
        card.displayCheckMaxBrightnessBox.isChecked = maxBrightness
        card.displayCheckMaxBrightnessBox.setOnCheckedChangeListener { _, checked -> maxBrightness = checked }
        card.displayCheckTouchButton.isVisible = offersTouch
        card.displayCheckTouchButton.setOnClickListener { showTouch() }
        setMode(Mode.CARD, card.root)
        card.displayCheckColorsButton.requestFocus()
    }

    private fun showColors() {
        val frame = FrameLayout(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundColor(DisplayCheckLogic.PANEL_COLORS[panel])
            setOnClickListener { nextPanel() }
        }
        val hint = TextView(this).apply {
            setText(if (isTv()) R.string.display_check_colors_hint_tv else R.string.display_check_colors_hint)
            setTextColor(Color.WHITE)
            setBackgroundColor(0xAA000000.toInt())
            setPadding(dp(16), dp(10), dp(16), dp(10))
            gravity = Gravity.CENTER
        }
        frame.addView(
            hint,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        hint.animate().alpha(0f).setStartDelay(HINT_VISIBLE_MS).setDuration(HINT_FADE_MS).start()
        setMode(Mode.COLORS, frame)
        frame.requestFocus()
    }

    private fun nextPanel() {
        panel = DisplayCheckLogic.nextPanel(panel)
        root.getChildAt(0)?.setBackgroundColor(DisplayCheckLogic.PANEL_COLORS[panel])
    }

    private fun showTouch() {
        val frame = FrameLayout(this)
        // Not clickable: touches fall through to the grid, so the cells under the badge still light up.
        val badge = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = BADGE_TEXT_SP
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(BADGE_BACKDROP)
                cornerRadius = dp(16).toFloat()
            }
        }
        val showCount = { count: Int ->
            val countText = getString(R.string.display_check_touch_count, count)
            badge.text = if (count == 0) "$countText\n${getString(R.string.display_check_exit_hint)}" else countText
        }
        showCount(0)
        frame.addView(TouchGridView(this, showCount))
        frame.addView(
            badge,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL or Gravity.TOP,
            ).apply { setMargins(dp(16), dp(48), dp(16), 0) },
        )
        setMode(Mode.TOUCH, frame)
    }

    /** The touch canvas: grid cells light up under every finger and crosshairs follow the fingers. */
    private class TouchGridView(context: Context, private val onFingerCount: (Int) -> Unit) : View(context) {
        private val touched = BooleanArray(DisplayCheckLogic.GRID_COLUMNS * DisplayCheckLogic.GRID_ROWS)
        private val fingers = HashMap<Int, Pair<Float, Float>>()
        private val fill = Paint().apply { color = 0xFF2E7D32.toInt() }
        private val line = Paint().apply { color = 0xFF888888.toInt(); strokeWidth = 2f }
        private val cross = Paint().apply { color = 0xFFFF9800.toInt(); strokeWidth = 4f }

        // The badge is relaid out on each new text, so it hears only about a changed count, not about every move.
        private var reportedFingers = 0

        init {
            setBackgroundColor(Color.BLACK)
            isClickable = true
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> fingers.clear()
                else -> {
                    fingers.clear()
                    for (i in 0 until event.pointerCount) {
                        val x = event.getX(i)
                        val y = event.getY(i)
                        if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && i == event.actionIndex) continue
                        fingers[event.getPointerId(i)] = x to y
                        val cell = DisplayCheckLogic.cellAt(x, y, width, height)
                        if (cell >= 0) touched[cell] = true
                    }
                }
            }
            if (fingers.size != reportedFingers) {
                reportedFingers = fingers.size
                onFingerCount(reportedFingers)
            }
            invalidate()
            return true
        }

        override fun onDraw(canvas: Canvas) {
            val cw = width.toFloat() / DisplayCheckLogic.GRID_COLUMNS
            val ch = height.toFloat() / DisplayCheckLogic.GRID_ROWS
            for (r in 0 until DisplayCheckLogic.GRID_ROWS) {
                for (c in 0 until DisplayCheckLogic.GRID_COLUMNS) {
                    if (touched[r * DisplayCheckLogic.GRID_COLUMNS + c]) {
                        canvas.drawRect(c * cw, r * ch, (c + 1) * cw, (r + 1) * ch, fill)
                    }
                }
            }
            for (c in 0..DisplayCheckLogic.GRID_COLUMNS) canvas.drawLine(c * cw, 0f, c * cw, height.toFloat(), line)
            for (r in 0..DisplayCheckLogic.GRID_ROWS) canvas.drawLine(0f, r * ch, width.toFloat(), r * ch, line)
            fingers.values.forEach { (x, y) ->
                canvas.drawLine(x, 0f, x, height.toFloat(), cross)
                canvas.drawLine(0f, y, width.toFloat(), y, cross)
            }
        }
    }

    companion object {
        private const val STATE_MAX_BRIGHTNESS = "max_brightness"
        private const val HINT_VISIBLE_MS = 2000L
        private const val HINT_FADE_MS = 400L
        private const val BADGE_TEXT_SP = 18f
        private val BADGE_BACKDROP = 0x99000000.toInt()
        private val NEXT_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_CHANNEL_UP,
        )

        fun createIntent(context: Context): Intent = Intent(context, DisplayTouchCheckActivity::class.java)
    }
}
