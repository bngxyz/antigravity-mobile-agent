package com.antigravity.mobileagent.agent

import android.content.Context
import android.widget.Toast
import com.antigravity.mobileagent.accessibility.PhoneAgentAccessibilityService
import com.antigravity.mobileagent.data.SettingsStore
import com.antigravity.mobileagent.model.AgentAction
import com.antigravity.mobileagent.model.StepHistoryItem
import com.antigravity.mobileagent.model.StepRequest
import com.antigravity.mobileagent.overlay.AgentRunOverlay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AgentUiState(
    /** True from the moment a message is sent until the AI has finished answering / acting. */
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    /** True once the AI actually starts touching the phone (the overlay + pointer are shown). */
    val isControlling: Boolean = false,
    val currentGoal: String = "",
    val statusMessage: String = "พร้อมทำงาน",
    /** What the AI is thinking right now ("กำลังคิด..." or its latest thought). */
    val liveText: String = "",
    val pendingQuestion: String? = null,
)

object AgentController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(AgentUiState())
    private var appContext: Context? = null

    init {
        scope.launch {
            _state.collect { st ->
                val ctx = appContext ?: return@collect
                if (st.isRunning && st.isControlling) {
                    runCatching { AgentRunOverlay.show(ctx) }
                    AgentRunOverlay.setPaused(st.isPaused)
                    AgentRunOverlay.setLiveText(st.liveText)
                    val q = st.pendingQuestion
                    if (q != null) {
                        AgentRunOverlay.showQuestion(
                            ctx, q,
                            onAnswer = { answerQuestion(it) },
                            onCancel = { cancelQuestion() },
                        )
                    } else if (st.isPaused) {
                        // Paused: let the user type an extra instruction without leaving the other app.
                        AgentRunOverlay.showQuestion(
                            ctx, "หยุดชั่วคราว — พิมพ์คำสั่งเสริมให้ AI ได้",
                            onAnswer = { addNote(it) },
                            onCancel = { resume() },
                            title = "คำสั่งเสริม",
                            hint = "พิมพ์สิ่งที่อยากให้ AI ทำเพิ่ม...",
                            cancelLabel = "ทำต่อ",
                            submitLabel = "ส่งและทำต่อ",
                        )
                    } else {
                        AgentRunOverlay.hideQuestion()
                    }
                } else {
                    AgentRunOverlay.hide()
                }
            }
        }
    }
    val state: StateFlow<AgentUiState> = _state

    /** Entry point from the chat box (and the floating button): answers a pending question, or starts a turn. */
    fun send(context: Context, text: String) {
        val message = text.trim()
        if (message.isEmpty()) return
        if (pendingAnswer != null) {
            answerQuestion(message)
            return
        }
        if (_state.value.isRunning) {
            addNote(message)
            return
        }
        startTask(context, message)
    }

    private val pendingNotes = mutableListOf<String>()

    /** Extra instruction typed while the AI is working; the AI sees it at its next step and the run continues. */
    fun addNote(text: String) {
        val note = text.trim()
        if (note.isEmpty() || !_state.value.isRunning) return
        pendingNotes.add(note)
        ChatStore.add(ChatKind.USER, note)
        _state.update {
            it.copy(isPaused = false, liveText = "รับคำสั่งเสริมแล้ว กำลังคิด...", statusMessage = "รับคำสั่งเสริมแล้ว")
        }
    }

    fun startTask(context: Context, goal: String) {
        stop()

        appContext = context.applicationContext
        pendingNotes.clear()

        // Earlier conversation for the model; the new message is sent separately as the goal.
        val chatContext = ChatStore.contextTurns()
        ChatStore.add(ChatKind.USER, goal)

        val settings = SettingsStore.load(context)
        val sessionId = "sess_${System.currentTimeMillis()}"

        _state.value = AgentUiState(
            isRunning = true,
            currentGoal = goal,
            statusMessage = "กำลังเริ่มงาน: $goal",
            liveText = "กำลังคิด...",
        )

        activeJob = scope.launch {
            val history = mutableListOf<StepHistoryItem>()
            try {
                for (step in 1..settings.maxSteps) {
                    if (!isActive) break
                    waitWhilePaused()
                    while (pendingNotes.isNotEmpty()) {
                        val note = pendingNotes.removeAt(0)
                        history.add(StepHistoryItem(step, "user_says", note, "new instruction from the user: follow it"))
                    }

                    // Without Accessibility the AI can still chat; it just sees an empty screen.
                    val service = PhoneAgentAccessibilityService.instance

                    setLive("Step $step: กำลังอ่านหน้าจอ...", "กำลังดูหน้าจอ...")
                    val screen = if (service != null) {
                        AgentRunOverlay.passThrough(invisible = true) {
                            service.captureScreenState(settings.includeScreenshot)
                        }
                    } else {
                        com.antigravity.mobileagent.model.ScreenState()
                    }

                    setLive("Step $step: กำลังให้ AI ตัดสินใจ...", "กำลังคิด...")
                    stuckReason(history)?.let { reason ->
                        val answer = askUser("$reason\nพิมพ์คำแนะนำให้ AI ว่าควรทำอะไรต่อ")
                        history.add(StepHistoryItem(step, "ask_user", reason, "user_answered: $answer"))
                    }

                    val action = try {
                        AgentClient.planNextAction(
                            context = context,
                            settings = settings,
                            req = StepRequest(
                                sessionId = sessionId,
                                goal = goal,
                                stepNumber = step,
                                screen = screen,
                                history = history,
                                chat = chatContext,
                            )
                        )
                    } catch (e: AgentOutputException) {
                        val reason = e.message.orEmpty()
                        val answer = askUser("$reason\nพิมพ์คำแนะนำให้ AI หรือกดยกเลิกเพื่อหยุด")
                        history.add(StepHistoryItem(step, "ask_user", reason, "user_answered: $answer"))
                        continue
                    }

                    if (action.thought.isNotBlank()) {
                        _state.update { it.copy(liveText = action.thought) }
                    }

                    when (action.action.lowercase()) {
                        "reply", "done" -> {
                            val text = action.message?.takeIf { it.isNotBlank() }
                                ?: action.thought.takeIf { it.isNotBlank() }
                                ?: throw AgentOutputException("AI ไม่ได้ส่งข้อความตอบกลับมา")
                            finishTurn(text, toast = _state.value.isControlling)
                            return@launch
                        }

                        "ask_user" -> {
                            val question = action.message ?: "AI ต้องการการยืนยันจากคุณ"
                            val answer = askUser(question)
                            history.add(StepHistoryItem(step, "ask_user", question, "user_answered: $answer"))
                        }

                        else -> {
                            if (service == null) {
                                throw IllegalStateException("AI ต้องการควบคุมมือถือ แต่ยังไม่ได้เปิด Accessibility Service (ตั้งค่า > สิทธิ์)")
                            }
                            beginControlling(context)
                            ChatStore.add(ChatKind.STEP, describe(action))

                            pointCursorAt(action)
                            val result = AgentRunOverlay.passThrough(invisible = false) {
                                executeAction(service, action)
                            }
                            history.add(
                                StepHistoryItem(
                                    step = step,
                                    action = action.action,
                                    reason = action.thought,
                                    result = result,
                                )
                            )
                            updateStatus("Step $step: ทำ ${action.action} ($result)")
                            delay(900)
                        }
                    }
                }

                ChatStore.add(ChatKind.ERROR, "ครบจำนวนขั้นตอนสูงสุด (${settings.maxSteps} ขั้นตอน) แล้ว")
                _state.update {
                    it.endRun("ครบจำนวนขั้นตอนสูงสุด (${settings.maxSteps} ขั้นตอน) แล้ว")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = t.message ?: t.toString()
                ChatStore.add(ChatKind.ERROR, msg)
                _state.update { it.endRun("เกิดข้อผิดพลาด: $msg") }
            }
        }
    }

    private fun AgentUiState.endRun(status: String) = copy(
        isRunning = false,
        isPaused = false,
        isControlling = false,
        liveText = "",
        pendingQuestion = null,
        statusMessage = status,
    )

    private fun finishTurn(text: String, toast: Boolean) {
        ChatStore.add(ChatKind.AI, text)
        _state.update { it.endRun(text) }
        if (toast) {
            appContext?.let { Toast.makeText(it, text, Toast.LENGTH_LONG).show() }
        }
    }

    private fun beginControlling(context: Context) {
        if (_state.value.isControlling) return
        _state.update { it.copy(isControlling = true) }
        // Show right away so the pointer has a window to live in before the first move.
        runCatching { AgentRunOverlay.show(context.applicationContext) }
    }

    private fun setLive(status: String, live: String) {
        _state.update { it.copy(statusMessage = status, liveText = live) }
    }

    private fun describe(action: AgentAction): String {
        val what = when (action.action.lowercase()) {
            "tap" -> "แตะที่ (${action.x}, ${action.y})"
            "long_press" -> "กดค้างที่ (${action.x}, ${action.y})"
            "swipe" -> "ปัดจาก (${action.x}, ${action.y}) ไป (${action.x2}, ${action.y2})"
            "type_text" -> "พิมพ์ \"${action.text.orEmpty()}\""
            "press_key" -> "กดปุ่ม ${action.key.orEmpty()}"
            "open_app" -> "เปิดแอพ ${action.packageName.orEmpty()}"
            "wait" -> "รอสักครู่"
            else -> action.action
        }
        return if (action.thought.isBlank()) what else "$what — ${action.thought}"
    }

    /** Slides the pointer to where the AI is about to touch, before the gesture happens. */
    private suspend fun pointCursorAt(action: AgentAction) {
        when (action.action.lowercase()) {
            "tap", "long_press", "swipe", "type_text" -> {
                val x = action.x ?: return
                val y = action.y ?: return
                // Keep the stop/thinking box off the touch point.
                AgentRunOverlay.avoidPoint(x, y)
                action.x2?.let { x2 -> action.y2?.let { y2 -> AgentRunOverlay.avoidPoint(x2, y2) } }
                AgentRunOverlay.moveCursor(x, y)
                // Ripple now; the pointer is hidden while the real gesture goes through (see passThrough).
                if (action.action.lowercase() == "tap" || action.action.lowercase() == "long_press") {
                    AgentRunOverlay.clickEffect()
                }
            }
        }
    }

    private suspend fun executeAction(
        service: PhoneAgentAccessibilityService,
        action: AgentAction,
    ): String {
        return when (action.action.lowercase()) {
            "tap" -> {
                val x = action.x ?: return "missing_coords"
                val y = action.y ?: return "missing_coords"
                if (service.tap(x, y)) "ok" else "gesture_failed"
            }

            "long_press" -> {
                val x = action.x ?: return "missing_coords"
                val y = action.y ?: return "missing_coords"
                if (service.tap(x, y, action.durationMs ?: 700L)) "ok" else "gesture_failed"
            }

            "swipe" -> {
                val x1 = action.x ?: return "missing_coords"
                val y1 = action.y ?: return "missing_coords"
                val x2 = action.x2 ?: return "missing_coords"
                val y2 = action.y2 ?: return "missing_coords"
                if (service.swipe(x1, y1, x2, y2, action.durationMs ?: 350L)) "ok" else "gesture_failed"
            }

            "type_text" -> {
                val text = action.text ?: return "missing_text"
                if (service.typeText(text, action.x, action.y)) "ok" else "type_failed"
            }

            "press_key" -> {
                val key = action.key ?: return "missing_key"
                if (service.pressKey(key)) "ok" else "key_failed"
            }

            "open_app" -> {
                val pkg = action.packageName ?: return "missing_package"
                if (service.openApp(pkg)) "ok" else "app_not_found"
            }

            "wait" -> {
                delay((action.durationMs ?: 1200L).coerceIn(200L, 10_000L))
                "ok"
            }

            else -> "unknown_action"
        }
    }

    fun pause() {
        _state.update {
            if (it.isRunning) it.copy(isPaused = true, statusMessage = "หยุดชั่วคราว (กดเล่นเพื่อทำต่อ)") else it
        }
    }

    fun resume() {
        _state.update {
            if (it.isRunning && it.isPaused) it.copy(isPaused = false, statusMessage = "กำลังทำงานต่อ...") else it
        }
    }

    private var pendingAnswer: CompletableDeferred<String>? = null

    /** Suspends the task until the user types an answer (or cancels, which stops the task). */
    private suspend fun askUser(question: String): String {
        val deferred = CompletableDeferred<String>()
        pendingAnswer = deferred
        ChatStore.add(ChatKind.AI, question)
        _state.update { it.copy(pendingQuestion = question, statusMessage = "AI ถามคุณ: $question", liveText = "รอคำตอบจากคุณ...") }
        try {
            val answer = deferred.await()
            ChatStore.add(ChatKind.USER, answer)
            return answer
        } finally {
            pendingAnswer = null
            _state.update { it.copy(pendingQuestion = null, liveText = "กำลังคิด...") }
        }
    }

    fun answerQuestion(text: String) {
        val answer = text.trim()
        if (answer.isEmpty()) return
        pendingAnswer?.complete(answer)
    }

    fun cancelQuestion() = stop()

    /** Detects an AI that is looping or failing, so the user can step in. */
    private fun stuckReason(history: List<StepHistoryItem>): String? {
        val last = history.takeLast(3)
        if (last.size < 3 || last.any { it.action == "ask_user" || it.action == "user_says" }) return null
        if (last.all { it.result != "ok" }) return "AI ทำงานล้มเหลวติดกัน 3 ครั้ง (${last.last().action}: ${last.last().result})"
        if (last.all { it.action == last[0].action && it.reason == last[0].reason }) {
            return "AI ทำสิ่งเดิมซ้ำ 3 ครั้งติดกัน (${last[0].action})"
        }
        return null
    }

    private suspend fun waitWhilePaused() {
        if (_state.value.isPaused) updateStatus("หยุดชั่วคราว (กดเล่นเพื่อทำต่อ)")
        while (_state.value.isPaused) delay(200)
    }

    fun stop() {
        activeJob?.cancel()
        activeJob = null
        pendingAnswer = null
        if (_state.value.isRunning) {
            ChatStore.add(ChatKind.STEP, "หยุดการทำงานแล้ว")
            _state.update { it.endRun("หยุดการทำงานแล้ว") }
        }
    }

    private fun updateStatus(msg: String) {
        _state.update { it.copy(statusMessage = msg) }
    }
}
