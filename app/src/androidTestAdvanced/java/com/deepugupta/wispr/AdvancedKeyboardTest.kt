package com.deepugupta.wispr

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Real taps on the Advanced keyboard: what reaches the app's text box is what a person would get. */
@RunWith(AndroidJUnit4::class)
class AdvancedKeyboardTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val pkg = inst.targetContext.packageName

    private fun sh(cmd: String) = device.executeShellCommand(cmd)
    private fun shot(name: String) = sh("screencap -p /sdcard/Download/adv-${android.os.Build.VERSION.SDK_INT}-$name.png")
    private fun see(what: BySelector) = device.wait(Until.findObject(what), 15_000).also { if (it == null) shot("missing"); assertNotNull("$what not on screen", it) }!!
    private fun key(label: String) { see(By.text(label)).click(); Thread.sleep(120) }
    private fun box() = see(By.clazz("android.widget.EditText"))

    private fun typed(expected: String) {
        device.wait(Until.hasObject(By.text(expected)), 5_000)
        assertEquals(expected, box().text)
    }

    @Test
    fun typesCorrectsAndSwitchesLayouts() {
        val ime = "$pkg/.WisprImeService"
        sh("pm grant $pkg android.permission.RECORD_AUDIO")
        sh("settings put secure show_ime_with_hard_keyboard 1")
        for (i in 1..10) {
            sh("ime enable $ime"); sh("ime set $ime")
            if (sh("settings get secure default_input_method").trim().startsWith("$pkg/")) break
            Thread.sleep(1000)
        }
        try {
            sh("am start -W -f 0x10008000 -n $pkg/com.deepugupta.wispr.TypeActivity")
            box().click()
            see(By.text("English"))
            Thread.sleep(2000) // the word list loads in the background
            shot("1-letters")
            // Undo must still be there for a second tap, not covered by suggestions
            key("T"); key("h")
            see(By.desc("Show tools")).click()
            see(By.desc("Undo")).click(); Thread.sleep(800)
            see(By.desc("Undo"))
            box().text = ""
            Thread.sleep(800)
            // a new sentence starts with a capital, and a slip is put right on space
            key("T"); key("e"); key("h"); key("English")
            typed("The ")
            // one Delete brings back what was really typed
            key("Delete")
            typed("Teh ")
            key("?123"); shot("2-symbols"); key("5"); key("ABC")
            typed("Teh 5")
            see(By.desc("Keyboard menu")).click()
            see(By.text("Cursor pad")); shot("3-menu")
            key("Languages"); shot("4-languages"); see(By.textStartsWith("Done")).click()
            key("🌐") // Hindi typed in English letters
            for (c in "naam") key(c.toString())
            key("abc → हिन्दी"); shot("4-hindi")
            typed("Teh 5नाम ")
            key("🌐")
            see(By.desc("Keyboard menu")).click()
            key("Clipboard")
            Thread.sleep(2500); shot("5-clipboard")
        } finally {
            Store.get(inst.targetContext).put("kbLang", "en")
            sh("ime reset")
        }
    }
}
