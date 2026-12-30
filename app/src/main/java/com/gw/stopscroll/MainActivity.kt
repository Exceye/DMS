package com.gw.stopscroll

import android.app.Activity
import android.app.ActivityManager
import android.app.AppOpsManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private val bg = Color.parseColor("#1E1B2E")
    private val card = Color.parseColor("#2B2740")
    private val sun = Color.parseColor("#FFD166")
    private val ink = Color.parseColor("#FFF8EC")
    private val muted = Color.parseColor("#B8B2CC")
    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }
    private var picking = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(16).toFloat()
    }

    private fun label(value: String, size: Float, color: Int = ink) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun button(value: String, fill: Int, textColor: Int, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 16f
        setTextColor(textColor)
        background = rounded(fill)
        stateListAnimator = null
        setOnClickListener { action() }
    }

    private fun LinearLayout.add(v: View, top: Int = 12) =
        addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
    }

    override fun onResume() {
        super.onResume()
        if (picking) showPicker() else showDashboard()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (picking) showDashboard() else super.onBackPressed()
    }

    private fun selected() = HashSet(prefs.getStringSet("apps", emptySet())!!)
    private fun save(apps: Set<String>) = prefs.edit().putStringSet("apps", HashSet(apps)).apply()

    @Suppress("DEPRECATION")
    private fun isRunning() = getSystemService(ActivityManager::class.java)
        .getRunningServices(100).any { it.service.className == MonitorService::class.java.name }

    private fun appBar(title: String, back: Boolean) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20), dp(14), dp(20), dp(14))
        if (back) addView(label("←", 26f).apply {
            setPadding(0, 0, dp(16), 0)
            setOnClickListener { showDashboard() }
        }) else addView(ImageView(context).apply { setImageResource(R.drawable.ic_logo) },
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(12) })
        addView(label(title, 22f).apply { typeface = Typeface.DEFAULT_BOLD })
    }

    private fun appRow(pkg: String, end: View): LinearLayout {
        val info = packageManager.getApplicationInfo(pkg, 0)
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(8), dp(10))
            background = rounded(card)
            addView(ImageView(context).apply { setImageDrawable(info.loadIcon(packageManager)) },
                LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(label(info.loadLabel(packageManager).toString(), 16f).apply { setPadding(dp(14), 0, 0, 0) },
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(end, LinearLayout.LayoutParams(dp(48), dp(44)))
        }
    }

    private fun screen(bar: View, content: View, bottom: View? = null) {
        val root = column().apply {
            setBackgroundColor(bg)
            fitsSystemWindows = true
        }
        root.addView(bar)
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        if (bottom != null) root.addView(bottom, LinearLayout.LayoutParams(-1, dp(56)).apply {
            setMargins(dp(20), dp(8), dp(20), dp(16))
        })
        setContentView(root)
    }

    private fun showDashboard() {
        picking = false
        val running = isRunning()
        val content = column().apply { setPadding(dp(20), 0, dp(20), dp(12)) }

        if (!hasUsageAccess()) content.add(button("⚠️ Izinkan akses penggunaan", card, sun) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        })
        if (!Settings.canDrawOverlays(this)) content.add(button("⚠️ Izinkan tampil di atas app lain", card, sun) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })

        content.add(label(if (running) "Lagi jagain lu 😊" else "Pemantauan mati", 14f, muted), 8)
        val minutes = prefs.getInt("limit", 15)
        fun change(value: Int) {
            prefs.edit().putInt("limit", value.coerceIn(1, 180)).apply()
            if (running) startForegroundService(Intent(this, MonitorService::class.java))
            showDashboard()
        }
        val timer = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(20))
            background = rounded(card)
        }
        timer.addView(button("−", bg, ink) { change(if (minutes <= 5) 1 else minutes - 5) },
            LinearLayout.LayoutParams(dp(52), dp(52)))
        timer.addView(label("$minutes menit", 34f, sun).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(0, -2, 1f))
        timer.addView(button("+", bg, ink) { change(if (minutes == 1) 5 else minutes + 5) },
            LinearLayout.LayoutParams(dp(52), dp(52)))
        content.add(timer, 8)

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("App yang dipantau", 18f), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(button("+ Tambah", card, sun) { showPicker() }, LinearLayout.LayoutParams(-2, dp(44)))
        content.add(header, 24)

        val apps = selected().filter { packageManager.getLaunchIntentForPackage(it) != null }
        if (apps.isEmpty()) content.add(label("Belum ada app. Pencet + Tambah.", 15f, muted), 16)
        apps.forEach { pkg ->
            content.add(appRow(pkg, button("✕", card, muted) {
                save(selected().apply { remove(pkg) })
                showDashboard()
            }), 8)
        }

        val main = button(if (running) "Matikan" else "Mulai", if (running) card else sun, if (running) ink else bg) {
            if (running) stopService(Intent(this, MonitorService::class.java))
            else if (apps.isEmpty()) toast("Tambah minimal 1 app dulu")
            else if (!hasUsageAccess() || !Settings.canDrawOverlays(this)) toast("Aktifin izinnya dulu")
            else startForegroundService(Intent(this, MonitorService::class.java))
            window.decorView.postDelayed({ if (!picking) showDashboard() }, 300)
        }
        screen(appBar("StopScroll", false), content, main)
    }

    private fun showPicker() {
        picking = true
        val content = column().apply { setPadding(dp(20), 0, dp(20), dp(20)) }
        val search = EditText(this).apply {
            hint = "🔍 Cari app"
            setSingleLine()
            setTextColor(ink)
            setHintTextColor(muted)
            background = rounded(card)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        content.add(search, 4)
        val rows = ArrayList<Pair<String, View>>()
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packageManager.queryIntentActivities(query, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
            .forEach { (pkg, name) ->
                val toggle = button(if (pkg in selected()) "✓" else "+", bg, sun) {}
                toggle.setOnClickListener {
                    val apps = selected()
                    if (!apps.remove(pkg)) apps.add(pkg)
                    save(apps)
                    toggle.text = if (pkg in apps) "✓" else "+"
                }
                val row = appRow(pkg, toggle)
                rows.add(name to row)
                content.add(row, 8)
            }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim()
                rows.forEach { (name, row) -> row.visibility = if (name.contains(q, true)) View.VISIBLE else View.GONE }
            }
        })
        screen(appBar("Tambah app", true), content)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    @Suppress("DEPRECATION")
    private fun hasUsageAccess() = getSystemService(AppOpsManager::class.java).checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
    ) == AppOpsManager.MODE_ALLOWED
}
