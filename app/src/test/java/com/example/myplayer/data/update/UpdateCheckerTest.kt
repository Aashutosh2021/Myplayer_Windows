package com.example.myplayer.data.update

import android.content.Context
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun extractVersion_prefersTagThenNameThenAssetThenBody() {
        assertEquals("7.5", UpdateChecker.extractVersion("v7.5-vc76", "Release 7.4", "MyPlayer-7.3.msi", "notes 7.2"))
        assertEquals("7.5", UpdateChecker.extractVersion("latest", "MyPlayer v7.5 (76)", "MyPlayer-7.3.msi", "notes 7.2"))
        assertEquals("7.5", UpdateChecker.extractVersion("latest", "Hotfix", "MyPlayer-v7.5-b76.exe", "notes 7.2"))
        assertEquals("7.5", UpdateChecker.extractVersion("latest", "Hotfix", null, "Updated to v7.5"))
        assertEquals("custom", UpdateChecker.extractVersion("vcustom", "Hotfix", null, "no semver"))
    }

    @Test
    fun extractVersionCode_parsesSupportedFormatsAndIgnoresUnrelatedNumbersInNotes() {
        assertEquals(76, UpdateChecker.extractVersionCode("v7.5-vc76", "", null, ""))
        assertEquals(76, UpdateChecker.extractVersionCode("v7.5", "MyPlayer v7.5 (76)", null, ""))
        assertEquals(76, UpdateChecker.extractVersionCode("v7.5", "", "MyPlayer-v7.5-b76.exe", ""))
        assertEquals(76, UpdateChecker.extractVersionCode("v7.5", "", "MyPlayer-v7.5-vc76.msi", ""))
        assertEquals(76, UpdateChecker.extractVersionCode("v7.5", "MyPlayer v7.5", "MyPlayer-v7.5.msi", "Version Code: 76\n- fixes"))
        assertNull(UpdateChecker.extractVersionCode("v7.5", "MyPlayer v7.5", "MyPlayer-v7.5.msi", "Fixed 96 kHz audio"))
    }

    @Test
    fun isNewerRelease_handlesSemverAndSameVersionBuilds() {
        assertTrue(UpdateChecker.isNewerRelease("7.6", null, "7.5", 76))
        assertTrue(UpdateChecker.isNewerRelease("7.10", null, "7.9", 76))
        assertFalse(UpdateChecker.isNewerRelease("7.4", 99, "7.5", 76))
        assertTrue(UpdateChecker.isNewerRelease("7.5", 77, "7.5", 76))
        assertFalse(UpdateChecker.isNewerRelease("7.5", 76, "7.5", 76))
        assertFalse(UpdateChecker.isNewerRelease("7.5", 75, "7.5", 76))
        assertFalse(UpdateChecker.isNewerRelease("7.5", null, "7.5", 76))
    }

    @Test
    fun updateInfo_updateKeyIncludesVersionCodeWhenPresent() {
        val withCode = UpdateInfo(versionName = "v7.5", tagName = "v7.5-vc76", versionCode = 76)
        val withoutCode = UpdateInfo(versionName = "v7.6", tagName = "v7.6", versionCode = null)
        assertEquals("v7.5#76", withCode.updateKey)
        assertEquals("v7.6", withoutCode.updateKey)
    }

    @Test
    fun installerFileFor_disambiguatesSameVersionMsiAndExeWithBuildSuffix() {
        val manager = InAppUpdateManager(Context(), OkHttpClient())

        val msiUpdate = UpdateInfo(
            versionName = "v7.5",
            tagName = "v7.5",
            versionCode = 76,
            apkName = "MyPlayer-v7.5.msi"
        )
        assertEquals("MyPlayer-v7.5-b76.msi", manager.installerFileFor(msiUpdate).name)

        val exeUpdate = UpdateInfo(
            versionName = "v7.5",
            tagName = "v7.5",
            versionCode = 76,
            apkName = "MyPlayer-v7.5.exe"
        )
        assertEquals("MyPlayer-v7.5-b76.exe", manager.installerFileFor(exeUpdate).name)

        val alreadyTagged = UpdateInfo(
            versionName = "v7.5",
            tagName = "v7.5-vc76",
            versionCode = 76,
            apkName = "MyPlayer-v7.5-vc76.msi"
        )
        assertEquals("MyPlayer-v7.5-vc76.msi", manager.installerFileFor(alreadyTagged).name)
    }
}
