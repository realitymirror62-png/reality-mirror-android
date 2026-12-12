package com.realitymirror.app

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

data class Caption(val text: String, val category: String)

class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var content: LinearLayout
    private lateinit var headerTitle: TextView
    private var english = false
    private var dark = false
    private var currentTab = "home"
    private val favorites = mutableSetOf<String>()
    private val captions = mutableListOf<Caption>()
    private val io = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var adminToken: String? = null
    private var onlineLoaded = false

    private val seed = listOf(
        Caption("馃尶 唳溹唳Θ 唳曕唳ㄠ 唳膏唳� 唳灌 唳ㄠ, 唳むΜ唰佮 唳ム唳 唳ム唳曕 唳唰� 唳ㄠ啷�", "唳唳膏唳むΜ唳む"),
        Caption("馃げ 唳嗋Σ唰嵿Σ唳距唳� 唳撪Κ唳� 唳Π唳膏 唳班唳栢唳�, 唳夃Δ唰嵿Δ唳� 唳膏Ξ唰� 唳嗋Ω唳唳� 唳囙Θ唳多唳嗋Σ唰嵿Σ唳距啷�", "唳囙Ω唳侧唳唳�"),
        Caption("馃挃 唳曕唳涏 唳ㄠ唳班Μ唳む 唳灌唳溹唳班 唳曕Ε唳距Π 唳氞唰熰唳� 唳唳多 唳曕Ψ唰嵿 唳︵唰熰イ", "唳曕Ψ唰嵿"),
        Caption("鉁� 唳ㄠ唳溹唳� 唳嗋Σ唰嬥 唳溹唳Σ唰� 唳夃唰佮Θ, 唳呧Θ唰嵿Ο唰囙Π 唳膏唰嵿唰� 唳む唳侧Θ唳� 唳ㄠ啷�", "唳呧Θ唰佮Κ唰嵿Π唰囙Π唳｀"),
        Caption("鉂わ笍 唳膏Δ唰嵿Ο唳苦唳距Π唰囙Π 唳唳侧唳唳膏 唳曕Ε唳距 唳ㄠ, 唳曕唳溹 唳唳班唳距Χ 唳唰熰イ", "唳唳侧唳唳膏"),
        Caption("鈴� 唳膏Ξ唰� 唳Ζ唳侧唰�, 唳唳ㄠ唳� 唳氞唳ㄠ唰�, 唳唳膏唳むΜ唳む 唳多唳栢唰熰イ", "唳唳膏唳むΜ唳む"),
        Caption("馃寵 唳班唳� 唳Δ 唳椸Ν唰€唳� 唳灌, 唳︵唰熰唳� 唳︵Π唳溹唳� 唳むΔ 唳嗋Κ唳� 唳Θ唰� 唳灌啷�", "唳囙Ω唳侧唳唳�"),
        Caption("馃槉 唳灌唳膏唳� 唳嗋唳距Σ唰囙 唳呧Θ唰囙 唳ㄠ 唳Σ唳� 唳椸Σ唰嵿Κ 唳ム唳曕啷�", "唳溹唳Θ"),
        Caption("馃敟 唳灌唳� 唳唳ㄠ 唳ㄠ, 唳唳班Δ唳苦唳� 唳唳Π唰嵿Ε唳む 唳ㄠΔ唰佮Θ 唳多唳曕唳粪啷�", "唳呧Θ唰佮Κ唰嵿Π唰囙Π唳｀"),
        Caption("馃晩锔� 唳曕唳粪Ξ唳� 唳曕Π唳む 唳多唳栢唳�, 唳ㄠ唳溹唳� 唳多唳ㄠ唳む唳� 唳溹Θ唰嵿Ο啷�", "唳溹唳Θ"),
        Caption("馃挱 唳膏Μ唳距 唳唳多 唳ム唳曕唳� 唳曕Ε唳� 唳Σ唰�, 唳膏Ξ唰� 唳灌Σ唰� 唳唳ㄠ唳� 唳氞唳ㄠ 唳唰熰イ", "唳唳膏唳むΜ唳む"),
        Caption("馃尭 唳膏唳ㄠ唳︵Π 唳Θ唳� 唳唳ㄠ唳粪唳� 唳膏Μ唳氞唰熰 唳膏唳ㄠ唳︵Π 唳Π唳苦唰熰イ", "唳溹唳Θ")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("reality_mirror", MODE_PRIVATE)
        english = prefs.getBoolean("english", false)
        dark = prefs.getBoolean("dark", false)
        favorites.addAll(prefs.getStringSet("favorites", emptySet()) ?: emptySet())
        loadCaptions()
        adminToken = prefs.getString("supabase_admin_token", null)
        buildShell()
        showTab("home")
        refreshOnlineCaptions()
    }

    private fun refreshOnlineCaptions() {
        io.execute {
            try {
                val remote = SupabaseApi.getCaptions()
                mainHandler.post {
                    captions.clear(); captions.addAll(remote)
                    onlineLoaded = true
                    if (currentTab == "home" || currentTab == "captions" || currentTab == "favorites") showTab(currentTab)
                    Toast.makeText(this, "唳呧Θ唳侧唳囙Θ 唳曕唳唳Χ唳� 唳嗋Κ唳∴唳� 唳灌唰囙唰�", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                mainHandler.post {
                    Toast.makeText(this, "唳呧Θ唳侧唳囙Θ 唳膏唳唳� 唳灌唳ㄠ; 唳膏唳ム唳ㄠ唰� 唳曕唳唳Χ唳� 唳︵唳栢唳ㄠ 唳灌唰嵿唰�", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun loadCaptions() {
        captions.clear()
        captions.addAll(seed)
        val raw = prefs.getString("custom_captions", "[]") ?: "[]"
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                captions.add(Caption(o.optString("text"), o.optString("category", "唳ㄠ唳溹Ω唰嵿Μ")))
            }
        } catch (_: Exception) {}
    }

    private fun saveCaptions() {
        val arr = JSONArray()
        captions.drop(seed.size).forEach { c ->
            arr.put(JSONObject().put("text", c.text).put("category", c.category))
        }
        prefs.edit().putString("custom_captions", arr.toString()).apply()
    }

    private fun savePrefs() {
        prefs.edit().putBoolean("english", english).putBoolean("dark", dark)
            .putStringSet("favorites", favorites.toSet()).apply()
    }

    private fun bg() = if (dark) Color.rgb(16, 24, 39) else Color.rgb(246, 247, 250)
    private fun surface() = if (dark) Color.rgb(29, 39, 56) else Color.WHITE
    private fun ink() = if (dark) Color.WHITE else Color.rgb(30, 38, 52)
    private fun muted() = if (dark) Color.rgb(190, 198, 210) else Color.rgb(105, 115, 130)
    private val gold = Color.rgb(201, 154, 59)
    private fun s(bn: String, en: String) = if (english) en else bn

    private fun buildShell() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg()) }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(14), dp(12)); setBackgroundColor(Color.rgb(16, 24, 39))
        }
        val brand = TextView(this).apply {
            text = "馃獮 REALITY MIRROR\n${s("唳唳膏唳むΜ唳む唳� 唳嗋唳ㄠ", "THE MIRROR OF REALITY")}"
            setTextColor(Color.WHITE); textSize = 17f; setTypeface(null, Typeface.BOLD)
        }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(54), 1f))
        val lang = Button(this).apply {
            text = if (english) "唳唳傕Σ唳�" else "EN"
            setTextColor(Color.WHITE); background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener { english = !english; savePrefs(); buildShell(); showTab(currentTab) }
        }
        top.addView(lang)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(18)) }
        val scroll = ScrollView(this).apply { addView(content) }
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), dp(6)); setBackgroundColor(surface())
        }
        listOf(
            Triple("home", "馃彔", s("唳灌唳�", "Home")),
            Triple("captions", "鉁嶏笍", s("唳曕唳唳Χ唳�", "Captions")),
            Triple("favorites", "鉂わ笍", s("唳唳ㄠ唳�", "Saved")),
            Triple("settings", "鈿欙笍", s("唳膏唳熰唳傕Ω", "Settings"))
        ).forEach { item ->
            val b = TextView(this).apply {
                text = "${item.second}\n${item.third}"; gravity = Gravity.CENTER; textSize = 11f
                setTextColor(ink()); setPadding(dp(8), dp(7), dp(8), dp(7))
                setOnClickListener { showTab(item.first) }
            }
            nav.addView(b, LinearLayout.LayoutParams(0, dp(58), 1f))
        }
        root.addView(top)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(nav)
        setContentView(root)
    }

    private fun showTab(tab: String) {
        currentTab = tab
        content.removeAllViews()
        when (tab) {
            "home" -> dashboard()
            "captions" -> captionList(captions, true)
            "favorites" -> captionList(captions.filter { favorites.contains(it.text) }, false)
            "settings" -> settingsPage()
            "admin" -> adminPage()
        }
    }

    private fun title(text: String) {
        content.addView(TextView(this).apply {
            this.text = text; textSize = 23f; setTypeface(null, Typeface.BOLD)
            setTextColor(ink()); setPadding(0, dp(4), 0, dp(12))
        })
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(15), dp(14), dp(15), dp(14))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(surface()); cornerRadius = dp(16).toFloat()
        }
    }

    private fun dashboard() {
        title(s("唳嗋Ω唳膏唳侧唳 唳嗋Σ唳距唳曕唳� 馃憢", "Welcome back 馃憢"))
        content.addView(TextView(this).apply {
            text = s("唳唳膏唳むΜ唳む唳曕 唳︵唳栢唳� 唳ㄠΔ唰佮Θ 唳︵唳粪唳熰唳む啷�", "See reality through a new perspective.")
            textSize = 14f; setTextColor(muted()); setPadding(0, 0, 0, dp(16))
        })
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        statCard(stats, "馃摑", captions.size.toString(), s("唳唳� 唳曕唳唳Χ唳�", "Captions"))
        statCard(stats, "馃梻锔�", captions.map { it.category }.distinct().size.toString(), s("唳曕唳唳熰唳椸Π唳�", "Categories"))
        statCard(stats, "鉂わ笍", favorites.size.toString(), s("唳唳ㄠ唳�", "Favorites"))
        content.addView(stats)
        section("馃殌 " + s("唳︵唳班唳� 唳唳班Μ唰囙Χ", "Quick access"))
        actionCard("鉁嶏笍", s("唳膏Μ 唳曕唳唳Χ唳� 唳︵唳栢唳�", "Explore captions")) { showTab("captions") }
        actionCard("鉂わ笍", s("唳嗋Ξ唳距Π 唳唳ㄠ唳︵唳� 唳曕唳唳Χ唳�", "My favorites")) { showTab("favorites") }
        actionCard("馃洜锔�", s("唳呧唳唳∴Ξ唳苦Θ 唳唳唳ㄠ唳�", "Admin panel")) { showTab("admin") }
        section("馃専 " + s("唳嗋唳曕唳� 唳ㄠ唳班唳唳氞唳� 唳曕唳唳Χ唳�", "Featured captions"))
        captions.take(3).forEach { captionCard(it) }
        section("馃挰 " + s("唳嗋Ξ唳距Ζ唰囙Π 唳膏唰嵿唰� 唳唳椸唳唳�", "Contact us"))
        actionCard("馃煝", s("WhatsApp-唳� 唳唳椸唳唳� 唳曕Π唰佮Θ", "Contact us on WhatsApp")) { openWhatsApp() }
    }

    private fun statCard(parent: LinearLayout, emoji: String, value: String, label: String) {
        val c = card()
        c.gravity = Gravity.CENTER
        c.addView(TextView(this).apply { text = emoji; textSize = 22f; gravity = Gravity.CENTER })
        c.addView(TextView(this).apply { text = value; textSize = 21f; gravity = Gravity.CENTER; setTextColor(ink()); setTypeface(null, Typeface.BOLD) })
        c.addView(TextView(this).apply { text = label; textSize = 10f; gravity = Gravity.CENTER; setTextColor(muted()) })
        val lp = LinearLayout.LayoutParams(0, dp(112), 1f); lp.setMargins(dp(3), 0, dp(3), 0)
        parent.addView(c, lp)
    }

    private fun section(text: String) {
        content.addView(TextView(this).apply {
            this.text = text; textSize = 17f; setTypeface(null, Typeface.BOLD)
            setTextColor(ink()); setPadding(0, dp(20), 0, dp(10))
        })
    }

    private fun actionCard(icon: String, label: String, action: () -> Unit) {
        val c = card()
        c.orientation = LinearLayout.HORIZONTAL; c.gravity = Gravity.CENTER_VERTICAL
        c.addView(TextView(this).apply { text = icon; textSize = 23f; setPadding(0, 0, dp(14), 0) })
        c.addView(TextView(this).apply { text = label; textSize = 15f; setTextColor(ink()) }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(TextView(this).apply { text = "鈥�"; textSize = 25f; setTextColor(gold) })
        c.setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(-1, dp(62)); lp.bottomMargin = dp(9)
        content.addView(c, lp)
    }

    private fun captionList(list: List<Caption>, showSearch: Boolean) {
        title(if (currentTab == "favorites") s("鉂わ笍 唳唳ㄠ唳︵唳� 唳曕唳唳Χ唳�", "鉂わ笍 Saved captions") else s("鉁嶏笍 唳曕唳唳Χ唳� 唳侧唳囙Μ唰嵿Π唰囙Π唳�", "鉁嶏笍 Caption library"))
        if (showSearch) {
            val input = EditText(this).apply {
                hint = s("唳曕唳唳Χ唳� 唳栢唳佮唰佮Θ...", "Search captions...")
                textSize = 15f; setSingleLine(true); setTextColor(ink())
                setHintTextColor(muted())
            }
            content.addView(input)
            val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(holder)
            fun render(query: String) {
                holder.removeAllViews()
                val filtered = list.filter { it.text.contains(query, true) || it.category.contains(query, true) }
                filtered.forEach { captionCard(it, holder) }
                if (filtered.isEmpty()) holder.addView(TextView(this).apply {
                    text = s("唳曕唳ㄠ 唳曕唳唳Χ唳� 唳唳撪唳� 唳唰熰Θ唳苦イ", "No captions found.")
                    setTextColor(muted()); setPadding(0, dp(20), 0, dp(20))
                })
            }
            render("")
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { render(s?.toString() ?: "") }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        } else {
            list.forEach { captionCard(it) }
            if (list.isEmpty()) content.addView(TextView(this).apply {
                text = s("唳忇唳ㄠ 唳曕唳ㄠ 唳曕唳唳Χ唳� 唳唳ㄠ唳� 唳曕Π唳� 唳灌唳ㄠ啷�", "No saved captions yet.")
                setTextColor(muted())
            })
        }
    }

    private fun captionCard(c: Caption, parent: LinearLayout = content) {
        val box = card()
        box.addView(TextView(this).apply {
            text = "馃彿锔� ${c.category}"; textSize = 11f; setTextColor(gold)
        })
        box.addView(TextView(this).apply {
            text = c.text; textSize = 16f; setTextColor(ink())
            setPadding(0, dp(9), 0, dp(12))
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val fav = smallButton(if (favorites.contains(c.text)) "鉂わ笍" else "馃") {
            if (!favorites.add(c.text)) favorites.remove(c.text)
            savePrefs(); showTab(currentTab)
        }
        row.addView(fav)
        row.addView(smallButton("馃搵 " + s("唳曕Κ唳�", "Copy")) {
            val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cb.setPrimaryClip(android.content.ClipData.newPlainText("Reality Mirror", c.text))
            Toast.makeText(this, s("唳曕Κ唳� 唳灌唰囙唰�", "Copied"), Toast.LENGTH_SHORT).show()
        })
        row.addView(smallButton("馃摛 " + s("唳多唰熰唳�", "Share")) {
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, c.text) }
            startActivity(Intent.createChooser(send, s("唳多唰熰唳� 唳曕Π唰佮Θ", "Share caption")))
        })
        box.addView(row)
        val lp = LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(10)
        parent.addView(box, lp)
    }

    private fun smallButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label; textSize = 10f; isAllCaps = false; setTextColor(ink())
            setPadding(dp(2), 0, dp(2), 0)
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener { action() }
        }

    private fun settingsPage() {
        title("鈿欙笍 " + s("唳膏唳熰唳傕Ω", "Settings"))
        actionCard("馃寪", s("唳唳粪 唳Π唳苦Μ唳班唳むΘ: ", "Change language: ") + if (english) "English" else "唳唳傕Σ唳�") {
            english = !english; savePrefs(); buildShell(); showTab("settings")
        }
        actionCard("馃寵", s("唳∴唳班唳� / 唳侧唳囙 唳唳�", "Dark / Light mode")) {
            dark = !dark; savePrefs(); buildShell(); showTab("settings")
        }
        actionCard("馃挰", s("WhatsApp 唳膏唳唳班唳�", "WhatsApp support")) { openWhatsApp() }
        actionCard("馃實", s("Reality Mirror 唳撪唰囙Μ唳膏唳囙", "Reality Mirror website")) {
            openUrl("https://singular-squirrel-300464.netlify.app/")
        }
        section("鈩癸笍 " + s("唳呧唳唳� 唳膏Ξ唰嵿Κ唳班唳曕", "About"))
        content.addView(TextView(this).apply {
            text = "Reality Mirror 鈥� Version 2.0.0\n唳唳膏唳むΜ唳む唳� 唳嗋唳ㄠ 馃獮"
            textSize = 14f; setTextColor(muted())
        })
    }

    private fun adminPage() {
        title("馃洜锔� " + s("唳呧Θ唳侧唳囙Θ 唳呧唳唳∴Ξ唳苦Θ 唳唳唳ㄠ唳�", "Online admin panel"))
        val token = adminToken
        if (token == null) {
            content.addView(TextView(this).apply {
                text = s("Supabase Auth 唳︵唰熰 唳呧唳唳∴Ξ唳苦Θ 唳囙Ξ唰囙唳� 唳� 唳唳膏唰熰唳班唳� 唳唳Μ唳灌唳� 唳曕Π唰� 唳侧唳囙Θ 唳曕Π唰佮Θ啷�", "Sign in with your Supabase admin email and password.")
                textSize = 13f; setTextColor(muted()); setPadding(0, 0, 0, dp(12))
            })
            val email = EditText(this).apply { hint = "Admin email"; inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS; setTextColor(ink()) }
            val password = EditText(this).apply { hint = "Password"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setTextColor(ink()) }
            content.addView(email); content.addView(password)
            content.addView(Button(this).apply {
                text = "馃攼 " + s("唳ㄠ唳班唳Ζ唰� 唳侧唳囙Θ", "Sign in securely"); isAllCaps = false
                setOnClickListener {
                    val em = email.text.toString().trim(); val pw = password.text.toString()
                    if (em.isBlank() || pw.isBlank()) { Toast.makeText(this@MainActivity, "唳囙Ξ唰囙唳� 唳� 唳唳膏唰熰唳班唳� 唳︵唳�", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                    isEnabled = false
                    io.execute {
                        try {
                            val newToken = SupabaseApi.login(em, pw)
                            prefs.edit().putString("supabase_admin_token", newToken).apply()
                            mainHandler.post { adminToken = newToken; Toast.makeText(this, "唳呧唳唳∴Ξ唳苦Θ 唳侧唳囙Θ 唳膏Λ唳�", Toast.LENGTH_SHORT).show(); showTab("admin") }
                        } catch (e: Exception) {
                            mainHandler.post { isEnabled = true; Toast.makeText(this, "唳侧唳囙Θ 唳灌唳ㄠ: ${e.message}", Toast.LENGTH_LONG).show() }
                        }
                    }
                }
            })
            return
        }

        content.addView(TextView(this).apply { text = "鉁� Supabase admin session active"; setTextColor(gold); textSize = 13f })
        val category = EditText(this).apply { hint = s("唳曕唳唳熰唳椸Π唳苦Π 唳ㄠ唳� (唳唳Θ: 唳唳膏唳むΜ唳む)", "Category name (e.g. Reality)"); setTextColor(ink()) }
        val body = EditText(this).apply { hint = s("唳囙Ξ唰嬥唳苦Ω唳� 唳ㄠΔ唰佮Θ 唳曕唳唳Χ唳� 唳侧唳栢唳�", "Write a caption with emojis"); minLines = 3; setTextColor(ink()) }
        content.addView(category); content.addView(body)
        content.addView(Button(this).apply {
            text = "鈽侊笍 " + s("唳呧Θ唳侧唳囙Θ唰� 唳曕唳唳Χ唳� 唳唳� 唳曕Π唰佮Θ", "Publish caption online"); isAllCaps = false
            setOnClickListener {
                val catName = category.text.toString().trim(); val captionText = body.text.toString().trim()
                if (catName.isBlank() || captionText.isBlank()) { Toast.makeText(this@MainActivity, "唳曕唳唳熰唳椸Π唳� 唳� 唳曕唳唳Χ唳� 唳侧唳栢唳�", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                isEnabled = false
                io.execute {
                    try {
                        val cats = SupabaseApi.getCategories(token)
                        var catId: String? = null
                        for (i in 0 until cats.length()) { val c = cats.getJSONObject(i); if (c.optString("name").equals(catName, true)) { catId = c.optString("id"); break } }
                        if (catId == null) throw IllegalArgumentException("唳忇 唳曕唳唳熰唳椸Π唳� Supabase-唳� 唳ㄠ唳�; 唳嗋唰� 唳む唳班 唳曕Π唳む 唳灌Μ唰�")
                        SupabaseApi.addCaption(token, catId, captionText)
                        mainHandler.post { isEnabled = true; body.setText(""); category.setText(""); Toast.makeText(this, "唳曕唳唳Χ唳� 唳呧Θ唳侧唳囙Θ唰� 唳唳班唳距Χ 唳灌唰囙唰�", Toast.LENGTH_SHORT).show(); refreshOnlineCaptions(); showTab("admin") }
                    } catch (e: Exception) { mainHandler.post { isEnabled = true; Toast.makeText(this, "唳唳� 唳灌唳ㄠ: ${e.message}", Toast.LENGTH_LONG).show() } }
                }
            }
        })
        actionCard("馃攧", s("唳呧Θ唳侧唳囙Θ 唳曕唳唳Χ唳� 唳班唳唳班唳�", "Refresh online captions")) { refreshOnlineCaptions() }
        actionCard("馃毆", s("唳呧唳唳∴Ξ唳苦Θ 唳侧唳嗋唳�", "Admin sign out")) {
            adminToken = null; prefs.edit().remove("supabase_admin_token").apply(); showTab("admin")
        }
    }

    private fun openWhatsApp() = openUrl("https://wa.me/8801885870363")
    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { Toast.makeText(this, s("唳侧唳傕 唳栢唳侧 唳唳氞唳涏 唳ㄠ", "Unable to open link"), Toast.LENGTH_SHORT).show() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onBackPressed() {
        if (currentTab != "home") showTab("home") else super.onBackPressed()
    }
}
