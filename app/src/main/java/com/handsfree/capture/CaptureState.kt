package com.handsfree.capture

import android.content.Context
import android.os.Build
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CaptureUiState(
    val isArmed: Boolean = false,
    val statusText: String = "Idle",
    val lastCaptureFile: File? = null,
    val frameCount: Int = 0,
)

object CaptureState {

    private const val PREFS_NAME = "handsfree_capture_prefs"
    private const val KEY_LAST_ARMED_AT = "last_armed_at"

    private val session = CaptureSession()
    private val _state = MutableStateFlow(CaptureUiState())
    val state: StateFlow<CaptureUiState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var activeFile: File? = null
    private var writeFrozen: Boolean = false

    fun init(context: Context) {
        if (appContext != null) return
        val ctx = context.applicationContext
        appContext = ctx
        val lastArmedAt = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_ARMED_AT, 0L)
        if (lastArmedAt > 0L && !session.isArmed(System.currentTimeMillis())) {
            _state.value = _state.value.copy(
                statusText = "Previous armed window was interrupted (started at $lastArmedAt)",
            )
            persistLastArmedAt(0L)
        }
    }

    @Synchronized
    fun arm(
        nowMs: Long = System.currentTimeMillis(),
        deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        androidVersion: String = Build.VERSION.RELEASE.orEmpty(),
    ) {
        val capturedAt = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(nowMs))
        session.arm(nowMs, capturedAt, deviceModel, androidVersion)
        activeFile = null
        writeFrozen = false
        persistLastArmedAt(nowMs)
        _state.value = _state.value.copy(
            isArmed = true,
            statusText = "Armed for 60s — dial USSD now",
            frameCount = 0,
        )
    }

    @Synchronized
    fun disarm() {
        session.disarm()
        persistLastArmedAt(0L)
        _state.value = finishedState(prefix = "Disarmed")
    }

    @Synchronized
    fun isArmed(nowMs: Long = System.currentTimeMillis()): Boolean {
        val armed = session.isArmed(nowMs)
        if (!armed && _state.value.isArmed) {
            persistLastArmedAt(0L)
            _state.value = finishedState(prefix = "Window expired")
        }
        return armed
    }

    @Synchronized
    fun recordFrame(
        raw: RawNode,
        sourcePackage: String,
        windowClassName: String,
        outputDir: File,
        nowMs: Long = System.currentTimeMillis(),
    ): CaptureDump? {
        val result = session.onEvent(raw, sourcePackage, windowClassName, nowMs)
        val dump = result.dump
        if (result.outcome == EventOutcome.NOT_ARMED || dump == null) {
            isArmed(nowMs)
            return null
        }

        val frameCount = dump.effectiveFrames().size
        if (result.outcome == EventOutcome.REJECTED_FULL) {
            val target = activeFile
            if (!writeFrozen && target != null) {
                writeDumpAtomically(target, dump)
                writeFrozen = true
            }
            _state.value = CaptureUiState(
                isArmed = true,
                statusText = "Capture full ($frameCount frames) — dismiss and share now",
                lastCaptureFile = target,
                frameCount = frameCount,
            )
            return dump
        }

        val dir = File(outputDir, "captures").apply { mkdirs() }
        val target = activeFile ?: File(dir, "capture_$nowMs.json").also { activeFile = it }
        writeDumpAtomically(target, dump)

        val suffix = if (dump.truncated) " (truncated)" else ""
        _state.value = CaptureUiState(
            isArmed = true,
            statusText = "Capturing… $frameCount frame(s)$suffix",
            lastCaptureFile = target,
            frameCount = frameCount,
        )
        return dump
    }

    @Synchronized
    fun recordUserInput(
        rawInput: String,
        isPasswordEvent: Boolean,
        outputDir: File,
        nowMs: Long = System.currentTimeMillis(),
    ): CaptureDump? {
        val dump = session.recordUserInput(rawInput, isPasswordEvent, nowMs) ?: return null
        val target = activeFile ?: File(File(outputDir, "captures").apply { mkdirs() }, "capture_$nowMs.json")
            .also { activeFile = it }
        if (!writeFrozen) {
            writeDumpAtomically(target, dump)
        }
        return dump
    }

    private fun finishedState(prefix: String): CaptureUiState {
        val count = session.currentDump()?.effectiveFrames()?.size ?: 0
        val file = activeFile ?: _state.value.lastCaptureFile
        val status = when {
            writeFrozen && file != null -> "$prefix (capture full: $count frame(s)) — share ${file.name}"
            count > 0 && file != null -> "$prefix — saved $count frame(s) to ${file.name}"
            else -> prefix
        }
        return CaptureUiState(
            isArmed = false,
            statusText = status,
            lastCaptureFile = file,
            frameCount = count,
        )
    }

    private fun writeDumpAtomically(target: File, dump: CaptureDump) {
        val dir = target.parentFile ?: return
        val encoded = SnapshotJson.encode(dump)
        val tmp = File(dir, "${target.name}.tmp")
        tmp.writeText(encoded, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(encoded, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun persistLastArmedAt(timestampMs: Long) {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putLong(KEY_LAST_ARMED_AT, timestampMs)
            ?.apply()
    }
}
