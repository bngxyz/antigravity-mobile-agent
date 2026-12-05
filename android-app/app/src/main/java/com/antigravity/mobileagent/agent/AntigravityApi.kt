package com.antigravity.mobileagent.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class AntigravityModel(val id: String, val displayName: String)

/** Endpoints and headers copied from D:\SRC2026\routerai\src\server\providers\antigravity\manager.ts */
object AntigravityApi {
    const val BASE_URL = "https://daily-cloudcode-pa.googleapis.com"
    const val LOAD_CODE_ASSIST_URL = "https://cloudcode-pa.googleapis.com/v1internal:loadCodeAssist"
    private const val USER_AGENT =
        "antigravity/cli/1.2.2 (aidev_client; os_type=windows; arch=amd64; cl=980147163; auth_method=consumer)"

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun post(url: String, token: String, body: String): JsonObject {
        val req = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("User-Agent", USER_AGENT)
            .addHeader("X-Client-Name", "antigravity")
            .addHeader("X-Client-Version", "2.1.1")
            .post(body.toRequestBody(jsonType))
            .build()
        return http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Antigravity HTTP ${resp.code}: $raw")
            json.parseToJsonElement(raw).jsonObject
        }
    }

    /** Returns the Antigravity cloud project id bound to this Google account. */
    fun discoverProjectId(token: String): String {
        val root = post(
            LOAD_CODE_ASSIST_URL, token,
            """{"metadata":{"ideType":9,"platform":5,"pluginType":2}}"""
        )
        val p = root["cloudaicompanionProject"]
            ?: throw IllegalStateException("บัญชี Google นี้ไม่มี Antigravity project (loadCodeAssist ไม่ส่ง cloudaicompanionProject)")
        val id = if (p is JsonObject) p["id"]?.jsonPrimitive?.contentOrNull else p.jsonPrimitive.contentOrNull
        if (id.isNullOrBlank()) throw IllegalStateException("loadCodeAssist ส่ง project id ว่างเปล่า")
        return id
    }

    fun fetchModels(token: String, projectId: String): List<AntigravityModel> {
        val root = post("$BASE_URL/v1internal:fetchAvailableModels", token, """{"project":"$projectId"}""")
        val models = root["models"]?.jsonObject
            ?: throw IllegalStateException("fetchAvailableModels ไม่ส่ง models กลับมา")
        return models.entries.mapNotNull { (key, value) ->
            val info = value.jsonObject
            val internal = info["isInternal"]?.jsonPrimitive?.contentOrNull == "true"
            if (internal || key.startsWith("chat_") || key.startsWith("tab_")) return@mapNotNull null
            if (info["quotaInfo"] == null) return@mapNotNull null
            AntigravityModel(key, info["displayName"]?.jsonPrimitive?.contentOrNull ?: key)
        }.sortedBy { it.displayName }
    }

    /** [requestJson] is the Gemini-style `request` object (contents, systemInstruction, generationConfig). */
    fun generate(token: String, projectId: String, model: String, requestJson: String): JsonObject {
        val now = System.currentTimeMillis()
        val body = """{"project":"$projectId","model":"$model","userAgent":"antigravity","requestType":"agent",""" +
            """"requestId":"agent/mobileagent/$now/traj/1","request":$requestJson}"""
        return post("$BASE_URL/v1internal:generateContent", token, body)
    }
}
