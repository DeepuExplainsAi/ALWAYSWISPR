/*
 * Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
 */
package com.deepugupta.wispr

import android.annotation.SuppressLint
import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast

/**
 * Floating orb over every app and keyboard. Uses only "Display over other apps":
 * no Accessibility. It cannot type into other apps, so the text is copied and you paste it.
 */
class OrbService : Service() {

    companion object {
        private const val ID = 45

        fun start(ctx: Context) {
            if (!Perms.overlay(ctx) || !Store.get(ctx).bool("bubble")) return
            runCatching { ctx.startForegroundService(Intent(ctx, OrbService::class.java)) }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, OrbService::class.java)) }
    }

    private enum class St { IDLE, REC, WORK }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private lateinit var recorder: Recorder
    private var view: BubbleView? = null
    private val lp = WindowManager.LayoutParams()
    private var st = St.IDLE
    private var down = BubbleView.Zone.ORB
    private var dx = 0f
    private var dy = 0f
    private var sx = 0
    private var sy = 0
    private var drag = false
    private var long = false
    private var rightSide = true
    private var shown = false
    private var probe: View? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        recorder = Recorder(applicationContext)
        Notif.ensure(this)
        fg(false)
        val sp = getSharedPreferences("bubble_pos", MODE_PRIVATE)
        rightSide = sp.getBoolean("right", true)
        lp.width = WindowManager.LayoutParams.WRAP_CONTENT
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        lp.format = PixelFormat.TRANSLUCENT
        side()
        lp.y = sp.getInt("y", resources.displayMetrics.heightPixels / 2)
        view = BubbleView(this).apply { setOnTouchListener(touch) }
        addProbe()
    }

    /** An invisible 1px window that only listens for the keyboard: the orb is shown while a keyboard is open. */
    private fun addProbe() {
        if (Build.VERSION.SDK_INT < 30) { setShown(true); return } // cannot tell on old Android: keep it visible
        val p = View(this)
        p.setOnApplyWindowInsetsListener { v, ins ->
            setShown(ins.isVisible(WindowInsets.Type.ime()))
            v.onApplyWindowInsets(ins)
        }
        val pl = WindowManager.LayoutParams(1, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSPARENT)
        pl.gravity = Gravity.TOP or Gravity.START
        if (runCatching { wm.addView(p, pl) }.isSuccess) probe = p else setShown(true)
    }

    private fun setShown(on: Boolean) {
        val v = view ?: return
        val want = on || st != St.IDLE
        if (want == shown) return
        if (want) { if (runCatching { wm.addView(v, lp) }.isSuccess) shown = true }
        else { runCatching { wm.removeView(v) }; shown = false }
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int = START_STICKY

    private fun dp(v: Float) = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun side() {
        lp.gravity = Gravity.TOP or (if (rightSide) Gravity.END else Gravity.START)
        lp.x = dp(6f)
    }

    private fun centre() {
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.x = 0
    }

    private fun relayout() { view?.let { runCatching { wm.updateViewLayout(it, lp) } } }

    private fun fg(mic: Boolean) {
        val n: Notification = if (mic) Notif.recording(this) else Notif.orb(this)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val t = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or (if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
                startForeground(ID, n, t)
            } else startForeground(ID, n)
        } catch (e: Throwable) { /* keeps running without the notification type */ }
    }

    private val longRun = Runnable {
        if (drag || st != St.IDLE) return@Runnable
        long = true
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @SuppressLint("ClickableViewAccessibility")
    private val touch = View.OnTouchListener { v, e ->
        val bv = v as BubbleView
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; drag = false; long = false
                down = bv.zoneAt(e.x)
                if (st == St.IDLE) h.postDelayed(longRun, 600)
            }
            MotionEvent.ACTION_MOVE -> {
                val mx = e.rawX - dx
                val my = e.rawY - dy
                if (!drag && st == St.IDLE && Math.hypot(mx.toDouble(), my.toDouble()) > dp(10f)) { drag = true; h.removeCallbacks(longRun) }
                if (drag) {
                    lp.x = if (rightSide) sx - mx.toInt() else sx + mx.toInt()
                    lp.y = sy + my.toInt()
                    relayout()
                }
            }
            MotionEvent.ACTION_UP -> {
                h.removeCallbacks(longRun)
                when {
                    long -> long = false
                    drag -> { drag = false; snap() }
                    else -> tap(down)
                }
            }
            MotionEvent.ACTION_CANCEL -> { h.removeCallbacks(longRun); drag = false }
        }
        true
    }

    private fun snap() {
        val w = view?.width ?: 0
        val sw = resources.displayMetrics.widthPixels
        val left = if (rightSide) sw - lp.x - w else lp.x
        rightSide = left + w / 2 > sw / 2
        side()
        getSharedPreferences("bubble_pos", MODE_PRIVATE).edit().putBoolean("right", rightSide).putInt("y", lp.y).apply()
        relayout()
    }

    private fun tap(z: BubbleView.Zone) {
        when (st) {
            St.IDLE -> start()
            St.REC -> when (z) {
                BubbleView.Zone.CANCEL -> cancel()
                BubbleView.Zone.DONE -> finish()
                else -> {}
            }
            St.WORK -> toast("Writing it down…")
        }
    }

    private fun mode(s: St) {
        st = s
        if (s == St.REC) centre() else side()
        view?.setMode(when (s) { St.IDLE -> BubbleView.Mode.IDLE; St.REC -> BubbleView.Mode.REC; St.WORK -> BubbleView.Mode.WORK })
        relayout()
    }

    private val levelRun = object : Runnable {
        override fun run() {
            if (st != St.REC) return
            view?.pushLevel(recorder.level())
            h.postDelayed(this, 50)
        }
    }

    private fun start() {
        if (!Perms.mic(this)) { toast("Allow the microphone first"); open("mic"); return }
        if (Store.get(this).apiKey.isBlank()) { toast("Add your Groq key in Wispr first"); open(null); return }
        fg(true)
        if (!recorder.start()) { fg(false); toast("Mic is busy in another app"); return }
        Beep.play(this, true)
        mode(St.REC)
        h.post(levelRun)
    }

    private fun finish() {
        h.removeCallbacks(levelRun)
        val f = recorder.stop()
        fg(false)
        Beep.play(this, false)
        if (f == null) { toast("Too short. Speak a little longer."); mode(St.IDLE); return }
        mode(St.WORK)
        Engine.submit(this, f, { m -> toast(m) }) { ok, text, id ->
            mode(St.IDLE)
            if (ok) { Clip.copy(this, text); Notif.cancelFail(this); toast("Copied. Long-press the text box → Paste") }
            else if (id.isEmpty()) toast(text)
            else { toast(text); Notif.failed(this, id, text) }
        }
    }

    private fun cancel() {
        h.removeCallbacks(levelRun)
        recorder.cancel()
        fg(false)
        mode(St.IDLE)
        toast("Discarded")
    }

    private fun open(ask: String?) {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (ask != null) i.putExtra("ask", ask)
        runCatching { startActivity(i) }
    }

    private fun toast(m: String) { h.post { Toast.makeText(applicationContext, m, Toast.LENGTH_LONG).show() } }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        if (::recorder.isInitialized) recorder.cancel()
        view?.let { if (shown) runCatching { wm.removeView(it) } }
        probe?.let { runCatching { wm.removeView(it) } }
        super.onDestroy()
    }
}
