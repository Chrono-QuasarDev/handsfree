package com.handsfree.capture

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter

class UssdCaptureService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !CaptureState.isArmed()) return

        val pkg = event.packageName?.toString().orEmpty()
        if (pkg !in ALLOWED_PACKAGES) {
            if (pkg.isNotBlank()) {
                Log.d(TAG, "Observed non-target package while armed: $pkg")
            }
            return
        }

        val root = rootInActiveWindow ?: return
        val raw = NodeTreeBuilder.fromAccessibilityNode(root)
        val built = NodeTreeBuilder.build(raw)
        val now = Instant.now()
        val dump = CaptureDump(
            capturedAt = DateTimeFormatter.ISO_INSTANT.format(now),
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            sourcePackage = pkg,
            windowClassName = event.className?.toString().orEmpty(),
            nodeCount = built.nodeCount,
            truncated = built.truncated,
            root = built.root,
        )

        val dir = File(filesDir, "captures").apply { mkdirs() }
        val file = File(dir, "capture_${now.toEpochMilli()}.json")
        file.writeText(SnapshotJson.encode(dump), Charsets.UTF_8)
        CaptureState.markCaptured(file, built.nodeCount, built.truncated)
        Log.d(TAG, "Saved capture: ${file.name} (${built.nodeCount} nodes)")
    }

    override fun onInterrupt() = Unit

    private companion object {
        const val TAG = "UssdCaptureService"
        val ALLOWED_PACKAGES = setOf("com.android.phone", "com.android.telephony")
    }
}
