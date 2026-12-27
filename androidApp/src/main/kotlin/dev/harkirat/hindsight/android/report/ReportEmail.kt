package dev.harkirat.hindsight.android.report

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import dev.harkirat.hindsight.android.R

/**
 * Hands reports to the user's email app. Hindsight has no internet permission, so it cannot send
 * them itself; the user sees the whole email before it goes.
 */
object ReportEmail {
    /** A "mailto:" intent, so only email apps are offered. */
    fun intent(address: String, report: AnswerReport): Intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
        .putExtra(Intent.EXTRA_SUBJECT, report.subject)
        .putExtra(Intent.EXTRA_TEXT, report.body)

    /** Opens the email app with [report] filled in. Returns false when there is no email app. */
    fun open(context: Context, report: AnswerReport): Boolean = try {
        context.startActivity(intent(context.getString(R.string.report_email), report))
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("Hindsight", "No email app to send an answer report", e)
        false
    }

    /** For example "1.0.0 (4)": the build number tells store uploads of one version apart. */
    fun appVersion(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        return "${info.versionName} ($code)"
    }
}
