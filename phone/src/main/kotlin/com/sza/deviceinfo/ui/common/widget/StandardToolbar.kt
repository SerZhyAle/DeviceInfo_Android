package com.sza.deviceinfo.ui.common.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.InsetDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.ActionMenuView
import androidx.core.content.res.use
import androidx.core.view.children
import androidx.core.view.doOnPreDraw
import com.google.android.material.appbar.MaterialToolbar
import com.sza.deviceinfo.R
import com.sza.deviceinfo.util.dimenIgnoringFontScale
import com.sza.deviceinfo.util.keepLongestWordOnOneLine

/**
 * Standard toolbar with navigation, title icon, bar icon tint, and wrapping title support
 * (carried from FMS_A S3248/S4460/S5042/S5045).
 */
class StandardToolbar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.toolbarStyle,
) : MaterialToolbar(context, attrs, defStyleAttr) {

    /**
     * S5042: the colour this bar's style declares for its icons (`stbTitleIconTint`), null when the
     * style declares none. Menu glyphs carry the same baked-in `colorControlNormal` tint as the title
     * icon, so an action that must match the back arrow takes its tint from here, not from the theme.
     */
    var barIconTint: ColorStateList? = null
        private set

    init {
        context.obtainStyledAttributes(attrs, R.styleable.StandardToolbar, defStyleAttr, 0).use { typedArray ->
            barIconTint = typedArray.getColorStateList(R.styleable.StandardToolbar_stbTitleIconTint)
            val iconRes = typedArray.getResourceId(R.styleable.StandardToolbar_stbTitleIcon, 0)
            if (iconRes != 0) {
                applyTitleIcon(iconRes, barIconTint)
            }
        }
    }

    /** Zero until this class's initializers run: `Toolbar` calls [setTitle] from its own constructor. */
    private var titleMaxLines = 1

    fun setUpNavigation(activity: ComponentActivity) {
        setNavigationOnClickListener { activity.onBackPressedDispatcher.onBackPressed() }
    }

    /**
     * DEVINF-0097: ensures navigation, action and overflow buttons draw a clear focus ring under D-pad / TV remote
     * navigation (`INPUT-PARITY` 0.9 rule 2). Re-applied on layout changes so lazily inflated menu items get it too.
     */
    fun applyFocusHighlights() {
        val apply = { applyFocusHighlightToButtons() }
        apply()
        doOnPreDraw { apply() }
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply() }
    }

    private fun applyFocusHighlightToButtons() {
        for (child in children) {
            if (child is ActionMenuView) {
                for (menuChild in child.children) {
                    applyFocusForegroundIfInteractive(menuChild)
                }
            } else {
                applyFocusForegroundIfInteractive(child)
            }
        }
    }

    private fun applyFocusForegroundIfInteractive(view: View) {
        if ((view.isClickable || view.isFocusable) && view !is ViewGroup && view.foreground == null) {
            view.foreground = AppCompatResources.getDrawable(context, R.drawable.focus_button_background)
        }
    }

    /**
     * S5045: lets the title wrap onto up to [maxLines] lines instead of being cut to "System infor.." at
     * a large system font scale. The platform `Toolbar` builds its title view single-line and ellipsised,
     * and builds it again after an empty title removed it, so the cap is re-applied from [setTitle].
     * A word wider than the room left is shrunk to fit, never below a floor that ignores the font scale,
     * rather than split in the middle. A toolbar that never calls this keeps the single-line title.
     */
    fun wrapTitle(maxLines: Int) {
        titleMaxLines = maxLines
        applyTitleWrap()
    }

    override fun setTitle(title: CharSequence?) {
        super.setTitle(title)
        applyTitleWrap()
    }

    private fun applyTitleWrap() {
        if (titleMaxLines <= 1) return
        val shown = title?.toString()
        val view = children.filterIsInstance<TextView>().firstOrNull { it.text.toString() == shown } ?: return
        view.setSingleLine(false)
        view.maxLines = titleMaxLines
        view.ellipsize = TextUtils.TruncateAt.END
        view.keepLongestWordOnOneLine(resources.dimenIgnoringFontScale(R.dimen.text_size_small))
    }

    private fun applyTitleIcon(@DrawableRes iconRes: Int, tint: ColorStateList?) {
        val icon = AppCompatResources.getDrawable(context, iconRes)?.mutate() ?: return
        tint?.let { icon.setTintList(it) }
        val gap = resources.getDimensionPixelSize(R.dimen.toolbar_title_icon_gap)
        logo = InsetDrawable(icon, 0, 0, gap, 0)
    }
}
