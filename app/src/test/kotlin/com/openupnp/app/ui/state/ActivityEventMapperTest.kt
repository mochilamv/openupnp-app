package com.openupnp.app.ui.state

import com.openupnp.core.model.LogSource
import com.openupnp.core.model.ServerLogEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ActivityEventMapperTest {
    @Test
    fun mapsSystemLifecycleEventsAndIgnoresInternalNoise() {
        val logs = listOf(
            ServerLogEntry(5L, 50_000L, LogSource.SYSTEM, "ERROR", "PortOccupied(requestedPort=8080, suggestedPort=8081)"),
            ServerLogEntry(4L, 40_000L, LogSource.SYSTEM, "STOP", "Server stopped cleanly"),
            ServerLogEntry(3L, 30_000L, LogSource.SSDP, "NOTIFY", "ssdp:alive (5 targets)"),
            ServerLogEntry(2L, 20_000L, LogSource.SYSTEM, "HTTP", "Listening on port 8080"),
            ServerLogEntry(1L, 10_000L, LogSource.SYSTEM, "START", "Online http://192.168.1.50:8080 (OpenUPnP)"),
        )

        val events = ActivityEventMapper.map(logs)
        assertEquals(3, events.size)
        assertEquals(ActivityEventKind.ERROR, events[0].kind)
        assertEquals(ActivityEventKind.STOPPED, events[1].kind)
        assertEquals(ActivityEventKind.STARTED, events[2].kind)
        assertTrue(events[2].description.contains("OpenUPnP"))
        assertTrue(events[2].description.contains("192.168.1.50:8080"))
    }

    @Test
    fun deduplicatesRepeatedClientDiscoveryWithinWindow() {
        val logs = listOf(
            // Newest-first list
            ServerLogEntry(4L, 100_000L, LogSource.SOAP, "Browse", "ObjectID=video (2/2) 192.168.1.20", 200),
            ServerLogEntry(3L, 95_000L, LogSource.HTTP, "GET", "/device.xml (192.168.1.20)", 200),
            ServerLogEntry(2L, 90_000L, LogSource.SSDP, "M-SEARCH", "ST=ssdp:all (192.168.1.20:54321)"),
            // Earlier event outside the 30s window should be preserved
            ServerLogEntry(1L, 50_000L, LogSource.HTTP, "GET", "/device.xml (192.168.1.20)", 200),
        )

        val events = ActivityEventMapper.map(logs)
        assertEquals(2, events.size)
        assertEquals(ActivityEventKind.CLIENT, events[0].kind)
        assertTrue(events[0].description.contains("192.168.1.20"))
        assertEquals(100_000L, events[0].timestampMs)
        assertEquals(50_000L, events[1].timestampMs)
    }

    @Test
    fun coalescesRapidRangeStreamingForSameFileAndClient() {
        val logs = listOf(
            ServerLogEntry(4L, 20_000L, LogSource.HTTP, "GET", "movie.mp4 [131072-196607] (192.168.1.20)", 206),
            ServerLogEntry(3L, 15_000L, LogSource.HTTP, "GET", "movie.mp4 [65536-131071] (192.168.1.20)", 206),
            ServerLogEntry(2L, 12_000L, LogSource.HTTP, "GET", "movie.mp4 [0-65535] (192.168.1.20)", 206),
            // Different file at same timestamp is NOT coalesced
            ServerLogEntry(1L, 12_000L, LogSource.HTTP, "GET", "photo.webp (192.168.1.20)", 200),
        )

        val events = ActivityEventMapper.map(logs)
        assertEquals(2, events.size)
        assertEquals(ActivityEventKind.STREAMING, events[0].kind)
        assertTrue(events[0].description.contains("movie.mp4"))
        assertEquals(ActivityEventKind.STREAMING, events[1].kind)
        assertTrue(events[1].description.contains("photo.webp"))
    }

    @Test
    fun preservesBracketedFilenameOn200OkResponses() {
        val logs = listOf(
            ServerLogEntry(1L, 10_000L, LogSource.HTTP, "GET", "clip [1-2] (192.168.1.20)", 200),
        )
        val events = ActivityEventMapper.map(logs)
        assertEquals(1, events.size)
        assertTrue(events[0].description.contains("clip [1-2]"))
    }
}
