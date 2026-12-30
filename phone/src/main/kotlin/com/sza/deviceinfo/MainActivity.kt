package com.sza.deviceinfo

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.sza.deviceinfo.ui.systeminfo.SystemInfoActivity
import timber.log.Timber

/**
 * The launcher entry. It opens the report and finishes, so the task root is the report, not this activity.
 * A later launcher start into that task therefore stacks this activity on top of what is already there;
 * it must then only finish, which brings the user back to the screen they left (DEVINF-0210).
 */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!isLauncherReentry(isTaskRoot, intent)) {
            startActivity(SystemInfoActivity.createIntent(this))
        }
        finish()
    }

    internal companion object {
        /**
         * True for a launcher start that landed on a task of this app which already shows a screen. A launcher
         * sets `FLAG_ACTIVITY_NEW_TASK`; without it this activity may sit in the caller's task, and the report
         * still has to be opened.
         */
        fun isLauncherReentry(isTaskRoot: Boolean, intent: Intent): Boolean =
            !isTaskRoot &&
                intent.action == Intent.ACTION_MAIN &&
                (intent.hasCategory(Intent.CATEGORY_LAUNCHER) ||
                    intent.hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)) &&
                intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0
    }
}
