package com.formulae.chef

import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Chef has no ads: libraries must not bring the advertising ID back into the merged manifest. */
class AdvertisingIdTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun appDoesNotRequestAdvertisingPermissions() {
        val requested = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toList()

        assertEquals(
            emptyList<String>(),
            requested.filter { it.endsWith(".AD_ID") || it.contains("ACCESS_ADSERVICES") }
        )
    }

    @Test
    fun analyticsDoesNotCollectTheAdvertisingId() {
        val metaData = context.packageManager
            .getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
            .metaData

        assertTrue(metaData.containsKey(ADID_COLLECTION_KEY))
        assertFalse(metaData.getBoolean(ADID_COLLECTION_KEY, true))
    }

    private companion object {
        const val ADID_COLLECTION_KEY = "google_analytics_adid_collection_enabled"
    }
}
