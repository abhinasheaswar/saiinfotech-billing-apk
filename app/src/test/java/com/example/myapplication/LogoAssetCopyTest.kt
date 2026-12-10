package com.example.myapplication

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LogoAssetCopyTest {
    @Test
    fun verifySaiInfotechLauncherAssetsExist() {
        val resDir = File("src/main/res")
        assertTrue(File(resDir, "drawable-nodpi/sai_infotech_logo.webp").exists())
        val buckets = listOf("mipmap-mdpi", "mipmap-hdpi", "mipmap-xhdpi", "mipmap-xxhdpi", "mipmap-xxxhdpi")
        for (bucket in buckets) {
            assertTrue(File(resDir, "$bucket/ic_launcher.webp").exists())
            assertTrue(File(resDir, "$bucket/ic_launcher_round.webp").exists())
        }
    }
}
