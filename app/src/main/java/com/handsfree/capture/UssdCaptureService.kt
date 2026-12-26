package com.handsfree.capture

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.handsfree.exec.OemTelephonyPackages

class UssdCaptureService : AccessibilityService() {

    override fun onCreate() {
        super.onCreate()
        CaptureState.init(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !CaptureState.isArmed()) return

        val pkg = event.packageName?.toString().orEmpty()
        if (pkg !in OemTelephonyPackages.ALLOWED) {
            if (pkg.isNotBlank()) {
                Log.d(TAG, "Observed non-target package while armed: $pkg")
            }
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            if (event.isPassword || event.source?.isPassword == true) return
            val typed = event.text.joinToString("").trim()
            if (typed.isNotEmpty()) {
                CaptureState.recordUserInput(
                    rawInput = typed,
                    isPasswordEvent = false,
                    outputDir = filesDir,
                )
            }
            return
        }

        val root = rootInActiveWindow ?: return
        val raw = NodeTreeBuilder.fromAccessibilityNode(root)
        val dump = CaptureState.recordFrame(
            raw = raw,
            sourcePackage = pkg,
            windowClassName = event.className?.toString().orEmpty(),
            outputDir = filesDir,
        )
        if (dump != null) {
            Log.d(TAG, "Recorded frame (${dump.effectiveFrames().size} total, ${dump.nodeCount} nodes)")
        }
    }

    override fun onInterrupt() = Unit

    private companion object {
        const val TAG = "UssdCaptureService"
    }
}
