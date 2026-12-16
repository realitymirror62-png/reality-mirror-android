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
import java.util.UUID
import java.net.URL
import android.graphics.BitmapFactory
import android.animation.ValueAnimator
import android.animation.ObjectAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.animation.LinearInterpolator
import android.view.animation.AccelerateDecelerateInterpolator


/**
 * Green expanding water-ripple around a circular Reality Mirror logo.
 * The logo remains still inside the view; only the rings expand and fade.
 */
class RippleLogoView(context: android.content.Context, private val logoRes: Int) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val logo = context.getDrawable(logoRes)
    private var phase = 0f
    private var rippleAnimator: ValueAnimator? = null
    private var floatAnimator: ValueAnimator? = null

    init {
        contentDescription = "Reality Mirror animated green ripple logo"
        logo?.setTintList(null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (rippleAnimator == null) {
            rippleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2600L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { phase = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        if (floatAnimator == null) {
            floatAnimator = ValueAnimator.ofFloat(-3.5f * density, 3.5f * density).apply {
                duration = 2100L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { translationY = it.animatedValue as Float }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        rippleAnimator?.cancel()
        rippleAnimator = null
        floatAnimator?.cancel()
        floatAnimator = null
        translationY = 0f
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val size = minOf(width, height).toFloat()
        val maxRadius = size * 0.47f
        val stroke = (2.2f * density).coerceAtLeast(1.5f * density)

        // Three continuous expanding rings; each fades smoothly into the background.
        for (i in 0..2) {
            val p = (phase + i / 3f) % 1f
            val radius = size * (0.23f + 0.24f * p)
            val alpha = ((1f - p) * 175f).toInt().coerceIn(0, 175)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = stroke * (1f - p * 0.35f)
            paint.color = Color.argb(alpha, 0, 235, 85)
            paint.setShadowLayer(9f * density, 0f, 0f, Color.argb(alpha, 0, 255, 75))
            canvas.drawCircle(cx, cy, radius.coerceAtMost(maxRadius), paint)
            paint.clearShadowLayer()
        }

        // Circular green edge and the original app icon; no shake is applied to the logo.
        val logoRadius = size * 0.225f
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(0, 190, 72)
        paint.setShadowLayer(8f * density, 0f, 0f, Color.argb(150, 0, 255, 75))
        canvas.drawCircle(cx, cy, logoRadius + 2f * density, paint)
        paint.clearShadowLayer()

        val save = canvas.save()
        val clip = Path().apply { addCircle(cx, cy, logoRadius, Path.Direction.CW) }
        canvas.clipPath(clip)
        logo?.bounds = RectF(cx - logoRadius, cy - logoRadius, cx + logoRadius, cy + logoRadius).let {
            android.graphics.Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
        }
        logo?.draw(canvas)
        canvas.restoreToCount(save)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * density
        paint.color = Color.argb(230, 115, 255, 155)
        canvas.drawCircle(cx, cy, logoRadius, paint)
    }
}

data class Caption(val text: String, val category: String, val imageUrl: String? = null)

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
    private var initialLoadPending = true
    private var selectedImageUri: Uri? = null
    private var selectedImageMime: String? = null
    private var analyticsSessionId: String = UUID.randomUUID().toString()
    private var analyticsDeviceId: String = ""
    private val analyticsHeartbeat = object : Runnable {
        override fun run() {
            if (analyticsDeviceId.isNotBlank()) {
                io.execute { try { SupabaseApi.recordAnalytics(analyticsSessionId, analyticsDeviceId) } catch (_: Exception) {} }
            }
            mainHandler.postDelayed(this, 120_000)
        }
    }

    private val seed = listOf(
        Caption("🌿 জীবন কখনো সহজ হয় না, তবুও থেমে থাকা যায় না।", "বাস্তবতা"),
        Caption("🤲 আল্লাহর ওপর ভরসা রাখুন, উত্তম সময় আসবেই ইনশাআল্লাহ।", "ইসলামিক"),
        Caption("💔 কিছু নীরবতা হাজারো কথার চেয়েও বেশি কষ্ট দেয়।", "কষ্ট"),
        Caption("✨ নিজের আলোয় জ্বলে উঠুন, অন্যের সঙ্গে তুলনা নয়।", "অনুপ্রেরণা"),
        Caption("❤️ সত্যিকারের ভালোবাসা কথায় নয়, কাজে প্রকাশ পায়।", "ভালোবাসা"),
        Caption("⏳ সময় বদলায়, মানুষ চেনায়, বাস্তবতা শেখায়।", "বাস্তবতা"),
        Caption("🌙 রাত যত গভীর হয়, দোয়ার দরজাও তত আপন মনে হয়।", "ইসলামিক"),
        Caption("😊 হাসির আড়ালেও অনেক না বলা গল্প থাকে।", "জীবন"),
        Caption("🔥 হার মানা নয়, প্রতিটি ব্যর্থতা নতুন শিক্ষা।", "অনুপ্রেরণা"),
        Caption("🕊️ ক্ষমা করতে শিখুন, নিজের শান্তির জন্য।", "জীবন"),
        Caption("💭 সবাই পাশে থাকার কথা বলে, সময় হলে মানুষ চেনা যায়।", "বাস্তবতা"),
        Caption("🌸 সুন্দর মনই মানুষের সবচেয়ে সুন্দর পরিচয়।", "জীবন")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("reality_mirror", MODE_PRIVATE)
        english = prefs.getBoolean("english", false)
        dark = prefs.getBoolean("dark", false)
        favorites.addAll(prefs.getStringSet("favorites", emptySet()) ?: emptySet())
        loadCaptions()
        adminToken = prefs.getString("supabase_admin_token", null)
        analyticsDeviceId = prefs.getString("analytics_device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("analytics_device_id", it).apply()
        }
        io.execute {
            try { SupabaseApi.recordAnalytics(analyticsSessionId, analyticsDeviceId) } catch (_: Exception) {}
        }
        mainHandler.postDelayed(analyticsHeartbeat, 120_000)
        showNetworkLoading()
        refreshOnlineCaptions()
    }

    private fun showNetworkLoading() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(24), dp(28), dp(24))
            setBackgroundColor(Color.rgb(248, 250, 252))
        }
        val logo = RippleLogoView(this, R.drawable.ic_launcher)
        root.addView(logo, LinearLayout.LayoutParams(dp(190), dp(190)))
        root.addView(TextView(this).apply {
            text = "REALITY MIRROR\\nবাস্তবতার আয়না"
            gravity = Gravity.CENTER
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.rgb(25, 42, 65))
            setPadding(0, dp(12), 0, dp(18))
        })
        val progress = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.rgb(30, 170, 95))
        }
        root.addView(progress, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(TextView(this).apply {
            text = "নেটওয়ার্ক সংযোগ করা হচ্ছে…"
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(14), 0, 0)
        })
        setContentView(root)
    }

    private fun refreshOnlineCaptions() {
        io.execute {
            try {
                val remote = SupabaseApi.getCaptions()
                mainHandler.post {
                    captions.addAll(remote.filterNot { online -> captions.any { it.text == online.text } })
                    onlineLoaded = true
                    if (initialLoadPending) {
                        initialLoadPending = false
                        buildShell()
                        showTab("home")
                    } else if (currentTab == "home" || currentTab == "captions" || currentTab == "favorites") {
                        showTab(currentTab)
                    }
                    Toast.makeText(this, "অনলাইন ক্যাপশন আপডেট হয়েছে", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                mainHandler.post {
                    if (initialLoadPending) {
                        initialLoadPending = false
                        buildShell()
                        showTab("home")
                    }
                    Toast.makeText(this, "অনলাইন সংযোগ হয়নি; স্থানীয় ক্যাপশন দেখানো হচ্ছে। নেটওয়ার্ক ফিরে এলে রিফ্রেশ করুন।", Toast.LENGTH_LONG).show()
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
                captions.add(Caption(o.optString("text"), o.optString("category", "নিজস্ব"), o.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" }))
            }
        } catch (_: Exception) {}
    }

    private fun saveCaptions() {
        val arr = JSONArray()
        captions.drop(seed.size).forEach { c ->
            arr.put(JSONObject().put("text", c.text).put("category", c.category).put("imageUrl", c.imageUrl ?: ""))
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
        val logo = RippleLogoView(this, R.drawable.ic_launcher)
        top.addView(logo, LinearLayout.LayoutParams(dp(60), dp(60)))
        val brand = TextView(this).apply {
            text = "REALITY MIRROR\\n${s("বাস্তবতার আয়না", "THE MIRROR OF REALITY")}"
            setTextColor(Color.WHITE); textSize = 16f; setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), 0, 0, 0)
        }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(54), 1f))
        val lang = Button(this).apply {
            text = if (english) "বাংলা" else "EN"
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
            Triple("home", "🏠", s("হোম", "Home")),
            Triple("captions", "✍️", s("ক্যাপশন", "Captions")),
            Triple("favorites", "❤️", s("পছন্দ", "Saved")),
            Triple("settings", "⚙️", s("সেটিংস", "Settings"))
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
        title(s("আসসালামু আলাইকুম 👋", "Welcome back 👋"))
        content.addView(TextView(this).apply {
            text = s("বাস্তবতাকে দেখুন নতুন দৃষ্টিতে।", "See reality through a new perspective.")
            textSize = 14f; setTextColor(muted()); setPadding(0, 0, 0, dp(16))
        })
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        statCard(stats, "📝", captions.size.toString(), s("মোট ক্যাপশন", "Captions"))
        statCard(stats, "🗂️", captions.map { it.category }.distinct().size.toString(), s("ক্যাটাগরি", "Categories"))
        statCard(stats, "❤️", favorites.size.toString(), s("পছন্দ", "Favorites"))
        content.addView(stats)
        if (!onlineLoaded) {
            actionCard("📡", "অনলাইন সংযোগ নেই — আবার চেষ্টা করুন") { refreshOnlineCaptions() }
        }
        section("🚀 " + s("দ্রুত প্রবেশ", "Quick access"))
        actionCard("✍️", s("সব ক্যাপশন দেখুন", "Explore captions")) { showTab("captions") }
        actionCard("❤️", s("আমার পছন্দের ক্যাপশন", "My favorites")) { showTab("favorites") }
        actionCard("🛠️", s("অ্যাডমিন প্যানেল", "Admin panel")) { showTab("admin") }
        section("🌟 " + s("আজকের নির্বাচিত ক্যাপশন", "Featured captions"))
        captions.take(3).forEach { captionCard(it) }
        section("💬 " + s("আমাদের সঙ্গে যোগাযোগ", "Contact us"))
        whatsAppCard(s("WhatsApp-এ যোগাযোগ করুন", "Contact us on WhatsApp"))
    }

    private fun whatsAppCard(label: String) {
        val c = card()
        c.orientation = LinearLayout.HORIZONTAL
        c.gravity = Gravity.CENTER_VERTICAL
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_whatsapp)
            contentDescription = "WhatsApp"
        }
        c.addView(icon, LinearLayout.LayoutParams(dp(34), dp(34)))
        // WhatsApp alone shakes briefly, then rests before the next gentle shake.
        ObjectAnimator.ofFloat(icon, View.ROTATION, 0f, 0f, 0f, -9f, 9f, -7f, 7f, 0f, 0f, 0f).apply {
            duration = 4800L
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
        c.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(ink())
            setPadding(dp(14), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(TextView(this).apply { text = "›"; textSize = 25f; setTextColor(gold) })
        c.setOnClickListener { openWhatsApp() }
        val lp = LinearLayout.LayoutParams(-1, dp(62))
        lp.bottomMargin = dp(9)
        content.addView(c, lp)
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
        c.addView(TextView(this).apply { text = "›"; textSize = 25f; setTextColor(gold) })
        c.setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(-1, dp(62)); lp.bottomMargin = dp(9)
        content.addView(c, lp)
    }

    private fun captionList(list: List<Caption>, showSearch: Boolean) {
        title(if (currentTab == "favorites") s("❤️ পছন্দের ক্যাপশন", "❤️ Saved captions") else s("✍️ ক্যাপশন লাইব্রেরি", "✍️ Caption library"))
        if (showSearch) {
            val input = EditText(this).apply {
                hint = s("ক্যাপশন খুঁজুন...", "Search captions...")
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
                    text = s("কোনো ক্যাপশন পাওয়া যায়নি।", "No captions found.")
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
                text = s("এখনো কোনো ক্যাপশন পছন্দ করা হয়নি।", "No saved captions yet.")
                setTextColor(muted())
            })
        }
    }

    private fun captionCard(c: Caption, parent: LinearLayout = content) {
        val box = card()
        box.addView(TextView(this).apply {
            text = "🏷️ ${c.category}"; textSize = 11f; setTextColor(gold)
        })
        if (!c.imageUrl.isNullOrBlank()) {
            val photo = ImageView(this).apply {
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(if (dark) Color.DKGRAY else Color.LTGRAY)
            }
            box.addView(photo, LinearLayout.LayoutParams(-1, dp(190)))
            io.execute {
                try {
                    val bitmap = URL(c.imageUrl).openStream().use { BitmapFactory.decodeStream(it) }
                    if (bitmap != null) mainHandler.post { photo.setImageBitmap(bitmap) }
                } catch (_: Exception) {}
            }
        }
        box.addView(TextView(this).apply {
            text = c.text; textSize = 16f; setTextColor(ink())
            setPadding(0, dp(9), 0, dp(12))
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val fav = smallButton(if (favorites.contains(c.text)) "❤️" else "🤍") {
            if (!favorites.add(c.text)) favorites.remove(c.text)
            savePrefs(); showTab(currentTab)
        }
        row.addView(fav)
        row.addView(smallButton("📋 " + s("কপি", "Copy")) {
            val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cb.setPrimaryClip(android.content.ClipData.newPlainText("Reality Mirror", c.text))
            Toast.makeText(this, s("কপি হয়েছে", "Copied"), Toast.LENGTH_SHORT).show()
        })
        row.addView(smallButton("📤 " + s("শেয়ার", "Share")) {
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, c.text) }
            startActivity(Intent.createChooser(send, s("শেয়ার করুন", "Share caption")))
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
        title("⚙️ " + s("সেটিংস", "Settings"))
        actionCard("🌐", s("ভাষা পরিবর্তন: ", "Change language: ") + if (english) "English" else "বাংলা") {
            english = !english; savePrefs(); buildShell(); showTab("settings")
        }
        actionCard("🌙", s("ডার্ক / লাইট মোড", "Dark / Light mode")) {
            dark = !dark; savePrefs(); buildShell(); showTab("settings")
        }
        actionCard("💬", s("WhatsApp সাপোর্ট", "WhatsApp support")) { openWhatsApp() }
        actionCard("🌍", s("Reality Mirror ওয়েবসাইট", "Reality Mirror website")) {
            openUrl("https://singular-squirrel-300464.netlify.app/")
        }
        section("ℹ️ " + s("অ্যাপ সম্পর্কে", "About"))
        content.addView(TextView(this).apply {
            text = "Reality Mirror • Version 2.0.0\nবাস্তবতার আয়না 🪞"
            textSize = 14f; setTextColor(muted())
        })
    }

    private fun adminPage() {
        title("🛠️ " + s("অনলাইন অ্যাডমিন প্যানেল", "Online admin panel"))
        val token = adminToken
        if (token == null) {
            content.addView(TextView(this).apply {
                text = s("Supabase Auth দিয়ে অ্যাডমিন ইমেইল ও পাসওয়ার্ড ব্যবহার করে লগইন করুন।", "Sign in with your Supabase admin email and password.")
                textSize = 13f; setTextColor(muted()); setPadding(0, 0, 0, dp(12))
            })
            val email = EditText(this).apply { hint = "Admin email"; inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS; setTextColor(ink()) }
            val password = EditText(this).apply { hint = "Password"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; setTextColor(ink()) }
            content.addView(email); content.addView(password)
            content.addView(Button(this).apply {
                text = "🔐 " + s("নিরাপদে লগইন", "Sign in securely"); isAllCaps = false
                setOnClickListener {
                    val em = email.text.toString().trim(); val pw = password.text.toString()
                    if (em.isBlank() || pw.isBlank()) { Toast.makeText(this@MainActivity, "ইমেইল ও পাসওয়ার্ড দিন", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                    isEnabled = false
                    io.execute {
                        try {
                            val newToken = SupabaseApi.login(em, pw)
                            prefs.edit().putString("supabase_admin_token", newToken).apply()
                            mainHandler.post { adminToken = newToken; Toast.makeText(this, "অ্যাডমিন লগইন সফল", Toast.LENGTH_SHORT).show(); showTab("admin") }
                        } catch (e: Exception) {
                            mainHandler.post { isEnabled = true; Toast.makeText(this, "লগইন হয়নি: ${e.message}", Toast.LENGTH_LONG).show() }
                        }
                    }
                }
            })
            return
        }

        content.addView(TextView(this).apply { text = "✅ Supabase admin session active"; setTextColor(gold); textSize = 13f })
        section("📊 লাইভ অ্যাপ অ্যানালিটিক্স")
        val analyticsText = TextView(this).apply {
            text = "সক্রিয় ব্যবহারকারী: লোড হচ্ছে…\\nআজকের ভিজিট: লোড হচ্ছে…"
            textSize = 15f; setTextColor(ink()); setPadding(0, dp(8), 0, dp(8))
        }
        content.addView(analyticsText)
        io.execute {
            try {
                val a = SupabaseApi.getAnalytics(token)
                mainHandler.post {
                    analyticsText.text = "🟢 সক্রিয় ব্যবহারকারী (শেষ ৫ মিনিট): ${a.optInt("active_users")}\\n📅 আজকের মোট ভিজিট: ${a.optInt("today_visits")}"
                }
            } catch (e: Exception) {
                mainHandler.post { analyticsText.text = "অ্যানালিটিক্স লোড হয়নি: ${e.message}" }
            }
        }

        section("🗂️ নতুন ক্যাটাগরি তৈরি")
        val newCategory = EditText(this).apply { hint = "নতুন ক্যাটাগরির নাম"; setTextColor(ink()) }
        content.addView(newCategory)
        content.addView(Button(this).apply {
            text = "➕ ক্যাটাগরি যোগ করুন"; isAllCaps = false
            setOnClickListener {
                val name = newCategory.text.toString().trim()
                if (name.isBlank()) { Toast.makeText(this@MainActivity, "ক্যাটাগরির নাম লিখুন", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                isEnabled = false
                io.execute {
                    try {
                        SupabaseApi.addCategory(token, name)
                        mainHandler.post { isEnabled = true; newCategory.setText(""); Toast.makeText(this, "নতুন ক্যাটাগরি যোগ হয়েছে", Toast.LENGTH_SHORT).show() }
                    } catch (e: Exception) {
                        mainHandler.post { isEnabled = true; Toast.makeText(this, "ক্যাটাগরি যোগ হয়নি: ${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }
        })

        section("✍️ নতুন ক্যাপশন প্রকাশ")
        val category = EditText(this).apply { hint = "ক্যাটাগরির নাম (আগের বা নতুন)"; setTextColor(ink()) }
        val body = EditText(this).apply { hint = "ইমোজিসহ নতুন ক্যাপশন লিখুন"; minLines = 3; setTextColor(ink()) }
        content.addView(category); content.addView(body)
        content.addView(Button(this).apply {
            text = if (selectedImageUri == null) "🖼️ ছবি নির্বাচন করুন" else "✅ ছবি নির্বাচিত — পরিবর্তন করতে চাপুন"
            isAllCaps = false
            setOnClickListener { chooseCaptionImage() }
        })
        content.addView(Button(this).apply {
            text = "☁️ " + s("অনলাইনে ক্যাপশন যোগ করুন", "Publish caption online"); isAllCaps = false
            setOnClickListener {
                val catName = category.text.toString().trim()
                val captionText = body.text.toString().trim()
                if (catName.isBlank() || captionText.isBlank()) { Toast.makeText(this@MainActivity, "ক্যাটাগরি ও ক্যাপশন লিখুন", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                isEnabled = false
                io.execute {
                    try {
                        val cats = SupabaseApi.getCategories(token)
                        var catId: String? = null
                        for (i in 0 until cats.length()) {
                            val c = cats.getJSONObject(i)
                            if (c.optString("name").equals(catName, true)) { catId = c.optString("id"); break }
                        }
                        if (catId == null) throw IllegalArgumentException("ক্যাটাগরিটি আগে তৈরি করুন")
                        var imageUrl: String? = null
                        val uri = selectedImageUri
                        if (uri != null) {
                            val mime = selectedImageMime ?: "image/jpeg"
                            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: throw IllegalStateException("ছবি পড়া যায়নি")
                            imageUrl = SupabaseApi.uploadImage(token, bytes, mime)
                        }
                        SupabaseApi.addCaption(token, catId, captionText, imageUrl)
                        mainHandler.post {
                            isEnabled = true; body.setText(""); category.setText("")
                            selectedImageUri = null; selectedImageMime = null
                            Toast.makeText(this, "ক্যাপশন অনলাইনে প্রকাশ হয়েছে", Toast.LENGTH_SHORT).show()
                            refreshOnlineCaptions(); showTab("admin")
                        }
                    } catch (e: Exception) {
                        mainHandler.post { isEnabled = true; Toast.makeText(this, "প্রকাশ হয়নি: ${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }
        })
        actionCard("🔄", s("অনলাইন ক্যাপশন রিফ্রেশ", "Refresh online captions")) { refreshOnlineCaptions() }
        actionCard("🚪", s("অ্যাডমিন লগআউট", "Admin sign out")) {
            adminToken = null; prefs.edit().remove("supabase_admin_token").apply(); showTab("admin")
        }
    }

    @Deprecated("Legacy picker callback for minSdk 23 compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)