package com.formulae.chef.feature.feedback

import java.net.URLEncoder

/** The public contact address, also in the Play listing and the privacy policy. */
internal const val FEEDBACK_ADDRESS = "humlekottekonsult@gmail.com"

/** A `mailto:` link to a new feedback message. The user writes the rest and sends it. */
internal fun buildFeedbackMailto(appVersion: String, androidVersion: String): String {
    val subject = "Chef feedback ($appVersion)"
    val body = "\n\n\n---\nApp version: $appVersion\nAndroid version: $androidVersion"
    return "mailto:$FEEDBACK_ADDRESS?subject=${encode(subject)}&body=${encode(body)}"
}

// URLEncoder is for forms, where a space is "+". Email apps would show the plus signs.
private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
