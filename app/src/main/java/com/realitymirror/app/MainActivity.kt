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
        Caption("🌿 জীবন কখনো সহজ নয়, তবুও এগিয়ে যেতে হয়।", "বাস্তবতা"),
        Caption("💔 মানুষ চেনা যায় সময়ের প্রয়োজনে, কথায় নয়।", "সম্পর্ক"),
        Caption("💫 নিজের স্বপ্ন পূরণ করতে হলে নিজেকেই লড়তে হবে।", "অনুপ্রেরণা"),
        Caption("✅ ধৈর্য ধরো, আল্লাহর পরিকল্পনা সর্বোত্তম।", "ইসলামিক"),
        Caption("❤️ ভালোবাসা শুধু কথায় নয়, কাজে প্রকাশ পায়।", "সম্পর্ক"),
        Caption("🔔 নীরব মানুষগুলোরও অনেক না বলা গল্প থাকে।", "বাস্তবতা"),
        Caption("🌧️ কষ্ট মানুষকে অনেক কিছু শিখিয়ে যায়।", "কষ্ট"),
        Caption("😊 হাসির আড়ালেও অনেক গল্প লুকিয়ে থাকে।", "জীবন"),
        Caption("✨ নিজের মূল্য নিজেই বুঝতে শেখো।", "অনুপ্রেরণা"),
        Caption("🌙 প্রতিটি রাতের পরেই নতুন সকাল আসে।", "জীবন"),
        Caption("💪 পরিশ্রম কখনো বৃথা যায় না।", "অনুপ্রেরণা"),
        Caption("🤲 আল্লাহর ওপর ভরসা রাখো, তিনি উত্তম পরিকল্পনাকারী।", "ইসলামিক")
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
                    captions.clear()
                    captions.addAll(remote)
                    onlineLoaded = true
                    if (currentTab == "home" || currentTab == "captions" || currentTab == "favorites") {
                        showTab(currentTab)
                    }
                    Toast.makeText(
                        this@MainActivity,
                        "অনলাইন ক্যাপশন আপডেট হয়েছে",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                mainHandler.post {
                    Toast.makeText(
                        this@MainActivity,
                        "অনলাইন ক্যাপশন লোড হয়নি: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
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
                captions.add(
                    Caption(
                        o.optString("text"),
                        o.optString("category", "অন্যান্য")
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun saveCaptions() {
        val arr = JSONArray()
        captions.drop(seed.size).forEach { c ->
            arr.put(
                JSONObject()
                    .put("text", c.text)
                    .put("category", c.category)
            )
        }
        prefs.edit().putString("custom_captions", arr.toString()).apply()
    }

    private fun savePrefs() {
        prefs.edit()
            .putBoolean("english", english)
            .putBoolean("dark", dark)
            .putStringSet("favorites", favorites.toSet())
            .apply()
    }

    private fun bg() =
        if (dark) Color.rgb(16, 24, 39) else Color.rgb(246, 247, 250)

    private fun surface() =
        if (dark) Color.rgb(29, 39, 56) else Color.WHITE

    private fun ink() =
        if (dark) Color.WHITE else Color.rgb(30, 38, 52)

    private fun muted() =
        if (dark) Color.rgb(190, 198, 210) else Color.rgb(105, 115, 130)

    private val gold = Color.rgb(201, 154, 59)

    private fun s(bn: String, en: String) =
        if (english) en else bn

    private fun buildShell() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg())
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(14), dp(12))
            setBackgroundColor(Color.rgb(16, 24, 39))
        }

        val brand = TextView(this).apply {
            text = "🪞 REALITY MIRROR\n${s("বাস্তবতার আয়না", "THE MIRROR OF REALITY")}"
            setTextColor(Color.WHITE)
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
        }

        top.addView(brand, LinearLayout.LayoutParams(0, dp(54), 1f))

        val lang = Button(this).apply {
            text = if (english) "বাংলা" else "EN"
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener {
                english = !english
                savePrefs()
                buildShell()
                showTab(currentTab)
            }
        }

        top.addView(lang)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(18))
        }

        val scroll = ScrollView(this).apply {
            addView(content)
        }

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), dp(6))
            setBackgroundColor(surface())
        }

        listOf(
            Triple("home", "🏠", s("হোম", "Home")),
            Triple("captions", "✍️", s("ক্যাপশন", "Captions")),
            Triple("favorites", "❤️", s("পছন্দ", "Saved")),
            Triple("settings", "⚙️", s("সেটিংস", "Settings"))
        ).forEach { item ->
            val b = TextView(this).apply {
                text = "${item.second}\n${item.third}"
                gravity = Gravity.CENTER
                textSize = 11f
                setTextColor(ink())
                setPadding(dp(8), dp(7), dp(8), dp(7))
                setOnClickListener {
                    showTab(item.first)
                }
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
            "favorites" -> captionList(
                captions.filter { favorites.contains(it.text) },
                false
            )
            "settings" -> settingsPage()
            "admin" -> adminPage()
        }
    }

    private fun title(text: String) {
        content.addView(TextView(this).apply {
            this.text = text
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink())
            setPadding(0, dp(4), 0, dp(12))
        })
    }

    private fun card(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(surface())
                cornerRadius = dp(16).toFloat()
            }
        }

    private fun dashboard() {
        title(s("স্বাগতম! 👋", "Welcome back 👋"))

        content.addView(TextView(this).apply {
            text = s(
                "বাস্তবতার আয়নায় জীবনকে নতুনভাবে দেখুন।",
                "See reality through a new perspective."
            )
            textSize = 14f
            setTextColor(muted())
            setPadding(0, 0, 0, dp(16))
        })

        val stats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        statCard(stats, "📝", captions.size.toString(), s("ক্যাপশন", "Captions"))
        statCard(
            stats,
            "📚",
            captions.map { it.category }.distinct().size.toString(),
            s("ক্যাটাগরি", "Categories")
        )
        statCard(stats, "❤️", favorites.size.toString(), s("পছন্দ", "Favorites"))

        content.addView(stats)

        section("🚀 " + s("দ্রুত প্রবেশ", "Quick access"))

        actionCard("✍️", s("সব ক্যাপশন দেখুন", "Explore captions")) {
            showTab("captions")
        }

        actionCard("❤️", s("আমার পছন্দের ক্যাপশন", "My favorites")) {
            showTab("favorites")
        }

        actionCard("🛠️", s("অ্যাডমিন প্যানেল", "Admin panel")) {
            showTab("admin")
        }

        section("🌟 " + s("জনপ্রিয় ক্যাপশন", "Featured captions"))

        captions.take(3).forEach {
            captionCard(it)
        }

        section("💬 " + s("যোগাযোগ করুন", "Contact us"))

        actionCard("🟢", s("WhatsApp-এ যোগাযোগ", "Contact us on WhatsApp")) {
            openWhatsApp()
        }
    }

    private fun statCard(
        parent: LinearLayout,
        emoji: String,
        value: String,
        label: String
    ) {
        val c = card()
        c.gravity = Gravity.CENTER

        c.addView(TextView(this).apply {
            text = emoji
            textSize = 22f
            gravity = Gravity.CENTER
        })

        c.addView(TextView(this).apply {
            text = value
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(ink())
            setTypeface(null, Typeface.BOLD)
        })

        c.addView(TextView(this).apply {
            text = label
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(muted())
        })

        val lp = LinearLayout.LayoutParams(0, dp(112), 1f)
        lp.setMargins(dp(3), 0, dp(3), 0)
        parent.addView(c, lp)
    }

    private fun section(text: String) {
        content.addView(TextView(this).apply {
            this.text = text
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink())
            setPadding(0, dp(20), 0, dp(10))
        })
    }

    private fun actionCard(
        icon: String,
        label: String,
        action: () -> Unit
    ) {
        val c = card()
        c.orientation = LinearLayout.HORIZONTAL
        c.gravity = Gravity.CENTER_VERTICAL

        c.addView(TextView(this).apply {
            text = icon
            textSize = 23f
            setPadding(0, 0, dp(14), 0)
        })

        c.addView(
            TextView(this).apply {
                text = label
                textSize = 15f
                setTextColor(ink())
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        c.addView(TextView(this).apply {
            text = "›"
            textSize = 25f
            setTextColor(gold)
        })

        c.setOnClickListener {
            action()
        }

        val lp = LinearLayout.LayoutParams(-1, dp(62))
        lp.bottomMargin = dp(9)
        content.addView(c, lp)
    }

    private fun captionList(list: List<Caption>, showSearch: Boolean) {
        title(
            if (currentTab == "favorites") {
                s("❤️ পছন্দের ক্যাপশন", "❤️ Saved captions")
            } else {
                s("✍️ ক্যাপশন লাইব্রেরি", "✍️ Caption library")
            }
        )

        if (showSearch) {
            val input = EditText(this).apply {
                hint = s("ক্যাপশন খুঁজুন...", "Search captions...")
                textSize = 15f
                setSingleLine(true)
                setTextColor(ink())
                setHintTextColor(muted())
            }

            content.addView(input)

            val holder = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            content.addView(holder)

            fun render(query: String) {
                holder.removeAllViews()

                val filtered = list.filter {
                    it.text.contains(query, true) ||
                        it.category.contains(query, true)
                }

                filtered.forEach {
                    captionCard(it, holder)
                }

                if (filtered.isEmpty()) {
                    holder.addView(TextView(this).apply {
                        text = s("কোনো ক্যাপশন পাওয়া যায়নি।", "No captions found.")
                        setTextColor(muted())
                        setPadding(0, dp(20), 0, dp(20))
                    })
                }
            }

            render("")

            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int
                ) {}

                override fun onTextChanged(
                    s: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int
                ) {
                    render(s?.toString() ?: "")
                }

                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        } else {
            list.forEach {
                captionCard(it)
            }

            if (list.isEmpty()) {
                content.addView(TextView(this).apply {
                    text = s(
                        "এখনো কোনো পছন্দের ক্যাপশন সংরক্ষণ করা হয়নি।",
                        "No saved captions yet."
                    )
                    setTextColor(muted())
                })
            }
        }
    }

    private fun captionCard(
        c: Caption,
        parent: LinearLayout = content
    ) {
        val box = card()

        box.addView(TextView(this).apply {
            text = "🏷️ ${c.category}"
            textSize = 11f
            setTextColor(gold)
        })

        box.addView(TextView(this).apply {
            text = c.text
            textSize = 16f
            setTextColor(ink())
            setPadding(0, dp(9), 0, dp(12))
        })

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val fav = smallButton(
            if (favorites.contains(c.text)) "❤️" else "🤍"
        ) {
            if (!favorites.add(c.text)) {
                favorites.remove(c.text)
            }
            savePrefs()
            showTab(currentTab)
        }

        row.addView(fav)

        row.addView(smallButton("📋 " + s("কপি", "Copy")) {
            val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cb.setPrimaryClip(
                android.content.ClipData.newPlainText(
                    "Reality Mirror",
                    c.text
                )
            )
            Toast.makeText(
                this@MainActivity,
                s("কপি হয়েছে", "Copied"),
                Toast.LENGTH_SHORT
            ).show()
        })

        row.addView(smallButton("📤 " + s("শেয়ার", "Share")) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, c.text)
            }

            startActivity(
                Intent.createChooser(
                    send,
                    s("ক্যাপশন শেয়ার করুন", "Share caption")
                )
            )
        })

        box.addView(row)

        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = dp(10)
        parent.addView(box, lp)
    }

    private fun smallButton(
        label: String,
        action: () -> Unit
    ): Button =
        Button(this).apply {
            text = label
            textSize = 10f
            isAllCaps = false
            setTextColor(ink())
            setPadding(dp(2), 0, dp(2), 0)
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener {
                action()
            }
        }

    private fun settingsPage() {
        title("⚙️ " + s("সেটিংস", "Settings"))

        actionCard(
            "🌐",
            s("ভাষা পরিবর্তন: ", "Change language: ") +
                if (english) "English" else "বাংলা"
        ) {
            english = !english
            savePrefs()
            buildShell()
            showTab("settings")
        }

        actionCard("🌙", s("ডার্ক / লাইট মোড", "Dark / Light mode")) {
            dark = !dark
            savePrefs()
            buildShell()
            showTab("settings")
        }

        actionCard("💬", s("WhatsApp সাপোর্ট", "WhatsApp support")) {
            openWhatsApp()
        }

        actionCard("🌐", s("Reality Mirror ওয়েবসাইট", "Reality Mirror website")) {
            openUrl("https://singular-squirrel-300464.netlify.app/")
        }

        section("ℹ️ " + s("অ্যাপ সম্পর্কে", "About"))

        content.addView(TextView(this).apply {
            text = "Reality Mirror — Version 2.0.0\nবাস্তবতার আয়না 🪞"
            textSize = 14f
            setTextColor(muted())
        })
    }

    private fun adminPage() {
        title("🛠️ " + s("অনলাইন অ্যাডমিন প্যানেল", "Online admin panel"))

        val token = adminToken

        if (token == null) {
            content.addView(TextView(this).apply {
                text = s(
                    "Supabase Auth দিয়ে অ্যাডমিন ইমেইল ও পাসওয়ার্ড দিয়ে লগইন করুন।",
                    "Sign in with your Supabase admin email and password."
                )
                textSize = 13f
                setTextColor(muted())
                setPadding(0, 0, 0, dp(12))
            })

            val email = EditText(this).apply {
                hint = "Admin email"
                inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                setTextColor(ink())
            }

            val password = EditText(this).apply {
                hint = "Password"
                inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                setTextColor(ink())
            }

            content.addView(email)
            content.addView(password)

            content.addView(Button(this).apply {
                text = "🔐 " + s("নিরাপদে লগইন করুন", "Sign in securely")
                isAllCaps = false

                setOnClickListener {
                    val em = email.text.toString().trim()
                    val pw = password.text.toString()

                    if (em.isBlank() || pw.isBlank()) {
                        Toast.makeText(
                            this@MainActivity,
                            "ইমেইল ও পাসওয়ার্ড লিখুন",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@setOnClickListener
                    }

                    isEnabled = false

                    io.execute {
                        try {
                            val newToken = SupabaseApi.login(em, pw)
                            prefs.edit()
                                .putString("supabase_admin_token", newToken)
                                .apply()

                            mainHandler.post {
                                adminToken = newToken

                                Toast.makeText(
                                    this@MainActivity,
                                    "অ্যাডমিন লগইন সফল হয়েছে",
                                    Toast.LENGTH_SHORT
                                ).show()

                                showTab("admin")
                            }
                        } catch (e: Exception) {
                            mainHandler.post {
                                isEnabled = true

                                Toast.makeText(
                                    this@MainActivity,
                                    "লগইন ব্যর্থ: ${e.message}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            })

            return
        }

        content.addView(TextView(this).apply {
            text = "✓ Supabase admin session active"
            setTextColor(gold)
            textSize = 13f
        })

        val category = EditText(this).apply {
            hint = s(
                "ক্যাটাগরির নাম লিখুন",
                "Category name (e.g. Reality)"
            )
            setTextColor(ink())
        }

        val body = EditText(this).apply {
            hint = s(
                "ইমোজি সহ ক্যাপশন লিখুন",
                "Write a caption with emojis"
            )
            minLines = 3
            setTextColor(ink())
        }

        content.addView(category)
        content.addView(body)

        content.addView(Button(this).apply {
            text = "🚀 " + s(
                "অনলাইনে ক্যাপশন প্রকাশ করুন",
                "Publish caption online"
            )
            isAllCaps = false

            setOnClickListener {
                val catName = category.text.toString().trim()
                val captionText = body.text.toString().trim()

                if (catName.isBlank() || captionText.isBlank()) {
                    Toast.makeText(
                        this@MainActivity,
                        "ক্যাটাগরি ও ক্যাপশন লিখুন",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }

                isEnabled = false

                io.execute {
                    try {
                        val cats = SupabaseApi.getCategories(token)
                        var catId: String? = null

                        for (i in 0 until cats.length()) {
                            val c = cats.getJSONObject(i)

                            if (c.optString("name").equals(catName, true)) {
                                catId = c.optString("id")
                                break
                            }
                        }

                        if (catId == null) {
                            throw IllegalArgumentException(
                                "এই ক্যাটাগরি Supabase-এ নেই। আগে ক্যাটাগরি তৈরি করুন।"
                            )
                        }

                        SupabaseApi.addCaption(token, catId, captionText)

                        mainHandler.post {
                            isEnabled = true
                            body.setText("")
                            category.setText("")

                            Toast.makeText(
                                this@MainActivity,
                                "ক্যাপশন সফলভাবে প্রকাশ হয়েছে",
                                Toast.LENGTH_SHORT
                            ).show()

                            refreshOnlineCaptions()
                            showTab("admin")
                        }
                    } catch (e: Exception) {
                        mainHandler.post {
                            isEnabled = true

                            Toast.makeText(
                                this@MainActivity,
                                "প্রকাশ ব্যর্থ: ${e.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        })

        actionCard(
            "🔄",
            s("অনলাইন ক্যাপশন রিফ্রেশ করুন", "Refresh online captions")
        ) {
            refreshOnlineCaptions()
        }

        actionCard(
            "🚪",
            s("অ্যাডমিন লগআউট", "Admin sign out")
        ) {
            adminToken = null
            prefs.edit().remove("supabase_admin_token").apply()
            showTab("admin")
        }
    }

    private fun openWhatsApp() {
        openUrl("https://wa.me/8801885870363")
    }

    private fun openUrl(url: String) {
        try {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(url)
                )
            )
        } catch (_: Exception) {
            Toast.makeText(
                this@MainActivity,
                s("লিংক খোলা যাচ্ছে না", "Unable to open link"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    override fun onBackPressed() {
        if (currentTab != "home") {
            showTab("home")
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }
}
