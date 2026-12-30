package com.sza.deviceinfo.ui.systeminfo

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.sza.deviceinfo.R
import com.sza.deviceinfo.databinding.ActivitySystemInfoBinding
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.InterfaceScale
import com.sza.deviceinfo.ui.common.RemoteAction
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.ui.help.HelpLauncher
import com.sza.deviceinfo.ui.help.HelpSurfaces
import com.sza.deviceinfo.ui.systeminfo.helpers.SystemInfoWindowManager
import dagger.hilt.android.AndroidEntryPoint
import timber.log.Timber
import javax.inject.Inject

/**
 * Host for the full System information screen.
 *
 * S0024 deliberate difference from upstream: F1 and the Help action open the in-app help through [HelpLauncher]
 * (CONTEXT-HELP rules 1 and 3). Upstream reserved F1 for a help viewer that was never written and swallowed the key.
 * S0023 deliberate difference from upstream: [attachBaseContext] applies [InterfaceScale.wrap], [dispatchKeyShortcutEvent]
 * supports Ctrl+F/Ctrl+S, and [onPause] saves the viewport anchor.
 * DEVINF-0069: matches upstream unfocused initial search while preserving Ctrl+F/Ctrl+S/F1, [InterfaceScale], and
 * the optional phone color theme overlay.
 * DEVINF-0227 deliberate difference from upstream: before Android 9 the framework gives the initial focus to the first
 * view that accepts it in touch mode, which is the search field and opens the keyboard; on those phones the window
 * root takes that focus instead. TVs keep their remote focus order.
 */
@AndroidEntryPoint
class SystemInfoActivity : AppCompatActivity() {

    @Inject lateinit var systemInfoWindowManager: SystemInfoWindowManager
    private lateinit var binding: ActivitySystemInfoBinding

    // S0023, exception E1: the screen is created at the interface scale the user chose (UI-SIZING 1.2 section 2).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(InterfaceScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ColorThemePrefs.applyThemeOverlay(this)
        binding = ActivitySystemInfoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        systemInfoWindowManager.bind(this, binding)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P && !TvDevice.isTelevision(this)) {
            binding.root.isFocusableInTouchMode = true
            binding.root.requestFocus()
        }
        systemInfoWindowManager.loadReport(this, binding)
    }

    override fun onResume() {
        super.onResume()
        systemInfoWindowManager.onResume(this, binding)
    }

    override fun onPause() {
        systemInfoWindowManager.onPause()
        systemInfoWindowManager.saveViewport()
        super.onPause()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val repeatCount = event?.repeatCount ?: 0
        if (keyCode == KeyEvent.KEYCODE_F5) {
            // DEVINF-0108: F5 refreshes like the Refresh action; a held key repeats and only the first press acts.
            if (repeatCount == 0) systemInfoWindowManager.refreshReport(this, binding)
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_F1) {
            // A held key repeats; only the first press asks. The focused view picks the element's entry (rule 3).
            if (repeatCount == 0) HelpLauncher.open(this, HelpSurfaces.SYSTEM_INFO, currentFocus)
            return true
        }
        when (TvDevice.resolveRemoteAction(keyCode, repeatCount)) {
            RemoteAction.OPEN_HELP -> {
                HelpLauncher.open(this, HelpSurfaces.SYSTEM_INFO, currentFocus)
                return true
            }
            RemoteAction.OPEN_MENU -> {
                binding.systemInfoToolbar.showOverflowMenu()
                return true
            }
            RemoteAction.FOCUS_SEARCH -> {
                binding.systemInfoSearchView.requestFocus()
                return true
            }
            RemoteAction.PAGE_UP -> {
                if (systemInfoWindowManager.scrollPage(up = true)) return true
            }
            RemoteAction.PAGE_DOWN -> {
                if (systemInfoWindowManager.scrollPage(up = false)) return true
            }
            null -> Unit
        }
        if (binding.systemInfoSearchView.hasFocus()) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (binding.systemInfoRecyclerView.requestFocus()) return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (binding.systemInfoToolbar.requestFocus()) return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun dispatchKeyShortcutEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.hasModifiers(KeyEvent.META_CTRL_ON)) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_F -> {
                    binding.systemInfoSearchView.requestFocus()
                    return true
                }
                KeyEvent.KEYCODE_R -> {
                    systemInfoWindowManager.refreshReport(this, binding)
                    return true
                }
                KeyEvent.KEYCODE_S -> {
                    binding.systemInfoToolbar.menu.performIdentifierAction(R.id.action_system_info_save, 0)
                    return true
                }
            }
        }
        return super.dispatchKeyShortcutEvent(event)
    }

    companion object {
        fun createIntent(context: Context): Intent = Intent(context, SystemInfoActivity::class.java)
    }
}
