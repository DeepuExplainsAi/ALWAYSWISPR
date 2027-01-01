package com.deepugupta.wispr

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Test
import org.junit.runner.RunWith

/** Pictures of every keyboard section for the owner; run by screens.yml, needs no Groq calls. */
@RunWith(AndroidJUnit4::class)
class KeyboardShotsTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val pkg = inst.targetContext.packageName

    private fun sh(cmd: String) = device.executeShellCommand(cmd)
    private fun shot(name: String, wait: Long = 1200) {
        Thread.sleep(wait)
        sh("screencap -p /sdcard/Download/$name.png")
    }
    private fun tap(what: BySelector) {
        checkNotNull(device.wait(Until.findObject(what), 10_000)) { "$what not on screen" }.click()
        Thread.sleep(500)
    }
    private fun key(label: String) = tap(By.text(label))
    private fun open() {
        sh("am start -W -f 0x10008000 -n $pkg/com.deepugupta.wispr.TypeActivity")
        tap(By.clazz("android.widget.EditText"))
        device.wait(Until.hasObject(By.desc("Keyboard menu")), 10_000)
        Thread.sleep(1500)
    }
    /** One section; a failure leaves a picture and does not stop the others. */
    private fun section(name: String, steps: () -> Unit) {
        runCatching { open(); steps() }.onFailure { shot("failed-$name", 0) }
    }
    private fun menu(item: String) { tap(By.desc("Keyboard menu")); key(item) }

    @Test
    fun everySection() {
        val ime = "$pkg/.WisprImeService"
        sh("pm grant $pkg android.permission.RECORD_AUDIO")
        sh("settings put secure show_ime_with_hard_keyboard 1")
        Store.get(inst.targetContext).apiKey = "gsk_pictures_only"
        for (i in 1..10) {
            sh("ime enable $ime"); sh("ime set $ime")
            if (sh("settings get secure default_input_method").trim().startsWith("$pkg/")) break
            Thread.sleep(1000)
        }
        try {
            section("news") {
                sh("am start -W -f 0x10008000 -n $pkg/com.deepugupta.wispr.MainActivity"); shot("news-0", 5000)
                repeat(4) { i -> device.swipe(160, 540, 160, 220, 40); shot("news-${i + 1}") }
            }
            section("off") {
                shot("off-1-letters", 2500)
                menu("ASR"); shot("asr-on"); key("ASR"); key("ABC")
                key("?123"); shot("off-2-symbols"); key("1234"); shot("off-2-numpad"); key("ABC")
                key("🌐"); for (c in "naam") tap(By.text(java.util.regex.Pattern.compile("(?i)$c"))); shot("off-3-hindi"); key("abc → हिन्दी"); key("🌐")
            }
            section("glide") {
                fun at(c: Char) = checkNotNull(device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("(?i)$c"))), 5000)).visibleCenter
                val typed = StringBuilder()
                for (word in listOf("hello", "kaise", "what", "good", "nahi")) {
                    checkNotNull(device.findObject(By.clazz("android.widget.EditText"))).text = ""
                    Thread.sleep(600)
                    device.swipe(word.map { at(it) }.toTypedArray(), 12)
                    Thread.sleep(900)
                    typed.append(word).append("=").append(device.findObject(By.clazz("android.widget.EditText")).text).append("; ")
                }
                shot("glide")
                android.util.Log.e("Wispr", "GLIDE $typed")
                sh("log -p e -t Wispr GLIDE_DONE")
                java.io.File(inst.targetContext.getExternalFilesDir(null), "glide.txt").writeText(typed.toString())
                checkNotNull(device.findObject(By.clazz("android.widget.EditText"))).text = typed.toString()
                shot("glide-results")
            }
            section("undo") {
                open()
                val box = { checkNotNull(device.findObject(By.clazz("android.widget.EditText"))) }
                box().text = ""
                for (c in "hi") tap(By.text(java.util.regex.Pattern.compile("(?i)$c")))
                val typed = box().text
                tap(By.desc("Show tools")); tap(By.desc("Undo")); val undone = box().text; shot("undo")
                tap(By.desc("Redo")); val redone = box().text; shot("redo")
                box().text = "typed=$typed undone=$undone redone=$redone"; shot("undo-result")
                box().text = ""
            }
            section("next-word") {
                open()
                val box = { checkNotNull(device.findObject(By.clazz("android.widget.EditText"))) }
                box().text = ""
                repeat(2) { for (c in "kya kar ") if (c == ' ') tap(By.text("English")) else tap(By.text(java.util.regex.Pattern.compile("(?i)$c"))) }
                for (c in "kya") tap(By.text(java.util.regex.Pattern.compile("(?i)$c")))
                tap(By.text("English")); shot("next-word")
                box().text = ""
            }
            section("ask-ai") {
                tap(By.desc("Ask AI")); shot("ask-ai-keys")
                for (c in "hi") tap(By.text(java.util.regex.Pattern.compile("(?i)$c")))
                tap(By.text("⏎")); shot("ask-ai-opening", 150); shot("ask-ai-chat", 5000)
            }
            section("ai-setup") {
                sh("am start -W -f 0x10008000 -n $pkg/com.deepugupta.wispr.MainActivity --es ask ai"); shot("ai-setup", 5000)
            }
            section("mode") {
                repeat(3) { i -> tap(By.descStartsWith("Mode:")); shot("mode-$i", 100) }
                for (c in "hel") tap(By.text(java.util.regex.Pattern.compile("(?i)$c"))); shot("mode-typing")
            }
            section("offer") {
                inst.runOnMainSync {
                    inst.targetContext.getSystemService(android.content.ClipboardManager::class.java)
                        .setPrimaryClip(android.content.ClipData.newPlainText("t", "aur hand off ko update karte rehna"))
                }
                open(); shot("clip-offer")
            }
            section("shot-offer") {
                sh("pm grant $pkg ${Screenshots.PERMISSION}")
                sh("mkdir -p /sdcard/Pictures/Screenshots")
                open()
                sh("screencap -p /sdcard/Pictures/Screenshots/Screenshot_test.png")
                shot("screenshot-offer", 5000)
            }
            section("menu") { tap(By.desc("Keyboard menu")); shot("menu") }
            section("cursor") { menu("Cursor pad"); shot("cursor-pad") }
            section("languages") { menu("Languages"); shot("languages") }
            section("emoji") {
                menu("Emoji"); shot("emoji-opening", 150); shot("emoji", 8000)
                device.swipe(160, 560, 160, 440, 30); shot("emoji-scrolled")
                device.swipe(160, 440, 160, 600, 30); shot("emoji-back")
                // the panel is a WebView: tap its bottom bar by position
                fun bar(x: Float) { device.click((device.displayWidth * x).toInt(), (device.displayHeight * 0.935f).toInt()) }
                bar(.575f); shot("stickers", 7000)
                bar(.42f); shot("gif", 7000)
                repeat(3) { i -> device.swipe(160, 540, 160, 440, 30); shot("gif-scroll$i", 3000) }
                repeat(3) { device.swipe(160, 430, 160, 620, 8) }; Thread.sleep(1500)
                bar(.73f); shot("text-faces")
                bar(.42f); Thread.sleep(5000)
                device.click((device.displayWidth * .11f).toInt(), (device.displayHeight * .572f).toInt())
                shot("gif-search")
                for (c in "cat") tap(By.text(java.util.regex.Pattern.compile("(?i)$c")))
                shot("gif-search-typed")
                tap(By.text("⏎"))
                shot("gif-search-results", 7000)
            }
            section("theme") {
                // a stand-in photo, as the emulator has none to pick
                val bmp = android.graphics.Bitmap.createBitmap(640, 480, android.graphics.Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(bmp).apply { drawColor(android.graphics.Color.rgb(150, 120, 90)); val p = android.graphics.Paint().apply { color = android.graphics.Color.WHITE }; for (x in 0 until 640 step 80) drawRect(x.toFloat(), 0f, x + 40f, 480f, p) }
                com.deepugupta.wispr.kb.Themes.photo(inst.targetContext).outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
                val file = java.io.File(inst.targetContext.filesDir, "kbphoto.jpg")
                inst.targetContext.startActivity(android.content.Intent(inst.targetContext, ThemeActivity::class.java)
                    .setData(android.net.Uri.fromFile(file)).addFlags(0x10008000))
                shot("theme-crop", 3000)
                tap(By.text("Next")); shot("theme-crop-brightness")
                tap(By.text("Done")); shot("theme-crop-sheet")
                tap(By.text("Key borders")); shot("theme-borders-off")
                tap(By.text("Cancel"))
                open(); menu("Theme"); shot("theme-list", 3000)
                tap(By.desc("photo")); shot("theme-sheet")
                tap(By.desc("Edit")); shot("theme-brightness")
                tap(By.text("Done"))
                // blur at its strongest, then kept
                device.findObject(By.desc("Blur")).swipe(androidx.test.uiautomator.Direction.RIGHT, 1f)
                shot("theme-blur")
                tap(By.text("Apply"))
                open(); shot("theme-applied", 2000)
                tap(By.desc("Keyboard menu")); shot("theme-menu")
                Store.get(inst.targetContext).put("kbTheme", "")
            }
            section("clipboard") { menu("Clipboard"); shot("clipboard", 3000) }
            section("aiedit") { menu("AI edit"); shot("ai-edit", 3000) }
            section("aimenu") { menu("AI menu"); shot("ai-menu", 3000) }
            // last: the mic stays on and would hide the toolbar from later sections
            section("on") {
                tap(By.desc("Start Always Wispr dictation"))
                shot("on-1-letters")
                key("?123"); shot("on-2-symbols"); key("ABC")
                key("🌐"); shot("on-3-hindi"); key("🌐")
            }
        } finally {
            Store.get(inst.targetContext).apiKey = ""
            Store.get(inst.targetContext).put("kbLang", "en")
            sh("ime reset")
        }
    }
}
