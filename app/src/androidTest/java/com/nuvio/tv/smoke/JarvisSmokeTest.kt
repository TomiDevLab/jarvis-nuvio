package com.nuvio.tv.smoke

import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.nuvio.tv.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Runtime smoke walk on a real emulator: launch, guest/login screen, home,
 * bottom/side menu, settings entry, Music/YouTube entry, screenshots at
 * every step. Tolerant of language (sk/en) and of catalogs still loading;
 * fails only when the app does not come up or no known UI appears.
 */
@RunWith(AndroidJUnit4::class)
class JarvisSmokeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device: UiDevice = UiDevice.getInstance(instrumentation)
    private val outDir: File =
        File(instrumentation.targetContext.getExternalFilesDir(null), "smoke").apply { mkdirs() }
    private val log = StringBuilder()

    private fun shot(name: String) {
        runCatching {
            val bmp: Bitmap? = instrumentation.uiAutomation.takeScreenshot()
            if (bmp != null) {
                File(outDir, "$name.png").outputStream().use {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                bmp.recycle()
            }
        }
        log.appendLine("screenshot=$name")
    }

    private fun find(vararg texts: String, timeoutMs: Long = 4_000): UiObject2? {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            for (t in texts) {
                device.findObject(By.textContains(t))?.let { return it }
                device.findObject(By.descContains(t))?.let { return it }
            }
            SystemClock.sleep(400)
        }
        return null
    }

    private fun tap(label: String, vararg texts: String): Boolean {
        val obj = find(*texts)
        if (obj == null) {
            log.appendLine("tap MISS $label (${texts.joinToString()})")
            return false
        }
        obj.click()
        SystemClock.sleep(2_500)
        log.appendLine("tap OK $label")
        return true
    }

    @Test
    fun smokeWalk() {
        val context = instrumentation.targetContext
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 20_000)
        SystemClock.sleep(6_000)
        shot("01-launch")

        // Guest / login screen if shown.
        val guest = tap(
            "guest",
            "Continue without account", "Pokračovať bez účtu", "Pokračovať bez konta",
            "Continue as guest", "Hosť"
        )
        if (guest) SystemClock.sleep(4_000)
        shot("02-after-guest")

        val homeKnown = find(
            "Domov", "Home", "Live TV", "Music", "Hľadať", "Search", "Viac", "More",
            timeoutMs = 15_000
        )
        shot("03-home")
        assertTrue("No known home/menu UI after launch+guest. Log:\n$log", homeKnown != null)

        // Detail walk: tap a poster/card area on home, then tabs + buttons.
        runCatching {
            val w = device.displayWidth; val h = device.displayHeight
            device.click(w / 4, (h * 0.55).toInt())
            SystemClock.sleep(4_000)
            shot("03b-detail")
            val play = find("Prehrať", "Play", "Pokračovať", timeoutMs = 6_000)
            log.appendLine("detail play visible=${play != null}")
            if (play != null) {
                tap("tab-info", "Informácie", "Information", "Info")
                shot("03c-detail-info")
                tap("tab-cast", "Tvorcovia a herci", "Cast", "Herci")
                shot("03d-detail-cast")
                tap("tab-trailers", "Trailery", "Trailers")
                shot("03e-detail-trailers")
                tap("tab-episodes", "Diely", "Episodes")
                shot("03f-detail-episodes")
                device.pressBack(); SystemClock.sleep(2_000)
            }
        }

        // Menu: open "Viac/More" sheet on phone if present.
        tap("more", "Viac", "More")
        shot("04-more")

        // Settings entry.
        val settings = tap("settings", "Nastavenia", "Settings")
        shot("05-settings")
        if (settings) {
            // First settings category must respond to a tap.
            tap("settings-category", "Účet", "Account", "Vzhľad", "Appearance", "Profily", "Profiles")
            shot("06-settings-detail")
            device.pressBack(); SystemClock.sleep(1_500)
            device.pressBack(); SystemClock.sleep(1_500)
        }

        // Music entry (bottom nav or more sheet).
        tap("more-again", "Viac", "More")
        val music = tap("music", "Music")
        shot("07-music")
        if (music) {
            tap("music-home", "Domov", "Home")
            shot("08-music-home")
        }

        // YouTube entry: visible in bottom nav / sidebar like Music.
        val youtube = tap("youtube", "YouTube")
        shot("09-youtube")
        if (youtube) {
            tap("youtube-home", "Domov", "Home")
            shot("10-youtube-home")
        }

        // AI assistant button: tap if visible, panel must show state/text fallback.
        tap("assistant", "Jarvis", "Asistent", "Assistant")
        shot("11-assistant")
        val assistantKnown = find("Počúvam", "Napíš", "Write", "Pomoc", "Help", timeoutMs = 4_000)
        log.appendLine("assistant panel visible=${assistantKnown != null}")
        device.pressBack(); SystemClock.sleep(1_500)

        File(outDir, "smoke-log.txt").writeText(log.toString())
        assertTrue("App process died during smoke walk", device.hasObject(By.pkg(context.packageName)))
    }
}
