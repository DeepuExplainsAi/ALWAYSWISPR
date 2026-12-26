package com.deepugupta.wispr

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The real keyboard on a real Android: it must still work after leaving for other apps and coming back. */
@RunWith(AndroidJUnit4::class)
class KeyboardSwitchTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val pkg = inst.targetContext.packageName

    private fun sh(cmd: String) = device.executeShellCommand(cmd)
    private fun shot(name: String) = sh("screencap -p /sdcard/Download/kb-${android.os.Build.VERSION.SDK_INT}-$name.png")
    private fun see(what: BySelector, step: String) = device.wait(Until.findObject(what), 15_000).also { shot(step); if (it == null) assertTrue("$step: $what not on screen. ${state()}", false) }!!
    private fun state(): String {
        val xml = java.io.ByteArrayOutputStream().also { device.dumpWindowHierarchy(it) }.toString()
        val seen = Regex("(?:text|content-desc|package)=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.distinct().joinToString("|")
        val ime = sh("dumpsys input_method").lines().filter { l -> listOf("mCurMethodId", "mInputShown", "mShowRequested", "mIsInputViewShown", "mSystemReady").any { it in l } }.joinToString(" ") { it.trim() }
        return "SEEN[$seen] IME[$ime]"
    }

    private fun openBox() { sh("am start -W -n $pkg/com.deepugupta.wispr.TypeActivity"); see(By.clazz("android.widget.EditText"), "box").click() }
    private fun keys(step: String) = see(By.text("space"), step)

    @Test
    fun survivesAppSwitching() {
        val ime = "$pkg/.WisprImeService"
        sh("settings put secure show_ime_with_hard_keyboard 1")
        // a just-installed app's keyboard takes a moment to be listed
        var said = ""
        for (i in 1..10) {
            said = sh("ime enable $ime") + sh("ime set $ime")
            if (sh("settings get secure default_input_method").trim().startsWith("$pkg/")) break
            Thread.sleep(1000)
        }
        val now = sh("settings get secure default_input_method").trim()
        assertTrue("keyboard not selected: $said now=$now all=${sh("ime list -a -s")}", now.startsWith("$pkg/"))
        try {
            openBox(); keys("1-open").click()
            // leave an error on the keyboard (no key saved), come back: it must be gone
            Store.get(inst.targetContext).apiKey = ""
            see(By.desc("Start Wispr dictation"), "1-orb").click()
            Thread.sleep(2000)
            device.pressHome()
            openBox(); keys("1-again").click()
            see(By.text("Tap the orb and speak"), "1-fresh")
            for ((i, button) in listOf("Emoji", "Edit text", "All features", "Clipboard").withIndex()) {
                see(By.desc(button), "2$i-key").click()
                Thread.sleep(2500)
                shot("2$i-panel")
                // leave with the mini window open, come back
                device.pressHome()
                sh("am start -W -a android.settings.SETTINGS")
                Thread.sleep(1500)
                openBox(); keys("3$i-back").click()
            }
            see(By.text("Write"), "4-mode").click()
            see(By.desc("Dark or light keyboard"), "5-theme").click()
            keys("6-themed")
            device.sleep(); Thread.sleep(2000); device.wakeUp(); sh("wm dismiss-keyguard")
            openBox(); keys("7-after-screen-off")
        } finally {
            sh("ime reset")
        }
    }
}
