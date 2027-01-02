package com.deepugupta.wispr

import android.app.UiAutomation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Test
import org.junit.runner.RunWith

/** One picture per Android app for the README. */
@RunWith(AndroidJUnit4::class)
class ReadmeShotsTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    // the orb is an accessibility service: UiAutomation would switch it off otherwise
    private val device = run { Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES; UiDevice.getInstance(inst) }
    private val pkg = inst.targetContext.packageName
    private fun sh(cmd: String) = device.executeShellCommand(cmd)
    private fun shot(name: String, wait: Long = 2500) { Thread.sleep(wait); sh("screencap -p /sdcard/Download/$name.png") }
    private fun box() {
        sh("am start -W -f 0x10008000 -n $pkg/com.deepugupta.wispr.TypeActivity")
        checkNotNull(device.wait(Until.findObject(By.clazz("android.widget.EditText")), 15_000)).click()
        Thread.sleep(3000)
    }

    @Test
    fun readme() {
        listOf("RECORD_AUDIO", "POST_NOTIFICATIONS").forEach { sh("pm grant $pkg android.permission.$it") }
        sh("settings put secure show_ime_with_hard_keyboard 1")
        val st = Store.get(inst.targetContext)
        st.apiKey = "gsk_pictures_only"
        if (BuildConfig.ORB) {
            st.put("bubble", true)
            sh("settings put secure enabled_accessibility_services $pkg/com.deepugupta.wispr.BubbleService")
            sh("settings put secure accessibility_enabled 1")
            Thread.sleep(3000)
            box()
            val orb = device.wait(Until.findObject(By.desc(java.util.regex.Pattern.compile("Start Always Wispr.*"))), 20_000)
            shot("orb")
            val c = checkNotNull(orb) { "no orb" }.visibleCenter
            device.swipe(c.x, c.y, c.x, c.y, 200) // hold: opens the mini window
            shot("orb-panel", 4000)
            return
        }
        val ime = "$pkg/.WisprImeService"
        for (i in 1..10) {
            sh("ime enable $ime"); sh("ime set $ime")
            if (sh("settings get secure default_input_method").trim().startsWith("$pkg/")) break
            Thread.sleep(1000)
        }
        box()
        if (BuildConfig.ADVANCED) {
            shot("advanced")
            checkNotNull(device.wait(Until.findObject(By.desc("Keyboard menu")), 10_000)).click()
            shot("advanced-menu")
        } else shot("voice")
    }
}
