package com.handsfree.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class AtlasBundleSyncTest {

    @Test
    fun fetchesBundleParsesFlowsAndHonorsIfNoneMatch304() {
        val lastIfNoneMatch = AtomicReference<String?>(null)
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val bundleBody = """
            {
              "schemaVersion": 1,
              "networkMccMnc": "620-02",
              "bundleHash": "abc123",
              "flowCount": 1,
              "flows": [
                {
                  "id": "telecel-gh-cash-balance",
                  "version": 1,
                  "networkMccMnc": "620-02",
                  "name": "Telecel Cash Balance",
                  "entry": "*110#",
                  "category": "balance",
                  "variables": {},
                  "states": [
                    { "id": "root", "action": { "type": "selectOption", "synonyms": ["My Account"], "nextState": "pin" } },
                    { "id": "pin", "action": { "type": "stopForPin" } }
                  ]
                }
              ]
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val acceptThread = thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                socket.use { s ->
                    val reader = s.getInputStream().bufferedReader(Charsets.UTF_8)
                    val requestLine = reader.readLine().orEmpty()
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        val idx = line.indexOf(':')
                        if (idx > 0) {
                            headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                        }
                    }
                    val out = s.getOutputStream()
                    when {
                        requestLine.contains("/api/v1/bundles/620-02/latest") -> {
                            val ifNoneMatch = headers["if-none-match"]
                            lastIfNoneMatch.set(ifNoneMatch)
                            if (ifNoneMatch == "\"abc123\"") {
                                val resp = "HTTP/1.1 304 Not Modified\r\nETag: \"abc123\"\r\nConnection: close\r\n\r\n"
                                out.write(resp.toByteArray(Charsets.UTF_8))
                            } else {
                                val respHeaders = buildString {
                                    append("HTTP/1.1 200 OK\r\n")
                                    append("Content-Type: application/json\r\n")
                                    append("ETag: \"abc123\"\r\n")
                                    append("Content-Length: ${bundleBody.size}\r\n")
                                    append("Connection: close\r\n\r\n")
                                }
                                out.write(respHeaders.toByteArray(Charsets.UTF_8))
                                out.write(bundleBody)
                            }
                        }
                        requestLine.contains("/api/v1/bundles/620-01/latest") -> {
                            val resp = "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            out.write(resp.toByteArray(Charsets.UTF_8))
                        }
                        else -> {
                            val resp = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            out.write(resp.toByteArray(Charsets.UTF_8))
                        }
                    }
                    out.flush()
                }
            }
        }

        try {
            val client = AtlasBundleClient("http://127.0.0.1:${server.localPort}")
            val first = client.fetchLatestBundle("620-02")
            assertFalse(first.notModified)
            assertEquals("\"abc123\"", first.etag)
            assertEquals(1, first.flowsJson.size)
            assertTrue(first.flowsJson.first().contains("telecel-gh-cash-balance"))

            val second = client.fetchLatestBundle("620-02", cachedEtag = first.etag)
            assertTrue(second.notModified)
            assertEquals("\"abc123\"", lastIfNoneMatch.get())
            assertTrue(second.flowsJson.isEmpty())

            var threw = false
            try {
                client.fetchLatestBundle("620-01")
            } catch (_: IOException) {
                threw = true
            }
            assertTrue(threw)
        } finally {
            server.close()
            acceptThread.join(1_000)
        }
    }
}
