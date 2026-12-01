package dev.bnmloader

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.IOException
import java.security.PrivateKey

class MainActivity : Activity() {
    private val bg = Color.parseColor("#0E0E0E")
    private val card = Color.parseColor("#161616")
    private val field = Color.parseColor("#1D1D1D")
    private val fg = Color.parseColor("#F5F5F5")
    private val dim = Color.parseColor("#909090")
    private val line = Color.parseColor("#2A2A2A")
    private val accent = Color.parseColor("#FFD60A")

    private val req_keystore = 8

    private val tab_labels = ArrayList<TextView>()
    private val tab_indicators = ArrayList<View>()
    private lateinit var apps_scroll: ScrollView
    private lateinit var perm_scroll: ScrollView
    private lateinit var settings_scroll: ScrollView

    private lateinit var apps_status: TextView
    private lateinit var apps_list: LinearLayout
    private lateinit var select_bar: LinearLayout
    private lateinit var select_text: TextView
    private lateinit var perm_status: TextView

    private lateinit var rb_default: RadioButton
    private lateinit var rb_custom: RadioButton
    private lateinit var field_alias: EditText
    private lateinit var field_store: EditText
    private lateinit var field_key: EditText
    private lateinit var sign_status: TextView
    private lateinit var version_box: LinearLayout
    private lateinit var version_status: TextView

    private var picked_keystore: File? = null
    private var selected_pkg: String? = null
    private val game_circles = ArrayList<Pair<View, String>>()
    private val version_circles = ArrayList<Pair<View, String>>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.SANS_SERIF
    }

    private fun pill(label: String, filled: Boolean, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 12f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (filled) bg else fg)
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(if (filled) accent else Color.TRANSPARENT)
            setStroke(dp(1), if (filled) accent else fg)
        }
        setPadding(dp(16), dp(8), dp(16), dp(8))
        setOnClickListener { action() }
    }

    private fun card_bg() = GradientDrawable().apply {
        cornerRadius = dp(14).toFloat()
        setColor(card)
        setStroke(dp(1), line)
    }

    private fun circle_drawable(on: Boolean) = GradientDrawable().apply {
        setShape(GradientDrawable.OVAL)
        if (on) setColor(accent) else setStroke(dp(1), line)
    }

    private fun circle_view() = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
    }

    private fun card(title: String, body: String): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = card_bg()
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }
        c.addView(text(title, 13f, fg, true))
        c.addView(text(body, 12f, dim).apply { setPadding(0, dp(6), 0, 0) })
        return c
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(12))
        }
        header.addView(text("BNM LOADER", 22f, fg, true))
        header.addView(text("bnm explorer injector for unity il2cpp", 11f, dim).apply { setPadding(0, dp(4), 0, 0) })
        root.addView(header)

        val content = FrameLayout(this)
        apps_scroll = build_apps_tab()
        perm_scroll = build_permissions_tab()
        settings_scroll = build_settings_tab()
        content.addView(apps_scroll, FrameLayout.LayoutParams(-1, -1))
        content.addView(perm_scroll, FrameLayout.LayoutParams(-1, -1))
        content.addView(settings_scroll, FrameLayout.LayoutParams(-1, -1))
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        select_bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(card)
                setStroke(dp(1), accent)
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
            visibility = View.GONE
        }
        select_text = text("", 12f, fg, true).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        select_bar.addView(select_text, LinearLayout.LayoutParams(0, -2, 1f))
        select_bar.addView(pill("PATCH", true) { open_patch() })
        root.addView(select_bar, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(16)
            rightMargin = dp(16)
            bottomMargin = dp(8)
        })

        root.addView(build_tab_bar())
        setContentView(root)

        show_tab(0)
        refresh_signing_ui()
        load_versions()
    }

    override fun onResume() {
        super.onResume()
        load_games()
        update_perm_status()
    }

    private fun build_tab_bar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(bg)
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        val names = listOf("APPS", "PERMISSIONS", "SETTINGS")
        names.forEachIndexed { idx, n ->
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(6))
            }
            val label = text(n, 12f, dim)
            val ind = View(this)
            cell.addView(label)
            cell.addView(ind, LinearLayout.LayoutParams(-1, dp(2)).apply { topMargin = dp(4) })
            cell.setOnClickListener { show_tab(idx) }
            bar.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            tab_labels.add(label)
            tab_indicators.add(ind)
        }
        return bar
    }

    private fun show_tab(idx: Int) {
        apps_scroll.visibility = if (idx == 0) View.VISIBLE else View.GONE
        perm_scroll.visibility = if (idx == 1) View.VISIBLE else View.GONE
        settings_scroll.visibility = if (idx == 2) View.VISIBLE else View.GONE
        select_bar.visibility = if (idx == 0 && selected_pkg != null) View.VISIBLE else View.GONE
        for (i in tab_labels.indices) {
            val sel = i == idx
            tab_labels[i].setTextColor(if (sel) fg else dim)
            tab_indicators[i].setBackgroundColor(if (sel) accent else Color.TRANSPARENT)
        }
    }

    private fun build_apps_tab(): ScrollView {
        val scroll = ScrollView(this).apply { setPadding(dp(16), dp(4), dp(16), dp(12)) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        apps_status = text("scanning games...", 12f, dim)
        col.addView(apps_status)
        apps_list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        col.addView(apps_list)
        return scroll
    }

    private fun load_games() {
        Thread {
            try {
                val pm = packageManager
                val apps = pm.getInstalledApplications(0)
                    .filter { it.packageName != packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
                val games = ArrayList<Pair<ApplicationInfo, Boolean>>()
                for (ai in apps) {
                    val st = Patcher.scan(ai)
                    if (st.unity && st.il2cpp) games.add(Pair(ai, st.patched))
                }
                games.sortBy { pm.getApplicationLabel(it.first).toString().lowercase() }
                runOnUiThread {
                    if (!::apps_list.isInitialized) return@runOnUiThread
                    apps_list.removeAllViews()
                    game_circles.clear()
                    games.forEach { apps_list.addView(game_row(it.first, it.second)) }
                    apps_status.text = if (games.isEmpty())
                        "no unity il2cpp arm64 games found"
                    else
                        "${games.size} games found - ${games.count { it.second }} patched"
                    refresh_game_circles()
                }
            } catch (e: Exception) {
                runOnUiThread { apps_status.text = "scan failed: ${e.message}" }
            }
        }.start()
    }

    private fun game_row(ai: ApplicationInfo, patched: Boolean): View {
        val pm = packageManager
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = card_bg()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        }
        row.addView(
            ImageView(this).apply { setImageDrawable(pm.getApplicationIcon(ai)) },
            LinearLayout.LayoutParams(dp(44), dp(44))
        )
        val names = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        names.addView(
            text(pm.getApplicationLabel(ai).toString(), 14f, fg, true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        names.addView(
            text(ai.packageName, 10f, dim).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
            }
        )
        if (patched) names.addView(text("patched", 9f, accent))
        row.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
        val circle = circle_view()
        game_circles.add(Pair(circle, ai.packageName))
        row.addView(circle)
        row.setOnClickListener { select_game(ai) }
        return row
    }

    private fun select_game(ai: ApplicationInfo) {
        selected_pkg = ai.packageName
        select_text.text = "${packageManager.getApplicationLabel(ai)}\n${ai.packageName}"
        refresh_game_circles()
        if (apps_scroll.visibility == View.VISIBLE) select_bar.visibility = View.VISIBLE
    }

    private fun refresh_game_circles() {
        for ((c, p) in game_circles) c.background = circle_drawable(p == selected_pkg)
    }

    private fun open_patch() {
        val pkg = selected_pkg ?: return
        startActivity(Intent(this, PatchActivity::class.java).putExtra("pkg", pkg))
    }

    private fun build_permissions_tab(): ScrollView {
        val scroll = ScrollView(this).apply { setPadding(dp(16), dp(8), dp(16), dp(12)) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        col.addView(card("install unknown apps", "patched apks have a new signature so android needs this permission to install them"))
        perm_status = text("", 12f, dim).apply { setPadding(0, dp(4), 0, dp(10)) }
        col.addView(perm_status)
        col.addView(
            pill("OPEN SETTINGS", false) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).setData(Uri.parse("package:$packageName")))
                } catch (e: Exception) {
                    perm_status.text = "settings screen failed: ${e.message}"
                }
            },
            LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(10) }
        )
        col.addView(card("package list", "the permission to list installed apps is granted at install time"))
        return scroll
    }

    private fun update_perm_status() {
        if (!::perm_status.isInitialized) return
        val ok = packageManager.canRequestPackageInstalls()
        perm_status.text = if (ok) "status: allowed" else "status: not allowed"
        perm_status.setTextColor(if (ok) accent else dim)
    }

    private fun build_settings_tab(): ScrollView {
        val scroll = ScrollView(this).apply { setPadding(dp(16), dp(8), dp(16), dp(12)) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)

        col.addView(card("bnmexplorer version", "auto takes the latest release. a picked version is downloaded on every patch run"))
        version_box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(version_box)
        version_status = text("loading versions...", 12f, dim).apply {
            setPadding(0, dp(4), 0, dp(12))
        }
        col.addView(version_status)

        col.addView(card("signing", "pick the key used to sign patched apks. the default key works everywhere"))
        rb_default = RadioButton(this).apply {
            text = "default embedded debug key"
            textSize = 13f
            setTextColor(fg)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            setPadding(dp(4), dp(8), 0, dp(8))
        }
        rb_custom = RadioButton(this).apply {
            text = "custom keystore (.p12 / .jks)"
            textSize = 13f
            setTextColor(fg)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            setPadding(dp(4), dp(8), 0, dp(8))
        }
        val group = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        group.addView(rb_default)
        group.addView(rb_custom)
        col.addView(group)

        field_alias = input("key alias (blank = first found)")
        field_store = input("keystore password", true)
        field_key = input("key password (blank = same as keystore)", true)
        col.addView(field_alias)
        col.addView(field_store)
        col.addView(field_key)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        row.addView(pill("PICK FILE", false) { pick_keystore() })
        row.addView(pill("SAVE", true) { save_signing() }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        row.addView(pill("RESET", false) { reset_signing() }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) })
        col.addView(row)

        sign_status = text("", 12f, dim).apply { setPadding(0, dp(12), 0, 0) }
        col.addView(sign_status)
        return scroll
    }

    private fun input(hint: String, password: Boolean = false) = EditText(this).apply {
        this.hint = hint
        textSize = 12f
        setTextColor(fg)
        setHintTextColor(dim)
        typeface = Typeface.SANS_SERIF
        inputType = if (password)
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else
            InputType.TYPE_CLASS_TEXT
        background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(field)
            setStroke(dp(1), line)
        }
        setPadding(dp(12), dp(10), dp(12), dp(10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
    }

    private fun load_versions() {
        Thread {
            val list = Github.releases_list { }
            runOnUiThread {
                version_box.removeAllViews()
                version_circles.clear()
                version_box.addView(version_row("auto", "auto (latest release)"))
                if (list.isEmpty()) {
                    version_status.text = "could not load versions - check connection"
                    version_box.addView(
                        pill("RETRY", false) { load_versions() },
                        LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) }
                    )
                } else {
                    list.forEach { version_box.addView(version_row(it.tag, it.tag)) }
                    version_status.text = "${list.size} versions available"
                }
                mark_versions()
            }
        }.start()
    }

    private fun version_row(value: String, label: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(10))
        }
        val circle = circle_view()
        version_circles.add(Pair(circle, value))
        row.addView(circle)
        row.addView(text(label, 13f, fg), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(12) })
        row.setOnClickListener {
            Github.save_version(this, value)
            mark_versions()
        }
        return row
    }

    private fun mark_versions() {
        val cur = Github.current_version(this)
        for ((c, v) in version_circles) c.background = circle_drawable(v == cur)
    }

    private fun refresh_signing_ui() {
        val c = Signing.current(this)
        if (c.mode == "custom") rb_custom.isChecked = true else rb_default.isChecked = true
        field_alias.setText(c.alias)
        field_store.setText(c.store_pass)
        field_key.setText(c.key_pass)
        sign_status.text = Signing.describe(this)
    }

    private fun pick_keystore() {
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(i, req_keystore)
        } catch (e: Exception) {
            sign_status.text = "file picker failed: ${e.message}"
        }
    }

    private fun save_signing() {
        if (rb_default.isChecked) {
            Signing.reset(this)
            picked_keystore = null
            sign_status.text = Signing.describe(this)
            return
        }
        val f = picked_keystore ?: File(filesDir, "custom_keystore.bin")
        if (!f.exists()) {
            sign_status.text = "pick a keystore file first"
            return
        }
        val alias = field_alias.text.toString().trim()
        val store = field_store.text.toString()
        val key = field_key.text.toString().ifEmpty { store }
        if (store.isEmpty()) {
            sign_status.text = "keystore password is required"
            return
        }
        try {
            val (ks, found) = Signing.open_keystore(f, alias, store)
            val pk: PrivateKey? = ks.getKey(found, key.toCharArray()) as? PrivateKey
            if (pk == null) {
                sign_status.text = "key password is wrong"
                return
            }
            Signing.save(this, "custom", alias, store, key)
            sign_status.text = "saved: custom keystore - alias $found"
        } catch (e: Exception) {
            sign_status.text = "keystore check failed: ${e.message}"
        }
    }

    private fun reset_signing() {
        Signing.reset(this)
        picked_keystore = null
        field_alias.setText("")
        field_store.setText("")
        field_key.setText("")
        rb_default.isChecked = true
        sign_status.text = Signing.describe(this)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != req_keystore) return
        val uri = data?.data ?: return
        try {
            val f = File(filesDir, "custom_keystore.bin")
            val stream = contentResolver.openInputStream(uri) ?: throw IOException("cannot open selected file")
            stream.use { i -> f.outputStream().use { i.copyTo(it) } }
            picked_keystore = f
            sign_status.text = "keystore loaded: ${Github.format_size(f.length())} - fill the fields and press save"
        } catch (e: Exception) {
            picked_keystore = null
            sign_status.text = "keystore read failed: ${e.message}"
        }
    }
}
