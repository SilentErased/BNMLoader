package dev.bnmloader

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PatchActivity : Activity() {
    private val bg = Color.parseColor("#0E0E0E")
    private val card = Color.parseColor("#161616")
    private val fg = Color.parseColor("#F5F5F5")
    private val dim = Color.parseColor("#909090")
    private val line = Color.parseColor("#2A2A2A")
    private val accent = Color.parseColor("#FFD60A")

    private val action_install = "dev.bnmloader.INSTALL_RESULT"
    private val req_uninstall = 7

    private lateinit var status: TextView
    private lateinit var log_view: TextView
    private lateinit var log_scroll: ScrollView
    private lateinit var action_bar: LinearLayout
    private lateinit var target: ApplicationInfo

    private val log_buf = StringBuilder()
    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.US)
    private var busy = false
    private var pending_files: List<File> = emptyList()

    private val install_receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val next = if (Build.VERSION.SDK_INT >= 33)
                        i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else
                        @Suppress("DEPRECATION") i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    log("confirm the install in the system dialog")
                    next?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (next != null) startActivity(next)
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    busy = false
                    log("install success")
                    status.text = "done - launch the game and open http://<device-ip>:8080"
                    set_actions(Pair("CLOSE") { finish() })
                }
                else -> {
                    busy = false
                    val m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                        ?: "status ${i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)}"
                    log("install failed: $m")
                    status.text = "install failed - press retry"
                    set_actions(Pair("RETRY") { on_install_click() })
                }
            }
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.SANS_SERIF
    }

    private fun pill(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 12f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(bg)
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(accent)
            setStroke(dp(1), accent)
        }
        setPadding(dp(16), dp(8), dp(16), dp(8))
        setOnClickListener { action() }
    }

    private fun log(msg: String) {
        val line_now = "[${stamp.format(Date())}] $msg"
        runOnUiThread {
            log_buf.append(line_now).append("\n")
            if (log_buf.length > 12000) log_buf.delete(0, 6000)
            log_view.text = log_buf
            log_scroll.post { log_scroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun set_actions(vararg items: Pair<String, () -> Unit>) {
        runOnUiThread {
            action_bar.removeAllViews()
            if (items.isEmpty()) {
                action_bar.visibility = View.GONE
                return@runOnUiThread
            }
            action_bar.visibility = View.VISIBLE
            for (item in items) action_bar.addView(pill(item.first) { item.second() })
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val pkg = intent.getStringExtra("pkg")
        if (pkg == null) {
            finish()
            return
        }
        try {
            target = packageManager.getApplicationInfo(pkg, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            finish()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(12))
        }
        header.addView(
            ImageView(this).apply { setImageDrawable(packageManager.getApplicationIcon(target)) },
            LinearLayout.LayoutParams(dp(56), dp(56))
        )
        val names = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(8), 0)
        }
        names.addView(text(packageManager.getApplicationLabel(target).toString(), 18f, fg, true))
        names.addView(text(target.packageName, 11f, dim))
        header.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header)

        status = text("starting patch...", 12f, accent).apply {
            setPadding(dp(20), 0, dp(20), dp(8))
        }
        root.addView(status)

        root.addView(text("LOG", 10f, dim).apply { setPadding(dp(20), dp(4), dp(20), dp(4)) })
        log_view = TextView(this).apply {
            textSize = 9f
            typeface = Typeface.MONOSPACE
            setTextColor(dim)
        }
        log_scroll = ScrollView(this).apply {
            addView(log_view)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(card)
                setStroke(dp(1), line)
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(
            log_scroll,
            LinearLayout.LayoutParams(-1, 0, 1f).apply {
                leftMargin = dp(16)
                rightMargin = dp(16)
                bottomMargin = dp(4)
            }
        )

        action_bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(dp(16), dp(10), dp(16), dp(10))
            visibility = View.GONE
        }
        root.addView(action_bar)
        setContentView(root)

        val f = IntentFilter(action_install)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(install_receiver, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(install_receiver, f)

        start_flow()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(install_receiver)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    private fun start_flow() {
        if (busy) return
        busy = true
        set_actions()
        Thread {
            try {
                val version = Github.current_version(this@PatchActivity)
                log("patch started: ${target.packageName}")
                log("bnmexplorer version: $version")
                val lib = Github.fetch_lib(File(filesDir, "libBNMExplorer.so"), version) { m -> log(m) }
                val files = Patcher.patch(this@PatchActivity, target, lib) { m -> log(m) }
                pending_files = files
                runOnUiThread {
                    status.text = "patched apk ready - uninstall the original next"
                    log("requesting uninstall of ${target.packageName}")
                    ask_uninstall()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    busy = false
                    log("patch failed: ${e.message}")
                    status.text = "patch failed - press retry"
                    set_actions(Pair("RETRY") { start_flow() })
                }
            }
        }.start()
    }

    private fun ask_uninstall() {
        try {
            startActivityForResult(Intent(Intent.ACTION_DELETE, Uri.parse("package:${target.packageName}")), req_uninstall)
        } catch (e: Exception) {
            busy = false
            log("uninstall request failed: ${e.message}")
            status.text = "uninstall request failed - press retry"
            set_actions(Pair("RETRY") { on_install_click() })
        }
    }

    private fun is_installed(pkg: String): Boolean = try {
        packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun on_install_click() {
        if (busy) return
        if (is_installed(target.packageName)) {
            log("requesting uninstall again")
            ask_uninstall()
        } else {
            install(pending_files)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != req_uninstall) return
        if (is_installed(target.packageName)) {
            busy = false
            log("uninstall was cancelled - the patched apk is kept in cache")
            status.text = "uninstall was cancelled - press retry"
            set_actions(Pair("RETRY") { on_install_click() })
        } else {
            log("original removed")
            install(pending_files)
        }
    }

    private fun install(files: List<File>) {
        if (files.isEmpty()) {
            busy = false
            status.text = "no patched apk in memory - press retry"
            set_actions(Pair("RETRY") { start_flow() })
            return
        }
        busy = true
        status.text = "installing patched build..."
        log("install session: ${files.size} apk file(s)")
        try {
            val pi = packageManager.packageInstaller
            val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
            pi.openSession(id).use { s ->
                for (f in files) {
                    f.inputStream().use { i ->
                        s.openWrite(f.name, 0, f.length()).use { o ->
                            i.copyTo(o)
                            s.fsync(o)
                        }
                    }
                }
                val pending = PendingIntent.getBroadcast(
                    this, 0, Intent(action_install).setPackage(packageName),
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                s.commit(pending.intentSender)
            }
            log("install session committed")
        } catch (e: Exception) {
            busy = false
            log("install failed: ${e.message}")
            status.text = "install failed - press retry"
            set_actions(Pair("RETRY") { on_install_click() })
        }
    }
}
