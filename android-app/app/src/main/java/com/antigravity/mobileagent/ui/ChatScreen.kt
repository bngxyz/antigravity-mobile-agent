package com.antigravity.mobileagent.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.provider.Settings
import com.antigravity.mobileagent.accessibility.PhoneAgentAccessibilityService
import com.antigravity.mobileagent.agent.AgentController
import com.antigravity.mobileagent.agent.ChatKind
import com.antigravity.mobileagent.agent.ChatMessage
import com.antigravity.mobileagent.agent.ChatStore
import com.antigravity.mobileagent.auth.GoogleOAuthManager
import com.antigravity.mobileagent.model.AgentSettings

private val suggestions = listOf(
    "สวัสดี ทำอะไรได้บ้าง?",
    "เปิด YouTube แล้วค้นหาเพลง lo-fi",
    "เปิดตั้งค่าแล้วดูว่าแบตเหลือเท่าไหร่",
)

@Composable
fun ChatScreen(settings: AgentSettings, onOpenSettings: () -> Unit) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val messages by ChatStore.messages.collectAsState()
    val agent by AgentController.state.collectAsState()
    val account by GoogleOAuthManager.account.collectAsState()
    val accessibilityOn by PhoneAgentAccessibilityService.isConnected.collectAsState()

    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val setupProblem: String? = when {
        !account.isSignedIn -> "ยังไม่ได้เข้าสู่ระบบ Google"
        settings.model.isBlank() -> "ยังไม่ได้เลือกโมเดล AI"
        else -> null
    }
    val waitingForAnswer = agent.pendingQuestion != null
    val canType = setupProblem == null

    // Keep the newest message in view.
    val lastIndex = messages.size + (if (agent.isRunning) 1 else 0) - 1
    LaunchedEffect(lastIndex, agent.liveText) {
        if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || !canType) return
        AgentController.send(context, t)
        input = ""
    }

    Surface(color = colors.bg, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.SmartToy, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Antigravity", color = colors.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        text = if (agent.isRunning) (if (agent.isControlling) "กำลังควบคุมมือถือ" else "กำลังคิด...")
                        else settings.model.ifBlank { "ยังไม่ได้เลือกโมเดล" },
                        color = if (agent.isRunning) colors.accent else colors.textMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                IconButton(onClick = { ChatStore.clear() }, enabled = messages.isNotEmpty() && !agent.isRunning) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "ล้างแชท", tint = colors.textMuted)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "ตั้งค่า", tint = colors.text)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))

            setupProblem?.let {
                Surface(
                    color = colors.warning.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenSettings),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(18.dp))
                        Text("$it — แตะเพื่อไปตั้งค่า", color = colors.warning, fontSize = 13.sp)
                    }
                }
            }

            // Accessibility switches itself off now and then; make it one tap to turn back on.
            if (!accessibilityOn) {
                Surface(
                    color = colors.warning.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth().clickable {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(18.dp))
                        Text(
                            "Accessibility ปิดอยู่ AI จะควบคุมมือถือไม่ได้ — แตะเพื่อไปเปิด",
                            color = colors.warning, fontSize = 13.sp,
                        )
                    }
                }
            }

            // Messages
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (messages.isEmpty() && !agent.isRunning) {
                    EmptyState(onPick = { send(it) }, enabled = canType)
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(messages, key = { it.id }) { MessageRow(it) }
                        if (agent.isRunning) {
                            item(key = "thinking") {
                                ThinkingRow(
                                    text = agent.liveText,
                                    waiting = waitingForAnswer,
                                )
                            }
                        }
                    }
                }
            }

            // Input bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextField(
                    value = input,
                    onValueChange = { input = it },
                    enabled = canType,
                    placeholder = {
                        Text(
                            when {
                                waitingForAnswer -> "ตอบคำถามของ AI..."
                                agent.isRunning -> "พิมพ์คำสั่งเสริมให้ AI ระหว่างทำงานได้..."
                                else -> "พิมพ์ข้อความ หรือสั่งให้ควบคุมมือถือ..."
                            },
                            color = colors.textMuted, fontSize = 15.sp,
                        )
                    },
                    modifier = Modifier.weight(1f),
                    maxLines = 5,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send(input) }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                        disabledContainerColor = colors.surface,
                        focusedTextColor = colors.text,
                        unfocusedTextColor = colors.text,
                        disabledTextColor = colors.textMuted,
                        cursorColor = colors.accent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                )
                if (agent.isRunning) {
                    RoundButton(
                        background = colors.error,
                        onClick = { AgentController.stop() },
                    ) { Icon(Icons.Filled.Stop, contentDescription = "หยุด", tint = Color.White) }
                    if (input.isNotBlank()) {
                        RoundButton(background = colors.accent, onClick = { send(input) }) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "ส่งคำสั่งเสริม", tint = colors.onAccent)
                        }
                    } else if (!waitingForAnswer) {
                        RoundButton(
                            background = colors.surfaceHigh,
                            onClick = { if (agent.isPaused) AgentController.resume() else AgentController.pause() },
                        ) {
                            Icon(
                                if (agent.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = if (agent.isPaused) "ทำต่อ" else "พัก",
                                tint = colors.text,
                            )
                        }
                    }
                } else {
                    RoundButton(
                        background = if (canType && input.isNotBlank()) colors.accent else colors.surfaceHigh,
                        onClick = { send(input) },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send, contentDescription = "ส่ง",
                            tint = if (canType && input.isNotBlank()) colors.onAccent else colors.textMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundButton(background: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.size(48.dp).clip(CircleShape).background(background).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun EmptyState(onPick: (String) -> Unit, enabled: Boolean) {
    val colors = LocalAppColors.current
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(72.dp).clip(CircleShape).background(colors.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.SmartToy, contentDescription = null, tint = colors.accent, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("คุยกับ Antigravity ได้เลย", color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            "ถามได้ตามปกติ หรือสั่งให้ช่วยกด/ปัด/พิมพ์บนมือถือของคุณ",
            color = colors.textMuted, fontSize = 14.sp, lineHeight = 20.sp,
            modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
        )
        suggestions.forEach { s ->
            Surface(
                color = colors.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .fillMaxWidth()
                    .alpha(if (enabled) 1f else 0.5f)
                    .clickable(enabled = enabled) { onPick(s) },
            ) {
                Text(s, color = colors.text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
        }
    }
}

@Composable
private fun MessageRow(m: ChatMessage) {
    val colors = LocalAppColors.current
    when (m.kind) {
        ChatKind.USER -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                color = colors.accent,
                shape = RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp),
                modifier = Modifier.widthIn(max = 300.dp),
            ) {
                Text(m.text, color = colors.onAccent, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }

        ChatKind.AI -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            Surface(
                color = colors.surface,
                shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp),
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Text(m.text, color = colors.text, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }

        ChatKind.STEP -> Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.TouchApp, contentDescription = null, tint = colors.accent, modifier = Modifier.size(15.dp).padding(top = 2.dp))
            Text(m.text, color = colors.textMuted, fontSize = 12.5.sp, lineHeight = 17.sp)
        }

        ChatKind.ERROR -> Surface(
            color = colors.error.copy(alpha = 0.12f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.error.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(m.text, color = colors.error, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(12.dp))
        }
    }
}

/** "AI is thinking…" bubble with animated dots and the AI's latest thought. */
@Composable
private fun ThinkingRow(text: String, waiting: Boolean) {
    val colors = LocalAppColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            color = colors.surface.copy(alpha = 0.7f),
            shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp),
            border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.35f)),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!waiting) TypingDots()
                Text(
                    text = text.ifBlank { "กำลังคิด..." },
                    color = colors.textMuted, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
        }
    }
}

@Composable
private fun TypingDots() {
    val colors = LocalAppColors.current
    val transition = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val a by transition.animateFloat(
                initialValue = 0.25f, targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(500, delayMillis = i * 160),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$i",
            )
            Box(Modifier.size(7.dp).alpha(a).clip(CircleShape).background(colors.accent))
        }
    }
}
