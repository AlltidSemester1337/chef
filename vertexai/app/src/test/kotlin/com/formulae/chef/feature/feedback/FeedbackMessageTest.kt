package com.formulae.chef.feature.feedback

import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FeedbackMessageTest {

    private val mailto = buildFeedbackMailto(appVersion = "4.6.0", androidVersion = "16")

    private fun field(name: String): String =
        URLDecoder.decode(mailto.substringAfter("$name=").substringBefore("&"), "UTF-8")

    @Test
    fun `is addressed to the contact address`() {
        assertEquals("mailto:$FEEDBACK_ADDRESS", mailto.substringBefore("?"))
    }

    @Test
    fun `subject and body carry the app and Android versions`() {
        assertEquals("Chef feedback (4.6.0)", field("subject"))
        assertEquals("\n\n\n---\nApp version: 4.6.0\nAndroid version: 16", field("body"))
    }

    @Test
    fun `spaces are not encoded as plus signs`() {
        assertFalse(mailto.contains('+'))
    }
}
