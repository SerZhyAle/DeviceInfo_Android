package com.sza.deviceinfo.ui.systeminfo.helpers

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.ConfigurationCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.deviceinfo.BuildConfig
import com.sza.deviceinfo.R
import com.sza.deviceinfo.databinding.DialogAboutBinding
import com.sza.deviceinfo.ui.help.HelpLauncher
import com.sza.deviceinfo.ui.help.HelpSurfaces
import com.sza.deviceinfo.util.dottedBuildNumber
import timber.log.Timber

/**
 * The phone app's About dialog (`ABOUT-PAGE` 1.1 rules 1 to 7, DEVINF-0076 / DEVINF-0077): shows the concise product
 * description, the running version and build number from build metadata, the author block (`Serhii Zhyhunenko` in
 * Latin and `https://sza.od.ua` readable as text, above the companion and resource rows), the Wear OS companion app
 * mention linked to its store listing or the product page (rule 7), and the product page, online help, privacy policy,
 * MIT license and source code links. Opening the dialog contacts nothing (rule 4); a link opens only on a tap.
 */
object AboutDialog {

    fun show(activity: AppCompatActivity) {
        val binding = DialogAboutBinding.inflate(activity.layoutInflater)
        val language = ConfigurationCompat.getLocales(activity.resources.configuration)[0]?.language
        val isPlayInstall = AboutLinks.isGooglePlayInstall(activity)
        val companionUrl = AboutLinks.companionUrl(isPlayInstall, language)
        val productSiteUrl = AboutLinks.productSiteUrl(language)
        val helpUrl = AboutLinks.helpUrl(language)
        val privacyUrl = AboutLinks.privacyUrl(language)

        binding.tvAboutVersion.text = activity.getString(
            R.string.sysinfo_about_version,
            BuildConfig.VERSION_NAME,
            dottedBuildNumber(BuildConfig.VERSION_CODE.toLong()),
        )
        binding.tvAboutAuthor.text = activity.getString(
            R.string.sysinfo_about_author,
            activity.getString(R.string.sysinfo_about_author_name),
        )
        bindLinkRow(
            view = binding.tvAboutAuthorSite,
            text = activity.getString(R.string.sysinfo_about_author_site),
            url = AboutLinks.AUTHOR_SITE_URL,
            activity = activity,
        )
        bindLinkRow(
            view = binding.tvAboutWatchApp,
            text = "${activity.getString(R.string.sysinfo_about_watch_app)}\n$companionUrl",
            url = companionUrl,
            activity = activity,
        )
        bindLinkRow(
            view = binding.tvAboutProductPage,
            text = activity.getString(R.string.sysinfo_about_product_page, productSiteUrl),
            url = productSiteUrl,
            activity = activity,
        )
        bindLinkRow(
            view = binding.tvAboutHelp,
            text = activity.getString(R.string.sysinfo_about_help, helpUrl),
            url = helpUrl,
            activity = activity,
        )
        bindLinkRow(
            view = binding.tvAboutPrivacy,
            text = activity.getString(R.string.sysinfo_about_privacy, privacyUrl),
            url = privacyUrl,
            activity = activity,
        )
        bindLinkRow(
            view = binding.tvAboutLicense,
            text = activity.getString(R.string.sysinfo_about_license, AboutLinks.LICENSE_URL),
            url = AboutLinks.LICENSE_URL,
            activity = activity,
        )
        bindLinkRow(
            view = binding.tvAboutSource,
            text = activity.getString(R.string.sysinfo_about_source, AboutLinks.SOURCE_URL),
            url = AboutLinks.SOURCE_URL,
            activity = activity,
        )

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.sysinfo_action_about)
            .setView(binding.root)
            .setNeutralButton(R.string.help) { _, _ ->
                HelpLauncher.open(activity, HelpSurfaces.SYSTEM_INFO)
            }
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun bindLinkRow(view: TextView, text: String, url: String, activity: AppCompatActivity) {
        view.text = text
        view.setOnClickListener { openInBrowser(activity, url) }
    }

    private fun openInBrowser(activity: AppCompatActivity, url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" && uri.scheme != "http") return
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "AboutDialog: no app opens %s", url)
            Toast.makeText(activity, R.string.help_open_site_failed, Toast.LENGTH_LONG).show()
        }
    }
}
