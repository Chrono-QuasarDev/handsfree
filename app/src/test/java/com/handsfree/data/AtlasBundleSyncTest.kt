package com.handsfree.data

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress

class AtlasBundleSyncTest {

    @Test
    fun fetchesBundleParsesFlowsAndHonorsIfNoneMatch304() {
        var lastIfNoneMatch: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/v1/bundles/620-02/latest") { ex ->
            lastIfNoneMatch = ex.requestHeaders.getFirst("If-None-Match")
            if (lastIfNoneMatch == "\"abc123\"") {
                ex.responseHeaders.add("ETag", "\"abc123\"")
                ex.sendResponseHeaders(304, -1)
                ex.close()
                return@createContext
            }
            val body = """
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
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.responseHeaders.add("ETag", "\"abc123\"")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/api/v1/bundles/620-01/latest") { ex ->
            ex.sendResponseHeaders(500, -1)
            ex.close()
        }
        server.start()
        try {
            val client = AtlasBundleClient("http://127.0.0.1:${server.address.port}")
            val first = client.fetchLatestBundle("620-02")
            assertFalse(first.notModified)
            assertEquals("\"abc123\"", first.etag)
            assertEquals(1, first.flowsJson.size)
            assertTrue(first.flowsJson.first().contains("telecel-gh-cash-balance"))

            val second = client.fetchLatestBundle("620-02", cachedEtag = first.etag)
            assertTrue(second.notModified)
            assertEquals("\"abc123\"", lastIfNoneMatch)
            assertTrue(second.flowsJson.isEmpty())

            var threw = false
            try {
                client.fetchLatestBundle("620-01")
            } catch (_: IOException) {
                threw = true
            }
            assertTrue(threw)
        } finally {
            server.stop(0)
        }
    }
}
