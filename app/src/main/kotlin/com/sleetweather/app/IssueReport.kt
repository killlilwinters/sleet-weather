package com.sleetweather.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

/** Where reports go. Public: anybody who writes one sees it, and so does Google Play. */
internal const val ISSUE_ADDRESS = "makswinters@outlook.com"

/**
 * The email that a report of a problem starts from. Its subject is the same in every language and in
 * brackets, so that all reports stand out in the inbox and can be sorted by one rule. [details] is
 * all the app adds about the phone, and the writer sees it and may delete it.
 */
internal class IssueMail(val address: String, val subject: String, val body: String) {
    /** Every mail app reads the subject and the text from here; what is not a letter or digit is escaped. */
    fun uri(encode: (String) -> String): String =
        "mailto:$address?subject=${encode(subject)}&body=${encode(body)}"
}

internal fun issueMail(strings: AppStrings, details: String): IssueMail {
    val app = strings.get(R.string.widget_app_name)
    return IssueMail(ISSUE_ADDRESS, "[$app User Issue Report]", strings.get(R.string.issue_mail_body, details))
}

/** The versions and the model: names that are the same in every language. */
internal fun issueDetails(app: String, version: String, android: String, maker: String, model: String): String {
    // Many makers write their name into the model as well
    val phone = if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
    return "$app $version\nAndroid $android\n$phone"
}

internal fun Context.issueMail(): IssueMail {
    val strings = ContextStrings(this)
    val details = issueDetails(
        app = strings.get(R.string.widget_app_name),
        version = BuildConfig.VERSION_NAME,
        android = Build.VERSION.RELEASE,
        maker = Build.MANUFACTURER,
        model = Build.MODEL
    )
    return issueMail(strings, details)
}

/** Opens the mail app with the report begun. False if the phone has none. */
internal fun Context.writeIssueMail(): Boolean = try {
    // SENDTO with mailto: is answered by mail apps only, not by whatever can share a text
    startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse(issueMail().uri(Uri::encode))))
    true
} catch (e: ActivityNotFoundException) {
    false
}
