package com.antigravity.mobileagent.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Bounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

@Serializable
data class UINode(
    val index: Int,
    val text: String = "",
    @SerialName("content_desc") val contentDesc: String = "",
    @SerialName("resource_id") val resourceId: String = "",
    @SerialName("class_name") val className: String = "",
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val focused: Boolean = false,
    val bounds: Bounds,
)

@Serializable
data class ScreenState(
    @SerialName("package_name") val packageName: String = "",
    @SerialName("activity_name") val activityName: String = "",
    @SerialName("screen_width") val screenWidth: Int = 1080,
    @SerialName("screen_height") val screenHeight: Int = 2400,
    val nodes: List<UINode> = emptyList(),
    @SerialName("screenshot_base64") val screenshotBase64: String? = null,
)

@Serializable
data class StepHistoryItem(
    val step: Int,
    val action: String,
    val reason: String,
    val result: String = "ok",
)

/** One earlier chat message; [fromUser] false means the AI said it. */
@Serializable
data class ChatTurn(
    val fromUser: Boolean,
    val text: String,
)

@Serializable
data class StepRequest(
    @SerialName("session_id") val sessionId: String = "android-default",
    val goal: String,
    @SerialName("step_number") val stepNumber: Int,
    val screen: ScreenState,
    val history: List<StepHistoryItem> = emptyList(),
    /** Earlier conversation (oldest first), not including [goal]. */
    val chat: List<ChatTurn> = emptyList(),
)

@Serializable
data class AgentAction(
    val thought: String = "",
    val action: String,
    val x: Int? = null,
    val y: Int? = null,
    val x2: Int? = null,
    val y2: Int? = null,
    @SerialName("duration_ms") val durationMs: Long? = 300L,
    val text: String? = null,
    val key: String? = null,
    @SerialName("package_name") val packageName: String? = null,
    val message: String? = null,
)

@Serializable
data class StepResponse(
    val ok: Boolean = true,
    val action: AgentAction? = null,
    val error: String? = null,
)


enum class ThemeMode { DARK, AMOLED, LIGHT }

data class AgentSettings(
    val model: String = "",
    val includeScreenshot: Boolean = true,
    val maxSteps: Int = 25,
    val onboardingDone: Boolean = false,
    /** ARGB colors. */
    val accentColor: Int = 0xFF60A5FA.toInt(),
    val cursorColor: Int = 0xFFFFFFFF.toInt(),
    val showCursor: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
)
