package com.realitymirror.app

import android.app.Activity
import android.app.DownloadManager
import android.os.Bundle
import android.os.Environment
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.animation.ObjectAnimator
import android.widget.*
import android.webkit.WebView
import android.webkit.WebViewClient
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.Executors
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import org.json.JSONArray
import org.json.JSONObject

data class Caption(val text: String, val category: String, val imageUrl: String? = null)

private class AdminTrendView(context: Context, private val accent: Int) : View(context) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; strokeWidth = 5f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(65, 180, 220, 195); strokeWidth = 1f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(55, 0, 235, 105); style = Paint.Style.FILL }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = dp(18).toFloat(); val right = width - dp(12).toFloat()
        val top = dp(12).toFloat(); val bottom = height - dp(18).toFloat()
        for (i in 0..3) {
            val y = top + (bottom - top) * i / 3f
            canvas.drawLine(left, y, right, y, grid)
        }
        val values = floatArrayOf(.72f, .42f, .68f, .58f, .30f, .25f, .18f)
        val path = android.graphics.Path()
        values.forEachIndexed { index, v ->
            val x = left + (right - left) * index / (values.size - 1)
            val y = top + (bottom - top) * v
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val area = android.graphics.Path(path)
        area.lineTo(right, bottom); area.lineTo(left, bottom); area.close()
        canvas.drawPath(area, fill)
        canvas.drawPath(path, line)
        values.forEachIndexed { index, v ->
            val x = left + (right - left) * index / (values.size - 1)
            val y = top + (bottom - top) * v
            canvas.drawCircle(x, y, dp(4).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            canvas.drawCircle(x, y, dp(2).toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        }
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

// Final reference-inspired admin dashboard and management navigation.
class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private var english = false
    private var dark = false
    private var currentTab = "home"
    private var logoTapCount = 0
    private val resetLogoTapCounter = Runnable { logoTapCount = 0 }
    private val favorites = mutableSetOf<String>()
    private val captions = mutableListOf<Caption>()
    private val io = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var adminToken: String? = null
    private var adminRefreshToken: String? = null
    private var adminRefreshChecked = false
    private var selectedImageBytes: ByteArray? = null
    private var selectedImageMime = "image/jpeg"
    private var selectedImageName = ""
    private var loading = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var appScreen: FrameLayout? = null
    private var connectionOverlay: FrameLayout? = null
    private var internetConnected = true
    private var showingAnalytics = false
    private var adminView = "dashboard"
    private var mainNav: View? = null
    private var whatsappButton: View? = null
    private var appDownloadButton: View? = null
    private var websiteView: WebView? = null
    private var websiteReturnTab = "home"
    private var bannerAdView: AdView? = null
    private var adContainer: FrameLayout? = null
    private var adminDeviceSessionId: String? = null
    private var activeNotices = JSONArray()
    @Volatile private var remoteAdsEnabled = true
    @Volatile private var remoteBannerUnitId = "ca-app-pub-3940256099942544/9214589741"
    @Volatile private var adminSessionCheckRunning = false
    private var activeVisitorCount = "—"
    private var todayVisitorCount = "—"
    @Volatile private var dashboardAnalyticsLoading = false
    @Volatile private var dashboardAnalyticsLoaded = false
    @Volatile private var adsInitialized = false
    private val whatsappPulse = object : Runnable {
        override fun run() {
            val target = whatsappButton
            if (target != null && target.isAttachedToWindow) {
                ObjectAnimator.ofFloat(target, View.TRANSLATION_X, 0f, dp(3).toFloat(), -dp(3).toFloat(), 0f).apply {
                    duration = 420
                    start()
                }
            }
            mainHandler.postDelayed(this, 4500L)
        }
    }
    private val sessionId = UUID.randomUUID().toString()
    private lateinit var deviceId: String
    private val heartbeat = object : Runnable {
        override fun run() {
            io.execute {
                try { SupabaseApi.recordAnalyticsSession(SupabaseApi.PUBLISHABLE_KEY, sessionId, deviceId) }
                catch (_: Exception) {}
            }
            mainHandler.postDelayed(this, 4 * 60 * 1000L)
        }
    }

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

    override fun onResume() {
        super.onResume()
        val token = adminToken ?: return
        val sid = adminDeviceSessionId ?: return
        if (adminSessionCheckRunning) return
        adminSessionCheckRunning = true
        io.execute {
            try {
                val active = SupabaseApi.isAdminDeviceSessionActive(token, sid)
                if (active) SupabaseApi.recordAdminDeviceHeartbeat(token, sid)
                mainHandler.post {
                    adminSessionCheckRunning = false
                    if (!active) {
                        adminToken = null; adminRefreshToken = null; adminDeviceSessionId = null
                        SupabaseApi.setCurrentAdminDeviceSession(null)
                        prefs.edit().remove("supabase_admin_token").remove("supabase_admin_refresh_token").remove("admin_device_session_id").apply()
                        if (currentTab == "admin") showTab("admin")
                        Toast.makeText(this@MainActivity, "এই ফোনের অ্যাডমিন সেশন অন্য ডিভাইস থেকে বাতিল হয়েছে।", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (_: Exception) {
                mainHandler.post { adminSessionCheckRunning = false }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("reality_mirror", MODE_PRIVATE)
        english = prefs.getBoolean("english", false)
        dark = prefs.getBoolean("dark", false)
        favorites.addAll(prefs.getStringSet("favorites", emptySet()) ?: emptySet())
        adminToken = prefs.getString("supabase_admin_token", null)
        adminRefreshToken = prefs.getString("supabase_admin_refresh_token", null)
        adminDeviceSessionId = prefs.getString("admin_device_session_id", null)
        SupabaseApi.setCurrentAdminDeviceSession(adminDeviceSessionId)
        deviceId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown-device"
        loadCaptions()
        buildShell()
        showLoading()
        registerNetworkListener()
        mainHandler.post(heartbeat)
        refreshOnlineCaptions()
        refreshPublicModules()
    }

    private fun hasNetwork(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun setInternetConnected(connected: Boolean) {
        if (internetConnected == connected) {
            if (!connected) showConnectionOverlay()
            return
        }
        internetConnected = connected
        if (connected) {
            hideConnectionOverlay()
            if (!isFinishing) refreshOnlineCaptions()
        } else {
            showConnectionOverlay()
        }
    }

    private fun checkConnectionState() {
        if (!isFinishing) setInternetConnected(hasNetwork())
    }

    private val slowNetworkOverlay = Runnable {
        if (loading && hasNetwork()) showConnectionOverlay()
    }

    private fun showConnectionOverlay() {
        val screen = appScreen ?: return
        if (connectionOverlay != null) return
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(218, 0, 0, 0))
            isClickable = true
            isFocusable = true
        }
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.reality_mirror_logo)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            clipToOutline = true
            elevation = dp(8).toFloat()
        }
        center.addView(ringedIcon(dp(176), logo), LinearLayout.LayoutParams(dp(176), dp(176)))
        center.addView(TextView(this).apply {
            text = if (hasNetwork()) "নেটওয়ার্ক ধীর, অপেক্ষা করুন..." else "ইন্টারনেট সংযোগের অপেক্ষায়..."
            gravity = Gravity.CENTER
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(18), dp(12), 0)
        })
        overlay.addView(center, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        screen.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        connectionOverlay = overlay
    }

    private fun hideConnectionOverlay() {
        mainHandler.removeCallbacks(slowNetworkOverlay)
        val overlay = connectionOverlay ?: return
        (overlay.parent as? ViewGroup)?.removeView(overlay)
        connectionOverlay = null
    }

    private fun registerNetworkListener() {
        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    mainHandler.postDelayed({ checkConnectionState() }, 900)
                }

                override fun onLost(network: Network) {
                    mainHandler.postDelayed({ checkConnectionState() }, 250)
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    mainHandler.post { checkConnectionState() }
                }
            }
            networkCallback = callback
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(callback)
            } else {
                val request = android.net.NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, callback)
            }
            mainHandler.post { checkConnectionState() }
        } catch (_: Exception) {
            mainHandler.post { checkConnectionState() }
        }
    }

    private inner class AnimatedGreenRing(context: Context) : View(context) {
        private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(37, 211, 102)
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
        }
        private var phase = 0f

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val maxRadius = (minOf(width, height) / 2f) - dp(2)
            // Begin just outside the circular logo so the entire expanding ripple remains visible.
            val logoRadius = if (width >= dp(100)) dp(54).toFloat() else dp(28).toFloat()
            val minRadius = minOf(logoRadius + dp(2), maxRadius - dp(2).toFloat())

            for (i in 0..2) {
                val progress = (phase + i / 3f) % 1f
                ripplePaint.alpha = ((1f - progress) * 190).toInt().coerceIn(0, 190)
                ripplePaint.strokeWidth = dp(2).toFloat() * (1f - progress * 0.25f)
                val radius = minRadius + (maxRadius - minRadius) * progress
                canvas.drawCircle(cx, cy, radius, ripplePaint)
            }

            phase = (phase + 0.0065f) % 1f
            if (isShown) postInvalidateDelayed(28L)
        }
    }

    private fun ringedIcon(size: Int, icon: View): FrameLayout {
        return FrameLayout(this).apply {
            addView(AnimatedGreenRing(this@MainActivity), FrameLayout.LayoutParams(-1, -1))
            val iconSize = if (size >= dp(150)) size - dp(64) else if (size >= dp(100)) size - dp(34) else size - dp(12)
            addView(icon, FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER))
        }
    }

    private fun showLoading() {
        content.removeAllViews()
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(48), dp(20), dp(48))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.WHITE, Color.rgb(232, 255, 241), Color.WHITE)
            )
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.reality_mirror_logo)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            clipToOutline = true
        }
        wrap.addView(ringedIcon(dp(176), logo), LinearLayout.LayoutParams(dp(176), dp(176)))
        wrap.addView(TextView(this).apply {
            text = "REALITY MIRROR\nবাস্তবতার আয়না"
            gravity = Gravity.CENTER
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink())
            setPadding(0, dp(12), 0, dp(20))
        })
        val bar = ProgressBar(this).apply { isIndeterminate = true }
        wrap.addView(bar)
        wrap.addView(TextView(this).apply {
            text = if (hasNetwork()) "অনলাইন ক্যাপশন লোড হচ্ছে..." else "ইন্টারনেট সংযোগের অপেক্ষায়..."
            gravity = Gravity.CENTER
            setTextColor(muted())
            setPadding(0, dp(16), 0, dp(8))
        })
        wrap.addView(Button(this).apply {
            text = "🔄 আবার চেষ্টা করুন"
            isAllCaps = false
            setOnClickListener { refreshOnlineCaptions() }
        })
        content.addView(wrap, LinearLayout.LayoutParams(-1, -1))
    }

    private fun refreshOnlineCaptions() {
        if (loading) return
        loading = true
        if (!::content.isInitialized) return
        mainHandler.removeCallbacks(slowNetworkOverlay)
        mainHandler.postDelayed(slowNetworkOverlay, 1800L)
        io.execute {
            try {
                val remote = SupabaseApi.getCaptions()
                mainHandler.post {
                    captions.clear()
                    captions.addAll(remote)
                    loading = false
                    hideConnectionOverlay()
                    if (!showingAnalytics) showTab(currentTab)
                    Toast.makeText(this@MainActivity, "অনলাইন ক্যাপশন আপডেট হয়েছে", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                mainHandler.post {
                    loading = false
                    hideConnectionOverlay()
                    if (captions.isEmpty()) showLoading()
                    else showTab(currentTab)
                    Toast.makeText(this@MainActivity, "লোড হয়নি। ইন্টারনেট দেখে আবার চেষ্টা করুন।", Toast.LENGTH_LONG).show()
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
                captions.add(Caption(o.optString("text"), o.optString("category", "অন্যান্য")))
            }
        } catch (_: Exception) {}
    }

    private fun savePrefs() {
        prefs.edit().putBoolean("english", english).putBoolean("dark", dark)
            .putStringSet("favorites", favorites.toSet()).apply()
    }

    private fun bg() = if (dark) Color.BLACK else Color.WHITE
    private fun surface() = if (dark) Color.rgb(19, 25, 22) else Color.WHITE
    private fun dashboardAccent() = if (dark) Color.rgb(39, 112, 72) else Color.rgb(37, 180, 91)
    private fun ink() = if (dark) Color.WHITE else Color.rgb(30, 38, 52)
    private fun muted() = if (dark) Color.rgb(190, 198, 210) else Color.rgb(105, 115, 130)
    private val gold = Color.rgb(201, 154, 59)
    private fun s(bn: String, en: String) = if (english) en else bn

    private fun initializeAds() {
        if (adsInitialized) {
            loadBannerAd()
            return
        }
        Thread {
            try {
                MobileAds.initialize(applicationContext) {
                    adsInitialized = true
                    mainHandler.post { loadBannerAd() }
                }
            } catch (_: Exception) {
                // Ads must never prevent the app itself from opening.
            }
        }.start()
    }

    private fun loadBannerAd() {
        val container = adContainer ?: return
        if (!remoteAdsEnabled) {
            bannerAdView?.destroy()
            bannerAdView = null
            container.removeAllViews()
            return
        }
        if (!adsInitialized || isFinishing || currentTab == "admin") return
        if (bannerAdView?.parent === container) return
        bannerAdView?.destroy()
        val adView = AdView(this)
        adView.adUnitId = remoteBannerUnitId
        adView.setAdSize(AdSize.BANNER)
        bannerAdView = adView
        container.removeAllViews()
        container.addView(adView, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        adView.loadAd(AdRequest.Builder().build())
    }

    private fun buildShell() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg()) }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(14), dp(14))
            setBackgroundColor(if (dark) Color.rgb(20, 20, 20) else Color.WHITE)
        }
        val brandLogo = ImageView(this).apply {
            setImageResource(R.drawable.reality_mirror_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = adminRound(Color.WHITE, Color.rgb(225, 225, 225), 15)
            clipToOutline = true
            contentDescription = "Reality Mirror main app logo"
            isClickable = true
            isFocusable = true
            setOnClickListener {
                logoTapCount++
                mainHandler.removeCallbacks(resetLogoTapCounter)
                mainHandler.postDelayed(resetLogoTapCounter, 1800L)
                if (logoTapCount >= 7) {
                    logoTapCount = 0
                    mainHandler.removeCallbacks(resetLogoTapCounter)
                    showTab("admin")
                }
            }
        }
        top.addView(brandLogo, LinearLayout.LayoutParams(dp(48), dp(48)))
        top.addView(TextView(this).apply {
            text = "REALITY MIRROR\n${s("বাস্তবতার আয়না", "THE MIRROR OF REALITY")}"
            setTextColor(ink()); textSize = 17f; setTypeface(null, Typeface.BOLD)
            setPadding(dp(10), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        top.addView(Button(this).apply {
            text = if (english) "বাংলা" else "EN"; setTextColor(Color.WHITE)
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener { english = !english; savePrefs(); buildShell(); showTab(currentTab) }
        })
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(18)); setBackgroundColor(bg()) }
        val scroll = ScrollView(this).apply { setBackgroundColor(bg()); addView(content) }
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), dp(6)); setBackgroundColor(surface())
        }
        listOf(Triple("home", "🏠", s("হোম", "Home")), Triple("captions", "✍️", s("ক্যাপশন", "Captions")),
            Triple("favorites", "❤️", s("পছন্দ", "Saved")), Triple("settings", "⚙️", s("সেটিংস", "Settings"))).forEach { item ->
            nav.addView(TextView(this).apply {
                text = "${item.second}\n${item.third}"; gravity = Gravity.CENTER; textSize = 11f
                setTextColor(ink()); setPadding(dp(8), dp(7), dp(8), dp(7))
                setOnClickListener { showTab(item.first) }
            }, LinearLayout.LayoutParams(0, dp(58), 1f))
        }
        mainNav = nav
        val ads = FrameLayout(this).apply {
            setBackgroundColor(bg())
            visibility = if (currentTab == "admin") View.GONE else View.VISIBLE
        }
        adContainer = ads
        root.addView(top)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(ads, LinearLayout.LayoutParams(-1, -2))
        root.addView(nav)
        val screen = FrameLayout(this).apply { setBackgroundColor(bg()) }
        screen.addView(root, FrameLayout.LayoutParams(-1, -1))
        val whatsappIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_whatsapp_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(1), dp(1), dp(1), dp(1))
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            contentDescription = "WhatsApp"
        }
        val whatsapp = ringedIcon(dp(76), whatsappIcon).apply {
            contentDescription = "WhatsApp support"
            setOnClickListener { openWhatsApp() }
        }
        whatsappButton = whatsapp
        screen.addView(whatsapp, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(18), dp(82))
        })
        // Allow the WhatsApp floating button to be dragged anywhere within the app screen.
        var dragDownX = 0f
        var dragDownY = 0f
        var startViewX = 0f
        var startViewY = 0f
        var didDrag = false
        val dragSlop = android.view.ViewConfiguration.get(this).scaledTouchSlop
        whatsapp.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    dragDownX = event.rawX
                    dragDownY = event.rawY
                    startViewX = view.x
                    startViewY = view.y
                    didDrag = false
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - dragDownX
                    val dy = event.rawY - dragDownY
                    if (kotlin.math.abs(dx) > dragSlop || kotlin.math.abs(dy) > dragSlop) didDrag = true
                    if (didDrag) {
                        val maxX = (screen.width - view.width).coerceAtLeast(0)
                        val maxY = (screen.height - view.height).coerceAtLeast(0)
                        val newX = (startViewX + dx).toInt().coerceIn(0, maxX)
                        val newY = (startViewY + dy).toInt().coerceIn(0, maxY)
                        val params = view.layoutParams as FrameLayout.LayoutParams
                        params.gravity = Gravity.TOP or Gravity.START
                        params.leftMargin = newX
                        params.topMargin = newY
                        view.layoutParams = params
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (!didDrag) view.performClick()
                    true
                }
                android.view.MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }

        val downloadButton = TextView(this).apply {
            text = "⬇\nAPK"
            gravity = Gravity.CENTER
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            contentDescription = s("অ্যাপ ডাউনলোড করুন", "Download app")
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(20, 190, 76))
                setStroke(dp(3), Color.rgb(190, 255, 205))
            }
            elevation = dp(10).toFloat()
            setOnClickListener { downloadApk() }
        }
        appDownloadButton = downloadButton
        screen.addView(downloadButton, FrameLayout.LayoutParams(dp(76), dp(76), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(16), dp(158))
        })
        appScreen = screen
        connectionOverlay = null
        setContentView(screen)
        initializeAds()
        if (!hasNetwork()) {
            internetConnected = false
            hideConnectionOverlay()
        }
        window.statusBarColor = if (dark) Color.BLACK else Color.WHITE
        window.navigationBarColor = if (dark) Color.BLACK else Color.WHITE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            window.decorView.systemUiVisibility = if (dark) 0 else
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        mainHandler.removeCallbacks(whatsappPulse)
        mainHandler.postDelayed(whatsappPulse, 4500L)
    }

    private fun showTab(tab: String) {
        currentTab = tab
        adContainer?.visibility = if (tab == "admin") View.GONE else View.VISIBLE
        if (tab != "admin") loadBannerAd()
        appDownloadButton?.visibility = if (tab == "home") View.VISIBLE else View.GONE
        mainNav?.visibility = if (tab == "admin") View.GONE else View.VISIBLE
        showingAnalytics = false
        content.setBackgroundColor(bg())
        (content.parent as? View)?.setBackgroundColor(bg())
        content.setPadding(dp(16), dp(14), dp(16), dp(18))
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
            setColor(if (dark) Color.rgb(19, 25, 22) else Color.WHITE)
            cornerRadius = dp(16).toFloat()
            if (dark) setStroke(dp(1), Color.rgb(38, 74, 54))
        }
    }

    private fun dashboard() {
        // Reality Mirror branded dashboard inspired by the supplied reference.
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(18))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(if (dark) Color.rgb(19, 25, 22) else Color.WHITE)
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), if (dark) Color.rgb(46, 126, 78) else Color.rgb(74, 190, 117))
            }
        }
        panel.addView(TextView(this).apply {
            text = s("আমাদের Reality Mirror | বাস্তবতার আয়নায় আপনাকে স্বাগতম", "Welcome to our Reality Mirror | The Mirror of Reality")
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink())
            setPadding(0, dp(22), 0, dp(5))
        })
        panel.addView(TextView(this).apply {
            text = s("জীবন, অনুভূতি ও নীরব সত্যের শব্দচিত্র।", "A mirror of life, feelings and untold truths.")
            textSize = 14f
            setTextColor(muted())
            setPadding(0, 0, 0, dp(18))
        })

        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        statCard(stats, "✍️", captions.size.toString(), s("ক্যাপশন", "Captions"))
        statCard(stats, "▦", captions.map { it.category }.distinct().size.toString(), s("ক্যাটাগরি", "Categories"))
        statCard(stats, "♥", favorites.size.toString(), s("পছন্দ", "Favorites"))
        panel.addView(stats)

        val explore = Button(this).apply {
            text = s("ক্যাপশন ঘুরে দেখুন  →", "Explore captions  →")
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(37, 99, 235))
                cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { showTab("captions") }
        }
        val exploreLp = LinearLayout.LayoutParams(-1, dp(52))
        exploreLp.topMargin = dp(18)
        panel.addView(explore, exploreLp)

        panel.addView(TextView(this).apply {
            text = s("আমাদের সঙ্গে যুক্ত থাকুন", "Connect with us")
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ink())
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(12))
        })
        val socials = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        dashboardSocial(socials, "f", "Facebook", Color.rgb(24, 119, 242)) {
            openUrl("https://facebook.com/profile.php?id=61579574025423")
        }
        dashboardSocial(socials, "♪", "TikTok", Color.rgb(20, 20, 20)) {
            openUrl("https://www.tiktok.com/@reality_mirror_123")
        }
        dashboardSocial(socials, "▶", "YouTube", Color.rgb(230, 33, 23)) {
            openUrl("https://www.youtube.com/@Reality_Mirror_Official")
        }
        dashboardSocial(socials, "", "WhatsApp", Color.rgb(37, 211, 102)) { openWhatsApp() }
        dashboardSocial(socials, "↗", s("শেয়ার", "Share"), Color.rgb(100, 116, 139)) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "REALITY MIRROR — বাস্তবতার আয়না\nhttps://imaginative-cajeta-c47be8.netlify.app/")
            }
            startActivity(Intent.createChooser(send, s("Reality Mirror শেয়ার করুন", "Share Reality Mirror")))
        }
        panel.addView(socials)
        if (!dark) {
            panel.addView(View(this).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.rgb(37, 180, 91), Color.rgb(190, 245, 211), Color.WHITE)
                )
            }, LinearLayout.LayoutParams(-1, dp(8)))
        } else {
            panel.addView(View(this).apply {
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(Color.rgb(31, 112, 67), Color.rgb(201, 154, 59), Color.rgb(31, 112, 67))
                )
            }, LinearLayout.LayoutParams(-1, dp(4)))
        }
        content.addView(panel)
        if (activeNotices.length() > 0) {
            val notice = activeNotices.optJSONObject(0)
            if (notice != null) {
                val noticeCard = card()
                noticeCard.addView(TextView(this).apply {
                    text = "📢  " + s("সর্বশেষ নোটিশ", "Latest notice")
                    textSize = 13f; setTypeface(null, Typeface.BOLD); setTextColor(dashboardAccent())
                })
                noticeCard.addView(TextView(this).apply {
                    text = notice.optString("title"); textSize = 16f
                    setTypeface(null, Typeface.BOLD); setTextColor(ink()); setPadding(0, dp(6), 0, dp(3))
                })
                noticeCard.addView(TextView(this).apply {
                    text = notice.optString("message"); textSize = 13f; setTextColor(muted())
                })
                content.addView(noticeCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            }
        }

        section("🌟 " + s("জনপ্রিয় ক্যাপশন", "Featured captions"))
        captions.take(3).forEach { captionCard(it) }
        section("⚙️ " + s("দ্রুত প্রবেশ", "Quick access"))
        actionCard("❤️", s("আমার পছন্দের ক্যাপশন", "My favorites")) { showTab("favorites") }
        actionCard("🌐", s("ওয়েবসাইট খুলুন", "Open website")) { openWebsite() }
        actionCard("🔄", s("অনলাইন ক্যাপশন রিফ্রেশ", "Refresh online captions")) { refreshOnlineCaptions() }
    }

    private fun dashboardSocial(parent: LinearLayout, symbol: String, label: String, color: Int, action: () -> Unit) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(2), 0, dp(2), 0)
            setOnClickListener { action() }
        }
        val iconView: View = if (label == "TikTok") {
            ImageView(this).apply {
                setImageResource(R.drawable.ic_tiktok_logo)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(9), dp(9), dp(9), dp(9))
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    setColor(Color.rgb(10, 10, 10))
                    cornerRadius = dp(10).toFloat()
                }
            }
        } else if (label == "WhatsApp") {
            ImageView(this).apply {
                setImageResource(R.drawable.ic_whatsapp_logo)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(5), dp(3), dp(5), dp(3))
                background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
                contentDescription = "WhatsApp"
            }
        } else {
            TextView(this).apply {
                text = symbol
                textSize = 21f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    setColor(color)
                    cornerRadius = dp(10).toFloat()
                }
            }
        }
        item.addView(iconView, LinearLayout.LayoutParams(dp(56), dp(42)))
        item.addView(TextView(this).apply {
            text = label
            textSize = 9f
            gravity = Gravity.CENTER
            setTextColor(muted())
            setPadding(0, dp(5), 0, 0)
        })
        parent.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun statCard(parent: LinearLayout, emoji: String, value: String, label: String) {
        val c = card(); c.gravity = Gravity.CENTER
        c.addView(TextView(this).apply { text = emoji; textSize = 22f; gravity = Gravity.CENTER })
        c.addView(TextView(this).apply { text = value; textSize = 21f; gravity = Gravity.CENTER; setTextColor(ink()); setTypeface(null, Typeface.BOLD) })
        c.addView(TextView(this).apply { text = label; textSize = 10f; gravity = Gravity.CENTER; setTextColor(muted()) })
        val lp = LinearLayout.LayoutParams(0, dp(112), 1f); lp.setMargins(dp(3), 0, dp(3), 0); parent.addView(c, lp)
    }

    private fun section(text: String) {
        content.addView(TextView(this).apply {
            this.text = text; textSize = 17f; setTypeface(null, Typeface.BOLD)
            setTextColor(ink()); setPadding(0, dp(20), 0, dp(10))
        })
    }

    private fun actionCard(icon: String, label: String, action: () -> Unit) {
        val c = card(); c.orientation = LinearLayout.HORIZONTAL; c.gravity = Gravity.CENTER_VERTICAL
        c.addView(TextView(this).apply { text = icon; textSize = 23f; setPadding(0, 0, dp(14), 0) })
        c.addView(TextView(this).apply { text = label; textSize = 15f; setTextColor(ink()) }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(TextView(this).apply { text = "›"; textSize = 25f; setTextColor(gold) })
        c.setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(-1, dp(62)); lp.bottomMargin = dp(9); content.addView(c, lp)
    }

    private fun captionList(list: List<Caption>, showSearch: Boolean) {
        title(if (currentTab == "favorites") s("❤️ পছন্দের ক্যাপশন", "❤️ Saved captions") else s("✍️ ক্যাপশন লাইব্রেরি", "✍️ Caption library"))
        if (showSearch) {
            val input = EditText(this).apply { hint = s("ক্যাপশন খুঁজুন...", "Search captions..."); textSize = 15f; setSingleLine(true); setTextColor(ink()); setHintTextColor(muted()) }
            content.addView(input)
            val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; content.addView(holder)
            fun render(query: String) {
                holder.removeAllViews()
                val filtered = list.filter { it.text.contains(query, true) || it.category.contains(query, true) }
                filtered.forEach { captionCard(it, holder) }
                if (filtered.isEmpty()) holder.addView(TextView(this).apply { text = s("কোনো ক্যাপশন পাওয়া যায়নি।", "No captions found."); setTextColor(muted()) })
            }
            render("")
            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { render(s?.toString() ?: "") }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        } else {
            list.forEach { captionCard(it) }
            if (list.isEmpty()) content.addView(TextView(this).apply { text = s("এখনো কোনো পছন্দের ক্যাপশন সংরক্ষণ করা হয়নি।", "No saved captions yet."); setTextColor(muted()) })
        }
    }

    private fun captionCard(c: Caption, parent: LinearLayout = content) {
        val box = card()
        box.addView(TextView(this).apply { text = "🏷️ ${c.category}"; textSize = 11f; setTextColor(gold) })
        box.addView(TextView(this).apply { text = c.text; textSize = 16f; setTextColor(ink()); setPadding(0, dp(9), 0, dp(12)) })
        if (!c.imageUrl.isNullOrBlank()) {
            val image = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.CENTER_CROP }
            box.addView(image, LinearLayout.LayoutParams(-1, dp(190)))
            io.execute {
                try {
                    val conn = java.net.URL(c.imageUrl).openConnection()
                    conn.connectTimeout = 10000; conn.readTimeout = 15000
                    val bmp = BitmapFactory.decodeStream(conn.getInputStream())
                    mainHandler.post { if (bmp != null) image.setImageBitmap(bmp) }
                } catch (_: Exception) {}
            }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(smallButton(if (favorites.contains(c.text)) "❤️" else "🤍") {
            if (!favorites.add(c.text)) favorites.remove(c.text)
            savePrefs(); showTab(currentTab)
        })
        row.addView(smallButton("📋 " + s("কপি", "Copy")) {
            val cb = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cb.setPrimaryClip(android.content.ClipData.newPlainText("Reality Mirror", c.text))
            Toast.makeText(this@MainActivity, s("কপি হয়েছে", "Copied"), Toast.LENGTH_SHORT).show()
        })
        row.addView(smallButton("📤 " + s("শেয়ার", "Share")) {
            val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, c.text) }
            startActivity(Intent.createChooser(send, s("ক্যাপশন শেয়ার করুন", "Share caption")))
        })
        box.addView(row)
        val lp = LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(10); parent.addView(box, lp)
    }

    private fun smallButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label; textSize = 10f; isAllCaps = false; setTextColor(ink()); setPadding(dp(2), 0, dp(2), 0)
        background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT); setOnClickListener { action() }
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
        actionCard("🌐", s("Reality Mirror ওয়েবসাইট", "Reality Mirror website")) { openWebsite() }
        section("ℹ️ " + s("অ্যাপ সম্পর্কে", "About"))
        content.addView(TextView(this).apply { text = "Reality Mirror — Version 2.0.0\nবাস্তবতার আয়না 🪞"; textSize = 14f; setTextColor(muted()) })
    }

    private fun adminPage() {
        content.setBackgroundColor(Color.BLACK)
        (content.parent as? View)?.setBackgroundColor(Color.BLACK)
        content.setPadding(dp(10), dp(8), dp(10), dp(12))
        if (adminToken == null) {
            adminContentFormPage()
            return
        }
        when (adminView) {
            "management" -> { adminManagementPage(); addAdminBottomNav() }
            "security" -> { adminSecurityPage(); addAdminBottomNav() }
            "notices" -> { adminNoticesPage(); addAdminBottomNav() }
            "ads" -> { adminAdsPage(); addAdminBottomNav() }
            "content" -> { adminContentFormPage(); addAdminBottomNav() }
            "analytics" -> loadAnalytics(adminToken!!)
            else -> adminDashboardScreen()
        }
    }

    private fun adminDashboardScreen() {
        val green = Color.rgb(0, 238, 105)
        val cyan = Color.rgb(0, 204, 235)
        val purple = Color.rgb(190, 65, 255)
        val goldAccent = Color.rgb(255, 185, 0)
        val panel = Color.rgb(4, 18, 14)

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(3), dp(4), dp(8))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.reality_mirror_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = adminRound(Color.WHITE, green, 16)
            clipToOutline = true
            contentDescription = "Reality Mirror app icon"
        }
        brand.addView(logo, LinearLayout.LayoutParams(dp(66), dp(66)))
        brand.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
            addView(TextView(this@MainActivity).apply {
                text = "Reality " + "Mirror"
                textSize = 21f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            addView(TextView(this@MainActivity).apply {
                text = "# বাস্তবতার আয়না"
                textSize = 13f
                setTextColor(Color.rgb(100, 255, 170))
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        brand.addView(adminLogoutControl(), LinearLayout.LayoutParams(dp(46), dp(46)))
        content.addView(brand)

        val hero = adminGlassPanel(green, panel).apply {
            setPadding(dp(16), dp(15), dp(16), dp(15))
        }
        hero.addView(TextView(this).apply {
            text = "স্বাগতম, Admin!"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        hero.addView(TextView(this).apply {
            text = "Reality Mirror-এর প্রশাসনিক প্যানেলে"
            textSize = 13f
            setTextColor(Color.rgb(220, 239, 228))
            setPadding(0, dp(3), 0, dp(10))
        })
        hero.addView(TextView(this).apply {
            text = "✓  আপনার অ্যাক্সেস অনুমোদিত"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(green)
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = adminRound(Color.rgb(3, 48, 24), green, 22)
        })
        content.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        adminColorMetric(stats, "▤", captions.size.toString(), "মোট ক্যাপশন", green)
        adminColorMetric(stats, "▦", captions.map { it.category }.distinct().size.toString(), "মোট ক্যাটাগরি", purple)
        content.addView(stats, LinearLayout.LayoutParams(-1, dp(102)).apply { bottomMargin = dp(8) })
        val stats2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        adminColorMetric(stats2, "♥", favorites.size.toString(), "মোট পছন্দ", cyan)
        adminColorMetric(stats2, "◉", activeVisitorCount, "লাইভ ভিজিটর", goldAccent)
        content.addView(stats2, LinearLayout.LayoutParams(-1, dp(102)).apply { bottomMargin = dp(8) })
        val stats3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        adminColorMetric(stats3, "◷", todayVisitorCount, "আজকের ভিজিটর", cyan)
        content.addView(stats3, LinearLayout.LayoutParams(-1, dp(96)).apply { bottomMargin = dp(10) })
        loadDashboardAnalytics()

        val chartPanel = adminGlassPanel(green, Color.rgb(5, 17, 14))
        chartPanel.addView(TextView(this).apply {
            text = "▮  সাম্প্রতিক কার্যক্রম"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(8))
        })
        chartPanel.addView(AdminTrendView(this, green), LinearLayout.LayoutParams(-1, dp(116)))
        content.addView(chartPanel, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        val quick = adminGlassPanel(green, Color.rgb(5, 17, 14))
        val quickHeader = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        quickHeader.addView(TextView(this).apply {
            text = "⚡  দ্রুত কাজসমূহ"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        quickHeader.addView(TextView(this).apply {
            text = "সব দেখুন  →"
            textSize = 12f
            setTextColor(green)
            setOnClickListener { adminView = "management"; showTab("admin") }
        })
        quick.addView(quickHeader)
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        adminQuickAction(quickRow, "＋", "নতুন\nক্যাপশন", green) { adminView = "content"; showTab("admin") }
        adminQuickAction(quickRow, "▣", "ছবি\nআপলোড", purple) { adminView = "content"; showTab("admin") }
        adminQuickAction(quickRow, "♢", "নোটিশ\nযোগ", cyan) { adminView = "notices"; showTab("admin") }
        adminQuickAction(quickRow, "▦", "নতুন\nক্যাটাগরি", goldAccent) { adminView = "content"; showTab("admin") }
        quick.addView(quickRow, LinearLayout.LayoutParams(-1, dp(92)).apply { topMargin = dp(10) })
        content.addView(quick, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        val navPanel = adminGlassPanel(green, Color.rgb(3, 14, 11))
        val navRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        adminBottomItem(navRow, "⌂", "ড্যাশবোর্ড", true) { adminView = "dashboard"; showTab("admin") }
        adminBottomItem(navRow, "▤", "ম্যানেজমেন্ট", false) { adminView = "management"; showTab("admin") }
        adminBottomItem(navRow, "⚙", "সেটিংস", false) { showTab("settings") }
        adminBottomItem(navRow, "⬡", "সিকিউরিটি", false) { adminView = "security"; showTab("admin") }
        navPanel.addView(navRow)
        content.addView(navPanel)
    }

    private fun adminManagementPage() {
        content.setBackgroundColor(Color.BLACK)
        content.setPadding(dp(10), dp(8), dp(10), dp(12))
        val green = Color.rgb(0, 238, 105)
        val cyan = Color.rgb(0, 204, 235)
        val purple = Color.rgb(190, 65, 255)
        val goldAccent = Color.rgb(255, 185, 0)
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(12)) }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.reality_mirror_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = adminRound(Color.WHITE, green, 16)
            clipToOutline = true
            contentDescription = "Reality Mirror app icon"
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(62), dp(62)))
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0)
            addView(TextView(this@MainActivity).apply { text = "Reality Mirror"; textSize = 20f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
            addView(TextView(this@MainActivity).apply { text = "# বাস্তবতার আয়না"; textSize = 12f; setTextColor(green) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(adminLogoutControl())
        content.addView(header)
        val intro = adminGlassPanel(green, Color.rgb(2, 17, 12)).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        intro.addView(TextView(this).apply {
            text = "▤✎"; textSize = 31f; setTextColor(green); gravity = Gravity.CENTER
            background = adminRound(Color.rgb(4, 55, 31), green, 15)
        }, LinearLayout.LayoutParams(dp(66), dp(66)))
        intro.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
            addView(TextView(this@MainActivity).apply { text = "Reality Mirror-এর সকল প্রশাসনিক অপশন"; textSize = 14f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
            addView(TextView(this@MainActivity).apply { text = "এখান থেকে আপনি সম্পূর্ণ নিয়ন্ত্রণ করতে পারবেন"; textSize = 11f; setTextColor(Color.LTGRAY) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        intro.addView(TextView(this).apply { text = "›"; textSize = 28f; setTextColor(Color.WHITE) })
        content.addView(intro, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        adminManagementCard("▣", "ক্যাপশন ম্যানেজমেন্ট", "ক্যাপশন যোগ, সম্পাদনা ও মুছে ফেলুন", "মোট: ${captions.size}", purple) { adminView = "content"; showTab("admin") }
        adminManagementCard("▦", "ক্যাটাগরি ম্যানেজমেন্ট", "নতুন ক্যাটাগরি তৈরি ও পরিচালনা করুন", "মোট: ${captions.map { it.category }.distinct().size}", cyan) { adminView = "content"; showTab("admin") }
        adminManagementCard("▧", "ছবি ম্যানেজমেন্ট", "ছবি আপলোড ও ক্যাপশনে যুক্ত করুন", "JPG · PNG · WEBP", cyan) { adminView = "content"; showTab("admin") }
        adminManagementCard("⚑", "নোটিশ ম্যানেজমেন্ট", "নোটিশ প্রকাশ, সম্পাদনা ও মুছে ফেলুন", "সার্ভার সংযুক্ত", purple) { adminView = "notices"; showTab("admin") }
        adminManagementCard("▣", "বিজ্ঞাপন নিয়ন্ত্রণ", "ব্যানার বিজ্ঞাপন চালু/বন্ধ ও Unit ID", "AdMob নিয়ন্ত্রণ", goldAccent) { adminView = "ads"; showTab("admin") }
        adminManagementCard("▥", "অ্যানালিটিক্স ও রিপোর্ট", "অ্যাপের পরিসংখ্যান ও রিপোর্ট দেখুন", "লাইভ অ্যাপ অ্যানালিটিক্স", cyan) { adminView = "analytics"; showTab("admin") }
        adminManagementCard("⬡", "নিরাপত্তা ও সেশন", "অন্য ফোনে লগইন হলে আগের ফোনের অ্যাডমিন সেশন বাতিল", "একটি সক্রিয় ফোন", goldAccent) { adminView = "security"; showTab("admin") }
        if (adminView == "security") {
            val security = adminGlassPanel(goldAccent, Color.rgb(8, 18, 13))
            security.addView(TextView(this).apply { text = "নিরাপত্তা ও সেশন"; textSize = 17f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
            security.addView(TextView(this).apply { text = "এই ডিভাইসে অ্যাডমিন সেশন সক্রিয়। প্রয়োজনে নিরাপদে লগআউট করুন।"; textSize = 12f; setTextColor(Color.LTGRAY); setPadding(0, dp(6), 0, dp(10)) })
            security.addView(Button(this).apply {
                text = "🚪 অ্যাডমিন লগআউট"; styleAdminButton(this, outlined = true)
                setOnClickListener {
                    adminToken = null; adminRefreshToken = null; adminRefreshChecked = false
                    prefs.edit().remove("supabase_admin_token").remove("supabase_admin_refresh_token").apply()
                    adminView = "dashboard"; showTab("admin")
                }
            })
            content.addView(security, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
    }


    private fun refreshPublicModules() {
        io.execute {
            try {
                val notices = SupabaseApi.getActiveNotices()
                val adSettings = SupabaseApi.getAdSettings()
                mainHandler.post {
                    activeNotices = notices
                    remoteAdsEnabled = adSettings.optBoolean("banner_enabled", true)
                    remoteBannerUnitId = adSettings.optString("banner_unit_id")
                        .takeIf { it.matches(Regex("ca-app-pub-[0-9]+/[0-9]+")) }
                        ?: "ca-app-pub-3940256099942544/9214589741"
                    loadBannerAd()
                    if (currentTab == "home") showTab("home")
                }
            } catch (_: Exception) {
                // Existing app remains usable if optional Supabase modules are not installed yet.
            }
        }
    }

    private fun adminNoticesPage() {
        val token = adminToken ?: return
        content.addView(TextView(this).apply {
            text = "📢  নোটিশ ম্যানেজমেন্ট"; textSize = 20f
            setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE); setPadding(0, 0, 0, dp(12))
        })
        val heading = EditText(this).apply { hint = "নোটিশের শিরোনাম"; styleAdminInput(this) }
        val message = EditText(this).apply { hint = "নোটিশের বিস্তারিত বার্তা"; minLines = 3; styleAdminInput(this) }
        content.addView(heading, adminFieldParams())
        content.addView(message, adminFieldParams(minHeight = dp(110)))
        content.addView(Button(this).apply {
            text = "＋ নতুন নোটিশ প্রকাশ"; styleAdminButton(this)
            setOnClickListener {
                val h = heading.text.toString().trim()
                val m = message.text.toString().trim()
                if (h.isBlank() || m.isBlank()) { Toast.makeText(this@MainActivity, "শিরোনাম ও বার্তা লিখুন", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                isEnabled = false
                io.execute {
                    try {
                        SupabaseApi.createNotice(token, h, m)
                        val list = SupabaseApi.getAdminNotices(token)
                        mainHandler.post { isEnabled = true; heading.setText(""); message.setText(""); Toast.makeText(this@MainActivity, "নোটিশ প্রকাশ হয়েছে", Toast.LENGTH_SHORT).show(); renderNoticeList(list); refreshPublicModules() }
                    } catch (e: Exception) {
                        mainHandler.post { isEnabled = true; Toast.makeText(this@MainActivity, "নোটিশ প্রকাশ হয়নি: ${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }
        })
        val listHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listHolder)
        io.execute {
            try {
                val list = SupabaseApi.getAdminNotices(token)
                mainHandler.post { renderNoticeList(list, listHolder) }
            } catch (e: Exception) {
                mainHandler.post { listHolder.addView(TextView(this).apply { text = "নোটিশ লোড হয়নি: ${e.message}"; setTextColor(Color.LTGRAY) }) }
            }
        }
    }

    private fun renderNoticeList(list: JSONArray, holder: LinearLayout? = null) {
        val target = holder ?: (content.getChildAt(content.childCount - 1) as? LinearLayout) ?: return
        target.removeAllViews()
        if (list.length() == 0) {
            target.addView(TextView(this).apply { text = "এখনো কোনো নোটিশ নেই।"; setTextColor(Color.LTGRAY); setPadding(0, dp(12), 0, dp(12)) })
            return
        }
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val id = item.optString("id")
            val titleText = item.optString("title")
            val messageText = item.optString("message")
            val active = item.optBoolean("is_active", true)
            val panel = adminGlassPanel(Color.rgb(0, 220, 100), Color.rgb(5, 18, 13))
            panel.addView(TextView(this).apply { text = titleText; textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
            panel.addView(TextView(this).apply { text = messageText; textSize = 12f; setTextColor(Color.LTGRAY); setPadding(0, dp(5), 0, dp(7)) })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(Button(this).apply {
                text = if (active) "বন্ধ করুন" else "প্রকাশ করুন"; styleAdminButton(this, outlined = true)
                setOnClickListener { editNoticeDialog(id, titleText, messageText, !active) }
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
            row.addView(Button(this).apply {
                text = "সম্পাদনা"; styleAdminButton(this, outlined = true)
                setOnClickListener { editNoticeDialog(id, titleText, messageText, active) }
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
            row.addView(Button(this).apply {
                text = "মুছুন"; styleAdminButton(this, outlined = true)
                setOnClickListener {
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("নোটিশ মুছবেন?")
                        .setMessage("এই নোটিশটি স্থায়ীভাবে মুছে যাবে।")
                        .setNegativeButton("না", null)
                        .setPositiveButton("মুছুন") { _, _ ->
                            io.execute {
                                try {
                                    val current = adminToken ?: return@execute
                                    SupabaseApi.deleteNotice(current, id)
                                    val fresh = SupabaseApi.getAdminNotices(current)
                                    mainHandler.post { renderNoticeList(fresh, target); Toast.makeText(this@MainActivity, "নোটিশ মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show(); refreshPublicModules() }
                                } catch (e: Exception) { mainHandler.post { Toast.makeText(this@MainActivity, "মুছতে সমস্যা: ${e.message}", Toast.LENGTH_LONG).show() } }
                            }
                        }.show()
                }
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
            panel.addView(row)
            target.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
        }
    }

    private fun editNoticeDialog(id: String, oldTitle: String, oldMessage: String, active: Boolean) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), 0) }
        val h = EditText(this).apply { setText(oldTitle); hint = "শিরোনাম" }
        val m = EditText(this).apply { setText(oldMessage); hint = "বার্তা"; minLines = 3 }
        box.addView(h); box.addView(m)
        android.app.AlertDialog.Builder(this)
            .setTitle("নোটিশ সম্পাদনা")
            .setView(box)
            .setNegativeButton("বাতিল", null)
            .setPositiveButton("সংরক্ষণ") { _, _ ->
                io.execute {
                    try {
                        val current = adminToken ?: return@execute
                        SupabaseApi.updateNotice(current, id, h.text.toString(), m.text.toString(), active)
                        val fresh = SupabaseApi.getAdminNotices(current)
                        mainHandler.post { renderNoticeList(fresh); Toast.makeText(this@MainActivity, "নোটিশ আপডেট হয়েছে", Toast.LENGTH_SHORT).show(); refreshPublicModules() }
                    } catch (e: Exception) { mainHandler.post { Toast.makeText(this@MainActivity, "আপডেট হয়নি: ${e.message}", Toast.LENGTH_LONG).show() } }
                }
            }.show()
    }

    private fun adminAdsPage() {
        val token = adminToken ?: return
        content.addView(TextView(this).apply {
            text = "▣  বিজ্ঞাপন নিয়ন্ত্রণ"; textSize = 20f
            setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE); setPadding(0, 0, 0, dp(12))
        })
        val enabled = CheckBox(this).apply {
            text = "অ্যাপে ব্যানার বিজ্ঞাপন চালু রাখুন"
            setTextColor(Color.WHITE); buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(0, 238, 105))
            isChecked = remoteAdsEnabled
        }
        val unit = EditText(this).apply { hint = "AdMob Banner Unit ID"; setText(remoteBannerUnitId); styleAdminInput(this) }
        content.addView(enabled, adminFieldParams())
        content.addView(unit, adminFieldParams())
        content.addView(TextView(this).apply {
            text = "পরীক্ষার সময় Google Test Ad Unit ব্যবহার করাই নিরাপদ। নিজের বিজ্ঞাপনে নিজে ক্লিক করবেন না।"
            textSize = 12f; setTextColor(Color.LTGRAY); setPadding(0, 0, 0, dp(12))
        })
        content.addView(Button(this).apply {
            text = "সংরক্ষণ করুন"; styleAdminButton(this)
            setOnClickListener {
                isEnabled = false
                io.execute {
                    try {
                        val current = adminToken ?: return@execute
                        val newUnit = unit.text.toString().trim().ifBlank { "ca-app-pub-3940256099942544/9214589741" }
                        SupabaseApi.updateAdSettings(current, enabled.isChecked, newUnit)
                        mainHandler.post {
                            isEnabled = true
                            remoteAdsEnabled = enabled.isChecked
                            remoteBannerUnitId = newUnit
                            Toast.makeText(this@MainActivity, "বিজ্ঞাপন সেটিংস সংরক্ষিত হয়েছে", Toast.LENGTH_SHORT).show()
                            loadBannerAd()
                        }
                    } catch (e: Exception) { mainHandler.post { isEnabled = true; Toast.makeText(this@MainActivity, "সংরক্ষণ হয়নি: ${e.message}", Toast.LENGTH_LONG).show() } }
                }
            }
        })
    }

    private fun adminSecurityPage() {
        val token = adminToken ?: return
        val sid = adminDeviceSessionId
        content.addView(TextView(this).apply {
            text = "⬡  নিরাপত্তা ও ডিভাইস সেশন"; textSize = 20f
            setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE); setPadding(0, 0, 0, dp(12))
        })
        content.addView(TextView(this).apply {
            text = "নতুন ফোনে একই অ্যাডমিন অ্যাকাউন্ট দিয়ে লগইন করলে আগের ফোনের অ্যাপ-সেশন স্বয়ংক্রিয়ভাবে বাতিল হবে।"
            textSize = 13f; setTextColor(Color.LTGRAY); setPadding(0, 0, 0, dp(14))
        })
        content.addView(Button(this).apply {
            text = "অন্য সব ফোনের অ্যাডমিন সেশন বাতিল করুন"; styleAdminButton(this, outlined = true)
            setOnClickListener {
                if (sid.isNullOrBlank()) { Toast.makeText(this@MainActivity, "সেশন আইডি পাওয়া যায়নি; আবার লগইন করুন", Toast.LENGTH_LONG).show(); return@setOnClickListener }
                isEnabled = false
                io.execute {
                    try {
                        SupabaseApi.registerAdminDeviceSession(token, sid, deviceId, Build.MODEL ?: "Android")
                        mainHandler.post { isEnabled = true; Toast.makeText(this@MainActivity, "এই ফোন ছাড়া অন্য সব সেশন বাতিল হয়েছে", Toast.LENGTH_LONG).show() }
                    } catch (e: Exception) { mainHandler.post { isEnabled = true; Toast.makeText(this@MainActivity, "কাজ হয়নি: ${e.message}", Toast.LENGTH_LONG).show() } }
                }
            }
        })
        content.addView(Button(this).apply {
            text = "🚪 এই ফোন থেকে লগআউট"; styleAdminButton(this)
            setOnClickListener {
                logoutAdmin()
            }
        })
    }

    private fun adminManagementCard(icon: String, heading: String, detail: String, count: String, accent: Int, action: () -> Unit) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(4, 29, 20), Color.rgb(3, 12, 11), Color.rgb(5, 26, 20))
            ).apply { cornerRadius = dp(18).toFloat(); setStroke(dp(1), accent) }
            isClickable = true; isFocusable = true; setOnClickListener { action() }
        }
        item.addView(TextView(this).apply {
            text = icon; textSize = 29f; gravity = Gravity.CENTER; setTextColor(accent)
            background = adminRound(Color.rgb(5, 40, 31), accent, 19)
        }, LinearLayout.LayoutParams(dp(76), dp(76)))
        item.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(4), 0)
            addView(TextView(this@MainActivity).apply { text = heading; textSize = 15f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
            addView(TextView(this@MainActivity).apply { text = detail; textSize = 11f; setTextColor(Color.LTGRAY); setPadding(0, dp(2), 0, dp(5)) })
            addView(TextView(this@MainActivity).apply {
                text = count; textSize = 10f; setTextColor(accent); setPadding(dp(7), dp(3), dp(7), dp(3))
                background = adminRound(Color.rgb(3, 37, 24), accent, 15)
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        item.addView(TextView(this).apply { text = "›"; textSize = 28f; setTextColor(Color.WHITE) })
        content.addView(item, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
    }

    private fun adminContentFormPage() {
        content.setBackgroundColor(Color.BLACK)

        (content.parent as? View)?.setBackgroundColor(Color.BLACK)
        content.setPadding(dp(12), dp(10), dp(12), dp(18))

        val adminHero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(3, 28, 17), Color.rgb(5, 13, 10), Color.rgb(10, 35, 22))
            ).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.rgb(34, 211, 112))
            }
        }
        val adminTop = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val gear = TextView(this).apply {
            text = "⚙"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(91, 255, 160))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(5, 55, 29))
                setStroke(dp(1), Color.rgb(40, 220, 112))
            }
        }
        adminTop.addView(gear, LinearLayout.LayoutParams(dp(54), dp(54)))
        adminTop.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(TextView(this@MainActivity).apply {
                text = "REALITY MIRROR"
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })
            addView(TextView(this@MainActivity).apply {
                text = s("ADMIN CONTROL CENTER", "ADMIN CONTROL CENTER")
                textSize = 10f
                setTextColor(Color.rgb(79, 230, 139))
            })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        adminHero.addView(adminTop)
        adminHero.addView(TextView(this).apply {
            text = s("স্বাগতম, Admin!", "Welcome, Admin!")
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(18), 0, dp(4))
        })
        adminHero.addView(TextView(this).apply {
            text = s("Reality Mirror-এর নিয়ন্ত্রণ এখন আপনার হাতে", "Your Reality Mirror control center")
            textSize = 13f
            setTextColor(Color.rgb(184, 211, 194))
        })
        content.addView(adminHero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        val overview = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        adminMetric(overview, captions.size.toString(), s("মোট ক্যাপশন", "Captions"), "▤", Color.rgb(40, 220, 112))
        adminMetric(overview, captions.map { it.category }.distinct().size.toString(), s("ক্যাটাগরি", "Categories"), "▦", Color.rgb(190, 105, 255))
        adminMetric(overview, favorites.size.toString(), s("পছন্দ", "Saved"), "♥", Color.rgb(40, 190, 235))
        content.addView(overview, LinearLayout.LayoutParams(-1, dp(108)).apply { bottomMargin = dp(12) })

        content.addView(TextView(this).apply {
            text = s("কনটেন্ট ম্যানেজমেন্ট", "CONTENT MANAGEMENT")
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.rgb(90, 232, 145))
            setPadding(dp(3), dp(4), 0, dp(10))
        })
        val token = adminToken
        if (token == null) {
            content.addView(TextView(this).apply {
                text = s("Supabase Auth দিয়ে অ্যাডমিন ইমেইল ও পাসওয়ার্ড দিয়ে লগইন করুন।", "Sign in with your Supabase admin email and password.")
                textSize = 13f; setTextColor(muted()); setPadding(0, 0, 0, dp(12))
            })
            val email = EditText(this).apply { hint = "Admin email"; inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS; styleAdminInput(this) }
            val password = EditText(this).apply { hint = "Password"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; styleAdminInput(this) }
            content.addView(email, adminFieldParams())
            content.addView(password, adminFieldParams())
            content.addView(Button(this).apply {
                text = "🔐 " + s("নিরাপদে লগইন করুন", "Sign in securely"); isAllCaps = false
                styleAdminButton(this)
                setOnClickListener {
                    val em = email.text.toString().trim(); val pw = password.text.toString()
                    if (em.isBlank() || pw.isBlank()) { Toast.makeText(this@MainActivity, "ইমেইল ও পাসওয়ার্ড লিখুন", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                    isEnabled = false
                    io.execute {
                        try {
                            val session = SupabaseApi.login(em, pw)
                            val newToken = session.getString("access_token")
                            val newRefreshToken = session.optString("refresh_token")
                            val newDeviceSessionId = UUID.randomUUID().toString()
                            SupabaseApi.registerAdminDeviceSession(newToken, newDeviceSessionId, deviceId, Build.MODEL ?: "Android")
                            prefs.edit()
                                .putString("supabase_admin_token", newToken)
                                .putString("supabase_admin_refresh_token", newRefreshToken)
                                .putString("admin_device_session_id", newDeviceSessionId)
                                .apply()
                            mainHandler.post {
                                adminToken = newToken
                                adminRefreshToken = newRefreshToken
                                adminDeviceSessionId = prefs.getString("admin_device_session_id", null)
                                SupabaseApi.setCurrentAdminDeviceSession(adminDeviceSessionId)
                                adminRefreshChecked = true
                                Toast.makeText(this@MainActivity, "অ্যাডমিন লগইন সফল হয়েছে", Toast.LENGTH_SHORT).show()
                                showTab("admin")
                            }
                        } catch (e: Exception) {
                            mainHandler.post { isEnabled = true; Toast.makeText(this@MainActivity, "লগইন ব্যর্থ: ${e.message}", Toast.LENGTH_LONG).show() }
                        }
                    }
                }
            })
            return
        }
        if (!adminRefreshChecked && !adminRefreshToken.isNullOrBlank()) {
            adminRefreshChecked = true
            val savedRefreshToken = adminRefreshToken!!
            io.execute {
                try {
                    val session = SupabaseApi.refreshAdminSession(savedRefreshToken)
                    val newAccess = session.getString("access_token")
                    val newRefresh = session.optString("refresh_token", savedRefreshToken)
                    var sid = adminDeviceSessionId
                    if (sid.isNullOrBlank()) {
                        sid = UUID.randomUUID().toString()
                        SupabaseApi.registerAdminDeviceSession(newAccess, sid, deviceId, Build.MODEL ?: "Android")
                    } else {
                        if (!SupabaseApi.isAdminDeviceSessionActive(newAccess, sid)) {
                            throw IllegalStateException("এই ডিভাইসের অ্যাডমিন সেশন বাতিল হয়েছে। নতুন ফোনে লগইন করা হয়েছে।")
                        }
                        SupabaseApi.setCurrentAdminDeviceSession(sid)
                        SupabaseApi.recordAdminDeviceHeartbeat(newAccess, sid)
                    }
                    prefs.edit()
                        .putString("supabase_admin_token", newAccess)
                        .putString("supabase_admin_refresh_token", newRefresh)
                        .putString("admin_device_session_id", sid)
                        .apply()
                    mainHandler.post {
                        adminToken = newAccess
                        adminRefreshToken = newRefresh
                        adminDeviceSessionId = sid
                        SupabaseApi.setCurrentAdminDeviceSession(sid)
                    }
                } catch (e: Exception) {
                    if (e.message?.contains("সেশন বাতিল হয়েছে") == true) {
                        mainHandler.post {
                            logoutAdmin()
                            Toast.makeText(this@MainActivity, "অন্য ফোনে লগইন হওয়ায় এই ফোনের অ্যাডমিন সেশন বন্ধ হয়েছে।", Toast.LENGTH_LONG).show()
                        }
                    }
                    // Temporary network errors do not sign the admin out.
                }
            }
        }
        content.addView(TextView(this).apply { text = "✓ Supabase admin session active"; setTextColor(gold); textSize = 13f })
        val category = EditText(this).apply { hint = s("ক্যাটাগরি নির্বাচন বা নাম লিখুন", "Category name"); styleAdminInput(this) }
        val body = EditText(this).apply { hint = s("ইমোজি সহ ক্যাপশন লিখুন", "Write a caption with emojis"); minLines = 3; styleAdminInput(this) }
        val imageStatus = TextView(this).apply { tag = "imageStatus"; text = s("কোনো ছবি নির্বাচন করা হয়নি", "No image selected"); setTextColor(Color.rgb(168, 190, 176)); setPadding(dp(12), dp(10), dp(12), dp(10)) }
        content.addView(category, adminFieldParams())
        content.addView(Button(this).apply {
            text = "＋ " + s("নতুন ক্যাটাগরি তৈরি", "Create new category"); isAllCaps = false
            styleAdminButton(this, outlined = true)
            setOnClickListener {
                val name = category.text.toString().trim()
                if (name.isBlank()) { Toast.makeText(this@MainActivity, "ক্যাটাগরির নাম লিখুন", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                isEnabled = false
                io.execute {
                    try { SupabaseApi.addCategory(token, name); mainHandler.post { isEnabled = true; Toast.makeText(this@MainActivity, "নতুন ক্যাটাগরি তৈরি হয়েছে", Toast.LENGTH_SHORT).show() } }
                    catch (e: Exception) { mainHandler.post { isEnabled = true; Toast.makeText(this@MainActivity, "ক্যাটাগরি তৈরি হয়নি: ${e.message}", Toast.LENGTH_LONG).show() } }
                }
            }
        })
        content.addView(body, adminFieldParams(minHeight = dp(112)))
        content.addView(Button(this).apply {
            text = "▣  " + s("ছবি নির্বাচন করুন", "Choose an image"); isAllCaps = false
            styleAdminButton(this, outlined = true)
            setOnClickListener {
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
                startActivityForResult(intent, PICK_IMAGE)
            }
        })
        content.addView(imageStatus, adminFieldParams())
        content.addView(Button(this).apply {
            text = "↗  " + s("অনলাইনে ক্যাপশন প্রকাশ করুন", "Publish caption online"); isAllCaps = false
            styleAdminButton(this)
            setOnClickListener {
                val catName = category.text.toString().trim(); val captionText = body.text.toString().trim()
                if (catName.isBlank() || captionText.isBlank()) { Toast.makeText(this@MainActivity, "ক্যাটাগরি ও ক্যাপশন লিখুন", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                isEnabled = false
                val bytes = selectedImageBytes; val mime = selectedImageMime
                io.execute {
                    try {
                        val cats = SupabaseApi.getCategories(token)
                        var catId: String? = null
                        for (i in 0 until cats.length()) {
                            val c = cats.getJSONObject(i)
                            if (c.optString("name").equals(catName, true)) { catId = c.optString("id"); break }
                        }
                        if (catId == null) throw IllegalArgumentException("এই ক্যাটাগরি তৈরি/নির্বাচন করুন")
                        val imageUrl = if (bytes != null) SupabaseApi.uploadImage(token, bytes, mime) else null
                        SupabaseApi.addCaption(token, catId, captionText, imageUrl)
                        mainHandler.post {
                            isEnabled = true; body.setText(""); selectedImageBytes = null; selectedImageName = ""; imageStatus.text = "কোনো ছবি নির্বাচন করা হয়নি"
                            Toast.makeText(this@MainActivity, "ক্যাপশন সফলভাবে প্রকাশ হয়েছে", Toast.LENGTH_SHORT).show()
                            refreshOnlineCaptions(); showTab("admin")
                        }
                    } catch (e: Exception) {
                        mainHandler.post { isEnabled = true; Toast.makeText(this@MainActivity, "প্রকাশ ব্যর্থ: ${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }
            }
        })
        actionCard("📊", s("লাইভ অ্যাপ অ্যানালিটিক্স", "Live app analytics")) { loadAnalytics(token) }
        actionCard("🔄", s("অনলাইন ক্যাপশন রিফ্রেশ করুন", "Refresh online captions")) { refreshOnlineCaptions() }
        actionCard("🚪", s("অ্যাডমিন লগআউট", "Admin sign out")) {
            logoutAdmin()
        }
    }

    private fun adminGlassPanel(stroke: Int, fill: Int): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(5, 37, 24), fill, Color.rgb(3, 15, 12))
            ).apply { cornerRadius = dp(20).toFloat(); setStroke(dp(1), stroke) }
        }

    private fun adminRound(fill: Int, stroke: Int, radius: Int) =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(fill); cornerRadius = dp(radius).toFloat(); setStroke(dp(1), stroke)
        }

    private fun logoutAdmin() {
        val token = adminToken
        val sid = adminDeviceSessionId
        if (!token.isNullOrBlank() && !sid.isNullOrBlank()) {
            io.execute { try { SupabaseApi.revokeAdminDeviceSession(token, sid) } catch (_: Exception) {} }
        }
        adminToken = null
        adminRefreshToken = null
        adminDeviceSessionId = null
        adminRefreshChecked = false
        SupabaseApi.setCurrentAdminDeviceSession(null)
        prefs.edit().remove("supabase_admin_token")
            .remove("supabase_admin_refresh_token")
            .remove("admin_device_session_id").apply()
        adminView = "dashboard"
        showTab("admin")
    }

    private fun adminLogoutControl(): View {
        val control = FrameLayout(this).apply {
            background = adminRound(Color.rgb(4, 35, 24), Color.rgb(0, 220, 95), 14)
            isClickable = true
            isFocusable = true
            contentDescription = "Admin logout"
            setOnClickListener {
                logoutAdmin()
            }
        }
        control.addView(object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.STROKE
                strokeWidth = dp(2).toFloat()
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val cx = width / 2f
                val cy = height / 2f
                val w = dp(22).toFloat()
                val h = dp(24).toFloat()
                val left = cx - w / 2f
                val top = cy - h / 2f
                canvas.drawLine(left + w * .55f, top, left + w, top, paint)
                canvas.drawLine(left + w, top, left + w, top + h, paint)
                canvas.drawLine(left + w, top + h, left + w * .55f, top + h, paint)
                canvas.drawLine(left + w * .55f, top, left + w * .55f, top + h, paint)
                canvas.drawLine(left - w * .15f, cy, left + w * .65f, cy, paint)
                canvas.drawLine(left + w * .35f, cy - dp(6), left + w * .65f, cy, paint)
                canvas.drawLine(left + w * .35f, cy + dp(6), left + w * .65f, cy, paint)
            }
        }, FrameLayout.LayoutParams(-1, -1))
        return control
    }

    private fun adminColorMetric(parent: LinearLayout, icon: String, value: String, label: String, accent: Int) {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(8), dp(7))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(8, 36, 23), Color.rgb(8, 16, 18))
            ).apply { cornerRadius = dp(17).toFloat(); setStroke(dp(1), accent) }
        }
        tile.addView(TextView(this).apply { text = icon; textSize = 21f; setTextColor(accent) })
        tile.addView(TextView(this).apply { text = value; textSize = 22f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) })
        tile.addView(TextView(this).apply { text = label; textSize = 10f; setTextColor(Color.LTGRAY) })
        parent.addView(tile, LinearLayout.LayoutParams(0, -1, 1f).apply {
            if (parent.childCount > 0) leftMargin = dp(6)
        })
    }

    private fun adminQuickAction(parent: LinearLayout, icon: String, label: String, accent: Int, action: () -> Unit) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(7), dp(3), dp(7))
            background = adminRound(Color.rgb(5, 35, 21), accent, 14)
            setOnClickListener { action() }
        }
        item.addView(TextView(this).apply {
            text = icon; textSize = 25f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = adminRound(Color.rgb(4, 55, 31), accent, 15)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply { bottomMargin = dp(4) }
        })
        item.addView(TextView(this).apply { text = label; textSize = 10f; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
        parent.addView(item, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
    }

    private fun adminBottomItem(parent: LinearLayout, icon: String, label: String, selected: Boolean, action: () -> Unit) {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(5))
            background = if (selected) adminRound(Color.rgb(3, 55, 27), Color.rgb(0, 240, 100), 14)
                else android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener { action() }
        }
        item.addView(TextView(this).apply {
            text = icon; textSize = 23f
            setTextColor(if (selected) Color.rgb(0, 255, 110) else Color.WHITE)
            gravity = Gravity.CENTER
            background = adminRound(if (selected) Color.rgb(3, 55, 27) else Color.rgb(5, 25, 18),
                if (selected) Color.rgb(0, 240, 100) else Color.rgb(55, 95, 75), 14)
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply { bottomMargin = dp(2) }
        })
        item.addView(TextView(this).apply { text = label; textSize = 9f; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
        parent.addView(item, LinearLayout.LayoutParams(0, dp(58), 1f))
    }

    private fun addAdminBottomNav() {
        val nav = adminGlassPanel(Color.rgb(0, 220, 95), Color.rgb(2, 15, 10))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        adminBottomItem(row, "⌂", "ড্যাশবোর্ড", false) { adminView = "dashboard"; showTab("admin") }
        adminBottomItem(row, "▤", "ম্যানেজমেন্ট", true) { adminView = "management"; showTab("admin") }
        adminBottomItem(row, "⚙", "সেটিংস", false) { showTab("settings") }
        adminBottomItem(row, "⬡", "সিকিউরিটি", false) { adminView = "security"; showTab("admin") }
        nav.addView(row)
        content.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }

    private fun adminMetric(parent: LinearLayout, value: String, label: String, symbol: String, accent: Int) {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(8), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(12, 22, 17))
                cornerRadius = dp(17).toFloat()
                setStroke(dp(1), accent)
            }
        }
        tile.addView(TextView(this).apply {
            text = symbol
            textSize = 19f
            setTextColor(accent)
        })
        tile.addView(TextView(this).apply {
            text = value
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        tile.addView(TextView(this).apply {
            text = label
            textSize = 10f
            setTextColor(Color.rgb(184, 201, 190))
            maxLines = 1
        })
        parent.addView(tile, LinearLayout.LayoutParams(0, -1, 1f).apply {
            setMargins(dp(3), 0, dp(3), 0)
        })
    }

    private fun adminFieldParams(minHeight: Int = dp(54)): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, minHeight).apply { bottomMargin = dp(12) }

    private fun adminInputBackground(): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.rgb(10, 20, 15))
            cornerRadius = dp(13).toFloat()
            setStroke(dp(1), Color.rgb(42, 112, 69))
        }

    private fun styleAdminInput(field: EditText) {
        field.setTextColor(Color.WHITE)
        field.setHintTextColor(Color.rgb(132, 153, 139))
        field.textSize = 15f
        field.setPadding(dp(14), dp(13), dp(14), dp(13))
        field.background = adminInputBackground()
        field.setSingleLine(false)
    }

    private fun styleAdminButton(button: Button, outlined: Boolean = false) {
        button.isAllCaps = false
        button.textSize = 14f
        button.setTypeface(null, Typeface.BOLD)
        button.setTextColor(if (outlined) Color.rgb(100, 245, 151) else Color.WHITE)
        button.minimumHeight = dp(54)
        button.setPadding(dp(14), dp(10), dp(14), dp(10))
        button.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            if (outlined) intArrayOf(Color.rgb(7, 27, 17), Color.rgb(9, 36, 22))
            else intArrayOf(Color.rgb(13, 132, 65), Color.rgb(24, 185, 91))
        ).apply {
            cornerRadius = dp(13).toFloat()
            setStroke(dp(1), if (outlined) Color.rgb(38, 174, 91) else Color.rgb(54, 220, 119))
        }
        button.stateListAnimator = null
    }

    private fun adminSectionTitle(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 12f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.rgb(91, 231, 145))
        setPadding(dp(3), dp(14), 0, dp(9))
    }


    private fun loadDashboardAnalytics() {
        val token = adminToken ?: return
        if (dashboardAnalyticsLoading || dashboardAnalyticsLoaded) return
        dashboardAnalyticsLoading = true
        io.execute {
            try {
                val data = SupabaseApi.getAnalytics(token)
                mainHandler.post {
                    activeVisitorCount = data.optInt("active_users", 0).toString()
                    todayVisitorCount = data.optInt("today_visits", 0).toString()
                    dashboardAnalyticsLoading = false
                    dashboardAnalyticsLoaded = true
                    if (currentTab == "admin" && adminView == "dashboard") showTab("admin")
                }
            } catch (_: Exception) {
                mainHandler.post { dashboardAnalyticsLoading = false }
            }
        }
    }

    private fun loadAnalytics(token: String) {
        showingAnalytics = true
        Toast.makeText(this, "অ্যানালিটিক্স লোড হচ্ছে...", Toast.LENGTH_SHORT).show()
        io.execute {
            try {
                val data = SupabaseApi.getAnalytics(token)
                mainHandler.post {
                    val active = data.optInt("active_users", 0)
                    val today = data.optInt("today_visits", 0)
                    val green = Color.rgb(37, 211, 102)
                    val goldAccent = Color.rgb(245, 201, 66)
                    val panelBg = Color.rgb(5, 15, 10)
                    content.removeAllViews()
                    content.setBackgroundColor(Color.BLACK)
                    (content.parent as? View)?.setBackgroundColor(Color.BLACK)
                    content.setPadding(dp(12), dp(14), dp(12), dp(22))

                    val brand = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(8), dp(4), dp(8), dp(14))
                    }
                    val brandLogo = ImageView(this).apply {
                        setImageResource(R.drawable.reality_mirror_logo)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                    brand.addView(brandLogo, LinearLayout.LayoutParams(dp(54), dp(54)))
                    brand.addView(TextView(this).apply {
                        text = "REALITY MIRROR\\nবাস্তবতার আয়না"
                        textSize = 17f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        setPadding(dp(12), 0, 0, 0)
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    content.addView(brand)

                    val hero = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(18), dp(18), dp(18), dp(18))
                        background = android.graphics.drawable.GradientDrawable(
                            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                            intArrayOf(Color.rgb(8, 30, 17), panelBg, Color.rgb(12, 24, 14))
                        ).apply {
                            cornerRadius = dp(24).toFloat()
                            setStroke(dp(2), goldAccent)
                        }
                    }
                    val heroTop = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    heroTop.addView(TextView(this).apply {
                        text = "▮▮▮  LIVE APP ANALYTICS"
                        textSize = 15f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(green)
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    val liveBadge = TextView(this).apply {
                        text = if (hasNetwork()) "●  LIVE" else "●  OFFLINE"
                        textSize = 12f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(if (hasNetwork()) green else Color.LTGRAY)
                        setPadding(dp(11), dp(7), dp(11), dp(7))
                        background = android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                            cornerRadius = dp(30).toFloat()
                            setColor(Color.rgb(3, 26, 13))
                            setStroke(dp(1), if (hasNetwork()) green else Color.GRAY)
                        }
                    }
                    heroTop.addView(liveBadge)
                    hero.addView(heroTop)

                    val liveDot = View(this).apply {
                        background = android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.OVAL
                            setColor(if (hasNetwork()) green else Color.GRAY)
                        }
                    }
                    if (hasNetwork()) {
                        ObjectAnimator.ofFloat(liveBadge, View.ALPHA, 0.55f, 1f).apply {
                            duration = 900L
                            repeatCount = ObjectAnimator.INFINITE
                            repeatMode = ObjectAnimator.REVERSE
                            start()
                        }
                    }

                    val monitoringRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(20), 0, dp(14))
                    }
                    val monitoringText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    monitoringText.addView(TextView(this).apply {
                        text = "Live Monitoring"
                        textSize = 27f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                    })
                    monitoringText.addView(TextView(this).apply {
                        text = "বর্তমানে অ্যাপের লাইভ কার্যক্রম"
                        textSize = 15f
                        setTextColor(Color.LTGRAY)
                        setPadding(0, dp(5), 0, dp(12))
                    })
                    monitoringText.addView(TextView(this).apply {
                        text = "⌁  Real-time Activity"
                        textSize = 17f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(green)
                    })
                    monitoringRow.addView(monitoringText, LinearLayout.LayoutParams(0, -2, 1f))

                    val bars = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.BOTTOM
                        setPadding(dp(5), dp(8), dp(2), dp(8))
                    }
                    val heights = listOf(34, 48, 62, 78)
                    heights.forEachIndexed { index, height ->
                        val bar = View(this).apply {
                            background = android.graphics.drawable.GradientDrawable().apply {
                                cornerRadius = dp(5).toFloat()
                                setColor(if (index == 3) goldAccent else green)
                            }
                        }
                        val lp = LinearLayout.LayoutParams(dp(12), dp(height))
                        lp.leftMargin = dp(4)
                        bars.addView(bar, lp)
                    }
                    monitoringRow.addView(bars, LinearLayout.LayoutParams(-2, dp(104)))
                    hero.addView(monitoringRow)

                    val info = TextView(this).apply {
                        text = "ⓘ  সবুজ LIVE চিহ্নটি অনলাইন সংযোগ সক্রিয় থাকলে জ্বলবে।"
                        textSize = 12f
                        setTextColor(Color.rgb(225, 230, 225))
                        setPadding(dp(12), dp(12), dp(12), dp(12))
                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(Color.rgb(20, 31, 25))
                            cornerRadius = dp(18).toFloat()
                            setStroke(dp(1), Color.rgb(55, 75, 60))
                        }
                    }
                    hero.addView(info)
                    content.addView(hero, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })

                    val metrics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    fun metricCard(icon: String, value: String, label: String, accent: Int): LinearLayout {
                        return LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER
                            setPadding(dp(8), dp(15), dp(8), dp(15))
                            background = android.graphics.drawable.GradientDrawable().apply {
                                setColor(Color.rgb(13, 18, 17))
                                cornerRadius = dp(19).toFloat()
                                setStroke(dp(1), accent)
                            }
                            addView(TextView(this@MainActivity).apply {
                                text = icon
                                textSize = 27f
                                setTextColor(accent)
                                gravity = Gravity.CENTER
                            })
                            addView(TextView(this@MainActivity).apply {
                                text = value
                                textSize = 25f
                                setTypeface(null, Typeface.BOLD)
                                setTextColor(Color.WHITE)
                                gravity = Gravity.CENTER
                                setPadding(0, dp(5), 0, dp(2))
                            })
                            addView(TextView(this@MainActivity).apply {
                                text = label
                                textSize = 11f
                                setTextColor(Color.LTGRAY)
                                gravity = Gravity.CENTER
                            })
                        }
                    }
                    metrics.addView(metricCard("●", active.toString(), s("সক্রিয় ডিভাইস", "Active devices"), green),
                        LinearLayout.LayoutParams(0, dp(132), 1f).apply { rightMargin = dp(6) })
                    metrics.addView(metricCard("◷", today.toString(), s("আজকের সেশন", "Today's sessions"), goldAccent),
                        LinearLayout.LayoutParams(0, dp(132), 1f).apply { leftMargin = dp(6) })
                    content.addView(metrics, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

                    val status = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(16), dp(14), dp(16), dp(14))
                        background = android.graphics.drawable.GradientDrawable(
                            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                            intArrayOf(Color.rgb(7, 55, 25), Color.rgb(17, 25, 17), Color.rgb(65, 48, 8))
                        ).apply {
                            cornerRadius = dp(18).toFloat()
                            setStroke(dp(1), green)
                        }
                    }
                    status.addView(TextView(this).apply {
                        text = "◎"
                        textSize = 30f
                        setTextColor(green)
                    })
                    status.addView(LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), 0, 0, 0)
                        addView(TextView(this@MainActivity).apply {
                            text = if (hasNetwork()) "App Status : Online" else "App Status : Offline"
                            textSize = 17f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(Color.WHITE)
                        })
                        addView(TextView(this@MainActivity).apply {
                            text = if (hasNetwork()) "Everything is working smoothly!" else "Internet connection unavailable"
                            textSize = 12f
                            setTextColor(Color.LTGRAY)
                        })
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    status.addView(TextView(this).apply {
                        text = if (hasNetwork()) "✓" else "!"
                        textSize = 25f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(if (hasNetwork()) green else goldAccent)
                    })
                    content.addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })

                    val back = Button(this).apply {
                        text = "↩  " + s("অ্যাডমিন প্যানেলে ফিরুন", "Back to admin")
                        isAllCaps = false
                        setTextColor(Color.WHITE)
                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(Color.rgb(22, 31, 25))
                            cornerRadius = dp(14).toFloat()
                            setStroke(dp(1), goldAccent)
                        }
                        setOnClickListener { showTab("admin") }
                    }
                    content.addView(back, LinearLayout.LayoutParams(-1, dp(50)))
                }
            } catch (e: Exception) {
                mainHandler.post { Toast.makeText(this@MainActivity, "অ্যানালিটিক্স পাওয়া যায়নি: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_IMAGE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            io.execute {
                try {
                    val mime = contentResolver.getType(uri) ?: "image/jpeg"
                    val input = contentResolver.openInputStream(uri) ?: throw IllegalStateException("ছবি পড়া যায়নি")
                    val bytes = input.use { it.readBytes() }
                    if (bytes.size > 5 * 1024 * 1024) throw IllegalArgumentException("ছবির সাইজ ৫ MB-এর বেশি")
                    if (mime !in listOf("image/jpeg", "image/png", "image/webp")) throw IllegalArgumentException("JPEG, PNG অথবা WebP ছবি দিন")
                    mainHandler.post {
                        selectedImageBytes = bytes; selectedImageMime = mime; selectedImageName = uri.lastPathSegment ?: "ছবি"
                        if (currentTab == "admin") {
                            val label = content.findViewWithTag<TextView>("imageStatus")
                            label?.text = "✓ ছবি নির্বাচন হয়েছে: $selectedImageName"
                        }
                        Toast.makeText(this@MainActivity, "ছবি নির্বাচন হয়েছে", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    mainHandler.post { Toast.makeText(this@MainActivity, "ছবি নেওয়া যায়নি: ${e.message}", Toast.LENGTH_LONG).show() }
                }
            }
        }
    }

    private fun openWebsite() {
        websiteReturnTab = currentTab
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg())
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setBackgroundColor(if (dark) Color.BLACK else Color.rgb(16, 24, 39))
        }
        bar.addView(Button(this).apply {
            text = "‹ " + s("ফিরে যান", "Back")
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener { closeWebsite() }
        })
        bar.addView(TextView(this).apply {
            text = "Reality Mirror"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(Button(this).apply {
            text = "↻"
            textSize = 20f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setOnClickListener { websiteView?.reload() }
        })
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            webViewClient = WebViewClient()
        }
        websiteView = web
        page.addView(bar, LinearLayout.LayoutParams(-1, dp(52)))
        page.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(page)
        web.loadUrl("https://imaginative-cajeta-c47be8.netlify.app/")
    }

    private fun closeWebsite() {
        websiteView?.stopLoading()
        websiteView?.destroy()
        websiteView = null
        buildShell()
        showTab(websiteReturnTab)
    }

    private fun openWhatsApp() = openUrl("https://wa.me/8801885870363")
    private fun downloadApk() {
        try {
            val request = DownloadManager.Request(Uri.parse(APK_DOWNLOAD_URL))
                .setTitle("Reality Mirror APK")
                .setDescription(s("Reality Mirror অ্যাপ ডাউনলোড হচ্ছে...", "Downloading Reality Mirror app..."))
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "RealityMirror.apk")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            Toast.makeText(this, s("ডাউনলোড শুরু হয়েছে। নোটিফিকেশন দেখুন।", "Download started. Check notifications."), Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            openUrl(APK_DOWNLOAD_URL)
        }
    }

    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (_: Exception) { Toast.makeText(this, s("লিংক খোলা যাচ্ছে না", "Unable to open link"), Toast.LENGTH_SHORT).show() }
    }
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        val web = websiteView
        if (web != null) {
            if (web.canGoBack()) web.goBack() else closeWebsite()
        } else if (currentTab != "home") showTab("home") else super.onBackPressed()
    }

    override fun onDestroy() {
        bannerAdView?.destroy()
        bannerAdView = null
        websiteView?.stopLoading()
        websiteView?.destroy()
        websiteView = null
        mainHandler.removeCallbacks(heartbeat)
        mainHandler.removeCallbacks(whatsappPulse)
        whatsappButton = null
        try {
            networkCallback?.let { (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(it) }
        } catch (_: Exception) {}
        connectionOverlay = null
        appScreen = null
        io.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val PICK_IMAGE = 4102
        private const val APK_DOWNLOAD_URL = "https://github.com/realitymirror62-png/reality-mirror-android/releases/latest/download/RealityMirror.apk"
    }
}
