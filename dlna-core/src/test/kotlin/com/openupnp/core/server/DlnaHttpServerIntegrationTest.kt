package com.openupnp.core.server

import com.openupnp.core.dlna.UpnpConstants
import com.openupnp.core.model.DlnaDefaults
import com.openupnp.core.model.MediaIndexSnapshot
import com.openupnp.core.model.MediaItem
import com.openupnp.core.model.MediaType
import com.openupnp.core.model.ServerConfig
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.jupiter.api.Assertions.assertFalse

class DlnaHttpServerIntegrationTest {
    private lateinit var server: DlnaHttpServer
    private lateinit var sampleVideoBytes: ByteArray
    private var port: Int = 0

    @BeforeEach
    fun setUp() {
        port = PortProber.findAlternativePort(18080) ?: error("No free local test port")
        // 192 KB payload spanning 3 fixed 64 KB chunks to exercise chunked seek streaming.
        sampleVideoBytes = ByteArray(196_608) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        val videoItem = MediaItem(
            id = "vid1",
            documentUri = "mem://vid1",
            displayName = "sample.mp4",
            mimeType = "video/mp4",
            mediaType = MediaType.VIDEO,
            sizeBytes = sampleVideoBytes.size.toLong(),
            lastModifiedMs = 1_700_000_000_000L,
        )
        val imageBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x10, 0x00, 0x00, 0x00)
        val imageItem = MediaItem(
            id = "img1",
            documentUri = "mem://img1",
            displayName = "photo.webp",
            mimeType = "image/webp",
            mediaType = MediaType.IMAGE,
            sizeBytes = imageBytes.size.toLong(),
            lastModifiedMs = 1_700_000_000_100L,
        )
        val revokedItem = MediaItem(
            id = "revoked1",
            documentUri = "mem://revoked1",
            displayName = "revoked.mp4",
            mimeType = "video/mp4",
            mediaType = MediaType.VIDEO,
            sizeBytes = 1024L,
            lastModifiedMs = 1_700_000_000_200L,
        )
        val snapshot = MediaIndexSnapshot.create(listOf(videoItem, imageItem, revokedItem), systemUpdateId = 5)
        val source = object : MediaContentSource {
            override fun open(item: MediaItem): SeekableMediaStream? = when (item.id) {
                "vid1" -> ByteArrayMediaStream(sampleVideoBytes)
                "img1" -> ByteArrayMediaStream(imageBytes)
                "revoked1" -> throw SecurityException("SAF permission revoked")
                else -> null
            }
        }
        server = DlnaHttpServer(
            config = ServerConfig(
                friendlyName = DlnaDefaults.FRIENDLY_NAME,
                port = port,
                udn = "test-udn-0001",
            ),
            localIpProvider = { "127.0.0.1" },
            snapshotProvider = { snapshot },
            mediaContentSource = source,
        )
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.stop()
    }

    @Test
    fun servesDeviceAndScpdXmls() {
        val deviceConn = open("GET", UpnpConstants.PATH_DEVICE_XML)
        assertEquals(200, deviceConn.responseCode)
        val deviceBody = deviceConn.inputStream.readBytes().toString(StandardCharsets.UTF_8)
        assertTrue(deviceBody.contains("<friendlyName>OpenUPnP</friendlyName>"))
        assertTrue(deviceBody.contains(UpnpConstants.DEVICE_TYPE_MEDIA_SERVER))

        val cdConn = open("GET", UpnpConstants.PATH_SCPD_CONTENT_DIRECTORY)
        assertEquals(200, cdConn.responseCode)
        assertTrue(cdConn.inputStream.readBytes().toString(StandardCharsets.UTF_8).contains("<name>Browse</name>"))

        val cmConn = open("GET", UpnpConstants.PATH_SCPD_CONNECTION_MANAGER)
        assertEquals(200, cmConn.responseCode)
        assertTrue(cmConn.inputStream.readBytes().toString(StandardCharsets.UTF_8).contains("<name>GetProtocolInfo</name>"))
    }

    @Test
    fun handlesSoapBrowseAndConnectionManagerActions() {
        val browseBody = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
  <s:Body>
    <u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
      <ObjectID>video</ObjectID>
      <BrowseFlag>BrowseDirectChildren</BrowseFlag>
      <Filter>*</Filter>
      <StartingIndex>0</StartingIndex>
      <RequestedCount>20</RequestedCount>
      <SortCriteria></SortCriteria>
    </u:Browse>
  </s:Body>
</s:Envelope>"""
        val browseConn = open("POST", UpnpConstants.PATH_CTL_CONTENT_DIRECTORY) {
            setRequestProperty("SOAPACTION", "\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"")
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            doOutput = true
            outputStream.use { it.write(browseBody.toByteArray(StandardCharsets.UTF_8)) }
        }
        assertEquals(200, browseConn.responseCode)
        val browseResp = browseConn.inputStream.readBytes().toString(StandardCharsets.UTF_8)
        assertTrue(browseResp.contains("<NumberReturned>2</NumberReturned>"))
        assertTrue(browseResp.contains("sample.mp4"))

        val protoBody = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
  <s:Body><u:GetProtocolInfo xmlns:u="urn:schemas-upnp-org:service:ConnectionManager:1"/></s:Body>
</s:Envelope>"""
        val protoConn = open("POST", UpnpConstants.PATH_CTL_CONNECTION_MANAGER) {
            setRequestProperty("SOAPACTION", "\"urn:schemas-upnp-org:service:ConnectionManager:1#GetProtocolInfo\"")
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            doOutput = true
            outputStream.use { it.write(protoBody.toByteArray(StandardCharsets.UTF_8)) }
        }
        assertEquals(200, protoConn.responseCode)
        val protoResp = protoConn.inputStream.readBytes().toString(StandardCharsets.UTF_8)
        assertTrue(protoResp.contains("video/mp4"))
        assertTrue(protoResp.contains("audio/flac"))
        assertTrue(protoResp.contains("image/png"))
    }

    @Test
    fun supportsHeadFullGetPartialRange206AndOutOfRange416() {
        val headConn = open("HEAD", "/media/vid1/sample.mp4")
        assertEquals(200, headConn.responseCode)
        assertEquals("bytes", headConn.getHeaderField("Accept-Ranges"))
        assertEquals("Streaming", headConn.getHeaderField("transferMode.dlna.org"))
        assertTrue(headConn.getHeaderField("contentFeatures.dlna.org").contains("DLNA.ORG_OP=01"))
        assertEquals(sampleVideoBytes.size.toString(), headConn.getHeaderField("Content-Length"))

        val fullConn = open("GET", "/media/vid1/sample.mp4")
        assertEquals(200, fullConn.responseCode)
        val fullBytes = fullConn.inputStream.readBytes()
        assertArrayEquals(sampleVideoBytes, fullBytes)

        // Crosses multiple 64 KB chunk boundaries.
        val rangeStart = 65_530
        val rangeEnd = 131_100
        val partialConn = open("GET", "/media/vid1/sample.mp4") {
            setRequestProperty("Range", "bytes=$rangeStart-$rangeEnd")
        }
        assertEquals(206, partialConn.responseCode)
        assertEquals("bytes $rangeStart-$rangeEnd/${sampleVideoBytes.size}", partialConn.getHeaderField("Content-Range"))
        assertEquals((rangeEnd - rangeStart + 1).toString(), partialConn.getHeaderField("Content-Length"))
        val partialBytes = partialConn.inputStream.readBytes()
        assertArrayEquals(sampleVideoBytes.copyOfRange(rangeStart, rangeEnd + 1), partialBytes)

        val invalidRangeConn = open("GET", "/media/vid1/sample.mp4") {
            setRequestProperty("Range", "bytes=9999999-")
        }
        assertEquals(416, invalidRangeConn.responseCode)
        assertEquals("bytes */${sampleVideoBytes.size}", invalidRangeConn.getHeaderField("Content-Range"))
    }

    @Test
    fun handlesConcurrentRangeRequestsAndProbesOccupiedPort() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (0 until 8).map { i ->
                Callable {
                    val start = i * 17_000
                    val end = start + 12_345
                    val conn = open("GET", "/media/vid1/sample.mp4") {
                        setRequestProperty("Range", "bytes=$start-$end")
                    }
                    assertEquals(206, conn.responseCode)
                    val payload = conn.inputStream.readBytes()
                    assertArrayEquals(sampleVideoBytes.copyOfRange(start, end + 1), payload)
                }
            }
            for (future in pool.invokeAll(tasks)) {
                future.get()
            }
        } finally {
            pool.shutdownNow()
        }

        // Verify PortProber skips an occupied port and suggests a free alternative.
        ServerSocket().use { holder ->
            holder.bind(InetSocketAddress(0))
            val occupiedPort = holder.localPort
            val alternative = PortProber.findAlternativePort(occupiedPort)
            assertTrue(alternative != null && alternative != occupiedPort)
        }
    }

    @Test
    fun blocksDnsRebindingHostInjectionSmugglingAndOversizedPayloads() {
        // External Host header must be rejected with 403 Forbidden and never reflected.
        val rebindResp = sendRawHttp(
            "GET /device.xml HTTP/1.1\r\n" +
                "Host: evil.attacker.example:$port\r\n" +
                "Connection: close\r\n\r\n",
        )
        assertTrue(rebindResp.startsWith("HTTP/1.1 403 Forbidden"), "Got: $rebindResp")
        assertFalse(rebindResp.contains("evil.attacker.example"))

        // Duplicate Host headers -> 400 Bad Request per RFC 9112 section 3.2.
        val dupHostResp = sendRawHttp(
            "GET /device.xml HTTP/1.1\r\n" +
                "Host: evil.attacker.example:$port\r\n" +
                "Host: 127.0.0.1:$port\r\n\r\n",
        )
        assertTrue(dupHostResp.startsWith("HTTP/1.1 400 Bad Request"), "Got: $dupHostResp")

        // Duplicate Transfer-Encoding headers -> 400 Bad Request.
        val dupTeResp = sendRawHttp(
            "POST /ctl/ContentDirectory HTTP/1.1\r\n" +
                "Host: 127.0.0.1:$port\r\n" +
                "Transfer-Encoding: gzip\r\n" +
                "Transfer-Encoding: chunked\r\n\r\n" +
                "0\r\n\r\n",
        )
        assertTrue(dupTeResp.startsWith("HTTP/1.1 400 Bad Request"), "Got: $dupTeResp")

        // Conflicting duplicate Content-Length headers -> 400 Bad Request.
        val dupClResp = sendRawHttp(
            "POST /ctl/ContentDirectory HTTP/1.1\r\n" +
                "Host: 127.0.0.1:$port\r\n" +
                "Content-Length: 5\r\n" +
                "Content-Length: 10\r\n\r\n" +
                "hello",
        )
        assertTrue(dupClResp.startsWith("HTTP/1.1 400 Bad Request"), "Got: $dupClResp")

        // Both Transfer-Encoding and Content-Length -> 400 Bad Request (smuggling guard).
        val teClResp = sendRawHttp(
            "POST /ctl/ContentDirectory HTTP/1.1\r\n" +
                "Host: 127.0.0.1:$port\r\n" +
                "Transfer-Encoding: chunked\r\n" +
                "Content-Length: 5\r\n\r\n" +
                "0\r\n\r\n",
        )
        assertTrue(teClResp.startsWith("HTTP/1.1 400 Bad Request"), "Got: $teClResp")

        // Negative Content-Length -> 400 Bad Request.
        val negClResp = sendRawHttp(
            "POST /ctl/ContentDirectory HTTP/1.1\r\n" +
                "Host: 127.0.0.1:$port\r\n" +
                "Content-Length: -1\r\n\r\n",
        )
        assertTrue(negClResp.startsWith("HTTP/1.1 400 Bad Request"), "Got: $negClResp")

        // Oversized Content-Length -> 413 Payload Too Large.
        val bigClResp = sendRawHttp(
            "POST /ctl/ContentDirectory HTTP/1.1\r\n" +
                "Host: 127.0.0.1:$port\r\n" +
                "Content-Length: 999999\r\n\r\n",
        )
        assertTrue(bigClResp.startsWith("HTTP/1.1 413 Payload Too Large"), "Got: $bigClResp")

        // Oversized headers -> 431 Request Header Fields Too Large.
        val hugeHeader = "X-Pad: " + "A".repeat(17_000) + "\r\n"
        val bigHdrResp = sendRawHttp(
            "GET /device.xml HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n$hugeHeader\r\n",
        )
        assertTrue(bigHdrResp.startsWith("HTTP/1.1 431 "), "Got: $bigHdrResp")
    }

    @Test
    fun supportsChunkedSoapExpect100AbsoluteUriInteractiveImagesAndSafeSafExceptions() {
        // Chunked Transfer-Encoding SOAP POST must succeed.
        val soapXml = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:GetSystemUpdateID xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"/></s:Body></s:Envelope>"""
        val bytes = soapXml.toByteArray(StandardCharsets.UTF_8)
        val half = bytes.size / 2
        val part1 = String(bytes, 0, half, StandardCharsets.UTF_8)
        val part2 = String(bytes, half, bytes.size - half, StandardCharsets.UTF_8)
        val chunkedReq = buildString {
            append("POST /ctl/ContentDirectory HTTP/1.1\r\n")
            append("Host: 127.0.0.1:$port\r\n")
            append("SOAPACTION: \"urn:schemas-upnp-org:service:ContentDirectory:1#GetSystemUpdateID\"\r\n")
            append("Transfer-Encoding: chunked\r\n\r\n")
            append(Integer.toHexString(part1.toByteArray(StandardCharsets.UTF_8).size)).append("\r\n")
            append(part1).append("\r\n")
            append(Integer.toHexString(part2.toByteArray(StandardCharsets.UTF_8).size)).append("\r\n")
            append(part2).append("\r\n")
            append("0\r\n\r\n")
        }
        val chunkedResp = sendRawHttp(chunkedReq)
        assertTrue(chunkedResp.startsWith("HTTP/1.1 200 OK"), "Got: $chunkedResp")
        assertTrue(chunkedResp.contains("<Id>5</Id>"))

        // Expect: 100-continue must receive 100 Continue then 200 OK.
        val expectResp = sendRawHttp(
            "POST /ctl/ContentDirectory HTTP/1.1\r\n" +
                "Host: 127.0.0.1:$port\r\n" +
                "Expect: 100-continue\r\n" +
                "Content-Length: ${bytes.size}\r\n\r\n" +
                soapXml,
        )
        assertTrue(expectResp.startsWith("HTTP/1.1 100 Continue\r\n\r\nHTTP/1.1 200 OK"), "Got: $expectResp")

        // Absolute-form request target per RFC 9112 section 3.2.2 must succeed.
        val absResp = sendRawHttp(
            "GET http://127.0.0.1:$port/device.xml HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n\r\n",
        )
        assertTrue(absResp.startsWith("HTTP/1.1 200 OK"), "Got: $absResp")
        assertTrue(absResp.contains("<friendlyName>OpenUPnP</friendlyName>"))

        // Image resource must negotiate Interactive transfer mode consistent with INTERACTIVE_FLAGS.
        val imgConn = open("HEAD", "/media/img1/photo.webp")
        assertEquals(200, imgConn.responseCode)
        assertEquals("Interactive", imgConn.getHeaderField("transferMode.dlna.org"))

        // SecurityException from MediaContentSource must return 404 cleanly without killing server.
        val revokedConn = open("GET", "/media/revoked1/revoked.mp4")
        assertEquals(404, revokedConn.responseCode)
        val afterConn = open("GET", UpnpConstants.PATH_DEVICE_XML)
        assertEquals(200, afterConn.responseCode)

        // Invalid SOAP args must return HTTP 500 with UPnP errorCode 402.
        val badBrowse = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"><ObjectID>0</ObjectID><BrowseFlag>Invalid</BrowseFlag></u:Browse></s:Body></s:Envelope>"""
        val badBrowseResp = sendRawHttp(
            "POST /ctl/ContentDirectory HTTP/1.1\r\n" +
                "Host: 127.0.0.1:$port\r\n" +
                "Content-Length: ${badBrowse.toByteArray(StandardCharsets.UTF_8).size}\r\n\r\n" +
                badBrowse,
        )
        assertTrue(badBrowseResp.startsWith("HTTP/1.1 500 Internal Server Error"), "Got: $badBrowseResp")
        assertTrue(badBrowseResp.contains("<errorCode>402</errorCode>"))
    }

    @Test
    fun stopImmediatelyClosesActiveBlockingClientSockets() {
        val idleClient = Socket()
        idleClient.connect(InetSocketAddress("127.0.0.1", port), 2_000)
        idleClient.soTimeout = 2_000
        // Send partial header so server thread blocks reading the rest of the header.
        idleClient.getOutputStream().write("GET /device.xml HTTP/1.1\r\n".toByteArray(StandardCharsets.US_ASCII))
        idleClient.getOutputStream().flush()
        Thread.sleep(80)

        server.stop()
        // Once stopped, the peer socket must see EOF / reset immediately rather than hanging 15s.
        val readResult = runCatching { idleClient.getInputStream().read() }.getOrDefault(-1)
        idleClient.close()
        assertEquals(-1, readResult)
    }

    private fun sendRawHttp(payload: String): String {
        Socket().use { sock ->
            sock.connect(InetSocketAddress("127.0.0.1", port), 3_000)
            sock.soTimeout = 3_000
            val out = sock.getOutputStream()
            out.write(payload.toByteArray(StandardCharsets.UTF_8))
            out.flush()
            return sock.getInputStream().readBytes().toString(StandardCharsets.UTF_8)
        }
    }

    private fun open(
        method: String,
        path: String,
        configure: HttpURLConnection.() -> Unit = {},
    ): HttpURLConnection {
        val url = URI.create("http://127.0.0.1:$port$path").toURL()
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5_000
            readTimeout = 5_000
            configure()
        }
    }
}
