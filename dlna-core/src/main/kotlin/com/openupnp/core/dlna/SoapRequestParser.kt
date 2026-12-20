package com.openupnp.core.dlna

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.EntityResolver
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

enum class BrowseFlag {
    BROWSE_METADATA,
    BROWSE_DIRECT_CHILDREN,
}

sealed interface SoapActionRequest {
    data class Browse(
        val objectId: String,
        val browseFlag: BrowseFlag,
        val filter: String,
        val startingIndex: Int,
        val requestedCount: Int,
        val sortCriteria: String,
    ) : SoapActionRequest

    data object GetSearchCapabilities : SoapActionRequest
    data object GetSortCapabilities : SoapActionRequest
    data object GetSystemUpdateId : SoapActionRequest
    data object GetProtocolInfo : SoapActionRequest
    data object GetCurrentConnectionIds : SoapActionRequest
    data class GetCurrentConnectionInfo(val connectionId: Int) : SoapActionRequest
    data class InvalidArgs(val detail: String) : SoapActionRequest
    data class Unknown(val actionName: String) : SoapActionRequest
}

object SoapRequestParser {
    private const val MAX_SOAP_BODY_CHARS = 65_536

    fun parse(soapActionHeader: String?, xmlBody: String): SoapActionRequest {
        if (xmlBody.length > MAX_SOAP_BODY_CHARS) {
            return SoapActionRequest.Unknown("PayloadTooLarge")
        }

        val actionFromHeader = extractActionNameFromHeader(soapActionHeader)
        val doc = parseSafeXml(xmlBody) ?: return SoapActionRequest.Unknown(actionFromHeader ?: "InvalidXml")

        val root = doc.documentElement
        val rootLocal = root?.localName ?: root?.nodeName?.substringAfter(':')
        if (!rootLocal.equals("Envelope", ignoreCase = true)) {
            return SoapActionRequest.Unknown("InvalidEnvelope")
        }

        val actionElement = findActionElement(root)
            ?: return SoapActionRequest.Unknown("MissingAction")
        val actionFromBody = actionElement.localName
            ?: actionElement.nodeName?.substringAfter(':')
            ?: return SoapActionRequest.Unknown("MissingAction")

        if (actionFromHeader != null && !actionFromHeader.equals(actionFromBody, ignoreCase = true)) {
            return SoapActionRequest.Unknown("ActionMismatch")
        }
        val actionName = actionFromBody

        val args = extractChildTextMap(actionElement)

        return when (actionName) {
            "Browse" -> {
                val objectId = args["ObjectID"] ?: UpnpConstants.CONTAINER_ROOT
                val flag = when (val rawFlag = args["BrowseFlag"]) {
                    "BrowseMetadata" -> BrowseFlag.BROWSE_METADATA
                    "BrowseDirectChildren", null, "" -> BrowseFlag.BROWSE_DIRECT_CHILDREN
                    else -> return SoapActionRequest.InvalidArgs("Invalid BrowseFlag: $rawFlag")
                }
                val startingIndex = parseUi4OrNull(args["StartingIndex"])
                    ?: return SoapActionRequest.InvalidArgs("Invalid StartingIndex")
                val requestedCount = parseUi4OrNull(args["RequestedCount"])
                    ?: return SoapActionRequest.InvalidArgs("Invalid RequestedCount")
                SoapActionRequest.Browse(
                    objectId = objectId,
                    browseFlag = flag,
                    filter = args["Filter"].orEmpty(),
                    startingIndex = startingIndex,
                    requestedCount = requestedCount,
                    sortCriteria = args["SortCriteria"].orEmpty(),
                )
            }

            "GetSearchCapabilities" -> SoapActionRequest.GetSearchCapabilities
            "GetSortCapabilities" -> SoapActionRequest.GetSortCapabilities
            "GetSystemUpdateID" -> SoapActionRequest.GetSystemUpdateId
            "GetProtocolInfo" -> SoapActionRequest.GetProtocolInfo
            "GetCurrentConnectionIDs" -> SoapActionRequest.GetCurrentConnectionIds
            "GetCurrentConnectionInfo" -> {
                val rawId = args["ConnectionID"]
                val id = if (rawId.isNullOrEmpty()) {
                    0
                } else {
                    rawId.toIntOrNull() ?: return SoapActionRequest.InvalidArgs("Invalid ConnectionID")
                }
                SoapActionRequest.GetCurrentConnectionInfo(connectionId = id)
            }

            else -> SoapActionRequest.Unknown(actionName)
        }
    }

    // UPnP ui4 arguments are non-negative unsigned integers; saturate > Int.MAX_VALUE instead of wrapping to 0.
    private fun parseUi4OrNull(raw: String?): Int? {
        if (raw.isNullOrEmpty()) return 0
        if (!raw.all { it in '0'..'9' }) return null
        val parsed = raw.toLongOrNull() ?: Long.MAX_VALUE
        return parsed.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun extractActionNameFromHeader(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val unquoted = header.trim().trim('"')
        val hashIdx = unquoted.lastIndexOf('#')
        if (hashIdx < 0 || hashIdx >= unquoted.length - 1) return null
        return unquoted.substring(hashIdx + 1).trim().ifEmpty { null }
    }

    private fun parseSafeXml(xml: String): org.w3c.dom.Document? {
        // Explicit DOCTYPE/ENTITY guard for XML parsers (such as Android Expat) where
        // Xerces-specific feature flags may be unsupported.
        if (xml.contains("<!DOCTYPE", ignoreCase = true) || xml.contains("<!ENTITY", ignoreCase = true)) {
            return null
        }
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                // Defense-in-depth against XXE / billion-laughs payloads from LAN peers.
                runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { isXIncludeAware = false }
                runCatching { isExpandEntityReferences = false }
            }
            val builder = factory.newDocumentBuilder().apply {
                setEntityResolver(EntityResolver { _, _ -> InputSource(StringReader("")) })
                setErrorHandler(SilentErrorHandler)
            }
            builder.parse(InputSource(StringReader(xml)))
        }.getOrNull()
    }

    private object SilentErrorHandler : ErrorHandler {
        override fun warning(exception: SAXParseException) = Unit
        override fun error(exception: SAXParseException) {
            throw exception
        }
        override fun fatalError(exception: SAXParseException) {
            throw exception
        }
    }

    private fun findActionElement(root: Element?): Element? {
        if (root == null) return null
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val local = node.localName ?: node.nodeName.substringAfter(':')
                if (local.equals("Body", ignoreCase = true)) {
                    val bodyChildren = node.childNodes
                    for (j in 0 until bodyChildren.length) {
                        val actionNode = bodyChildren.item(j)
                        if (actionNode.nodeType == Node.ELEMENT_NODE) {
                            return actionNode as Element
                        }
                    }
                }
            }
        }
        return null
    }

    private fun extractChildTextMap(element: Element?): Map<String, String> {
        if (element == null) return emptyMap()
        val result = LinkedHashMap<String, String>()
        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val key = node.localName ?: node.nodeName.substringAfter(':')
                result[key] = node.textContent?.trim().orEmpty()
            }
        }
        return result
    }
}
