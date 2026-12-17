package com.realitymirror.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.OutputStreamWriter
import java.util.UUID

object SupabaseApi {
    const val BASE_URL = "https://olhbfmomvnqgvybdymek.supabase.co"
    const val PUBLISHABLE_KEY = "sb_publishable_hRaKu36wuiMSOZtVC3VTkQ_LojRhm8h"
    private const val BUCKET = "reality-mirror-images"
    @Volatile private var currentAdminDeviceSessionId: String? = null

    fun setCurrentAdminDeviceSession(sessionId: String?) {
        currentAdminDeviceSessionId = sessionId
    }

    private fun requireActiveAdminDeviceSession(token: String) {
        val sessionId = currentAdminDeviceSessionId
            ?: throw IllegalStateException("এই ডিভাইসের অ্যাডমিন সেশন নিবন্ধিত নয়। আবার লগইন করুন।")
        val active = request("/rest/v1/rpc/is_admin_device_session_active", "POST",
            JSONObject().put("p_session_id", sessionId), token).trim() == "true"
        if (!active) throw IllegalStateException("এই অ্যাডমিন সেশনটি অন্য ডিভাইস থেকে বাতিল করা হয়েছে। আবার লগইন করুন।")
    }

    private fun request(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        token: String = PUBLISHABLE_KEY,
        prefer: String? = null
    ): String {
        val conn = URL(BASE_URL + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("apikey", PUBLISHABLE_KEY)
            conn.setRequestProperty("Authorization", "Bearer $token")
            currentAdminDeviceSessionId?.let { conn.setRequestProperty("x-admin-device-session-id", it) }
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            if (prefer != null) conn.setRequestProperty("Prefer", prefer)
            if (body != null) {
                conn.doOutput = true
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val result = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("HTTP $code: $result")
            return result
        } finally {
            conn.disconnect()
        }
    }

    fun getCaptions(): List<Caption> {
        val raw = request(
            "/rest/v1/captions?select=id,content,image_url,categories(name)&is_active=eq.true&order=created_at.desc"
        )
        val arr = JSONArray(raw)
        val out = mutableListOf<Caption>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val cat = o.optJSONObject("categories")?.optString("name")
                ?.takeIf { it.isNotBlank() } ?: "অন্যান্য"
            out.add(Caption(o.optString("content"), cat, o.optString("image_url").takeIf { it.isNotBlank() && it != "null" }))
        }
        return out
    }

    private fun verifyAdminSession(session: JSONObject): JSONObject {
        val access = session.optString("access_token")
        if (access.isBlank()) throw IllegalStateException("লগইন টোকেন পাওয়া যায়নি")
        val allowed = request("/rest/v1/rpc/is_reality_mirror_admin", "POST", JSONObject(), access).trim()
        if (allowed != "true") throw IllegalStateException("এই অ্যাকাউন্টে অ্যাডমিন অনুমতি নেই")
        return session
    }

    fun login(email: String, password: String): JSONObject {
        val body = JSONObject().put("email", email).put("password", password)
        return verifyAdminSession(JSONObject(request("/auth/v1/token?grant_type=password", "POST", body)))
    }

    fun refreshAdminSession(refreshToken: String): JSONObject {
        if (refreshToken.isBlank()) throw IllegalArgumentException("রিফ্রেশ টোকেন পাওয়া যায়নি")
        val body = JSONObject().put("refresh_token", refreshToken)
        return verifyAdminSession(JSONObject(request("/auth/v1/token?grant_type=refresh_token", "POST", body)))
    }

    fun getCategories(token: String): JSONArray {
        requireActiveAdminDeviceSession(token)
        return JSONArray(
            request("/rest/v1/categories?select=id,name,slug,sort_order&order=sort_order.asc", token = token)
        )
    }

    fun addCategory(token: String, name: String): String {
        requireActiveAdminDeviceSession(token)
        require(name.isNotBlank()) { "ক্যাটাগরির নাম লিখুন" }
        val existing = getCategories(token)
        for (i in 0 until existing.length()) {
            if (existing.getJSONObject(i).optString("name").equals(name.trim(), true)) {
                throw IllegalArgumentException("এই ক্যাটাগরি আগে থেকেই আছে")
            }
        }
        var nextOrder = 1
        for (i in 0 until existing.length()) {
            nextOrder = maxOf(nextOrder, existing.getJSONObject(i).optInt("sort_order") + 1)
        }
        val slug = "category-${UUID.randomUUID()}"
        val body = JSONObject().put("name", name.trim()).put("slug", slug).put("sort_order", nextOrder)
        request("/rest/v1/categories", "POST", body, token, "return=minimal")
        return slug
    }

    fun uploadImage(token: String, imageBytes: ByteArray, mimeType: String): String {
        requireActiveAdminDeviceSession(token)
        require(imageBytes.isNotEmpty()) { "ছবিটি খালি" }
        require(imageBytes.size <= 5 * 1024 * 1024) { "ছবির সাইজ ৫ MB-এর বেশি হতে পারবে না" }
        require(mimeType in listOf("image/jpeg", "image/png", "image/webp")) {
            "শুধু JPEG, PNG অথবা WebP ছবি গ্রহণযোগ্য"
        }
        val extension = when (mimeType) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
        val fileName = "${UUID.randomUUID()}.$extension"
        val path = "$BUCKET/$fileName"
        val conn = URL("$BASE_URL/storage/v1/object/$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 30000
            conn.doOutput = true
            conn.setRequestProperty("apikey", PUBLISHABLE_KEY)
            conn.setRequestProperty("Authorization", "Bearer $token")
            currentAdminDeviceSessionId?.let { conn.setRequestProperty("x-admin-device-session-id", it) }
            conn.setRequestProperty("Content-Type", mimeType)
            conn.setRequestProperty("x-upsert", "false")
            conn.outputStream.use { it.write(imageBytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val result = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("ছবি আপলোড ব্যর্থ: HTTP $code $result")
        } finally {
            conn.disconnect()
        }
        return "$BASE_URL/storage/v1/object/public/$path"
    }

    fun addCaption(token: String, categoryId: String, content: String, imageUrl: String? = null) {
        requireActiveAdminDeviceSession(token)
        val body = JSONObject()
            .put("category_id", categoryId)
            .put("content", content)
            .put("language", "bn")
            .put("is_active", true)
        if (!imageUrl.isNullOrBlank()) body.put("image_url", imageUrl)
        request("/rest/v1/captions", "POST", body, token, "return=minimal")
    }

    fun recordAnalyticsSession(token: String, sessionId: String, deviceId: String) {
        val body = JSONObject().put("p_session_id", sessionId).put("p_device_id", deviceId)
        request("/rest/v1/rpc/record_app_analytics_session", "POST", body, token)
    }


    // One active admin device per account. A new login revokes earlier app sessions.
    fun registerAdminDeviceSession(token: String, sessionId: String, deviceId: String, deviceName: String) {
        val body = JSONObject()
            .put("p_session_id", sessionId)
            .put("p_device_id", deviceId)
            .put("p_device_name", deviceName)
        request("/rest/v1/rpc/register_admin_device_session", "POST", body, token)
        currentAdminDeviceSessionId = sessionId
    }

    fun isAdminDeviceSessionActive(token: String, sessionId: String): Boolean {
        val body = JSONObject().put("p_session_id", sessionId)
        return request("/rest/v1/rpc/is_admin_device_session_active", "POST", body, token).trim() == "true"
    }

    fun recordAdminDeviceHeartbeat(token: String, sessionId: String) {
        request("/rest/v1/rpc/record_admin_device_heartbeat", "POST",
            JSONObject().put("p_session_id", sessionId), token)
    }

    fun revokeAdminDeviceSession(token: String, sessionId: String) {
        request("/rest/v1/rpc/revoke_admin_device_session", "POST",
            JSONObject().put("p_session_id", sessionId), token)
        currentAdminDeviceSessionId = null
    }

    fun getActiveNotices(): JSONArray = JSONArray(
        request("/rest/v1/app_notices?select=id,title,message,created_at&is_active=eq.true&order=created_at.desc")
    )

    fun getAdminNotices(token: String): JSONArray {
        requireActiveAdminDeviceSession(token)
        return JSONArray(request("/rest/v1/app_notices?select=id,title,message,is_active,created_at&order=created_at.desc", token = token))
    }

    fun createNotice(token: String, title: String, message: String) {
        requireActiveAdminDeviceSession(token)
        require(title.isNotBlank() && message.isNotBlank()) { "নোটিশের শিরোনাম ও বার্তা লিখুন" }
        val body = JSONObject().put("title", title.trim()).put("message", message.trim()).put("is_active", true)
        request("/rest/v1/app_notices", "POST", body, token, "return=minimal")
    }

    fun updateNotice(token: String, id: String, title: String, message: String, active: Boolean) {
        requireActiveAdminDeviceSession(token)
        require(title.isNotBlank() && message.isNotBlank()) { "নোটিশের শিরোনাম ও বার্তা লিখুন" }
        val body = JSONObject().put("title", title.trim()).put("message", message.trim())
            .put("is_active", active)
        request("/rest/v1/app_notices?id=eq.$id", "PATCH", body, token, "return=minimal")
    }

    fun deleteNotice(token: String, id: String) {
        requireActiveAdminDeviceSession(token)
        request("/rest/v1/app_notices?id=eq.$id", "DELETE", null, token, "return=minimal")
    }

    fun getAdSettings(): JSONObject {
        val arr = JSONArray(request("/rest/v1/app_ad_settings?select=banner_enabled,banner_unit_id&id=eq.1"))
        return if (arr.length() > 0) arr.getJSONObject(0) else JSONObject()
            .put("banner_enabled", true)
            .put("banner_unit_id", "ca-app-pub-3940256099942544/9214589741")
    }

    fun updateAdSettings(token: String, enabled: Boolean, unitId: String) {
        requireActiveAdminDeviceSession(token)
        require(unitId.isBlank() || unitId.matches(Regex("ca-app-pub-[0-9]+/[0-9]+"))) {
            "সঠিক AdMob Banner Unit ID লিখুন"
        }
        val body = JSONObject().put("id", 1).put("banner_enabled", enabled)
            .put("banner_unit_id", unitId.ifBlank { "ca-app-pub-3940256099942544/9214589741" })
        request("/rest/v1/app_ad_settings?id=eq.1", "PATCH", body, token, "return=minimal")
    }

    fun getAnalytics(token: String): JSONObject {
        requireActiveAdminDeviceSession(token)
        return JSONObject(request("/rest/v1/rpc/get_app_analytics", "POST", JSONObject(), token))
    }
}
