package com.sza.deviceinfo.ui.systeminfo.helpers

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.ConfigurationCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.deviceinfo.BuildConfig
import com.sza.deviceinfo.R
import com.sza.deviceinfo.databinding.DialogAboutBinding
import com.sza.deviceinfo.ui.help.HelpLauncher
import com.sza.deviceinfo.ui.help.HelpSurfaces
import com.sza.deviceinfo.util.dottedBuildNumber
import com.sza.deviceinfo.util.ltrIsolate
import timber.log.Timber

/**
 * The phone app's About dialog (`ABOUT-PAGE` 1.1 rules 1 to 7, DEVINF-0076 / DEVINF-0077 / DEVINF-0098 / DEVINF-0241):
 * shows the app icon, running version and build number from build metadata, the author block (`Serhii Zhyhunenko` in
 * Latin and `https://sza.od.ua` readable as text), the concise product description, persistent scroll cues when the
 * body overflows, the Wear OS companion card with distinct action wording (hiding the duplicate product URL on non-Play
 * installs, rule 7), and structured two-line resource rows with boundary-wrapped untruncated addresses for product
 * page, online help, privacy policy, MIT license and source code. Opening the dialog contacts nothing (rule 4); a link
 * opens only on tap.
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
            ltrIsolate(BuildConfig.VERSION_NAME),
            ltrIsolate(dottedBuildNumber(BuildConfig.VERSION_CODE.toLong())),
        )
        binding.tvAboutAuthor.text = activity.getString(
            R.string.sysinfo_about_author,
            activity.getString(R.string.sysinfo_about_author_name),
        )
        val authorSiteUrl = activity.getString(R.string.sysinfo_about_author_site)
        binding.tvAboutAuthorSite.text = AboutLinks.wrappableUrl(authorSiteUrl)
        binding.tvAboutAuthorSite.contentDescription = authorSiteUrl
        binding.tvAboutAuthorSite.setOnClickListener { openInBrowser(activity, AboutLinks.AUTHOR_SITE_URL) }

        val distinctCompanionUrl = AboutLinks.distinctCompanionUrl(isPlayInstall, language)
        if (distinctCompanionUrl != null) {
            val displayCompanionUrl = AboutLinks.formatDisplayUrl(distinctCompanionUrl)
            binding.tvAboutWatchAppAction.setText(R.string.sysinfo_about_watch_app_open_play)
            binding.tvAboutWatchAppLink.text = AboutLinks.wrappableUrl(displayCompanionUrl)
            binding.tvAboutWatchAppLink.contentDescription = displayCompanionUrl
            binding.tvAboutWatchAppLink.visibility = View.VISIBLE
        } else {
            binding.tvAboutWatchAppAction.setText(R.string.sysinfo_about_watch_app_open_page)
            binding.tvAboutWatchAppLink.text = ""
            binding.tvAboutWatchAppLink.contentDescription = null
            binding.tvAboutWatchAppLink.visibility = View.GONE
        }
        binding.cardAboutWatchApp.setOnClickListener { openInBrowser(activity, companionUrl) }

        bindResourceRow(
            row = binding.rowAboutProductPage,
            labelView = binding.tvAboutProductPageLabel,
            urlView = binding.tvAboutProductPage,
            labelRes = R.string.sysinfo_about_product_page,
            url = productSiteUrl,
            activity = activity,
        )
        bindResourceRow(
            row = binding.rowAboutHelp,
            labelView = binding.tvAboutHelpLabel,
            urlView = binding.tvAboutHelp,
            labelRes = R.string.sysinfo_about_help,
            url = helpUrl,
            activity = activity,
        )
        bindResourceRow(
            row = binding.rowAboutPrivacy,
            labelView = binding.tvAboutPrivacyLabel,
            urlView = binding.tvAboutPrivacy,
            labelRes = R.string.sysinfo_about_privacy,
            url = privacyUrl,
            activity = activity,
        )
        bindResourceRow(
            row = binding.rowAboutLicense,
            labelView = binding.tvAboutLicenseLabel,
            urlView = binding.tvAboutLicense,
            labelRes = R.string.sysinfo_about_license,
            url = AboutLinks.LICENSE_URL,
            activity = activity,
        )
        bindResourceRow(
            row = binding.rowAboutSource,
            labelView = binding.tvAboutSourceLabel,
            urlView = binding.tvAboutSource,
            labelRes = R.string.sysinfo_about_source,
            url = AboutLinks.SOURCE_URL,
            activity = activity,
        )

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.sysinfo_action_about)
            .setView(binding.root)
            .setNeutralButton(R.string.help) { _, _ ->
                HelpLauncher.open(activity, HelpSurfaces.SYSTEM_INFO)
            }
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun bindResourceRow(
        row: View,
        labelView: TextView,
        urlView: TextView,
        @StringRes labelRes: Int,
        url: String,
        activity: AppCompatActivity,
    ) {
        val displayUrl = AboutLinks.formatDisplayUrl(url)
        labelView.text = extractRowLabel(activity.getString(labelRes, ""))
        urlView.text = AboutLinks.wrappableUrl(displayUrl)
        urlView.contentDescription = displayUrl
        row.setOnClickListener { openInBrowser(activity, url) }
    }

    private fun extractRowLabel(formattedEmpty: String): String =
        formattedEmpty.trim().trimEnd(':', '\uFF1A').trim()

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
