package be.veelvoer.slope

import be.veelvoer.slope.data.Updater
import org.junit.Assert.*
import org.junit.Test

class UpdaterTest {
    @Test fun versionCompare() {
        assertTrue(Updater.isNewer("v0.1.2", "0.1.1")); assertTrue(Updater.isNewer("v0.2.0", "0.1.9")); assertTrue(Updater.isNewer("1.0", "0.9.9"))
        assertFalse(Updater.isNewer("v0.1.1", "0.1.1")); assertFalse(Updater.isNewer("v0.1.0", "0.1.1"))
    }
    @Test fun parseRelease() {
        val j = """{"tag_name":"v0.3.0","html_url":"https://x/r","body":"n","assets":[{"name":"a.apk","browser_download_url":"https://x/a.apk"}]}"""
        val u = Updater.parse(j, "0.1.1")!!
        assertEquals("0.3.0", u.version); assertEquals("https://x/a.apk", u.apkUrl)
        assertNull(Updater.parse(j, "0.3.0"))
    }
}
