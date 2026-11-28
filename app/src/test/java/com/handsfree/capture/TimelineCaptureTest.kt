package com.handsfree.capture

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineCaptureTest {

    private fun rawNode(
        text: String? = null,
        hintText: String? = null,
        isPassword: Boolean = false,
        children: List<RawNode> = emptyList(),
    ) = RawNode(
        className = "android.widget.FrameLayout",
        text = text,
        contentDescription = null,
        hintText = hintText,
        isPassword = isPassword,
        isEditable = isPassword,
        isClickable = false,
        children = children,
    )

    private fun spinnerNode() = rawNode(
        children = listOf(rawNode(text = "USSD code running\u2026"))
    )

    private fun menuNode(title: String) = rawNode(
        children = listOf(rawNode(text = title))
    )

    @Test
    fun `armed window stays armed after first event and records spinner then menu in order`() {
        val dir = Files.createTempDirectory("s1_1_test").toFile()
        try {
            CaptureState.arm(nowMs = 1_000L, deviceModel = "samsung SM-A175F", androidVersion = "17")
            val first = CaptureState.recordFrame(
                raw = spinnerNode(),
                sourcePackage = "com.android.phone",
                windowClassName = "android.widget.FrameLayout",
                outputDir = dir,
                nowMs = 1_100L,
            )
            assertNotNull(first)
            assertTrue(CaptureState.isArmed(nowMs = 1_500L))

            val second = CaptureState.recordFrame(
                raw = menuNode("1. Data Balance"),
                sourcePackage = "com.android.phone",
                windowClassName = "android.app.AlertDialog",
                outputDir = dir,
                nowMs = 1_512L,
            )
            assertNotNull(second)
            val frames = second!!.effectiveFrames()
            assertEquals(2, frames.size)
            assertEquals(100L, frames[0].elapsedMs)
            assertEquals(512L, frames[1].elapsedMs)
            assertTrue(frames[1].elapsedMs > frames[0].elapsedMs)
            assertEquals("USSD code running\u2026", frames[0].root.children[0].text)
            assertEquals("1. Data Balance", frames[1].root.children[0].text)
        } finally {
            CaptureState.disarm()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `window with 5 distinct events collects all 5 frames`() {
        val session = CaptureSession()
        session.arm(nowMs = 10_000L, capturedAt = "2026-11-28T15:00:00Z", deviceModel = "Pixel", androidVersion = "15")
        var dump: CaptureDump? = null
        repeat(5) { idx ->
            dump = session.onEvent(menuNode("Screen $idx"), "com.android.phone", "AlertDialog", 10_000L + idx * 200L)
        }
        assertEquals(5, dump!!.effectiveFrames().size)
        assertTrue(session.isArmed(11_000L))
    }

    @Test
    fun `window expiring after 1 frame leaves valid 1-frame json on disk`() {
        val dir = Files.createTempDirectory("s1_1_single").toFile()
        try {
            CaptureState.arm(nowMs = 1_000L, deviceModel = "samsung SM-A175F", androidVersion = "17")
            CaptureState.recordFrame(spinnerNode(), "com.android.phone", "FrameLayout", dir, nowMs = 1_050L)
            assertFalse(CaptureState.isArmed(nowMs = 62_000L))

            val savedFile = CaptureState.state.value.lastCaptureFile
            assertNotNull(savedFile)
            val decoded = SnapshotJson.decode(savedFile!!.readText())
            assertEquals(1, decoded.effectiveFrames().size)
            assertFalse(decoded.truncated)
        } finally {
            CaptureState.disarm()
            dir.deleteRecursively()
        }
    }

    @Test
    fun `consecutive identical frames are coalesced with accurate repeat count`() {
        val session = CaptureSession()
        session.arm(nowMs = 0L, capturedAt = "2026-11-28T15:00:00Z", deviceModel = "Pixel", androidVersion = "15")
        session.onEvent(spinnerNode(), "com.android.phone", "FrameLayout", 100L)
        session.onEvent(spinnerNode(), "com.android.phone", "FrameLayout", 250L)
        val dump = session.onEvent(spinnerNode(), "com.android.phone", "FrameLayout", 400L)!!

        val frames = dump.effectiveFrames()
        assertEquals(1, frames.size)
        assertEquals(3, frames[0].repeat)
        assertEquals(100L, frames[0].elapsedMs)
        assertEquals(400L, frames[0].lastElapsedMs)
    }

    @Test
    fun `frame cap and byte cap both set truncated and produce valid json`() {
        val frameCapSession = CaptureSession(maxFrames = 200)
        frameCapSession.arm(0L, "2026-11-28T15:00:00Z", "Pixel", "15")
        var frameCapDump: CaptureDump? = null
        repeat(205) { i ->
            frameCapDump = frameCapSession.onEvent(menuNode("Menu $i"), "com.android.phone", "Dialog", i * 10L)
        }
        assertEquals(200, frameCapDump!!.effectiveFrames().size)
        assertTrue(frameCapDump!!.truncated)
        assertNotNull(SnapshotJson.decode(SnapshotJson.encode(frameCapDump!!)))

        val byteCapSession = CaptureSession(maxFrames = 200, maxBytes = 1024)
        byteCapSession.arm(0L, "2026-11-28T15:00:00Z", "Pixel", "15")
        var byteCapDump: CaptureDump? = null
        repeat(20) { i ->
            byteCapDump = byteCapSession.onEvent(menuNode("Option $i " + "x".repeat(120)), "com.android.phone", "Dialog", i * 10L)
        }
        assertTrue(byteCapDump!!.truncated)
        val encoded = SnapshotJson.encode(byteCapDump!!, maxBytes = 1024)
        assertTrue(encoded.toByteArray(Charsets.UTF_8).size <= 1024)
        assertNotNull(SnapshotJson.decode(encoded))
    }

    @Test
    fun `password redaction holds per frame`() {
        val session = CaptureSession()
        session.arm(0L, "2026-11-28T15:00:00Z", "Pixel", "15")
        session.onEvent(menuNode("1. Send Money"), "com.android.phone", "Dialog", 100L)
        session.onEvent(
            rawNode(children = listOf(rawNode(text = "1234", hintText = "Enter PIN", isPassword = true))),
            "com.android.phone",
            "Dialog",
            200L,
        )
        val dump = session.onEvent(menuNode("Done"), "com.android.phone", "Dialog", 300L)!!

        val frames = dump.effectiveFrames()
        assertEquals(3, frames.size)
        assertNull(frames[1].root.children[0].text)
        assertEquals("Enter PIN", frames[1].root.children[0].hintText)
        assertEquals("1. Send Money", frames[0].root.children[0].text)
        assertEquals("Done", frames[2].root.children[0].text)
    }

    @Test
    fun `real legacy single-frame capture loads and round-trips as one frame`() {
        val raw = checkNotNull(
            this::class.java.getResource("/captures/mtn-ussd-running-spinner-SM-A175F-2026-11-28.json")
        ).readText()
        val decoded = SnapshotJson.decode(raw)
        assertEquals("samsung SM-A175F", decoded.deviceModel)
        assertEquals(1, decoded.effectiveFrames().size)
        assertEquals("USSD code running\u2026", decoded.effectiveFrames()[0].root.children[1].text)

        val roundTripped = SnapshotJson.decode(SnapshotJson.encode(decoded))
        assertEquals(decoded, roundTripped)
    }
}
