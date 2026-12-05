package com.antigravity.mobileagent.agent

import com.antigravity.mobileagent.model.ChatTurn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

enum class ChatKind { USER, AI, STEP, ERROR }

data class ChatMessage(
    val id: Long,
    val kind: ChatKind,
    val text: String,
)

/** The in-memory conversation shown on the chat screen and sent to the model as context. */
object ChatStore {
    private const val MAX_CONTEXT_TURNS = 20

    private var nextId = 1L
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages

    fun add(kind: ChatKind, text: String) {
        _messages.update { it + ChatMessage(nextId++, kind, text) }
    }

    fun clear() {
        _messages.value = emptyList()
    }

    /** What the model should remember: user and AI messages only, oldest first. */
    fun contextTurns(): List<ChatTurn> =
        _messages.value
            .filter { it.kind == ChatKind.USER || it.kind == ChatKind.AI }
            .map { ChatTurn(fromUser = it.kind == ChatKind.USER, text = it.text) }
            .takeLast(MAX_CONTEXT_TURNS)
}
