package com.sza.deviceinfo.ui.displaycheck

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.sza.deviceinfo.R
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.InterfaceScale
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.util.applySystemBarInsetPadding
import timber.log.Timber

/**
 * Display & Touch check (DEVINF-0112): an offline, zero-permission screen test. A starter card offers two checks:
 * Screen colors (full-screen solid panels for dead pixels, burn-in and uniformity) and Touch test (a multi-touch grid
 * for dead zones). Nothing is saved and nothing leaves the device. Back always leaves a running check at once; on
 * Android TV the Touch test is not offered and the remote's Select, D-pad and Next keys change the color.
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
        Timber.d("DEVINF-0112: phone display check opened")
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
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        column.addView(TextView(this).apply {
            setText(R.string.display_check_title)
            textSize = 22f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        column.addView(TextView(this).apply {
            setText(R.string.display_check_intro)
            setPadding(0, dp(8), 0, dp(16))
        })
        val colors = Button(this).apply {
            setText(R.string.display_check_colors)
            setOnClickListener { showColors() }
        }
        column.addView(colors, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        column.addView(CheckBox(this).apply {
            setText(R.string.display_check_max_brightness)
            isChecked = maxBrightness
            setOnCheckedChangeListener { _, checked -> maxBrightness = checked }
        })
        if (touchOffered()) {
            column.addView(Button(this).apply {
                setText(R.string.display_check_touch)
                setOnClickListener { showTouch() }
            }, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        column.addView(TextView(this).apply {
            setText(R.string.display_check_exit_hint)
            setPadding(0, dp(16), 0, 0)
        })
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(column)
            applySystemBarInsetPadding()
        }
        if (isTv()) {
            val h = resources.getDimensionPixelSize(R.dimen.tv_overscan_horizontal)
            val v = resources.getDimensionPixelSize(R.dimen.tv_overscan_vertical)
            column.setPadding(h, v, h, v)
        }
        setMode(Mode.CARD, scroll)
        colors.requestFocus()
    }

    private fun showColors() {
        val frame = FrameLayout(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundColor(DisplayCheckLogic.PANEL_COLORS[panel])
            setOnClickListener { nextPanel() }
        }
        val hint = TextView(this).apply {
            setText(R.string.display_check_colors_hint)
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
        frame.addView(TouchGridView(this))
        frame.addView(
            Button(this).apply {
                setText(R.string.display_check_exit)
                setOnClickListener { showCard() }
            },
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM,
            ).apply { bottomMargin = dp(24) },
        )
        setMode(Mode.TOUCH, frame)
    }

    /** The touch canvas: grid cells light up under every finger, crosshairs follow the fingers, the count shows. */
    private class TouchGridView(context: Context) : View(context) {
        private val touched = BooleanArray(DisplayCheckLogic.GRID_COLUMNS * DisplayCheckLogic.GRID_ROWS)
        private val fingers = HashMap<Int, Pair<Float, Float>>()
        private val fill = Paint().apply { color = 0xFF2E7D32.toInt() }
        private val line = Paint().apply { color = 0xFF888888.toInt(); strokeWidth = 2f }
        private val cross = Paint().apply { color = 0xFFFF9800.toInt(); strokeWidth = 4f }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP,
                20f,
                resources.displayMetrics,
            )
            textAlign = Paint.Align.CENTER
        }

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
            canvas.drawText(
                context.getString(R.string.display_check_touch_count, fingers.size),
                width / 2f,
                text.textSize * 2f,
                text,
            )
        }
    }

    companion object {
        private const val STATE_MAX_BRIGHTNESS = "max_brightness"
        private const val HINT_VISIBLE_MS = 2000L
        private const val HINT_FADE_MS = 400L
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
