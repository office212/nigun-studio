package studio.nigun

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the installed app may do, from the merged manifest (the app's own and every library's): the About screen says
 * "The app does not even have the Internet permission". A library can bring a permission in without a word, as
 * MediaPipe's hand tracker did: until v0.1.45 the app had both of these.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PermissionsTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun noInternetWhateverTheLibrariesAskFor() {
        val all = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
        assertTrue("the manifest was read: $all", "android.permission.CAMERA" in all)
        assertEquals("network permissions", emptyList<String>(), all.filter { it.endsWith(".INTERNET") || it.endsWith("_NETWORK_STATE") || it.endsWith("_WIFI_STATE") })
    }

    @Test fun androidDoesNotCopyTheSongsToTheCloud() {
        assertEquals("allowBackup", 0, app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }
}
