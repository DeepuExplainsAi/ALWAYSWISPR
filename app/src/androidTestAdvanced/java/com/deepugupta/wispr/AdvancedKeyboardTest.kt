And I also want you to trigger the code Revit and patch all advanced keyboard. I do not want any accessibility feature. You cannot use any accessibility mode, because if accessibility is enabled, Google is not allowed to enter, the app shows as harmful, and Google Pay is blocked on my phone.
What is accessibility? Accessibility on Android is not allowed. Only the keyboard feature is allowed as the recommended one. You can see my repository. It contains two types of APK. The first one is without accessibility and the second one is with accessibility. I want without accessibility, not with. But the advanced keyboard and testing has to be done by you.
i answwer beforee
val device = UiDevice.getInstance(inst)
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
            see(By.text("space"))
            Thread.sleep(2000) // the word list loads in the background
            shot("1-letters")
            // a new sentence starts with a capital, and a slip is put right on space
            key("T"); key("e"); key("h"); key("space")
            typed("The ")
            // one Delete brings back what was really typed
            key("Delete")
            typed("Teh ")
            key("?123"); shot("2-symbols"); key("5"); key("ABC")
            typed("Teh 5")
            see(By.desc("Keyboard menu")).click()
            see(By.text("Cursor pad")); shot("3-menu")
            key("हिंदी"); key("क"); shot("4-hindi")
            typed("Teh 5क")
            key("EN")
            see(By.desc("Keyboard menu")).click()
            key("Clipboard")
            Thread.sleep(2500); shot("5-clipboard")
        } finally {
            Store.get(inst.targetContext).put("kbHindi", false)
            sh("ime reset")
        }
    }
}
