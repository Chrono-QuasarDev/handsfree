package com.handsfree.capture

enum class EventOutcome {
    RECORDED,
    COALESCED,
    REJECTED_FULL,
    NOT_ARMED,
}

data class EventResult(
    val dump: CaptureDump?,
    val outcome: EventOutcome,
)

class CaptureSession(
    private val armWindowMs: Long = DEFAULT_ARM_WINDOW_MS,
    private val maxFrames: Int = DEFAULT_MAX_FRAMES,
    private val maxBytes: Int = SnapshotJson.MAX_BYTES,
) {
    private var armedAtMs: Long = 0L
    private var armed: Boolean = false
    private var full: Boolean = false
    private var capturedAt: String = ""
    private var deviceModel: String = ""
    private var androidVersion: String = ""
    private var sourcePackage: String = ""
    private var windowClassName: String = ""
    private var truncated: Boolean = false
    private val frames = mutableListOf<CaptureFrame>()

    fun arm(
        nowMs: Long,
        capturedAt: String,
        deviceModel: String,
        androidVersion: String,
    ) {
        armedAtMs = nowMs
        armed = true
        full = false
        this.capturedAt = capturedAt
        this.deviceModel = deviceModel
        this.androidVersion = androidVersion
        sourcePackage = ""
        windowClassName = ""
        truncated = false
        frames.clear()
    }

    fun isArmed(nowMs: Long): Boolean {
        if (!armed) return false
        if (nowMs > armedAtMs + armWindowMs) {
            armed = false
            return false
        }
        return true
    }

    fun disarm() {
        armed = false
    }

    fun onEvent(
        raw: RawNode,
        sourcePackage: String,
        windowClassName: String,
        nowMs: Long,
    ): EventResult {
        if (!isArmed(nowMs)) return EventResult(null, EventOutcome.NOT_ARMED)
        if (full) return EventResult(currentDump(), EventOutcome.REJECTED_FULL)

        val built = NodeTreeBuilder.build(raw)
        if (built.truncated) truncated = true
        this.sourcePackage = sourcePackage
        this.windowClassName = windowClassName

        val elapsedMs = (nowMs - armedAtMs).coerceAtLeast(0L)
        val last = frames.lastOrNull()
        if (last != null && last.root == built.root) {
            frames[frames.lastIndex] = last.copy(
                repeat = last.repeat + 1,
                lastElapsedMs = elapsedMs,
            )
            return EventResult(currentDump(), EventOutcome.COALESCED)
        }

        if (frames.size >= maxFrames) {
            truncated = true
            full = true
            return EventResult(currentDump(), EventOutcome.REJECTED_FULL)
        }

        val candidate = CaptureFrame(
            elapsedMs = elapsedMs,
            nodeCount = built.nodeCount,
            root = built.root,
        )
        frames.add(candidate)

        val candidateDump = currentDump() ?: return EventResult(null, EventOutcome.NOT_ARMED)
        if (SnapshotJson.encodeIfFits(candidateDump, maxBytes) == null) {
            if (frames.size > 1) {
                frames.removeAt(frames.lastIndex)
            }
            truncated = true
            full = true
            return EventResult(currentDump(), EventOutcome.REJECTED_FULL)
        }
        return EventResult(currentDump(), EventOutcome.RECORDED)
    }

    fun currentDump(): CaptureDump? {
        val first = frames.firstOrNull() ?: return null
        return CaptureDump(
            capturedAt = capturedAt,
            deviceModel = deviceModel,
            androidVersion = androidVersion,
            sourcePackage = sourcePackage,
            windowClassName = windowClassName,
            nodeCount = first.nodeCount,
            armWindowMs = armWindowMs,
            truncated = truncated,
            root = first.root,
            frames = frames.toList(),
        )
    }

    companion object {
        const val DEFAULT_ARM_WINDOW_MS = 60_000L
        const val DEFAULT_MAX_FRAMES = 200
    }
}
