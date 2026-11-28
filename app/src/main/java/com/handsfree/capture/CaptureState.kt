package com.handsfree.capture

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CaptureUiState(
    val armedUntilMs: Long = 0L,
    val statusText: String = "Idle",
    val lastCaptureFile: File? = null,
)

object CaptureState {

    private const val ARM_WINDOW_MS = 60_000L

    private val _state = MutableStateFlow(CaptureUiState())
    val state: StateFlow<CaptureUiState> = _state.asStateFlow()

    fun arm(nowMs: Long = System.currentTimeMillis()) {
        _state.value = _state.value.copy(
            armedUntilMs = nowMs + ARM_WINDOW_MS,
            statusText = "Armed for 60s — dial USSD now",
        )
    }

    fun isArmed(nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = _state.value.armedUntilMs
        if (until == 0L) return false
        if (nowMs > until) {
            _state.value = _state.value.copy(armedUntilMs = 0L, statusText = "Capture window expired")
            return false
        }
        return true
    }

    fun markCaptured(file: File, nodeCount: Int, truncated: Boolean) {
        val suffix = if (truncated) " (truncated)" else ""
        _state.value = CaptureUiState(
            armedUntilMs = 0L,
            statusText = "Captured $nodeCount nodes$suffix → ${file.name}",
            lastCaptureFile = file,
        )
    }
}
