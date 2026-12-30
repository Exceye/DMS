package com.gw.stopscroll

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.*
import android.view.*
import android.widget.*

class MonitorService : Service() {
    private class Track(var used: Long = 0, var lastSeen: Long = 0, var nextAlert: Long = 0)

    private val tracks = HashMap<String, Track>()
    private val handler = Handler(Looper.getMainLooper())
    private var current = ""
    private var lastQuery = 0L
    private var lastTick = 0L
    private var overlay: View? = null
    private var overlayFor = ""

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("mon", "Pemantauan", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "mon")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("StopScroll aktif").build())
        tracks.clear()
        lastTick = SystemClock.elapsedRealtime()
        lastQuery = System.currentTimeMillis() - 3_600_000
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    private fun check() {
        val now = SystemClock.elapsedRealtime()
        val delta = now - lastTick
        lastTick = now

        val wall = System.currentTimeMillis()
        val events = getSystemService(UsageStatsManager::class.java).queryEvents(lastQuery, wall)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            // nilai 1 = app pindah ke depan layar
            if (e.eventType == 1) current = e.packageName
        }
        lastQuery = wall - 2000

        val screenOn = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (!screenOn || current != overlayFor) hideOverlay()

        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        if (!screenOn || current !in prefs.getStringSet("apps", emptySet())!!) return

        val limit = prefs.getInt("limit", 15) * 60_000L
        val t = tracks.getOrPut(current) { Track(lastSeen = now, nextAlert = limit) }
        // reset kalau app nggak dibuka 5 menit
        if (now - t.lastSeen > REPEAT) { t.used = 0; t.nextAlert = limit }
        t.used += delta.coerceAtMost(2000)
        t.lastSeen = now
        if (t.used >= t.nextAlert && overlay == null) showOverlay(t, limit / 60_000)
    }

    private fun showOverlay(t: Track, minutes: Long) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(235, 0, 0, 0))
            setPadding(60, 60, 60, 60)
        }
        box.addView(TextView(this).apply {
            text = "Stop scroll, sudah melebihi $minutes menit"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        })
        box.addView(Button(this).apply {
            text = "Oke"
            setOnClickListener {
                t.nextAlert = t.used + REPEAT
                hideOverlay()
            }
        })
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        )
        getSystemService(WindowManager::class.java).addView(box, params)
        overlay = box
        overlayFor = current
    }

    private fun hideOverlay() {
        overlay?.let { getSystemService(WindowManager::class.java).removeView(it) }
        overlay = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        hideOverlay()
    }

    companion object { private const val REPEAT = 5 * 60_000L }
}
