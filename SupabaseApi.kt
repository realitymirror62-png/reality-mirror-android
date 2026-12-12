package com.realitymirror.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.io.OutputStreamWriter

/** Supabase REST/Auth client. Only the public publishable key is embedded; never put a service-role key in an app. */
object SupabaseApi {
    const val BASE_URL = "https://olhbfmomvnqgvybdymek.supabase.co"
    const val PUBLISHABLE_KEY = "sb_publishable_hRaKu36wuiMSOZtVC3VTkQ_LojRhm8h"

    private fun request(path: String, method: String = "GET", body: JSONObject? = null, token: String = PUBLISHABLE_KEY, prefer: String? = null): String {
        val conn = (URL(BASE_URL + path).openConnection() as HttpURLConnection)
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
        val raw = request("/rest/v1/captions?select=id,content,categories(name)&is_active=eq.true&order=created_at.desc")
        val arr = JSONArray(raw)
        val out = mutableListOf<Caption>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val cat = o.optJSONObject("categories")?.optString("name")?.takeIf { it.isNotBlank() } ?: "অন্যান্য"
            out.add(Caption(o.optString("content"), cat))
        }
        return out
    }

    fun login(email: String, password: String): String {
        val body = JSONObject().put("email", email).put("password", password)
        val result = JSONObject(request("/auth/v1/token?grant_type=password", "POST", body))
        val access = result.optString("access_token")
        if (access.isBlank()) throw IllegalStateException("লগইন টোকেন পাওয়া যায়নি")
        val allowed = request("/rest/v1/rpc/is_reality_mirror_admin", "POST", JSONObject(), access).trim()
        if (allowed != "true") throw IllegalStateException("এই অ্যাকাউন্টে অ্যাডমিন অনুমতি নেই")
        return access
    }

    fun getCategories(token: String): JSONArray = JSONArray(request("/rest/v1/categories?select=id,name&order=sort_order.asc", token = token))

    fun addCaption(token: String, categoryId: String, content: String) {
        val body = JSONObject().put("category_id", categoryId).put("content", content).put("language", "bn").put("is_active", true)
        request("/rest/v1/captions", "POST", body, token, "return=minimal")
    }
}
