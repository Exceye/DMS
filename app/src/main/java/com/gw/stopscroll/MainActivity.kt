package com.gw.stopscroll

import android.app.Activity
import android.app.AppOpsManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val selected = HashSet(prefs.getStringSet("apps", emptySet())!!)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(40, 40, 40, 40)
        }
        fun button(label: String, action: () -> Unit) =
            root.addView(Button(this).apply { text = label; setOnClickListener { action() } })

        root.addView(TextView(this).apply { text = "Batas waktu (menit)" })
        val limit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("limit", 15).toString())
        }
        root.addView(limit)

        val pkgUri = Uri.parse("package:$packageName")
        button("1. Izinkan akses penggunaan") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        button("2. Izinkan tampil di atas app lain") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri))
        }
        button("3. Simpan & mulai") {
            val minutes = limit.text.toString().toIntOrNull() ?: 0
            if (minutes < 1 || selected.isEmpty()) toast("Isi menit dan pilih minimal 1 app")
            else if (!hasUsageAccess() || !Settings.canDrawOverlays(this)) toast("Izin 1 dan 2 belum aktif")
            else {
                prefs.edit().putInt("limit", minutes).putStringSet("apps", HashSet(selected)).apply()
                startForegroundService(Intent(this, MonitorService::class.java))
                toast("Pemantauan aktif")
            }
        }
        button("Matikan") { stopService(Intent(this, MonitorService::class.java)) }
        root.addView(TextView(this).apply { text = "Pilih app yang dipantau:" })

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        packageManager.queryIntentActivities(query, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
            .forEach { (pkg, name) ->
                list.addView(CheckBox(this).apply {
                    text = name
                    isChecked = pkg in selected
                    setOnCheckedChangeListener { _, on -> if (on) selected.add(pkg) else selected.remove(pkg) }
                })
            }
        root.addView(ScrollView(this).apply { addView(list) })
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    @Suppress("DEPRECATION")
    private fun hasUsageAccess() = getSystemService(AppOpsManager::class.java).checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
    ) == AppOpsManager.MODE_ALLOWED
}
