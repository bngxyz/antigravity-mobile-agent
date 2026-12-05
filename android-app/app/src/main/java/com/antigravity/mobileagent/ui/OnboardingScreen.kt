package com.antigravity.mobileagent.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.antigravity.mobileagent.accessibility.PhoneAgentAccessibilityService
import com.antigravity.mobileagent.auth.GoogleOAuthManager

private data class PermissionItem(
    val icon: ImageVector,
    val title: String,
    val description: String,
    val granted: Boolean,
    val required: Boolean,
    val actionLabel: String,
    val onAction: () -> Unit,
)

/**
 * First-run screen: asks for every permission in one place.
 * When everything is granted the app moves on to the chat by itself.
 */
@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val accessibilityOn by PhoneAgentAccessibilityService.isConnected.collectAsState()
    val account by GoogleOAuthManager.account.collectAsState()

    // Overlay / notification permissions are granted in other screens, so re-check on every resume.
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val lifecycle = (context as ComponentActivity).lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val overlayOn = remember(resumeTick) { Settings.canDrawOverlays(context) }
    val needsNotificationPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var notificationGranted by remember(resumeTick) {
        mutableStateOf(
            !needsNotificationPermission ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var notificationAsked by remember { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationGranted = granted
        notificationAsked = true
    }

    val items = listOf(
        PermissionItem(
            icon = Icons.Filled.AccountCircle,
            title = "เข้าสู่ระบบ Google",
            description = if (account.isSignedIn) account.email else "เพื่อคุยกับ AI ผ่านบัญชี Antigravity ของคุณ",
            granted = account.isSignedIn,
            required = true,
            actionLabel = "เข้าสู่ระบบ",
            onAction = { GoogleOAuthManager.startSignIn(context) },
        ),
        PermissionItem(
            icon = Icons.Filled.Accessibility,
            title = "Accessibility Service",
            description = "ให้ AI อ่านหน้าจอและกด/ปัด/พิมพ์แทนคุณ เปิดที่ \"Antigravity Phone Control\"",
            granted = accessibilityOn,
            required = true,
            actionLabel = "เปิด",
            onAction = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        ),
        PermissionItem(
            icon = Icons.Filled.Layers,
            title = "แสดงทับแอพอื่น",
            description = "แสดงไอคอนเมาส์, ข้อความ \"AI กำลังคิดอะไร\" และปุ่มหยุดบนหน้าจอ",
            granted = overlayOn,
            required = true,
            actionLabel = "อนุญาต",
            onAction = {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            },
        ),
        PermissionItem(
            icon = Icons.Filled.Notifications,
            title = "การแจ้งเตือน",
            description = "ใช้แสดงสถานะตอนปุ่มลอยทำงานอยู่ (ไม่บังคับ)",
            granted = notificationGranted,
            required = false,
            actionLabel = "อนุญาต",
            onAction = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        ),
    )

    val requiredDone = items.filter { it.required }.all { it.granted }
    val allHandled = requiredDone && (notificationGranted || notificationAsked)
    val grantedCount = items.count { it.granted }

    // Everything done → straight to the chat.
    LaunchedEffect(allHandled) {
        if (allHandled) onFinished()
    }

    Surface(color = colors.bg, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(colors.accent, colors.accent.copy(alpha = 0.55f)))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.SmartToy, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(34.dp))
            }
            Text("ยินดีต้อนรับ", color = colors.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(
                "ขออนุญาตสิทธิ์ที่จำเป็นให้ครบก่อน แล้วคุณจะได้คุยกับ AI และให้มันช่วยควบคุมมือถือได้",
                color = colors.textMuted, fontSize = 15.sp, lineHeight = 21.sp,
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(
                    progress = { grantedCount / items.size.toFloat() },
                    modifier = Modifier.weight(1f).height(6.dp).clip(CircleShape),
                    color = colors.accent,
                    trackColor = colors.surfaceHigh,
                )
                Text("$grantedCount/${items.size}", color = colors.textMuted, fontSize = 13.sp)
            }

            items.forEach { PermissionCard(it) }

            account.error?.let {
                Text(it, color = colors.error, fontSize = 13.sp)
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onFinished,
                enabled = requiredDone,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                    disabledContainerColor = colors.surfaceHigh,
                    disabledContentColor = colors.textMuted,
                ),
            ) {
                Text(
                    if (requiredDone) "เริ่มคุยกับ AI" else "ให้สิทธิ์ที่จำเป็นให้ครบก่อน",
                    fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(item: PermissionItem) {
    val colors = LocalAppColors.current
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (item.granted) colors.success.copy(alpha = 0.5f) else colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (item.granted) colors.success.copy(alpha = 0.15f) else colors.accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (item.granted) Icons.Filled.Check else item.icon,
                    contentDescription = null,
                    tint = if (item.granted) colors.success else colors.accent,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, color = colors.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(item.description, color = colors.textMuted, fontSize = 12.5.sp, lineHeight = 17.sp)
            }
            if (!item.granted) {
                OutlinedButton(
                    onClick = item.onAction,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.accent),
                ) {
                    Text(item.actionLabel, color = colors.accent, fontSize = 13.sp)
                }
            }
        }
    }
}
