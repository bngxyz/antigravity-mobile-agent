package com.antigravity.mobileagent.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.antigravity.mobileagent.agent.AgentController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingAgentService : Service() {

    companion object {
        private const val CHANNEL_ID = "antigravity_agent_overlay"
        private const val NOTIFICATION_ID = 1001
    }

    private lateinit var windowManager: WindowManager
    private var rootView: LinearLayout? = null
    private var expandedPanel: LinearLayout? = null
    private var statusText: TextView? = null
    private var goalInput: EditText? = null
    private var runStopButton: Button? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(NOTIFICATION_ID, createNotification())
        showFloatingOverlay()
        observeAgentState()
    }

    private fun createNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Antigravity Mobile Agent",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Antigravity Mobile Agent")
            .setContentText("Floating agent overlay is active")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
    }

    private fun showFloatingOverlay() {
        val density = resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(120)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E612141C"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#3B82F6"))
            }
        }

        val bubbleHeader = TextView(this).apply {
            text = "AG Agent"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }

        val status = TextView(this).apply {
            text = "พร้อมรับคำสั่ง"
            setTextColor(Color.parseColor("#93C5FD"))
            textSize = 12f
            maxLines = 3
        }

        val input = EditText(this).apply {
            hint = "พิมพ์คำสั่งให้ AI ทำ..."
            setHintTextColor(Color.parseColor("#9CA3AF"))
            setTextColor(Color.WHITE)
            textSize = 13f
            minWidth = dp(240)
        }

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val actionBtn = Button(this).apply {
            text = "เริ่ม"
            setOnClickListener {
                if (AgentController.state.value.isRunning) {
                    AgentController.stop()
                } else {
                    val goal = input.text.toString().trim()
                    if (goal.isNotEmpty()) {
                        AgentController.startTask(applicationContext, goal)
                        panel.visibility = View.GONE
                    }
                }
            }
        }

        val closeBtn = Button(this).apply {
            text = "ปิด"
            setOnClickListener { stopSelf() }
        }

        actionsRow.addView(actionBtn)
        actionsRow.addView(closeBtn)

        panel.addView(status)
        panel.addView(input)
        panel.addView(actionsRow)

        container.addView(bubbleHeader)
        container.addView(panel)

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        bubbleHeader.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 6 || abs(dy) > 6) moved = true
                    params.x = initX + dx
                    params.y = initY + dy
                    windowManager.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    }
                    true
                }
                else -> false
            }
        }

        rootView = container
        expandedPanel = panel
        statusText = status
        goalInput = input
        runStopButton = actionBtn

        windowManager.addView(container, params)
    }

    private fun observeAgentState() {
        serviceScope.launch {
            AgentController.state.collect { st ->
                statusText?.text = st.statusMessage
                runStopButton?.text = if (st.isRunning) "หยุด" else "เริ่ม"
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        rootView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Throwable) {
            }
        }
        rootView = null
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
