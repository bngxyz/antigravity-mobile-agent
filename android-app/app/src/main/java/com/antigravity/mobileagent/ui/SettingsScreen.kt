package com.antigravity.mobileagent.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.mobileagent.accessibility.PhoneAgentAccessibilityService
import com.antigravity.mobileagent.agent.AntigravityApi
import com.antigravity.mobileagent.agent.AntigravityModel
import com.antigravity.mobileagent.agent.ChatStore
import com.antigravity.mobileagent.auth.GoogleOAuthManager
import com.antigravity.mobileagent.data.SettingsStore
import com.antigravity.mobileagent.model.AgentSettings
import com.antigravity.mobileagent.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AgentSettings,
    onChange: (AgentSettings) -> Unit,
    onBack: () -> Unit,
    onRedoPermissions: () -> Unit,
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val account by GoogleOAuthManager.account.collectAsState()
    val accessibilityOn by PhoneAgentAccessibilityService.isConnected.collectAsState()

    // Models are fetched once and cached; after that only the "update" button refetches.
    var models by remember(account.email) {
        mutableStateOf(if (account.isSignedIn) SettingsStore.loadModels(context, account.email) else emptyList())
    }
    var modelsLoading by remember { mutableStateOf(false) }
    var modelsError by remember { mutableStateOf<String?>(null) }
    var modelsReload by remember { mutableIntStateOf(0) }

    LaunchedEffect(account.isSignedIn, account.email, modelsReload) {
        if (!account.isSignedIn) {
            models = emptyList()
            return@LaunchedEffect
        }
        val forced = modelsReload > 0
        if (!forced && models.isNotEmpty()) return@LaunchedEffect
        modelsLoading = true
        modelsError = null
        try {
            models = withContext(Dispatchers.IO) {
                val token = GoogleOAuthManager.getValidAccessToken(context)
                AntigravityApi.fetchModels(token, account.projectId)
            }
            SettingsStore.saveModels(context, account.email, models)
        } catch (t: Throwable) {
            modelsError = t.message ?: t.toString()
        } finally {
            modelsLoading = false
        }
    }

    Surface(color = colors.bg, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "กลับ", tint = colors.text)
                }
                Text("ตั้งค่า", color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // --- Account
                Section("บัญชี Google") {
                    if (account.isSignedIn) {
                        Text(account.name, color = colors.text, fontWeight = FontWeight.SemiBold)
                        Text(account.email, color = colors.success, fontSize = 13.sp)
                        OutlinedButton(onClick = {
                            SettingsStore.clearModels(context)
                            GoogleOAuthManager.signOut(context)
                        }, shape = RoundedCornerShape(12.dp)) {
                            Text("ออกจากระบบ", color = colors.text)
                        }
                    } else {
                        Text("ยังไม่ได้เข้าสู่ระบบ", color = colors.textMuted, fontSize = 13.sp)
                        AccentButton("เข้าสู่ระบบด้วย Google") { GoogleOAuthManager.startSignIn(context) }
                    }
                    account.error?.let { Text(it, color = colors.error, fontSize = 12.sp) }
                }

                // --- Models
                Section("โมเดล AI") {
                    if (!account.isSignedIn) {
                        Text("เข้าสู่ระบบก่อน แล้วโมเดลจาก Antigravity จะแสดงที่นี่", color = colors.textMuted, fontSize = 13.sp)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (modelsLoading) "กำลังโหลดโมเดล..." else "โมเดลที่ใช้ได้ (${models.size})",
                                color = colors.textMuted, fontSize = 13.sp, modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = { modelsReload++ }, enabled = !modelsLoading,
                                shape = RoundedCornerShape(12.dp),
                            ) { Text("อัปเดตโมเดล", color = colors.accent, fontSize = 13.sp) }
                        }
                        modelsError?.let { Text(it, color = colors.error, fontSize = 12.sp) }
                        models.forEach { m ->
                            val selected = settings.model == m.id
                            Surface(
                                color = if (selected) colors.accent.copy(alpha = 0.14f) else colors.surfaceHigh,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (selected) colors.accent else Color.Transparent),
                                modifier = Modifier.fillMaxWidth().clickable { onChange(settings.copy(model = m.id)) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(m.displayName, color = colors.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                // --- Phone control
                Section("การควบคุมมือถือ") {
                    ToggleRow(
                        title = "ส่งภาพหน้าจอให้ AI",
                        subtitle = "ให้ AI มองเห็นหน้าจอ (Android 11+) ใช้โทเคนมากขึ้น",
                        checked = settings.includeScreenshot,
                        onChecked = { onChange(settings.copy(includeScreenshot = it)) },
                    )
                    Column {
                        Row {
                            Text("จำนวนขั้นตอนสูงสุดต่อคำสั่ง", color = colors.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text("${settings.maxSteps}", color = colors.accent, fontWeight = FontWeight.SemiBold)
                        }
                        Slider(
                            value = settings.maxSteps.toFloat(),
                            onValueChange = { onChange(settings.copy(maxSteps = it.toInt())) },
                            valueRange = 5f..60f,
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent, activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.surfaceHigh,
                            ),
                        )
                    }
                    StatusRow("Accessibility Service", accessibilityOn, "เปิด") {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                    if (accessibilityOn) {
                        OutlinedButton(
                            onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("ไปหน้า Accessibility", color = colors.text, fontSize = 13.sp) }
                    }
                    StatusRow("แสดงทับแอพอื่น", Settings.canDrawOverlays(context), "อนุญาต") {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    }
                    OutlinedButton(onClick = onRedoPermissions, shape = RoundedCornerShape(12.dp)) {
                        Text("เปิดหน้าขอสิทธิ์อีกครั้ง", color = colors.text, fontSize = 13.sp)
                    }
                }

                // --- Appearance
                Section("ปรับแต่งแอพ") {
                    Text("โหมดสี", color = colors.textMuted, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.DARK to "มืด",
                            ThemeMode.AMOLED to "ดำสนิท",
                            ThemeMode.LIGHT to "สว่าง",
                        ).forEach { (mode, label) ->
                            val selected = settings.themeMode == mode
                            Surface(
                                color = if (selected) colors.accent else colors.surfaceHigh,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).clickable { onChange(settings.copy(themeMode = mode)) },
                            ) {
                                Text(
                                    label,
                                    color = if (selected) colors.onAccent else colors.text,
                                    fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(vertical = 10.dp).fillMaxWidth(),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                    }

                    Text("สีหลักของแอพ", color = colors.textMuted, fontSize = 13.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppPalette.swatches.forEach { c ->
                            Swatch(c, selected = settings.accentColor == c.toArgbInt()) {
                                onChange(settings.copy(accentColor = c.toArgbInt()))
                            }
                        }
                    }

                    ToggleRow(
                        title = "แสดงไอคอนเมาส์ตอน AI กด",
                        subtitle = "ลูกศรเล็กๆ เลื่อนไปที่จุดที่ AI กำลังจะแตะบนหน้าจอ",
                        checked = settings.showCursor,
                        onChecked = { onChange(settings.copy(showCursor = it)) },
                    )
                    if (settings.showCursor) {
                        Text("สีของไอคอนเมาส์", color = colors.textMuted, fontSize = 13.sp)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppPalette.swatches.forEach { c ->
                                Swatch(c, selected = settings.cursorColor == c.toArgbInt()) {
                                    onChange(settings.copy(cursorColor = c.toArgbInt()))
                                }
                            }
                        }
                    }
                }

                Section("แชท") {
                    OutlinedButton(onClick = { ChatStore.clear() }, shape = RoundedCornerShape(12.dp)) {
                        Text("ล้างประวัติแชท", color = colors.error)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private fun Color.toArgbInt(): Int = this.toArgb()

@Composable
private fun Section(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = colors.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            content()
        }
    }
}

@Composable
private fun AccentButton(label: String, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        color = colors.accent, shape = RoundedCornerShape(12.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(label, color = colors.onAccent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp))
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    val colors = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = colors.text, fontSize = 14.sp)
            Text(subtitle, color = colors.textMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked, onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textMuted, uncheckedTrackColor = colors.surfaceHigh,
                uncheckedBorderColor = colors.border,
            ),
        )
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean, actionLabel: String, onAction: () -> Unit) {
    val colors = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (ok) colors.success else colors.warning))
        Text(
            "$label: ${if (ok) "พร้อมใช้งาน" else "ยังไม่ได้อนุญาต"}",
            color = colors.text, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(start = 10.dp),
        )
        if (!ok) {
            OutlinedButton(onClick = onAction, shape = RoundedCornerShape(12.dp)) {
                Text(actionLabel, color = colors.accent, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(color)
            .border(2.dp, if (selected) colors.text else colors.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Filled.Check, contentDescription = null,
                tint = if (color.luminance() > 0.45f) Color.Black else Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
