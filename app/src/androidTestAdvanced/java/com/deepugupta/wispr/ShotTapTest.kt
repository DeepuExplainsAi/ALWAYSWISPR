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

/** The keyboard must keep typing after a screenshot is tapped, from the strip or the Clipboard page. */
@RunWith(AndroidJUnit4::class)
class ShotTapTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val pkg = inst.targetContext.packageName

    private fun sh(cmd: String) = device.executeShellCommand(cmd)
    private fun shot(name: String) = sh("screencap -p /sdcard/Download/tap-$name.png")
    private fun see(what: BySelector) = device.wait(Until.findObject(what), 15_000)
        .also { if (it == null) shot("missing"); assertNotNull("$what not on screen", it) }!!
    private fun box() = see(By.clazz("android.widget.EditText"))

    private fun stillTypes(step: String) {
        Thread.sleep(6000) // any message in the strip has left by now
        shot(step)
        box().text = ""
        Thread.sleep(800)
        for (k in listOf("h", "i")) { see(By.text(java.util.regex.Pattern.compile("(?i)$k"))).click(); Thread.sleep(300) }
        Thread.sleep(800)
        shot("$step-typed")
        assertEquals("keys dead after $step", "hi", box().text.lowercase())
        box().text = "" // with words typed the menu key turns into "Show tools"
        Thread.sleep(800)
        see(By.desc("Keyboard menu")).click()
        see(By.text("Clipboard"))
        see(By.desc("Keyboard menu")).click()
    }

    @Test
    fun screenshotTapLeavesKeysWorking() {
        val ime = "$pkg/.WisprImeService"
        sh("pm grant $pkg android.permission.RECORD_AUDIO")
        sh("pm grant $pkg ${Screenshots.PERMISSION}")
        sh("settings put secure show_ime_with_hard_keyboard 1")
        for (i in 1..10) {
            sh("ime enable $ime"); sh("ime set $ime")
            if (sh("settings get secure default_input_method").trim().startsWith("$pkg/")) break
            Thread.sleep(1000)
        }
        sh("am start -W -f 0x10008000 -n $pkg/com.deepugupta.wispr.TypeActivity")
        box().click()
        see(By.text("English"))
        Thread.sleep(2000)
        repeat(15) {
            sh("am start -W -f 0x10008000 -n $pkg/com.deepugupta.wispr.TypeActivity")
            box().click()
            see(By.text("English"))
        }
        val pid = sh("pidof $pkg").trim()
        val watchers = sh("dumpsys content").lines().filter { "images" in it && "pid=$pid " in it }
        android.util.Log.e("Wispr", "WATCHERS ${watchers.size}")
        assertEquals("one screenshot watcher after 15 openings", 1, watchers.size)
        sh("mkdir -p /sdcard/Pictures/Screenshots")
        sh("screencap -p /sdcard/Pictures/Screenshots/Screenshot_tap.png")
        see(By.text("Screenshot")).click()
        stillTypes("strip")
        see(By.desc("Keyboard menu")).click()
        see(By.text("Clipboard")).click()
        see(By.text("Copied picture"))
        Thread.sleep(2000)
        shot("clip-page")
        see(By.text("Copied picture")).click()
        stillTypes("clipboard-page")
        // leave the app with the keyboard open and come back
        repeat(5) { i ->
            device.pressHome()
            Thread.sleep(700)
            sh("am start -W -n $pkg/com.deepugupta.wispr.TypeActivity")
            box().click()
            stillTypes("switch-$i")
        }
    }
}
