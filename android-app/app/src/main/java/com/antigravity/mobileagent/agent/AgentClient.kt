package com.antigravity.mobileagent.agent

import android.content.Context
import com.antigravity.mobileagent.auth.GoogleOAuthManager
import com.antigravity.mobileagent.model.AgentAction
import com.antigravity.mobileagent.model.AgentSettings
import com.antigravity.mobileagent.model.StepRequest
import com.antigravity.mobileagent.model.StepResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** The model answered, but not with a usable action (empty / not valid JSON). */
class AgentOutputException(message: String) : Exception(message)

object AgentClient {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private const val SYSTEM_PROMPT = """You are Antigravity, a friendly AI assistant chatting with the user inside a phone app.
You can ALSO control the user's Android phone step-by-step when (and only when) the user asks you to do something on the phone.
If the user is just chatting or asking a question, answer with the reply action and do NOT touch the phone.
Reply in the same language the user writes in.
Respond with ONLY one valid JSON object matching one of these actions:
- {"thought":"short note","action":"reply","message":"your chat answer to the user"}
- {"thought":"why","action":"tap","x":540,"y":1200}
- {"thought":"why","action":"long_press","x":540,"y":1200,"duration_ms":700}
- {"thought":"why","action":"swipe","x":540,"y":1800,"x2":540,"y2":600,"duration_ms":350}
- {"thought":"why","action":"type_text","text":"hello","x":540,"y":400}
- {"thought":"why","action":"press_key","key":"back"} (back|home|recents|enter)
- {"thought":"why","action":"open_app","package_name":"com.android.chrome"}
- {"thought":"why","action":"wait","duration_ms":1500}
- {"thought":"why","action":"ask_user","message":"Ask user before sensitive actions"}
- {"thought":"summary","action":"done","message":"Finished"} (use after finishing a phone task; message tells the user the result)
History entries with action "user_says" are new instructions the user typed while you were working: follow them (they may change or add to the goal).
Keep "thought" to one short sentence: the user sees it live as what you are thinking.
If the goal is unclear, ambiguous, or you are unsure / stuck, use ask_user with a short question instead of guessing.
Never enter passwords, OTPs, or confirm payments without ask_user first."""

    suspend fun planNextAction(
        context: Context,
        settings: AgentSettings,
        req: StepRequest,
    ): AgentAction =
        withContext(Dispatchers.IO) {
            callAntigravity(context, settings, req)
        }

    private suspend fun callAntigravity(
        context: Context,
        settings: AgentSettings,
        req: StepRequest,
    ): AgentAction {
        if (settings.model.isBlank()) {
            throw IllegalStateException("กรุณาเลือกโมเดลในหน้าตั้งค่า")
        }
        val token = GoogleOAuthManager.getValidAccessToken(context)
        val projectId = GoogleOAuthManager.account.value.projectId

        val parts = buildJsonArray {
            add(buildJsonObject { put("text", buildPromptText(req)) })
            req.screen.screenshotBase64?.let { b64 ->
                add(
                    buildJsonObject {
                        put(
                            "inlineData",
                            buildJsonObject {
                                put("mimeType", "image/jpeg")
                                put("data", b64)
                            }
                        )
                    }
                )
            }
        }

        // Earlier chat turns as plain text; consecutive same-role turns are merged.
        val turns = mutableListOf<Pair<String, String>>()
        req.chat.forEach { t ->
            val role = if (t.fromUser) "user" else "model"
            val text = if (t.fromUser) t.text else buildJsonObject {
                put("action", "reply")
                put("message", t.text)
            }.toString()
            if (turns.isNotEmpty() && turns.last().first == role) {
                turns[turns.lastIndex] = role to (turns.last().second + "\n" + text)
            } else {
                turns.add(role to text)
            }
        }
        // Gemini wants the conversation to open with a user turn.
        while (turns.isNotEmpty() && turns.first().first != "user") turns.removeAt(0)

        val request = buildJsonObject {
            put(
                "systemInstruction",
                buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", SYSTEM_PROMPT) }) })
                }
            )
            put(
                "contents",
                buildJsonArray {
                    turns.forEach { (role, text) ->
                        add(
                            buildJsonObject {
                                put("role", role)
                                put("parts", buildJsonArray { add(buildJsonObject { put("text", text) }) })
                            }
                        )
                    }
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("parts", parts)
                        }
                    )
                }
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("temperature", 0.2)
                    put("maxOutputTokens", 8192)
                }
            )
        }

        val root = AntigravityApi.generate(token, projectId, settings.model, request.toString())
        // Cloud Code wraps the Gemini payload in "response".
        val body = root["response"]?.jsonObject
            ?: throw IllegalStateException("Antigravity ไม่ส่ง response กลับมา: $root")
        val partsOut = body["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?: throw IllegalStateException("Empty response from Antigravity: $root")
        val text = partsOut.map { it.jsonObject }
            .filter { it["thought"]?.jsonPrimitive?.contentOrNull != "true" }
            .mapNotNull { it["text"]?.jsonPrimitive?.contentOrNull }
            .joinToString("")
        if (text.isBlank()) throw AgentOutputException("AI ไม่ได้ตอบข้อความกลับมา")
        return try {
            parseActionJson(text)
        } catch (e: kotlinx.serialization.SerializationException) {
            throw AgentOutputException("AI ตอบกลับมาในรูปแบบที่อ่านไม่ได้: ${text.take(200)}")
        }
    }

    private fun buildPromptText(req: StepRequest): String {
        val sb = StringBuilder()
        sb.appendLine("User message / goal: ${req.goal}")
        sb.appendLine("Step: ${req.stepNumber}")
        sb.appendLine("Current App: ${req.screen.packageName} (${req.screen.activityName})")
        sb.appendLine("Screen Size: ${req.screen.screenWidth}x${req.screen.screenHeight}")

        if (req.history.isNotEmpty()) {
            sb.appendLine("\nRecent History:")
            req.history.takeLast(8).forEach {
                sb.appendLine("  - Step ${it.step}: ${it.action} (${it.reason}) -> ${it.result}")
            }
        }

        sb.appendLine("\nVisible UI Elements:")
        req.screen.nodes.take(120).forEach { n ->
            val flags = buildList {
                if (n.clickable) add("clickable")
                if (n.editable) add("editable")
                if (n.scrollable) add("scrollable")
                if (n.focused) add("focused")
            }.joinToString(",").ifEmpty { "view" }
            sb.appendLine(
                "  [${n.index}] (${n.bounds.centerX},${n.bounds.centerY}) [$flags] text='${n.text}' desc='${n.contentDesc}' id='${n.resourceId}'"
            )
        }
        sb.appendLine("\nReturn ONLY a single JSON object.")
        return sb.toString()
    }

    private fun parseActionJson(raw: String): AgentAction {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        val jsonStr = if (start != -1 && end > start) {
            trimmed.substring(start, end + 1)
        } else {
            trimmed
        }
        return json.decodeFromString<AgentAction>(jsonStr)
    }
}
