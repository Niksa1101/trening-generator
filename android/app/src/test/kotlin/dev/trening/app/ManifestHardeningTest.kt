package dev.trening.app

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/**
 * Spojeni (debug) manifest i pravila izvoza (TECH 6.5). Release manifest dodatno proveravaju
 * `:app:checkNoInternet` i `:app:checkManifestHardening` (exported komponente).
 */
@RunWith(RobolectricTestRunner::class)
class ManifestHardeningTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun backupJeIskljucen() {
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test
    fun nemaMreznihDozvola() {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toSet()
        assertFalse(Manifest.permission.INTERNET in requested)
        assertFalse(Manifest.permission.ACCESS_NETWORK_STATE in requested)
    }

    @Test
    fun pravilaIzvozaIskljucujuOblakIPrenosNaUredjaj() {
        val excluded = mutableMapOf<String, MutableSet<String>>()
        val included = mutableListOf<String>()
        var section: String? = null
        val parser = context.resources.getXml(R.xml.data_extraction_rules)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name) {
                "cloud-backup", "device-transfer" -> section = parser.name
                "exclude" ->
                    excluded.getOrPut(section.orEmpty()) { mutableSetOf() } +=
                        parser.getAttributeValue(null, "domain")
                "include" -> included += parser.getAttributeValue(null, "domain")
            }
        }
        // device_* domeni (zaštićena memorija, API 34+) su zasebni od običnih (domain root/file/...)
        val all =
            setOf(
                "root",
                "file",
                "database",
                "sharedpref",
                "external",
                "device_root",
                "device_file",
                "device_database",
                "device_sharedpref",
            )
        assertEquals(mapOf("cloud-backup" to all, "device-transfer" to all), excluded)
        assertEquals(emptyList<String>(), included)
    }
}
