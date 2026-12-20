package com.openupnp.core.dlna

import com.openupnp.core.model.MediaIndexSnapshot
import com.openupnp.core.model.MediaItem
import com.openupnp.core.model.MediaType
import com.openupnp.core.model.PortValidationResult
import com.openupnp.core.model.PortValidator
import com.openupnp.core.model.ServerConfig
import com.openupnp.core.server.SsdpMSearchRequest
import com.openupnp.core.server.SsdpProtocol
import com.openupnp.core.server.SsdpRateLimiter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.InetAddress
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random

class UpnpAndSoapProtocolTest {
    @Test
    fun resolvesAllRequiredMediaMimeTypesAndProfiles() {
        val expected = mapOf(
            "movie.mp4" to ("video/mp4" to MediaType.VIDEO),
            "episode.MKV" to ("video/x-matroska" to MediaType.VIDEO),
            "clip.avi" to ("video/x-msvideo" to MediaType.VIDEO),
            "track.mp3" to ("audio/mpeg" to MediaType.AUDIO),
            "lossless.flac" to ("audio/flac" to MediaType.AUDIO),
            "voice.aac" to ("audio/aac" to MediaType.AUDIO),
            "photo.jpg" to ("image/jpeg" to MediaType.IMAGE),
            "photo2.jpeg" to ("image/jpeg" to MediaType.IMAGE),
            "graphic.png" to ("image/png" to MediaType.IMAGE),
            "sticker.webp" to ("image/webp" to MediaType.IMAGE),
            "iphone.heic" to ("image/heic" to MediaType.IMAGE),
            "modern.heif" to ("image/heif" to MediaType.IMAGE),
            "web.avif" to ("image/avif" to MediaType.IMAGE),
            "scan.tiff" to ("image/tiff" to MediaType.IMAGE),
            "scan2.tif" to ("image/tiff" to MediaType.IMAGE),
            "favicon.ico" to ("image/x-icon" to MediaType.IMAGE),
            "vector.svg" to ("image/svg+xml" to MediaType.IMAGE),
            "voice.opus" to ("audio/opus" to MediaType.AUDIO),
            "podcast.m4a" to ("audio/mp4" to MediaType.AUDIO),
            "camera.mov" to ("video/quicktime" to MediaType.VIDEO),
        )
        for ((name, pair) in expected) {
            val spec = MimeAndDlnaProfile.resolve(name, "application/octet-stream")
            assertNotNull(spec, "Expected supported media spec for $name")
            assertEquals(pair.first, spec!!.mimeType)
            assertEquals(pair.second, spec.mediaType)
            assertTrue(spec.contentFeatures.contains("DLNA.ORG_OP=01"))
        }

        // Generic MIME fallbacks for unlisted image/*, video/*, and audio/* formats.
        val rawImage = MimeAndDlnaProfile.resolve("shot.dng", "image/x-adobe-dng")
        assertNotNull(rawImage)
        assertEquals("image/x-adobe-dng", rawImage!!.mimeType)
        assertEquals(MediaType.IMAGE, rawImage.mediaType)

        val fallbackByMime = MimeAndDlnaProfile.resolveByMime("image/x-custom-photo")
        assertEquals(MediaType.IMAGE, fallbackByMime.mediaType)
        assertEquals("image/x-custom-photo", fallbackByMime.mimeType)

        val customAudio = MimeAndDlnaProfile.resolve("track.ape", "audio/x-ape")
        assertNotNull(customAudio)
        assertEquals(MediaType.AUDIO, customAudio!!.mediaType)

        // TypeScript source files (.ts) reported as text/* must not be treated as MPEG-TS video.
        assertNull(MimeAndDlnaProfile.resolve("index.ts", "text/plain"))
        val mpegTs = MimeAndDlnaProfile.resolve("broadcast.ts", "video/mp2t")
        assertNotNull(mpegTs)
        assertEquals(MediaType.VIDEO, mpegTs!!.mediaType)

        // Reject malformed MIME strings containing control characters.
        assertNull(MimeAndDlnaProfile.resolve("bad.bin", "image/png\r\nX-Injected: 1"))

        assertNull(MimeAndDlnaProfile.resolve("notes.txt", "text/plain"))
        assertNull(MimeAndDlnaProfile.resolve("archive.zip", "application/zip"))
    }

    @Test
    fun buildsValidDeviceScpdAndDidlLiteXml() {
        val config = ServerConfig(
            friendlyName = "OpenUPnP & <TV>",
            port = 8080,
            udn = "12345678-1234-1234-1234-1234567890ab",
        )
        val deviceXml = UpnpXmlBuilder.buildDeviceDescription(config, "http://192.168.1.50:8080")
        assertXmlWellFormed(deviceXml)
        assertTrue(deviceXml.contains("DMS-1.50"))
        assertTrue(deviceXml.contains("OpenUPnP &amp; &lt;TV&gt;"))

        assertXmlWellFormed(UpnpXmlBuilder.buildContentDirectoryScpd())
        assertXmlWellFormed(UpnpXmlBuilder.buildConnectionManagerScpd())

        val snapshot = MediaIndexSnapshot.create(
            items = listOf(
                MediaItem(
                    id = "m1",
                    documentUri = "content://doc/1",
                    displayName = "Film & Trailer.mp4",
                    mimeType = "video/mp4",
                    mediaType = MediaType.VIDEO,
                    sizeBytes = 123456L,
                    lastModifiedMs = 1L,
                ),
                MediaItem(
                    id = "m2",
                    documentUri = "content://doc/2",
                    displayName = "Song.flac",
                    mimeType = "audio/flac",
                    mediaType = MediaType.AUDIO,
                    sizeBytes = 65432L,
                    lastModifiedMs = 2L,
                ),
            ),
            systemUpdateId = 3,
        )

        // Snapshot has 1 video and 1 audio (0 images): only all, video, and audio are exposed.
        val rootChildren = UpnpXmlBuilder.buildBrowseOutput(
            objectId = "0",
            browseFlag = BrowseFlag.BROWSE_DIRECT_CHILDREN,
            startingIndex = 0,
            requestedCount = 10,
            snapshot = snapshot,
            baseUrl = "http://192.168.1.50:8080",
        )
        assertNotNull(rootChildren)
        assertEquals(3, rootChildren!!.numberReturned)
        assertEquals(3, rootChildren.totalMatches)
        assertXmlWellFormed(rootChildren.didlLiteXml)
        assertTrue(rootChildren.didlLiteXml.contains("""id="all""""))
        assertTrue(rootChildren.didlLiteXml.contains("""id="video""""))
        assertTrue(rootChildren.didlLiteXml.contains("""id="audio""""))
        assertTrue(!rootChildren.didlLiteXml.contains("""id="image""""))

        val rootMeta = UpnpXmlBuilder.buildBrowseOutput(
            objectId = "0",
            browseFlag = BrowseFlag.BROWSE_METADATA,
            startingIndex = 0,
            requestedCount = 0,
            snapshot = snapshot,
            baseUrl = "http://192.168.1.50:8080",
        )
        assertNotNull(rootMeta)
        assertTrue(rootMeta!!.didlLiteXml.contains("""childCount="3""""))

        // Direct browse on an empty category returns 0 items without error.
        val emptyImageChildren = UpnpXmlBuilder.buildBrowseOutput(
            objectId = "image",
            browseFlag = BrowseFlag.BROWSE_DIRECT_CHILDREN,
            startingIndex = 0,
            requestedCount = 10,
            snapshot = snapshot,
            baseUrl = "http://192.168.1.50:8080",
        )
        assertNotNull(emptyImageChildren)
        assertEquals(0, emptyImageChildren!!.numberReturned)
        assertEquals(0, emptyImageChildren.totalMatches)
        assertXmlWellFormed(emptyImageChildren.didlLiteXml)

        // Images-only snapshot exposes only "all" and "image".
        val imagesOnlySnapshot = MediaIndexSnapshot.create(
            items = listOf(
                MediaItem(
                    id = "img1",
                    documentUri = "content://doc/img1",
                    displayName = "pic.webp",
                    mimeType = "image/webp",
                    mediaType = MediaType.IMAGE,
                    sizeBytes = 4096L,
                    lastModifiedMs = 3L,
                ),
            ),
            systemUpdateId = 4,
        )
        val imagesRoot = UpnpXmlBuilder.buildBrowseOutput(
            objectId = "0",
            browseFlag = BrowseFlag.BROWSE_DIRECT_CHILDREN,
            startingIndex = 0,
            requestedCount = 10,
            snapshot = imagesOnlySnapshot,
            baseUrl = "http://192.168.1.50:8080",
        )
        assertNotNull(imagesRoot)
        assertEquals(2, imagesRoot!!.numberReturned)
        assertEquals(2, imagesRoot.totalMatches)
        assertTrue(imagesRoot.didlLiteXml.contains("""id="all""""))
        assertTrue(imagesRoot.didlLiteXml.contains("""id="image""""))
        assertTrue(!imagesRoot.didlLiteXml.contains("""id="video""""))
        assertTrue(!imagesRoot.didlLiteXml.contains("""id="audio""""))

        // Empty snapshot exposes 0 root containers and 0 items on direct category browse.
        val emptySnapshot = MediaIndexSnapshot.create(emptyList(), systemUpdateId = 5)
        val emptyRoot = UpnpXmlBuilder.buildBrowseOutput(
            objectId = "0",
            browseFlag = BrowseFlag.BROWSE_DIRECT_CHILDREN,
            startingIndex = 0,
            requestedCount = 10,
            snapshot = emptySnapshot,
            baseUrl = "http://192.168.1.50:8080",
        )
        assertNotNull(emptyRoot)
        assertEquals(0, emptyRoot!!.numberReturned)
        assertEquals(0, emptyRoot.totalMatches)
        assertXmlWellFormed(emptyRoot.didlLiteXml)

        val videoChildren = UpnpXmlBuilder.buildBrowseOutput(
            objectId = "video",
            browseFlag = BrowseFlag.BROWSE_DIRECT_CHILDREN,
            startingIndex = 0,
            requestedCount = 10,
            snapshot = snapshot,
            baseUrl = "http://192.168.1.50:8080",
        )
        assertNotNull(videoChildren)
        assertEquals(1, videoChildren!!.numberReturned)
        assertXmlWellFormed(videoChildren.didlLiteXml)
        assertTrue(videoChildren.didlLiteXml.contains("http://192.168.1.50:8080/media/m1/"))
    }

    @Test
    fun parsesSoapBrowseAndBlocksXxe() {
        val soapBrowse = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
  <s:Body>
    <u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
      <ObjectID>video</ObjectID>
      <BrowseFlag>BrowseDirectChildren</BrowseFlag>
      <Filter>*</Filter>
      <StartingIndex>2</StartingIndex>
      <RequestedCount>15</RequestedCount>
      <SortCriteria></SortCriteria>
    </u:Browse>
  </s:Body>
</s:Envelope>"""

        val parsed = SoapRequestParser.parse(
            "\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"",
            soapBrowse,
        )
        assertEquals(
            SoapActionRequest.Browse(
                objectId = "video",
                browseFlag = BrowseFlag.BROWSE_DIRECT_CHILDREN,
                filter = "*",
                startingIndex = 2,
                requestedCount = 15,
                sortCriteria = "",
            ),
            parsed,
        )

        val xxePayload = """<?xml version="1.0"?>
<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:Browse><ObjectID>&xxe;</ObjectID></u:Browse></s:Body></s:Envelope>"""
        val rejected = SoapRequestParser.parse(
            "\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"",
            xxePayload,
        )
        assertTrue(rejected is SoapActionRequest.Unknown)
    }

    @Test
    fun parsesSsdpMSearchAndFormatsResponses() {
        val packet = buildString {
            append("M-SEARCH * HTTP/1.1\r\n")
            append("HOST: 239.255.255.250:1900\r\n")
            append("MAN: \"ssdp:discover\"\r\n")
            append("MX: 3\r\n")
            append("ST: ssdp:all\r\n\r\n")
        }
        val parsed = SsdpProtocol.parseMSearch(packet)
        assertEquals(SsdpMSearchRequest("ssdp:all", 3), parsed)

        val udn = "abcd-1234"
        val allMatches = SsdpProtocol.matchingTargets("ssdp:all", udn)
        assertEquals(5, allMatches.size)

        val response = SsdpProtocol.buildSearchResponse(
            target = allMatches.first(),
            locationUrl = "http://192.168.1.10:8080/device.xml",
            bootId = 100,
        )
        assertTrue(response.startsWith("HTTP/1.1 200 OK\r\n"))
        assertTrue(response.contains("LOCATION: http://192.168.1.10:8080/device.xml\r\n"))
        assertTrue(response.endsWith("\r\n\r\n"))

        val alive = SsdpProtocol.buildNotifyAlive(allMatches.first(), "http://192.168.1.10:8080/device.xml", 100)
        assertTrue(alive.contains("NTS: ssdp:alive\r\n"))

        val byebye = SsdpProtocol.buildNotifyByebye(allMatches.first(), 100)
        assertTrue(byebye.contains("NTS: ssdp:byebye\r\n"))
    }

    @Test
    fun formatsSafPathsAndValidatesPorts() {
        val labels = StorageVolumeLabels("Internal", "SD", "Downloads")
        assertEquals(
            "Internal/Movies/TV",
            SafPathFormatter.formatTreeUri(
                "content://com.android.externalstorage.documents/tree/primary%3AMovies%2FTV",
                labels,
            ),
        )
        assertEquals(
            "SD (1A2B-3C4D)/Videos",
            SafPathFormatter.formatTreeUri(
                "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3AVideos",
                labels,
            ),
        )

        assertEquals(PortValidationResult.Valid(8080), PortValidator.validate("8080"))
        assertEquals(PortValidationResult.Valid(1024), PortValidator.validate("1024"))
        assertEquals(PortValidationResult.Valid(65535), PortValidator.validate("65535"))
        assertTrue(PortValidator.validate("1023") is PortValidationResult.OutOfRange)
        assertTrue(PortValidator.validate("65536") is PortValidationResult.OutOfRange)
        assertTrue(PortValidator.validate("abc") is PortValidationResult.NotANumber)
        assertTrue(PortValidator.validate("   ") is PortValidationResult.Empty)
    }

    @Test
    fun xmlEscaperStripsLoneSurrogatesAndPreservesValidEmojiPairs() {
        val validEmoji = "\uD83D\uDE00"
        val withLoneHigh = "a\uD800b"
        val withLoneLow = "c\uDC00d"
        val mixed = "x\uD800$validEmoji\uDC00y"

        assertEquals("ab", XmlEscaper.escape(withLoneHigh))
        assertEquals("cd", XmlEscaper.escape(withLoneLow))
        assertEquals("x${validEmoji}y", XmlEscaper.escape(mixed))
        assertXmlWellFormed("<t>${XmlEscaper.escape(mixed)}</t>")

        val rng = Random(1337)
        repeat(200) {
            val chars = CharArray(16) { rng.nextInt(0, 0x10000).toChar() }
            val escaped = XmlEscaper.escape(String(chars))
            assertXmlWellFormed("<item>$escaped</item>")
        }
    }

    @Test
    fun soapParserRejectsEnvelopeMismatchInvalidArgsAndOverflowWrap() {
        // Non-envelope XML with forged SOAPACTION header must not execute Browse.
        val notEnvelope = "<foo><ObjectID>0</ObjectID></foo>"
        assertTrue(
            SoapRequestParser.parse("\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"", notEnvelope)
                is SoapActionRequest.Unknown,
        )

        // Header action mismatching body element must be rejected.
        val mismatched = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:GetProtocolInfo xmlns:u="urn:x"/></s:Body></s:Envelope>"""
        assertTrue(
            SoapRequestParser.parse("\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"", mismatched)
                is SoapActionRequest.Unknown,
        )

        // Invalid BrowseFlag and negative pagination indices produce InvalidArgs (UPnP 402).
        val badFlag = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:Browse xmlns:u="urn:x"><ObjectID>0</ObjectID><BrowseFlag>BogusFlag</BrowseFlag></u:Browse></s:Body></s:Envelope>"""
        assertTrue(SoapRequestParser.parse(null, badFlag) is SoapActionRequest.InvalidArgs)

        val negativeCount = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:Browse xmlns:u="urn:x"><ObjectID>0</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><StartingIndex>0</StartingIndex><RequestedCount>-1</RequestedCount></u:Browse></s:Body></s:Envelope>"""
        assertTrue(SoapRequestParser.parse(null, negativeCount) is SoapActionRequest.InvalidArgs)

        // Huge StartingIndex (> Int.MAX_VALUE) must saturate to Int.MAX_VALUE instead of wrapping to 0.
        val hugeStart = """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:Browse xmlns:u="urn:x"><ObjectID>0</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><StartingIndex>5000000000</StartingIndex><RequestedCount>10</RequestedCount></u:Browse></s:Body></s:Envelope>"""
        val parsedHuge = SoapRequestParser.parse(null, hugeStart) as SoapActionRequest.Browse
        assertEquals(Int.MAX_VALUE, parsedHuge.startingIndex)
    }

    @Test
    fun browseSupportsDeclaredSortCriteria() {
        val snapshot = MediaIndexSnapshot.create(
            items = listOf(
                MediaItem("1", "u://1", "alpha.mp4", "video/mp4", MediaType.VIDEO, 10L, 1L),
                MediaItem("2", "u://2", "zeta.mp3", "audio/mpeg", MediaType.AUDIO, 10L, 2L),
                MediaItem("3", "u://3", "mid.jpg", "image/jpeg", MediaType.IMAGE, 10L, 3L),
            ),
            systemUpdateId = 1,
        )
        val descTitle = UpnpXmlBuilder.buildBrowseOutput(
            objectId = "all",
            browseFlag = BrowseFlag.BROWSE_DIRECT_CHILDREN,
            startingIndex = 0,
            requestedCount = 10,
            snapshot = snapshot,
            baseUrl = "http://127.0.0.1:8080",
            sortCriteria = "-dc:title",
        )!!
        val idxZeta = descTitle.didlLiteXml.indexOf("zeta.mp3")
        val idxMid = descTitle.didlLiteXml.indexOf("mid.jpg")
        val idxAlpha = descTitle.didlLiteXml.indexOf("alpha.mp4")
        assertTrue(idxZeta in 0 until idxMid && idxMid < idxAlpha)
    }

    @Test
    fun ssdpSecurityGuardsAndRateLimiterWork() {
        // Non-star M-SEARCH target must be rejected.
        val badTarget = "M-SEARCH /admin HTTP/1.1\r\nMAN: \"ssdp:discover\"\r\nST: ssdp:all\r\n\r\n"
        assertNull(SsdpProtocol.parseMSearch(badTarget))

        // Reflection port 1900, multicast, wildcard, and broadcast sources must be rejected.
        val lanPeer = InetAddress.getByName("192.168.1.50")
        assertTrue(SsdpProtocol.isValidMSearchSource(lanPeer, 54321))
        assertFalse(SsdpProtocol.isValidMSearchSource(lanPeer, 1900))
        assertFalse(SsdpProtocol.isValidMSearchSource(lanPeer, 0))
        assertFalse(SsdpProtocol.isValidMSearchSource(InetAddress.getByName("239.255.255.250"), 54321))
        assertFalse(SsdpProtocol.isValidMSearchSource(InetAddress.getByName("0.0.0.0"), 54321))
        assertFalse(SsdpProtocol.isValidMSearchSource(InetAddress.getByName("255.255.255.255"), 54321))

        // CRLF in UDN or location URL must be rejected.
        assertThrows(IllegalArgumentException::class.java) {
            ServerConfig(port = 8080, udn = "bad\r\nX-Injected: 1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SsdpProtocol.buildSearchResponse(
                target = SsdpProtocol.allTargets("abcd-1234").first(),
                locationUrl = "http://127.0.0.1:8080/device.xml\r\nX-Injected: 1",
                bootId = 1,
            )
        }

        // Token-bucket rate limiter allows a discovery burst, throttles flood, and refills.
        var now = 1_000L
        val limiter = SsdpRateLimiter(burstCapacity = 4.0, refillPerSecond = 2.0, maxTrackedPeers = 4) { now }
        repeat(4) { assertTrue(limiter.tryConsume("192.168.1.10")) }
        assertFalse(limiter.tryConsume("192.168.1.10"))
        now += 600L // refills 1.2 tokens
        assertTrue(limiter.tryConsume("192.168.1.10"))
    }

    private fun assertXmlWellFormed(xml: String) {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        assertNotNull(doc.documentElement)
    }
}
