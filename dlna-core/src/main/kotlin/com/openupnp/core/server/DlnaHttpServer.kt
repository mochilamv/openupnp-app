package com.openupnp.core.server

import com.openupnp.core.dlna.ByteRangeParser
import com.openupnp.core.dlna.ByteRangeResult
import com.openupnp.core.dlna.ContainerLabels
import com.openupnp.core.dlna.DlnaMediaSpec
import com.openupnp.core.dlna.MimeAndDlnaProfile
import com.openupnp.core.dlna.SoapActionRequest
import com.openupnp.core.dlna.SoapRequestParser
import com.openupnp.core.dlna.UpnpConstants
import com.openupnp.core.dlna.UpnpXmlBuilder
import com.openupnp.core.dlna.XmlEscaper
import com.openupnp.core.model.DlnaDefaults
import com.openupnp.core.model.LogSource
import com.openupnp.core.model.MediaIndexSnapshot
import com.openupnp.core.model.ServerConfig
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet6Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class DlnaHttpServer(
    private val config: ServerConfig,
    private val localIpProvider: () -> String,
    private val snapshotProvider: () -> MediaIndexSnapshot,
    private val mediaContentSource: MediaContentSource,
    private val containerLabels: ContainerLabels = ContainerLabels(),
    private val onLog: (LogSource, String, String, Int?) -> Unit = { _, _, _, _ -> },
    private val maxConcurrentClients: Int = 32,
) {
    @Volatile
    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null
    private val activeClients = ConcurrentHashMap.newKeySet<Socket>()
    private val exceptionHandler = CoroutineExceptionHandler { _, ex ->
        onLog(LogSource.SYSTEM, "HTTP_ERR", ex.javaClass.simpleName, null)
    }

    val boundPort: Int
        get() = serverSocket?.localPort ?: config.port

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true

    @Throws(IOException::class)
    fun start() {
        check(!isRunning) { "HTTP server is already running" }
        val socket = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(config.port))
        }
        serverSocket = socket
        val clientPermits = Semaphore(maxConcurrentClients.coerceAtLeast(1))
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
        scope = serverScope
        onLog(LogSource.SYSTEM, "HTTP", "Listening on port ${socket.localPort}", null)

        acceptJob = serverScope.launch {
            while (isActive && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: IOException) {
                    if (socket.isClosed) break
                    continue
                }
                if (!clientPermits.tryAcquire()) {
                    // Reject immediately when saturated to prevent unbounded FD/coroutine exhaustion.
                    runCatching { client.close() }
                    continue
                }
                activeClients.add(client)
                if (!isActive || socket.isClosed) {
                    activeClients.remove(client)
                    runCatching { client.close() }
                    clientPermits.release()
                    break
                }
                val released = AtomicBoolean(false)
                val releaseOnce = {
                    if (released.compareAndSet(false, true)) {
                        activeClients.remove(client)
                        runCatching { client.close() }
                        clientPermits.release()
                    }
                }
                val job = serverScope.launch {
                    try {
                        handleClient(client)
                    } finally {
                        releaseOnce()
                    }
                }
                job.invokeOnCompletion { releaseOnce() }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        // Abort active blocking client sockets immediately so streaming threads and FDs exit cleanly.
        val snapshot = activeClients.toList()
        activeClients.clear()
        for (client in snapshot) {
            runCatching { client.close() }
        }
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = HEADER_READ_TIMEOUT_MS
                client.tcpNoDelay = true
                val input = BufferedInputStream(client.getInputStream(), 8192)
                val output = BufferedOutputStream(client.getOutputStream(), DlnaDefaults.STREAM_CHUNK_BYTES)
                val remoteIp = client.inetAddress?.hostAddress ?: "unknown"
                val allowedHosts = buildAllowedHosts(client)

                val parsed = readHttpRequest(
                    socket = client,
                    input = input,
                    output = output,
                    allowedHosts = allowedHosts,
                )
                val request = when (parsed) {
                    HttpParseResult.Incomplete -> return
                    is HttpParseResult.BadRequest -> {
                        writeSimpleResponse(
                            output = output,
                            statusLine = "400 Bad Request",
                            contentType = "text/plain; charset=utf-8",
                            body = "Bad Request".toByteArray(StandardCharsets.UTF_8),
                        )
                        output.flush()
                        onLog(LogSource.HTTP, "BAD_REQ", "${parsed.reason} ($remoteIp)", 400)
                        return
                    }

                    HttpParseResult.ForbiddenHost -> {
                        writeSimpleResponse(
                            output = output,
                            statusLine = "403 Forbidden",
                            contentType = "text/plain; charset=utf-8",
                            body = "Forbidden".toByteArray(StandardCharsets.UTF_8),
                        )
                        output.flush()
                        onLog(LogSource.HTTP, "HOST_DENY", remoteIp, 403)
                        return
                    }

                    HttpParseResult.PayloadTooLarge -> {
                        writeSimpleResponse(
                            output = output,
                            statusLine = "413 Payload Too Large",
                            contentType = "text/plain; charset=utf-8",
                            body = "Payload Too Large".toByteArray(StandardCharsets.UTF_8),
                        )
                        output.flush()
                        onLog(LogSource.HTTP, "TOO_LARGE", remoteIp, 413)
                        return
                    }

                    HttpParseResult.HeaderTooLarge -> {
                        writeSimpleResponse(
                            output = output,
                            statusLine = "431 Request Header Fields Too Large",
                            contentType = "text/plain; charset=utf-8",
                            body = "Request Header Fields Too Large".toByteArray(StandardCharsets.UTF_8),
                        )
                        output.flush()
                        onLog(LogSource.HTTP, "HDR_LARGE", remoteIp, 431)
                        return
                    }

                    is HttpParseResult.Ok -> parsed.request
                }

                val baseUrl = resolveLocalBaseUrl(client)

                when {
                    request.method == "OPTIONS" -> {
                        writeSimpleResponse(
                            output = output,
                            statusLine = "200 OK",
                            contentType = "text/plain; charset=utf-8",
                            body = ByteArray(0),
                            extraHeaders = mapOf("Allow" to "GET, HEAD, POST, OPTIONS, SUBSCRIBE, UNSUBSCRIBE"),
                        )
                        onLog(LogSource.HTTP, "OPTIONS", "${request.path} ($remoteIp)", 200)
                    }

                    (request.method == "SUBSCRIBE" || request.method == "UNSUBSCRIBE") &&
                        request.path.startsWith("/evt/") -> {
                        val sid = "uuid:${UUID.randomUUID()}"
                        writeSimpleResponse(
                            output = output,
                            statusLine = "200 OK",
                            contentType = "text/xml; charset=utf-8",
                            body = ByteArray(0),
                            extraHeaders = mapOf(
                                "SID" to sid,
                                "TIMEOUT" to "Second-1800",
                            ),
                        )
                        onLog(LogSource.HTTP, request.method, "${request.path} ($remoteIp)", 200)
                    }

                    (request.method == "GET" || request.method == "HEAD") &&
                        (request.path == UpnpConstants.PATH_DEVICE_XML ||
                            request.path == UpnpConstants.PATH_DESCRIPTION_XML ||
                            request.path == "/") -> {
                        val xml = UpnpXmlBuilder.buildDeviceDescription(config, baseUrl)
                        writeXmlResponse(output, xml, headOnly = request.method == "HEAD")
                        onLog(LogSource.HTTP, request.method, "${request.path} ($remoteIp)", 200)
                    }

                    (request.method == "GET" || request.method == "HEAD") &&
                        request.path == UpnpConstants.PATH_SCPD_CONTENT_DIRECTORY -> {
                        val xml = UpnpXmlBuilder.buildContentDirectoryScpd()
                        writeXmlResponse(output, xml, headOnly = request.method == "HEAD")
                        onLog(LogSource.HTTP, request.method, "${request.path} ($remoteIp)", 200)
                    }

                    (request.method == "GET" || request.method == "HEAD") &&
                        request.path == UpnpConstants.PATH_SCPD_CONNECTION_MANAGER -> {
                        val xml = UpnpXmlBuilder.buildConnectionManagerScpd()
                        writeXmlResponse(output, xml, headOnly = request.method == "HEAD")
                        onLog(LogSource.HTTP, request.method, "${request.path} ($remoteIp)", 200)
                    }

                    request.method == "POST" && request.path == UpnpConstants.PATH_CTL_CONTENT_DIRECTORY -> {
                        handleContentDirectorySoap(request, baseUrl, remoteIp, output)
                    }

                    request.method == "POST" && request.path == UpnpConstants.PATH_CTL_CONNECTION_MANAGER -> {
                        handleConnectionManagerSoap(request, remoteIp, output)
                    }

                    (request.method == "GET" || request.method == "HEAD") &&
                        request.path.startsWith(UpnpConstants.PATH_MEDIA_PREFIX) -> {
                        client.soTimeout = STREAM_WRITE_TIMEOUT_MS
                        handleMediaRequest(request, remoteIp, output)
                    }

                    else -> {
                        writeSimpleResponse(
                            output = output,
                            statusLine = "404 Not Found",
                            contentType = "text/plain; charset=utf-8",
                            body = "Not Found".toByteArray(StandardCharsets.UTF_8),
                        )
                        onLog(LogSource.HTTP, request.method, "${request.path} ($remoteIp)", 404)
                    }
                }
                output.flush()
            } catch (_: IOException) {
                // Client closed connection mid-stream or timed out; ignore cleanly.
            } catch (ex: Exception) {
                // Never allow malformed peer input or SAF runtime errors to crash the server process.
                onLog(LogSource.SYSTEM, "HTTP_ERR", ex.javaClass.simpleName, null)
            }
        }
    }

    private fun handleContentDirectorySoap(
        request: HttpRequest,
        baseUrl: String,
        remoteIp: String,
        output: OutputStream,
    ) {
        val soapAction = SoapRequestParser.parse(request.headers["soapaction"], request.body)
        val snapshot = snapshotProvider()

        when (soapAction) {
            is SoapActionRequest.Browse -> {
                val browse = UpnpXmlBuilder.buildBrowseOutput(
                    objectId = soapAction.objectId,
                    browseFlag = soapAction.browseFlag,
                    startingIndex = soapAction.startingIndex,
                    requestedCount = soapAction.requestedCount,
                    snapshot = snapshot,
                    baseUrl = baseUrl,
                    labels = containerLabels,
                    sortCriteria = soapAction.sortCriteria,
                )
                if (browse == null) {
                    val fault = UpnpXmlBuilder.buildSoapFault(701, "No such object")
                    writeXmlResponse(output, fault, statusLine = "500 Internal Server Error", headOnly = false)
                    onLog(LogSource.SOAP, "Browse", "ObjectID=${soapAction.objectId} ($remoteIp)", 500)
                    return
                }
                val bodyXml = buildString {
                    append("<Result>").append(XmlEscaper.escape(browse.didlLiteXml)).append("</Result>")
                    append("<NumberReturned>").append(browse.numberReturned).append("</NumberReturned>")
                    append("<TotalMatches>").append(browse.totalMatches).append("</TotalMatches>")
                    append("<UpdateID>").append(browse.updateId).append("</UpdateID>")
                }
                val envelope = UpnpXmlBuilder.buildSoapResponse(
                    serviceType = UpnpConstants.SERVICE_TYPE_CONTENT_DIRECTORY,
                    actionName = "Browse",
                    bodyElementsXml = bodyXml,
                )
                writeXmlResponse(output, envelope, headOnly = false)
                onLog(
                    LogSource.SOAP,
                    "Browse",
                    "ObjectID=${soapAction.objectId} (${browse.numberReturned}/${browse.totalMatches}) $remoteIp",
                    200,
                )
            }

            SoapActionRequest.GetSearchCapabilities -> {
                val envelope = UpnpXmlBuilder.buildSoapResponse(
                    serviceType = UpnpConstants.SERVICE_TYPE_CONTENT_DIRECTORY,
                    actionName = "GetSearchCapabilities",
                    bodyElementsXml = "<SearchCaps></SearchCaps>",
                )
                writeXmlResponse(output, envelope, headOnly = false)
                onLog(LogSource.SOAP, "GetSearchCapabilities", remoteIp, 200)
            }

            SoapActionRequest.GetSortCapabilities -> {
                val envelope = UpnpXmlBuilder.buildSoapResponse(
                    serviceType = UpnpConstants.SERVICE_TYPE_CONTENT_DIRECTORY,
                    actionName = "GetSortCapabilities",
                    bodyElementsXml = "<SortCaps>dc:title,upnp:class</SortCaps>",
                )
                writeXmlResponse(output, envelope, headOnly = false)
                onLog(LogSource.SOAP, "GetSortCapabilities", remoteIp, 200)
            }

            SoapActionRequest.GetSystemUpdateId -> {
                val envelope = UpnpXmlBuilder.buildSoapResponse(
                    serviceType = UpnpConstants.SERVICE_TYPE_CONTENT_DIRECTORY,
                    actionName = "GetSystemUpdateID",
                    bodyElementsXml = "<Id>${snapshot.systemUpdateId}</Id>",
                )
                writeXmlResponse(output, envelope, headOnly = false)
                onLog(LogSource.SOAP, "GetSystemUpdateID", "id=${snapshot.systemUpdateId} ($remoteIp)", 200)
            }

            is SoapActionRequest.InvalidArgs -> {
                val fault = UpnpXmlBuilder.buildSoapFault(402, "Invalid Args")
                writeXmlResponse(output, fault, statusLine = "500 Internal Server Error", headOnly = false)
                onLog(LogSource.SOAP, "InvalidArgs", "${soapAction.detail} ($remoteIp)", 500)
            }

            else -> {
                val fault = UpnpXmlBuilder.buildSoapFault(401, "Invalid Action")
                writeXmlResponse(output, fault, statusLine = "500 Internal Server Error", headOnly = false)
                onLog(LogSource.SOAP, "InvalidAction", "${request.headers["soapaction"]} ($remoteIp)", 500)
            }
        }
    }

    private fun handleConnectionManagerSoap(
        request: HttpRequest,
        remoteIp: String,
        output: OutputStream,
    ) {
        when (val soapAction = SoapRequestParser.parse(request.headers["soapaction"], request.body)) {
            SoapActionRequest.GetProtocolInfo -> {
                val bodyXml = "<Source>${XmlEscaper.escape(MimeAndDlnaProfile.sourceProtocolInfoCsv)}</Source><Sink></Sink>"
                val envelope = UpnpXmlBuilder.buildSoapResponse(
                    serviceType = UpnpConstants.SERVICE_TYPE_CONNECTION_MANAGER,
                    actionName = "GetProtocolInfo",
                    bodyElementsXml = bodyXml,
                )
                writeXmlResponse(output, envelope, headOnly = false)
                onLog(LogSource.SOAP, "GetProtocolInfo", remoteIp, 200)
            }

            SoapActionRequest.GetCurrentConnectionIds -> {
                val envelope = UpnpXmlBuilder.buildSoapResponse(
                    serviceType = UpnpConstants.SERVICE_TYPE_CONNECTION_MANAGER,
                    actionName = "GetCurrentConnectionIDs",
                    bodyElementsXml = "<ConnectionIDs>0</ConnectionIDs>",
                )
                writeXmlResponse(output, envelope, headOnly = false)
                onLog(LogSource.SOAP, "GetCurrentConnectionIDs", remoteIp, 200)
            }

            is SoapActionRequest.GetCurrentConnectionInfo -> {
                if (soapAction.connectionId != 0) {
                    val fault = UpnpXmlBuilder.buildSoapFault(706, "Invalid connection reference")
                    writeXmlResponse(output, fault, statusLine = "500 Internal Server Error", headOnly = false)
                    onLog(LogSource.SOAP, "GetCurrentConnectionInfo", "id=${soapAction.connectionId} ($remoteIp)", 500)
                    return
                }
                val bodyXml = buildString {
                    append("<RcsID>-1</RcsID>")
                    append("<AVTransportID>-1</AVTransportID>")
                    append("<ProtocolInfo></ProtocolInfo>")
                    append("<PeerConnectionManager></PeerConnectionManager>")
                    append("<PeerConnectionID>-1</PeerConnectionID>")
                    append("<Direction>Output</Direction>")
                    append("<Status>OK</Status>")
                }
                val envelope = UpnpXmlBuilder.buildSoapResponse(
                    serviceType = UpnpConstants.SERVICE_TYPE_CONNECTION_MANAGER,
                    actionName = "GetCurrentConnectionInfo",
                    bodyElementsXml = bodyXml,
                )
                writeXmlResponse(output, envelope, headOnly = false)
                onLog(LogSource.SOAP, "GetCurrentConnectionInfo", remoteIp, 200)
            }

            is SoapActionRequest.InvalidArgs -> {
                val fault = UpnpXmlBuilder.buildSoapFault(402, "Invalid Args")
                writeXmlResponse(output, fault, statusLine = "500 Internal Server Error", headOnly = false)
                onLog(LogSource.SOAP, "InvalidArgs", "${soapAction.detail} ($remoteIp)", 500)
            }

            else -> {
                val fault = UpnpXmlBuilder.buildSoapFault(401, "Invalid Action")
                writeXmlResponse(output, fault, statusLine = "500 Internal Server Error", headOnly = false)
                onLog(LogSource.SOAP, "InvalidAction", "${request.headers["soapaction"]} ($remoteIp)", 500)
            }
        }
    }

    private fun handleMediaRequest(
        request: HttpRequest,
        remoteIp: String,
        output: OutputStream,
    ) {
        val idSegment = request.path.removePrefix(UpnpConstants.PATH_MEDIA_PREFIX)
            .substringBefore('/')
            .substringBefore('?')
        val item = snapshotProvider().byId[idSegment]
        if (item == null) {
            writeSimpleResponse(
                output = output,
                statusLine = "404 Not Found",
                contentType = "text/plain; charset=utf-8",
                body = "Media not found".toByteArray(StandardCharsets.UTF_8),
            )
            onLog(LogSource.HTTP, request.method, "${request.path} ($remoteIp)", 404)
            return
        }

        val stream = try {
            mediaContentSource.open(item)
        } catch (_: Exception) {
            null
        }
        if (stream == null) {
            writeSimpleResponse(
                output = output,
                statusLine = "404 Not Found",
                contentType = "text/plain; charset=utf-8",
                body = "Media unavailable".toByteArray(StandardCharsets.UTF_8),
            )
            onLog(LogSource.HTTP, request.method, "${item.displayName} unavailable ($remoteIp)", 404)
            return
        }

        stream.use { mediaStream ->
            val entityLength = if (mediaStream.totalLength >= 0L) mediaStream.totalLength else item.sizeBytes
            val spec = MimeAndDlnaProfile.resolve(item.displayName, item.mimeType)
                ?: MimeAndDlnaProfile.resolveByMime(item.mimeType)
            val rangeHeader = request.headers["range"]
            val headOnly = request.method == "HEAD"
            val transferMode = resolveTransferMode(request.headers["transfermode.dlna.org"], spec)

            val dlnaHeaders = linkedMapOf(
                "Content-Type" to spec.mimeType,
                "Accept-Ranges" to "bytes",
                "transferMode.dlna.org" to transferMode,
                "contentFeatures.dlna.org" to spec.contentFeatures,
                "EXT" to "",
            )

            if (rangeHeader != null) {
                when (val parsed = ByteRangeParser.parse(rangeHeader, entityLength)) {
                    is ByteRangeResult.Unsatisfiable -> {
                        val headers = buildString {
                            append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                            append("Date: ").append(httpDateNow()).append("\r\n")
                            append("Server: ").append(DlnaDefaults.SERVER_HEADER).append("\r\n")
                            append("Content-Range: ").append(parsed.contentRangeHeader).append("\r\n")
                            append("Content-Length: 0\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
                        onLog(LogSource.HTTP, request.method, "${item.displayName} [$rangeHeader] ($remoteIp)", 416)
                        return
                    }

                    is ByteRangeResult.Satisfiable -> {
                        dlnaHeaders["Content-Range"] = parsed.contentRangeHeader
                        dlnaHeaders["Content-Length"] = parsed.contentLength.toString()
                        writeResponseHeaders(output, "206 Partial Content", dlnaHeaders)
                        onLog(
                            LogSource.HTTP,
                            request.method,
                            "${item.displayName} [${parsed.start}-${parsed.end}] ($remoteIp)",
                            206,
                        )
                        if (!headOnly) {
                            streamRangeInFixedChunks(mediaStream, parsed.start, parsed.contentLength, output)
                        }
                        return
                    }
                }
            }

            dlnaHeaders["Content-Length"] = entityLength.coerceAtLeast(0L).toString()
            writeResponseHeaders(output, "200 OK", dlnaHeaders)
            onLog(LogSource.HTTP, request.method, "${item.displayName} ($remoteIp)", 200)
            if (!headOnly && entityLength > 0L) {
                streamRangeInFixedChunks(mediaStream, 0L, entityLength, output)
            }
        }
    }

    private fun resolveTransferMode(requestedHeader: String?, spec: DlnaMediaSpec): String {
        val req = requestedHeader?.trim()
        if (req.isNullOrEmpty()) return spec.transferMode
        return when {
            req.equals("Background", ignoreCase = true) -> "Background"
            req.equals("Interactive", ignoreCase = true) && spec.transferMode == "Interactive" -> "Interactive"
            req.equals("Streaming", ignoreCase = true) && spec.transferMode == "Streaming" -> "Streaming"
            else -> spec.transferMode
        }
    }

    private fun streamRangeInFixedChunks(
        stream: SeekableMediaStream,
        startPosition: Long,
        bytesToSend: Long,
        output: OutputStream,
    ) {
        if (startPosition > 0L) {
            stream.seek(startPosition)
        } else {
            stream.seek(0L)
        }
        val buffer = ByteArray(DlnaDefaults.STREAM_CHUNK_BYTES)
        var remaining = bytesToSend
        while (remaining > 0L) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = stream.read(buffer, 0, toRead)
            if (read <= 0) break
            output.write(buffer, 0, read)
            remaining -= read.toLong()
        }
        output.flush()
    }

    private fun buildAllowedHosts(client: Socket): Set<String> {
        val allowed = HashSet<String>(6)
        allowed.add("127.0.0.1")
        allowed.add("::1")
        allowed.add("localhost")
        val providedIp = localIpProvider().trim()
        if (providedIp.isNotEmpty()) {
            allowed.add(stripIpv6Scope(providedIp).lowercase(Locale.US))
        }
        val sockAddr = client.localAddress
        if (sockAddr != null && !sockAddr.isAnyLocalAddress) {
            sockAddr.hostAddress?.let { allowed.add(stripIpv6Scope(it).lowercase(Locale.US)) }
        }
        return allowed
    }

    private fun resolveLocalBaseUrl(client: Socket): String {
        // Construct base URL strictly from the local interface address, never from client Host header.
        val sockAddr = client.localAddress
        val hostPart = if (sockAddr != null && !sockAddr.isAnyLocalAddress) {
            val raw = stripIpv6Scope(sockAddr.hostAddress.orEmpty())
            if (sockAddr is Inet6Address) "[$raw]" else raw
        } else {
            val fallback = localIpProvider().trim().ifEmpty { "127.0.0.1" }
            if (fallback.contains(':') && !fallback.startsWith('[')) "[$fallback]" else fallback
        }
        return "http://$hostPart:$boundPort"
    }

    private fun readHttpRequest(
        socket: Socket,
        input: InputStream,
        output: OutputStream,
        allowedHosts: Set<String>,
    ): HttpParseResult {
        val deadlineNs = System.nanoTime() + HEADER_READ_TIMEOUT_NS
        val headerBytes = when (val hdr = readHeaderBlock(socket, input, deadlineNs)) {
            HeaderReadResult.Incomplete -> return HttpParseResult.Incomplete
            HeaderReadResult.TooLarge -> return HttpParseResult.HeaderTooLarge
            is HeaderReadResult.Ok -> hdr.bytes
        }
        val headerText = headerBytes.toString(StandardCharsets.ISO_8859_1)
        val lines = headerText.split("\r\n")
        if (lines.isEmpty()) return HttpParseResult.BadRequest("Empty request")

        val requestLineParts = lines[0].trim().split(' ').filter { it.isNotEmpty() }
        if (requestLineParts.size < 2 || requestLineParts.size > 3) {
            return HttpParseResult.BadRequest("Malformed request line")
        }
        if (requestLineParts.size == 3 && !requestLineParts[2].startsWith("HTTP/1.", ignoreCase = true)) {
            return HttpParseResult.BadRequest("Unsupported HTTP version")
        }

        val method = requestLineParts[0].uppercase(Locale.US)
        if (!method.all { it in 'A'..'Z' || it == '-' }) {
            return HttpParseResult.BadRequest("Invalid method")
        }
        val rawTarget = requestLineParts[1]
        if (rawTarget.any { it.code < 0x20 || it.code == 0x7F }) {
            return HttpParseResult.BadRequest("Control char in target")
        }

        val normalizedTarget = normalizeRequestTarget(rawTarget, allowedHosts, boundPort)
            ?: return HttpParseResult.BadRequest("Invalid target")
        val path = normalizedTarget.substringBefore('?')

        val headers = LinkedHashMap<String, String>()
        var contentLengthRaw: String? = null
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isEmpty()) continue
            val colon = line.indexOf(':')
            if (colon <= 0) {
                return HttpParseResult.BadRequest("Malformed header")
            }
            val key = line.substring(0, colon).trim().lowercase(Locale.US)
            val value = line.substring(colon + 1).trim()
            if (key == "host" && headers.containsKey("host")) {
                return HttpParseResult.BadRequest("Duplicate Host header")
            }
            if (key == "transfer-encoding" && headers.containsKey("transfer-encoding")) {
                return HttpParseResult.BadRequest("Duplicate Transfer-Encoding header")
            }
            if (key == "content-length") {
                if (contentLengthRaw != null && contentLengthRaw != value) {
                    return HttpParseResult.BadRequest("Conflicting Content-Length")
                }
                contentLengthRaw = value
            }
            headers[key] = value
        }

        // Reject DNS rebinding attempts where browser sends an external domain in Host header.
        if (!isAllowedHostHeader(headers["host"], allowedHosts, boundPort)) {
            return HttpParseResult.ForbiddenHost
        }

        val transferEncoding = headers["transfer-encoding"]?.lowercase(Locale.US)
        val isChunked = transferEncoding != null
        if (isChunked && contentLengthRaw != null) {
            return HttpParseResult.BadRequest("Conflicting Transfer-Encoding and Content-Length")
        }
        if (isChunked && transferEncoding != "chunked") {
            return HttpParseResult.BadRequest("Unsupported Transfer-Encoding")
        }

        val contentLength = if (contentLengthRaw != null) {
            if (contentLengthRaw.isEmpty() || !contentLengthRaw.all { it in '0'..'9' }) {
                return HttpParseResult.BadRequest("Invalid Content-Length")
            }
            val parsedLen = contentLengthRaw.toLongOrNull()
            if (parsedLen == null || parsedLen > MAX_BODY_BYTES.toLong()) {
                return HttpParseResult.PayloadTooLarge
            }
            parsedLen.toInt()
        } else {
            0
        }

        if (headers["expect"]?.equals("100-continue", ignoreCase = true) == true && (contentLength > 0 || isChunked)) {
            output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
            output.flush()
        }

        val body = when {
            isChunked -> {
                when (val chunked = readChunkedBody(socket, input, deadlineNs)) {
                    ChunkedBodyResult.TooLarge -> return HttpParseResult.PayloadTooLarge
                    is ChunkedBodyResult.Bad -> return HttpParseResult.BadRequest(chunked.reason)
                    is ChunkedBodyResult.Ok -> chunked.body
                }
            }

            contentLength > 0 -> {
                val bodyBuf = ByteArray(contentLength)
                var totalRead = 0
                while (totalRead < contentLength) {
                    if (input.available() == 0) updateSocketTimeout(socket, deadlineNs)
                    val n = input.read(bodyBuf, totalRead, contentLength - totalRead)
                    if (n < 0) return HttpParseResult.BadRequest("Truncated body")
                    totalRead += n
                }
                String(bodyBuf, 0, totalRead, StandardCharsets.UTF_8)
            }

            else -> ""
        }

        return HttpParseResult.Ok(
            HttpRequest(
                method = method,
                path = path,
                headers = headers,
                body = body,
            ),
        )
    }

    private fun readHeaderBlock(socket: Socket, input: InputStream, deadlineNs: Long): HeaderReadResult {
        val out = ByteArrayOutputStream(512)
        var state = 0
        while (out.size() < MAX_HEADER_BYTES) {
            if (input.available() == 0) updateSocketTimeout(socket, deadlineNs)
            val b = input.read()
            if (b < 0) return HeaderReadResult.Incomplete
            out.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return HeaderReadResult.Ok(out.toByteArray())
                b == '\r'.code -> 1
                else -> 0
            }
        }
        return HeaderReadResult.TooLarge
    }

    private fun readChunkedBody(socket: Socket, input: InputStream, deadlineNs: Long): ChunkedBodyResult {
        val out = ByteArrayOutputStream(1024)
        while (true) {
            val sizeLine = readCrLfLine(socket, input, deadlineNs, MAX_CHUNK_LINE_BYTES)
                ?: return ChunkedBodyResult.Bad("Malformed chunk size line")
            val hexPart = sizeLine.substringBefore(';').trim()
            if (hexPart.isEmpty() || !hexPart.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                return ChunkedBodyResult.Bad("Invalid chunk size")
            }
            val chunkSizeLong = hexPart.toLongOrNull(16)
                ?: return ChunkedBodyResult.TooLarge
            if (chunkSizeLong == 0L) {
                // Consume optional trailers until empty CRLF line.
                var trailerBytes = 0
                while (true) {
                    val trailer = readCrLfLine(socket, input, deadlineNs, MAX_CHUNK_LINE_BYTES)
                        ?: return ChunkedBodyResult.Bad("Malformed chunk trailer")
                    if (trailer.isEmpty()) break
                    trailerBytes += trailer.length + 2
                    if (trailerBytes > MAX_HEADER_BYTES) return ChunkedBodyResult.Bad("Trailers too large")
                }
                return ChunkedBodyResult.Ok(out.toString(StandardCharsets.UTF_8.name()))
            }
            if (chunkSizeLong > MAX_BODY_BYTES.toLong() || out.size().toLong() + chunkSizeLong > MAX_BODY_BYTES.toLong()) {
                return ChunkedBodyResult.TooLarge
            }
            val chunkSize = chunkSizeLong.toInt()
            val buf = ByteArray(chunkSize)
            var readTotal = 0
            while (readTotal < chunkSize) {
                if (input.available() == 0) updateSocketTimeout(socket, deadlineNs)
                val n = input.read(buf, readTotal, chunkSize - readTotal)
                if (n < 0) return ChunkedBodyResult.Bad("Truncated chunk payload")
                readTotal += n
            }
            out.write(buf)
            // Chunk payload MUST be followed by CRLF.
            if (input.available() == 0) updateSocketTimeout(socket, deadlineNs)
            val cr = input.read()
            if (input.available() == 0) updateSocketTimeout(socket, deadlineNs)
            val lf = input.read()
            if (cr != '\r'.code || lf != '\n'.code) {
                return ChunkedBodyResult.Bad("Missing CRLF after chunk")
            }
        }
    }

    private fun readCrLfLine(socket: Socket, input: InputStream, deadlineNs: Long, maxBytes: Int): String? {
        val line = ByteArrayOutputStream(64)
        while (line.size() < maxBytes) {
            if (input.available() == 0) updateSocketTimeout(socket, deadlineNs)
            val b = input.read()
            if (b < 0) return null
            if (b == '\r'.code) {
                if (input.available() == 0) updateSocketTimeout(socket, deadlineNs)
                val next = input.read()
                return if (next == '\n'.code) line.toString(StandardCharsets.ISO_8859_1.name()) else null
            }
            line.write(b)
        }
        return null
    }

    private fun updateSocketTimeout(socket: Socket, deadlineNs: Long) {
        val remainingNs = deadlineNs - System.nanoTime()
        if (remainingNs <= 0L) {
            throw SocketTimeoutException("HTTP request read deadline exceeded")
        }
        val remainingMs = ((remainingNs + 999_999L) / 1_000_000L).coerceIn(1L, HEADER_READ_TIMEOUT_MS.toLong()).toInt()
        socket.soTimeout = remainingMs
    }

    private fun writeXmlResponse(
        output: OutputStream,
        xml: String,
        statusLine: String = "200 OK",
        headOnly: Boolean,
    ) {
        val bytes = xml.toByteArray(StandardCharsets.UTF_8)
        writeSimpleResponse(
            output = output,
            statusLine = statusLine,
            contentType = "text/xml; charset=\"utf-8\"",
            body = bytes,
            headOnly = headOnly,
            extraHeaders = mapOf("EXT" to ""),
        )
    }

    private fun writeSimpleResponse(
        output: OutputStream,
        statusLine: String,
        contentType: String,
        body: ByteArray,
        headOnly: Boolean = false,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val headers = LinkedHashMap<String, String>().apply {
            put("Content-Type", contentType)
            put("Content-Length", body.size.toString())
            putAll(extraHeaders)
        }
        writeResponseHeaders(output, statusLine, headers)
        if (!headOnly && body.isNotEmpty()) {
            output.write(body)
        }
    }

    private fun writeResponseHeaders(
        output: OutputStream,
        statusLine: String,
        headers: Map<String, String>,
    ) {
        val sb = StringBuilder(256)
        sb.append("HTTP/1.1 ").append(statusLine).append("\r\n")
        sb.append("Date: ").append(httpDateNow()).append("\r\n")
        sb.append("Server: ").append(DlnaDefaults.SERVER_HEADER).append("\r\n")
        for ((k, v) in headers) {
            if (v.isEmpty()) {
                sb.append(k).append(":\r\n")
            } else {
                sb.append(k).append(": ").append(v).append("\r\n")
            }
        }
        sb.append("Connection: close\r\n\r\n")
        output.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
    }

    private sealed interface HeaderReadResult {
        data class Ok(val bytes: ByteArray) : HeaderReadResult
        data object Incomplete : HeaderReadResult
        data object TooLarge : HeaderReadResult
    }

    private sealed interface ChunkedBodyResult {
        data class Ok(val body: String) : ChunkedBodyResult
        data class Bad(val reason: String) : ChunkedBodyResult
        data object TooLarge : ChunkedBodyResult
    }

    private sealed interface HttpParseResult {
        data class Ok(val request: HttpRequest) : HttpParseResult
        data object Incomplete : HttpParseResult
        data class BadRequest(val reason: String) : HttpParseResult
        data object ForbiddenHost : HttpParseResult
        data object PayloadTooLarge : HttpParseResult
        data object HeaderTooLarge : HttpParseResult
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String,
    )

    companion object {
        private const val MAX_HEADER_BYTES = 16_384
        private const val MAX_BODY_BYTES = 65_536
        private const val MAX_CHUNK_LINE_BYTES = 256
        private const val HEADER_READ_TIMEOUT_MS = 15_000
        private const val HEADER_READ_TIMEOUT_NS = HEADER_READ_TIMEOUT_MS * 1_000_000L
        private const val STREAM_WRITE_TIMEOUT_MS = 60_000

        private val httpDateFormatter: DateTimeFormatter =
            DateTimeFormatter.RFC_1123_DATE_TIME.withLocale(Locale.US)

        fun httpDateNow(): String = ZonedDateTime.now(ZoneOffset.UTC).format(httpDateFormatter)

        internal fun stripIpv6Scope(address: String): String =
            address.substringBefore('%')

        internal fun isAllowedHostHeader(
            hostHeader: String?,
            allowedHosts: Set<String>,
            expectedPort: Int,
        ): Boolean {
            if (hostHeader == null) return true
            val trimmed = hostHeader.trim()
            if (trimmed.isEmpty()) return false
            if (trimmed.any {
                    it.code <= 0x20 || it.code >= 0x7F ||
                        it == '@' || it == '/' || it == '\\' || it == '?' || it == '#'
                }
            ) {
                return false
            }

            val hostPart: String
            val portPart: String?
            if (trimmed.startsWith('[')) {
                val closeIdx = trimmed.indexOf(']')
                if (closeIdx <= 1) return false
                hostPart = stripIpv6Scope(trimmed.substring(1, closeIdx))
                val rest = trimmed.substring(closeIdx + 1)
                portPart = when {
                    rest.isEmpty() -> null
                    rest.startsWith(':') -> rest.substring(1)
                    else -> return false
                }
            } else {
                val firstColon = trimmed.indexOf(':')
                val lastColon = trimmed.lastIndexOf(':')
                if (firstColon != lastColon) return false
                if (firstColon > 0) {
                    hostPart = trimmed.substring(0, firstColon)
                    portPart = trimmed.substring(firstColon + 1)
                } else if (firstColon == 0) {
                    return false
                } else {
                    hostPart = trimmed
                    portPart = null
                }
            }

            if (portPart != null) {
                if (portPart.isEmpty() || !portPart.all { it in '0'..'9' }) return false
                val parsedPort = portPart.toIntOrNull() ?: return false
                if (parsedPort != expectedPort) return false
            }

            return hostPart.lowercase(Locale.US) in allowedHosts
        }

        internal fun normalizeRequestTarget(
            rawTarget: String,
            allowedHosts: Set<String>,
            expectedPort: Int,
        ): String? {
            if (rawTarget.startsWith("/")) return rawTarget
            if (rawTarget == "*") return rawTarget
            if (rawTarget.startsWith("http://", ignoreCase = true)) {
                val afterScheme = rawTarget.substring(7)
                val slashIdx = afterScheme.indexOf('/')
                val authority = if (slashIdx >= 0) afterScheme.substring(0, slashIdx) else afterScheme
                if (!isAllowedHostHeader(authority, allowedHosts, expectedPort)) {
                    return null
                }
                return if (slashIdx >= 0) afterScheme.substring(slashIdx) else "/"
            }
            return null
        }
    }
}
