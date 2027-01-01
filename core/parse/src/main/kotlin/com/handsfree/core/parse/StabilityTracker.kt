package com.handsfree.core.parse

class StabilityTracker(
    private val maxSessionMs: Long = DEFAULT_MAX_SESSION_MS,
    private val maxEventsPerScreen: Int = DEFAULT_MAX_EVENTS_PER_SCREEN,
) {

    private var previousHash: String? = null
    private var sessionStartMs: Long? = null
    private var unstableEvents: Int = 0

    fun observe(screen: ClassifiedScreen, nowMs: Long = 0L): Boolean {
        if (sessionStartMs == null) {
            sessionStartMs = nowMs
        }
        val hash = structureHash(screen)
        val stable = hash == previousHash
        previousHash = hash
        if (screen.screenClass != ScreenClass.Transient) {
            unstableEvents = if (stable) 0 else unstableEvents + 1
        }
        return stable
    }

    fun isBudgetExhausted(nowMs: Long): Boolean {
        val start = sessionStartMs ?: return false
        if (nowMs - start > maxSessionMs) return true
        return unstableEvents > maxEventsPerScreen
    }

    fun reset() {
        previousHash = null
        sessionStartMs = null
        unstableEvents = 0
    }

    companion object {
        const val DEFAULT_MAX_SESSION_MS = 60_000L
        const val DEFAULT_MAX_EVENTS_PER_SCREEN = 40

        fun structureHash(screen: ClassifiedScreen): String {
            val sortedOptions = screen.options
                .sortedWith(compareBy({ it.key }, { it.label }))
                .joinToString("|") { "${it.key}:${it.label}" }
            val inputSig = screen.inputField?.let { "input:${it.isPassword}" } ?: "no-input"
            val buttonSig = screen.buttons.sorted().joinToString(",")
            val promptSig = if (screen.screenClass is ScreenClass.Input) {
                screen.title.trim().lowercase().replace(Regex("\\s+"), " ")
            } else {
                ""
            }
            return "${screen.screenClass}::$sortedOptions::$inputSig::$buttonSig::$promptSig"
        }
    }
}
