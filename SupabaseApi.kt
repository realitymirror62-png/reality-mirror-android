package com.realitymirror.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.OutputStreamWriter
import java.util.UUID

/** Supabase REST/Auth/Storage client. Uses only the public publishable key. */
object SupabaseApi {
    const val BASE_URL = "https://olhbfmomvnqgvybdymek.supabase.co"
    const val PUBLISHABLE_KEY = "sb_publishable_hRaKu36wuiMSOZtVC3VTk_Q_LojRhm8h"

    private fun request(path: String, method: String = "GET", body: JSONObject? = null,
                        token: String = PUBLISHABLE_KEY, prefer: String? = null): String {
        val conn = URL(BASE_URL + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("apikey", PUBLISHABLE_KEY)
            conn.setRequestProperty("Authorization", "Bearer $token")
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
        } finally { conn.disconnect() }
    }

    fun getCaptions(): List<Caption> {
        val raw = request("/rest/v1/captions?select=id,content,image_url,categories(name)&is_active=eq.true&order=created_at.desc")
        val arr = JSONArray(raw)
        val out = mutableListOf<Caption>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val cat = o.optJSONObject("categories")?.optString("name")?.takeIf { it.isNotBlank() } ?: "অন্যান্য"
            out.add(Caption(o.optString("content"), cat, o.optString("image_url").takeIf { it.isNotBlank() && it != "null" }))
        }
        return out
    }

    fun login(email: String, password: String): String {
        val body = JSONObject().put("email", email).put("password", password)
        val result = JSONObject(request("/auth/v1/token?grant_type=password", "POST", body))
        val access = result.optString("access_token")
        if (access.isBlank()) throw IllegalStateException("Access token পাওয়া যায়নি")
        val check = request("/rest/v1/rpc/is_reality_mirror_admin", "POST", JSONObject(), access)
        if (check.trim() != "true") throw IllegalStateException("এই অ্যাকাউন্ট অ্যাডমিন নয়")
        return access
    }

    fun getCategories(token: String): JSONArray =
        JSONArray(request("/rest/v1/categories?select=id,name,sort_order&order=sort_order.asc", token = token))

    fun addCategory(token: String, name: String) {
        val categories = getCategories(token)
        var maxOrder = 0
        for (i in 0 until categories.length()) maxOrder = maxOf(maxOrder, categories.getJSONObject(i).optInt("sort_order", 0))
        val slug = "rm-" + UUID.randomUUID().toString().take(12)
        val body = JSONObject().put("name", name).put("slug", slug).put("sort_order", maxOrder + 1)
        request("/rest/v1/categories", "POST", body, token, "return=minimal")
    }

    fun addCaption(token: String, categoryId: String, content: String, imageUrl: String? = null) {
        val body = JSONObject()
            .put("category_id", categoryId)
            .put("content", content)
            .put("language", "bn")
            .put("is_active", true)
        if (!imageUrl.isNullOrBlank()) body.put("image_url", imageUrl)
        request("/rest/v1/captions", "POST", body, token, "return=minimal")
    }

    fun uploadImage(token: String, bytes: ByteArray, mimeType: String): String {
        if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) throw IllegalArgumentException("ছবির আকার ৫ MB-এর মধ্যে হতে হবে")
        if (mimeType !in listOf("image/jpeg", "image/png", "image/webp")) throw IllegalArgumentException("শুধু JPG, PNG অথবা WebP ছবি দেওয়া যাবে")
        val ext = when (mimeType) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
        val fileName = "${System.currentTimeMillis()}-${UUID.randomUUID()}.$ext"
        val conn = URL("$BASE_URL/storage/v1/object/reality-mirror-images/$fileName").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 30000
            conn.doOutput = true
            conn.setRequestProperty("apikey", PUBLISHABLE_KEY)
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Content-Type", mimeType)
            conn.setRequestProperty("x-upsert", "false")
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IllegalStateException("ছবি আপলোড ব্যর্থ (HTTP $code): $response")
        } finally { conn.disconnect() }
        return "$BASE_URL/storage/v1/object/public/reality-mirror-images/$fileName"
    }

    fun recordAnalytics(sessionId: String, deviceId: String) {
        val body = JSONObject().put("p_session_id", sessionId).put("p_device_id", deviceId)
        request("/rest/v1/rpc/record_app_analytics_session", "POST", body)
    }

    fun getAnalytics(token: String): JSONObject =
        JSONObject(request("/rest/v1/rpc/get_app_analytics", "POST", JSONObject(), token))
}
