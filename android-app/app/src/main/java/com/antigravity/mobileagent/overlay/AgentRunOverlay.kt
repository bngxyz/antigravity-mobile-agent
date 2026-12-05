package com.antigravity.mobileagent.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.text.TextUtils
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.TextView
import com.antigravity.mobileagent.data.SettingsStore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.antigravity.mobileagent.agent.AgentController
import kotlinx.coroutines.delay

/**
 * While the AI works: a transparent full-screen layer swallows the user's touches, and a small
 * draggable control (pause/resume + stop) shows that the AI is active.
 * While paused the layer lets touches through so the user can use the phone.
 * Around the agent's own screenshot/gestures both windows are made touch-transparent
 * (the control also invisible for screenshots) so they don't interfere.
 */
object AgentRunOverlay {
    private var windowManager: WindowManager? = null
    private var blocker: View? = null
    private var control: View? = null
    private var blockerParams: WindowManager.LayoutParams? = null
    private var controlParams: WindowManager.LayoutParams? = null
    private var pauseIcon: ImageView? = null
    private var ring: ProgressBar? = null
    private var liveView: TextView? = null
    private var liveText = ""
    private var paused = false

    // The mouse pointer showing where the AI is about to touch.
    private var cursor: AgentCursorView? = null
    private var cursorParams: WindowManager.LayoutParams? = null
    private var cursorEnabled = true
    private var cursorColor = Color.WHITE
    private var cursorX = 0f
    private var cursorY = 0f

    // Remembered between runs so the control stays where the user dragged it.
    private var controlX = -1
    private var controlY = -1

    private const val BASE_FLAGS =
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    private const val PASS_FLAGS = BASE_FLAGS or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

    private fun blockerFlags() = if (paused) PASS_FLAGS else BASE_FLAGS

    private class DragLayout(
        context: Context,
        private val params: WindowManager.LayoutParams,
        private val wm: WindowManager,
        private val onMoved: (Int, Int) -> Unit,
    ) : LinearLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = params.x; startY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(ev.rawX - downX) > slop || kotlin.math.abs(ev.rawY - downY) > slop) {
                        dragging = true
                    }
                }
            }
            return dragging
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> return true
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (ev.rawX - downX).toInt()
                    params.y = startY + (ev.rawY - downY).toInt()
                    onMoved(params.x, params.y)
                    wm.updateViewLayout(this, params)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            return true
        }
    }

    fun show(context: Context) {
        if (blocker != null) return
        val ctx = context.applicationContext
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = ctx.resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }
        paused = false
        val settings = SettingsStore.load(ctx)
        val accent = settings.accentColor
        cursorEnabled = settings.showCursor
        cursorColor = settings.cursorColor

        val blockerView = View(ctx).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
        }
        val blockerLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            BASE_FLAGS,
            PixelFormat.TRANSLUCENT
        )

        val metrics = ctx.resources.displayMetrics
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            BASE_FLAGS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (controlX >= 0) controlX else dp(12)
            y = if (controlY >= 0) controlY else dp(64)
        }

        val box = DragLayout(ctx, lp, wm) { x, y -> controlX = x; controlY = y }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE12141C"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), accent)
            }
        }

        val btn = dp(44)

        // Pause / resume button with a spinning ring while the AI is running.
        val pauseBtn = FrameLayout(ctx)
        val spinner = ProgressBar(ctx).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(accent)
        }
        pauseBtn.addView(spinner, FrameLayout.LayoutParams(btn, btn))
        val icon = ImageView(ctx).apply {
            setImageResource(android.R.drawable.ic_media_pause)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
        }
        pauseBtn.addView(icon, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        pauseBtn.setOnClickListener {
            if (paused) AgentController.resume() else AgentController.pause()
        }
        box.addView(pauseBtn, LinearLayout.LayoutParams(btn, btn))

        // Stop button.
        val stopBtn = FrameLayout(ctx)
        val stopSquare = View(ctx).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EF4444"))
                cornerRadius = dp(3).toFloat()
            }
        }
        stopBtn.addView(stopSquare, FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
        stopBtn.setOnClickListener { AgentController.stop() }
        box.addView(stopBtn, LinearLayout.LayoutParams(btn, btn).apply { marginStart = dp(4) })

        // Small line showing what the AI is thinking right now.
        val live = TextView(ctx).apply {
            setTextColor(Color.parseColor("#E4E4E7"))
            textSize = 12f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(190)
            text = liveText
            visibility = if (liveText.isBlank()) View.GONE else View.VISIBLE
        }
        box.addView(live, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(8); marginEnd = dp(12) })

        wm.addView(blockerView, blockerLp)
        wm.addView(box, lp) // added last so it sits above the blocker
        windowManager = wm
        blocker = blockerView
        control = box
        blockerParams = blockerLp
        controlParams = lp
        pauseIcon = icon
        ring = spinner
        liveView = live
    }

    /** Updates the small "what the AI is thinking" text next to the controls. */
    fun setLiveText(text: String) {
        liveText = text
        val v = liveView ?: return
        v.text = text
        v.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        val wm = windowManager ?: return
        val box = control ?: return
        val lp = controlParams ?: return
        runCatching { wm.updateViewLayout(box, lp) }
    }

    private suspend fun animate(durationMs: Long, update: (Float) -> Unit) =
        suspendCancellableCoroutine<Unit> { cont ->
            val a = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { update(it.animatedValue as Float) }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                })
            }
            cont.invokeOnCancellation { a.cancel() }
            a.start()
        }

    private fun placeCursor(wm: WindowManager, view: AgentCursorView, lp: WindowManager.LayoutParams, x: Float, y: Float) {
        cursorX = x
        cursorY = y
        lp.x = (x - view.sizePx / 2f).toInt()
        lp.y = (y - view.sizePx / 2f).toInt()
        wm.updateViewLayout(view, lp)
    }

    /** Slides the pointer to screen point (x, y). Must be called on the main thread. */
    suspend fun moveCursor(x: Int, y: Int, durationMs: Long = 450L) {
        if (!cursorEnabled) return
        val wm = windowManager ?: return
        val ctx = control?.context ?: return
        var view = cursor
        var lp = cursorParams
        if (view == null || lp == null) {
            view = AgentCursorView(ctx, cursorColor)
            lp = WindowManager.LayoutParams(
                view.sizePx, view.sizePx,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                PASS_FLAGS or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
            // Start from the middle of the screen the first time.
            val m = ctx.resources.displayMetrics
            cursorX = m.widthPixels / 2f
            cursorY = m.heightPixels / 2f
            lp.x = (cursorX - view.sizePx / 2f).toInt()
            lp.y = (cursorY - view.sizePx / 2f).toInt()
            wm.addView(view, lp)
            cursor = view
            cursorParams = lp
        }
        val fromX = cursorX
        val fromY = cursorY
        val v = view
        val p = lp
        animate(durationMs) { t ->
            placeCursor(wm, v, p, fromX + (x - fromX) * t, fromY + (y - fromY) * t)
        }
    }

    /** Moves the control box out of the way if it would sit on top of screen point (x, y). */
    fun avoidPoint(x: Int, y: Int) {
        val wm = windowManager ?: return
        val box = control ?: return
        val lp = controlParams ?: return
        if (box.width == 0) return
        val m = box.resources.displayMetrics
        val margin = (28 * m.density).toInt()
        val inside = x in (lp.x - margin)..(lp.x + box.width + margin) &&
            y in (lp.y - margin)..(lp.y + box.height + margin)
        if (!inside) return
        lp.y = if (y < m.heightPixels / 2) m.heightPixels - box.height - (120 * m.density).toInt()
        else (64 * m.density).toInt()
        runCatching { wm.updateViewLayout(box, lp) }
    }

    /** A little "click" ripple at the pointer's current position. */
    suspend fun clickEffect() {
        val view = cursor ?: return
        try {
            animate(320L) { t -> view.ripple = t }
        } finally {
            view.ripple = 0f
        }
    }

    /** Pausing lets the user touch the phone again; resuming blocks touches once more. */
    fun setPaused(value: Boolean) {
        paused = value
        val wm = windowManager ?: return
        val b = blocker ?: return
        val bp = blockerParams ?: return
        bp.flags = blockerFlags()
        wm.updateViewLayout(b, bp)
        pauseIcon?.setImageResource(
            if (value) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause
        )
        ring?.visibility = if (value) View.INVISIBLE else View.VISIBLE
    }

    private var questionView: View? = null
    private var questionText: String? = null

    /** Small input card asking the user to type an answer; stays until answered / cancelled. */
    fun showQuestion(
        context: Context,
        question: String,
        onAnswer: (String) -> Unit,
        onCancel: () -> Unit,
        title: String = "AI ถามคุณ",
        hint: String = "พิมพ์คำตอบ...",
        cancelLabel: String = "ยกเลิก",
        submitLabel: String = "ส่งคำตอบ",
    ) {
        if (questionView != null && questionText == question) return
        hideQuestion()
        val ctx = context.applicationContext
        val wm = windowManager ?: return
        val density = ctx.resources.displayMetrics.density
        val dp = { v: Int -> (v * density).toInt() }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F512141C"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#FBBF24"))
            }
        }
        card.addView(android.widget.TextView(ctx).apply {
            text = title
            setTextColor(Color.parseColor("#FBBF24"))
            textSize = 12f
        })
        card.addView(android.widget.TextView(ctx).apply {
            text = question
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, dp(4), 0, dp(8))
        })
        val input = android.widget.EditText(ctx).apply {
            this.hint = hint
            setHintTextColor(Color.parseColor("#9CA3AF"))
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 4
        }
        card.addView(input)
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(8), 0, 0)
        }
        row.addView(android.widget.Button(ctx).apply {
            text = cancelLabel
            setOnClickListener { onCancel() }
        })
        row.addView(android.widget.Button(ctx).apply {
            text = submitLabel
            setOnClickListener { onAnswer(input.text.toString()) }
        })
        card.addView(row)

        val lp = WindowManager.LayoutParams(
            (ctx.resources.displayMetrics.widthPixels * 0.9f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, // focusable, so the keyboard works
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(80)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        wm.addView(card, lp)
        questionView = card
        questionText = question
    }

    fun hideQuestion() {
        val v = questionView ?: return
        runCatching { windowManager?.removeView(v) }
        questionView = null
        questionText = null
    }

    fun hide() {
        hideQuestion()
        val wm = windowManager ?: return
        blocker?.let { runCatching { wm.removeView(it) } }
        control?.let { runCatching { wm.removeView(it) } }
        cursor?.let { runCatching { wm.removeView(it) } }
        blocker = null
        control = null
        cursor = null
        cursorParams = null
        blockerParams = null
        controlParams = null
        pauseIcon = null
        ring = null
        liveView = null
        windowManager = null
        paused = false
    }

    /** Runs [block] with the overlay touch-transparent (and the control invisible if [invisible]). */
    suspend fun <T> passThrough(invisible: Boolean, block: suspend () -> T): T {
        val wm = windowManager
        val b = blocker
        val c = control
        val bp = blockerParams
        val cp = controlParams
        if (wm == null || b == null || c == null || bp == null || cp == null) return block()
        bp.flags = PASS_FLAGS
        cp.flags = PASS_FLAGS
        // An opaque overlay on top of the target makes Android drop the touch, so the pointer
        // must never be visible while a gesture/screenshot is happening.
        cursor?.visibility = View.INVISIBLE
        if (invisible) c.visibility = View.INVISIBLE
        wm.updateViewLayout(b, bp)
        wm.updateViewLayout(c, cp)
        delay(80)
        try {
            return block()
        } finally {
            if (blocker === b) {
                bp.flags = blockerFlags()
                cp.flags = BASE_FLAGS
                c.visibility = View.VISIBLE
                cursor?.visibility = View.VISIBLE
                wm.updateViewLayout(b, bp)
                wm.updateViewLayout(c, cp)
            }
        }
    }
}
