package de.turqtunnel

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import android.graphics.Typeface

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("turq", Context.MODE_PRIVATE) }
    private lateinit var tunnel: EditText
    private lateinit var grace: EditText
    private lateinit var status: TextView
    private lateinit var appList: LinearLayout
    private val selected = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selected.addAll(prefs.getStringSet("packages", emptySet()) ?: emptySet())
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) refreshStatus()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFFF4F7F8.toInt())
        }
        val title = TextView(this).apply {
            text = "TurqTunnel"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setTextColor(0xFF006B68.toInt())
        }
        root.addView(title)
        root.addView(TextView(this).apply {
            text = "WireGuard automatisch nach verwendeten Apps steuern"
            textSize = 14f
            setTextColor(0xFF526568.toInt())
            setPadding(0, 4, 0, 18)
        })

        status = TextView(this).apply { textSize = 15f; setPadding(0, 8, 0, 14) }
        root.addView(status)

        root.addView(label("WireGuard-Tunnelname"))
        tunnel = EditText(this).apply {
            hint = "Exakter Name aus WireGuard"
            setSingleLine()
            setText(prefs.getString("tunnel", ""))
        }
        root.addView(tunnel, matchWrap())

        root.addView(label("Wartezeit vor dem Ausschalten (Sekunden)"))
        grace = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(prefs.getInt("grace", 15).toString())
        }
        root.addView(grace, matchWrap())

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(button("Usage Access") {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }, weightParams())
        actions.addView(button("Berechtigungen") { requestNotifications() }, weightParams())
        root.addView(actions)

        root.addView(label("Apps, bei denen WireGuard aktiv sein soll"))
        val scroll = ScrollView(this)
        appList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(appList)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        loadApps()

        root.addView(button("Einstellungen speichern") { save() }, matchWrap())
        root.addView(button("Automatik starten") { save(); startAutomation() }, matchWrap())
        root.addView(button("Automatik stoppen") {
            stopService(Intent(this, WatchService::class.java))
            prefs.edit().putBoolean("enabled", false).apply()
            refreshStatus()
        }, matchWrap())
        setContentView(root)
        refreshStatus()
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(0xFF203638.toInt())
        setPadding(0, 18, 0, 5)
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        setOnClickListener { action() }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun weightParams() = LinearLayout.LayoutParams(0, -2, 1f)

    private fun loadApps() {
        appList.removeAllViews()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != packageName && it.packageName != "com.wireguard.android" }
            .sortedBy { packageManager.getApplicationLabel(it).toString().lowercase() }

        for (app in apps) {
            val check = CheckBox(this).apply {
                text = packageManager.getApplicationLabel(app)
                isChecked = selected.contains(app.packageName)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected.add(app.packageName) else selected.remove(app.packageName)
                }
            }
            appList.addView(check)
        }
    }

    private fun save() {
        val name = tunnel.text.toString().trim()
        val seconds = grace.text.toString().toIntOrNull()?.coerceIn(0, 3600) ?: 15
        prefs.edit()
            .putString("tunnel", name)
            .putInt("grace", seconds)
            .putStringSet("packages", selected.toSet())
            .apply()
        Toast.makeText(this, "Gespeichert", Toast.LENGTH_SHORT).show()
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return ops.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    }

    private fun requestNotifications() {
        val requested = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requested.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val wgInstalled = try {
            packageManager.getPackageInfo("com.wireguard.android", 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
        if (wgInstalled &&
            checkSelfPermission("com.wireguard.android.permission.CONTROL_TUNNELS") != PackageManager.PERMISSION_GRANTED) {
            requested.add("com.wireguard.android.permission.CONTROL_TUNNELS")
        }
        if (requested.isNotEmpty()) {
            requestPermissions(requested.toTypedArray(), 42)
        } else {
            Toast.makeText(this, "Berechtigungen sind bereits erteilt. In WireGuard muss außerdem „Allow remote control apps“ aktiviert sein.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startAutomation() {
        if (tunnel.text.toString().trim().isEmpty()) {
            Toast.makeText(this, "Bitte zuerst den Tunnel-Namen eintragen.", Toast.LENGTH_LONG).show()
            return
        }
        if (selected.isEmpty()) {
            Toast.makeText(this, "Bitte mindestens eine App auswählen.", Toast.LENGTH_LONG).show()
            return
        }
        if (!hasUsageAccess()) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Toast.makeText(this, "TurqTunnel unter Nutzungszugriff erlauben und erneut starten.", Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestNotifications()
            return
        }
        save()
        prefs.edit().putBoolean("enabled", true).apply()
        val intent = Intent(this, WatchService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        refreshStatus()
    }

    private fun refreshStatus() {
        if (!::status.isInitialized) return
        val usage = if (hasUsageAccess()) "erteilt" else "fehlt"
        val running = prefs.getBoolean("enabled", false)
        status.text = "Automatik: ${if (running) "aktiv" else "inaktiv"}   •   Nutzungszugriff: $usage"
    }
}
