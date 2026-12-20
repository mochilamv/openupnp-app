package com.openupnp.core.dlna

import com.openupnp.core.model.MediaIndexSnapshot
import com.openupnp.core.model.MediaItem
import com.openupnp.core.model.MediaType
import com.openupnp.core.model.ServerConfig
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class ContainerLabels(
    val root: String = "OpenUPnP",
    val all: String = "Todos",
    val videos: String = "Videos",
    val audio: String = "Audios",
    val images: String = "Imagens",
)

data class BrowseOutput(
    val didlLiteXml: String,
    val numberReturned: Int,
    val totalMatches: Int,
    val updateId: Int,
)

object UpnpConstants {
    const val DEVICE_TYPE_MEDIA_SERVER = "urn:schemas-upnp-org:device:MediaServer:1"
    const val SERVICE_TYPE_CONTENT_DIRECTORY = "urn:schemas-upnp-org:service:ContentDirectory:1"
    const val SERVICE_ID_CONTENT_DIRECTORY = "urn:upnp-org:serviceId:ContentDirectory"
    const val SERVICE_TYPE_CONNECTION_MANAGER = "urn:schemas-upnp-org:service:ConnectionManager:1"
    const val SERVICE_ID_CONNECTION_MANAGER = "urn:upnp-org:serviceId:ConnectionManager"

    const val PATH_DEVICE_XML = "/device.xml"
    const val PATH_DESCRIPTION_XML = "/description.xml"
    const val PATH_SCPD_CONTENT_DIRECTORY = "/scpd/ContentDirectory.xml"
    const val PATH_SCPD_CONNECTION_MANAGER = "/scpd/ConnectionManager.xml"
    const val PATH_CTL_CONTENT_DIRECTORY = "/ctl/ContentDirectory"
    const val PATH_CTL_CONNECTION_MANAGER = "/ctl/ConnectionManager"
    const val PATH_EVENT_CONTENT_DIRECTORY = "/evt/ContentDirectory"
    const val PATH_EVENT_CONNECTION_MANAGER = "/evt/ConnectionManager"
    const val PATH_MEDIA_PREFIX = "/media/"

    const val CONTAINER_ROOT = "0"
    const val CONTAINER_ALL = "all"
    const val CONTAINER_VIDEO = "video"
    const val CONTAINER_AUDIO = "audio"
    const val CONTAINER_IMAGE = "image"
}

object UpnpXmlBuilder {
    fun buildDeviceDescription(config: ServerConfig, baseUrl: String): String {
        val friendlyName = XmlEscaper.escape(config.effectiveFriendlyName)
        val udn = XmlEscaper.escape(config.udn)
        val safeBase = XmlEscaper.escape(baseUrl.trimEnd('/'))
        return """<?xml version="1.0" encoding="UTF-8"?>
<root xmlns="urn:schemas-upnp-org:device-1-0" xmlns:dlna="urn:schemas-dlna-org:device-1-0">
  <specVersion>
    <major>1</major>
    <minor>0</minor>
  </specVersion>
  <device>
    <deviceType>${UpnpConstants.DEVICE_TYPE_MEDIA_SERVER}</deviceType>
    <dlna:X_DLNADOC>DMS-1.50</dlna:X_DLNADOC>
    <friendlyName>$friendlyName</friendlyName>
    <manufacturer>OpenUPnP</manufacturer>
    <manufacturerURL>$safeBase</manufacturerURL>
    <modelDescription>Local UPnP AV / DLNA Digital Media Server</modelDescription>
    <modelName>OpenUPnP Android</modelName>
    <modelNumber>1.0</modelNumber>
    <serialNumber>$udn</serialNumber>
    <UDN>uuid:$udn</UDN>
    <serviceList>
      <service>
        <serviceType>${UpnpConstants.SERVICE_TYPE_CONTENT_DIRECTORY}</serviceType>
        <serviceId>${UpnpConstants.SERVICE_ID_CONTENT_DIRECTORY}</serviceId>
        <SCPDURL>${UpnpConstants.PATH_SCPD_CONTENT_DIRECTORY}</SCPDURL>
        <controlURL>${UpnpConstants.PATH_CTL_CONTENT_DIRECTORY}</controlURL>
        <eventSubURL>${UpnpConstants.PATH_EVENT_CONTENT_DIRECTORY}</eventSubURL>
      </service>
      <service>
        <serviceType>${UpnpConstants.SERVICE_TYPE_CONNECTION_MANAGER}</serviceType>
        <serviceId>${UpnpConstants.SERVICE_ID_CONNECTION_MANAGER}</serviceId>
        <SCPDURL>${UpnpConstants.PATH_SCPD_CONNECTION_MANAGER}</SCPDURL>
        <controlURL>${UpnpConstants.PATH_CTL_CONNECTION_MANAGER}</controlURL>
        <eventSubURL>${UpnpConstants.PATH_EVENT_CONNECTION_MANAGER}</eventSubURL>
      </service>
    </serviceList>
  </device>
</root>"""
    }

    fun buildContentDirectoryScpd(): String = """<?xml version="1.0" encoding="UTF-8"?>
<scpd xmlns="urn:schemas-upnp-org:service-1-0">
  <specVersion>
    <major>1</major>
    <minor>0</minor>
  </specVersion>
  <actionList>
    <action>
      <name>GetSearchCapabilities</name>
      <argumentList>
        <argument>
          <name>SearchCaps</name>
          <direction>out</direction>
          <relatedStateVariable>SearchCapabilities</relatedStateVariable>
        </argument>
      </argumentList>
    </action>
    <action>
      <name>GetSortCapabilities</name>
      <argumentList>
        <argument>
          <name>SortCaps</name>
          <direction>out</direction>
          <relatedStateVariable>SortCapabilities</relatedStateVariable>
        </argument>
      </argumentList>
    </action>
    <action>
      <name>GetSystemUpdateID</name>
      <argumentList>
        <argument>
          <name>Id</name>
          <direction>out</direction>
          <relatedStateVariable>SystemUpdateID</relatedStateVariable>
        </argument>
      </argumentList>
    </action>
    <action>
      <name>Browse</name>
      <argumentList>
        <argument>
          <name>ObjectID</name>
          <direction>in</direction>
          <relatedStateVariable>A_ARG_TYPE_ObjectID</relatedStateVariable>
        </argument>
        <argument>
          <name>BrowseFlag</name>
          <direction>in</direction>
          <relatedStateVariable>A_ARG_TYPE_BrowseFlag</relatedStateVariable>
        </argument>
        <argument>
          <name>Filter</name>
          <direction>in</direction>
          <relatedStateVariable>A_ARG_TYPE_Filter</relatedStateVariable>
        </argument>
        <argument>
          <name>StartingIndex</name>
          <direction>in</direction>
          <relatedStateVariable>A_ARG_TYPE_Index</relatedStateVariable>
        </argument>
        <argument>
          <name>RequestedCount</name>
          <direction>in</direction>
          <relatedStateVariable>A_ARG_TYPE_Count</relatedStateVariable>
        </argument>
        <argument>
          <name>SortCriteria</name>
          <direction>in</direction>
          <relatedStateVariable>A_ARG_TYPE_SortCriteria</relatedStateVariable>
        </argument>
        <argument>
          <name>Result</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_Result</relatedStateVariable>
        </argument>
        <argument>
          <name>NumberReturned</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_Count</relatedStateVariable>
        </argument>
        <argument>
          <name>TotalMatches</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_Count</relatedStateVariable>
        </argument>
        <argument>
          <name>UpdateID</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_UpdateID</relatedStateVariable>
        </argument>
      </argumentList>
    </action>
  </actionList>
  <serviceStateTable>
    <stateVariable sendEvents="no">
      <name>SearchCapabilities</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>SortCapabilities</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="yes">
      <name>SystemUpdateID</name>
      <dataType>ui4</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_ObjectID</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_Result</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_BrowseFlag</name>
      <dataType>string</dataType>
      <allowedValueList>
        <allowedValue>BrowseMetadata</allowedValue>
        <allowedValue>BrowseDirectChildren</allowedValue>
      </allowedValueList>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_Filter</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_SortCriteria</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_Index</name>
      <dataType>ui4</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_Count</name>
      <dataType>ui4</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_UpdateID</name>
      <dataType>ui4</dataType>
    </stateVariable>
  </serviceStateTable>
</scpd>"""

    fun buildConnectionManagerScpd(): String = """<?xml version="1.0" encoding="UTF-8"?>
<scpd xmlns="urn:schemas-upnp-org:service-1-0">
  <specVersion>
    <major>1</major>
    <minor>0</minor>
  </specVersion>
  <actionList>
    <action>
      <name>GetProtocolInfo</name>
      <argumentList>
        <argument>
          <name>Source</name>
          <direction>out</direction>
          <relatedStateVariable>SourceProtocolInfo</relatedStateVariable>
        </argument>
        <argument>
          <name>Sink</name>
          <direction>out</direction>
          <relatedStateVariable>SinkProtocolInfo</relatedStateVariable>
        </argument>
      </argumentList>
    </action>
    <action>
      <name>GetCurrentConnectionIDs</name>
      <argumentList>
        <argument>
          <name>ConnectionIDs</name>
          <direction>out</direction>
          <relatedStateVariable>CurrentConnectionIDs</relatedStateVariable>
        </argument>
      </argumentList>
    </action>
    <action>
      <name>GetCurrentConnectionInfo</name>
      <argumentList>
        <argument>
          <name>ConnectionID</name>
          <direction>in</direction>
          <relatedStateVariable>A_ARG_TYPE_ConnectionID</relatedStateVariable>
        </argument>
        <argument>
          <name>RcsID</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_RcsID</relatedStateVariable>
        </argument>
        <argument>
          <name>AVTransportID</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_AVTransportID</relatedStateVariable>
        </argument>
        <argument>
          <name>ProtocolInfo</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_ProtocolInfo</relatedStateVariable>
        </argument>
        <argument>
          <name>PeerConnectionManager</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_ConnectionManager</relatedStateVariable>
        </argument>
        <argument>
          <name>PeerConnectionID</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_ConnectionID</relatedStateVariable>
        </argument>
        <argument>
          <name>Direction</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_Direction</relatedStateVariable>
        </argument>
        <argument>
          <name>Status</name>
          <direction>out</direction>
          <relatedStateVariable>A_ARG_TYPE_ConnectionStatus</relatedStateVariable>
        </argument>
      </argumentList>
    </action>
  </actionList>
  <serviceStateTable>
    <stateVariable sendEvents="yes">
      <name>SourceProtocolInfo</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="yes">
      <name>SinkProtocolInfo</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="yes">
      <name>CurrentConnectionIDs</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_ConnectionStatus</name>
      <dataType>string</dataType>
      <allowedValueList>
        <allowedValue>OK</allowedValue>
        <allowedValue>ContentFormatMismatch</allowedValue>
        <allowedValue>InsufficientBandwidth</allowedValue>
        <allowedValue>UnreliableChannel</allowedValue>
        <allowedValue>Unknown</allowedValue>
      </allowedValueList>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_ConnectionManager</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_Direction</name>
      <dataType>string</dataType>
      <allowedValueList>
        <allowedValue>Input</allowedValue>
        <allowedValue>Output</allowedValue>
      </allowedValueList>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_ProtocolInfo</name>
      <dataType>string</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_ConnectionID</name>
      <dataType>i4</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_AVTransportID</name>
      <dataType>i4</dataType>
    </stateVariable>
    <stateVariable sendEvents="no">
      <name>A_ARG_TYPE_RcsID</name>
      <dataType>i4</dataType>
    </stateVariable>
  </serviceStateTable>
</scpd>"""

    fun buildBrowseOutput(
        objectId: String,
        browseFlag: BrowseFlag,
        startingIndex: Int,
        requestedCount: Int,
        snapshot: MediaIndexSnapshot,
        baseUrl: String,
        labels: ContainerLabels = ContainerLabels(),
        sortCriteria: String = "",
    ): BrowseOutput? {
        val safeStart = startingIndex.coerceAtLeast(0)
        val safeRequested = requestedCount.coerceAtLeast(0)

        return when (browseFlag) {
            BrowseFlag.BROWSE_METADATA -> buildBrowseMetadata(
                objectId = objectId,
                snapshot = snapshot,
                baseUrl = baseUrl,
                labels = labels,
            )

            BrowseFlag.BROWSE_DIRECT_CHILDREN -> buildBrowseChildren(
                objectId = objectId,
                startingIndex = safeStart,
                requestedCount = safeRequested,
                snapshot = snapshot,
                baseUrl = baseUrl,
                labels = labels,
                sortCriteria = sortCriteria,
            )
        }
    }

    private fun buildBrowseMetadata(
        objectId: String,
        snapshot: MediaIndexSnapshot,
        baseUrl: String,
        labels: ContainerLabels,
    ): BrowseOutput? {
        val body = when (objectId) {
            UpnpConstants.CONTAINER_ROOT -> buildContainerXml(
                id = UpnpConstants.CONTAINER_ROOT,
                parentId = "-1",
                title = labels.root,
                childCount = buildRootContainers(snapshot, labels).size,
            )

            UpnpConstants.CONTAINER_ALL -> buildContainerXml(
                id = UpnpConstants.CONTAINER_ALL,
                parentId = UpnpConstants.CONTAINER_ROOT,
                title = labels.all,
                childCount = snapshot.counts.total,
            )

            UpnpConstants.CONTAINER_VIDEO -> buildContainerXml(
                id = UpnpConstants.CONTAINER_VIDEO,
                parentId = UpnpConstants.CONTAINER_ROOT,
                title = labels.videos,
                childCount = snapshot.counts.videos,
            )

            UpnpConstants.CONTAINER_AUDIO -> buildContainerXml(
                id = UpnpConstants.CONTAINER_AUDIO,
                parentId = UpnpConstants.CONTAINER_ROOT,
                title = labels.audio,
                childCount = snapshot.counts.audio,
            )

            UpnpConstants.CONTAINER_IMAGE -> buildContainerXml(
                id = UpnpConstants.CONTAINER_IMAGE,
                parentId = UpnpConstants.CONTAINER_ROOT,
                title = labels.images,
                childCount = snapshot.counts.images,
            )

            else -> {
                val item = snapshot.byId[objectId] ?: return null
                buildItemXml(
                    item = item,
                    parentId = parentContainerFor(item.mediaType),
                    baseUrl = baseUrl,
                )
            }
        }
        return BrowseOutput(
            didlLiteXml = wrapDidlLite(body),
            numberReturned = 1,
            totalMatches = 1,
            updateId = snapshot.systemUpdateId,
        )
    }

    private fun buildBrowseChildren(
        objectId: String,
        startingIndex: Int,
        requestedCount: Int,
        snapshot: MediaIndexSnapshot,
        baseUrl: String,
        labels: ContainerLabels,
        sortCriteria: String,
    ): BrowseOutput? {
        if (objectId == UpnpConstants.CONTAINER_ROOT) {
            val containers = buildRootContainers(snapshot, labels)
            val slice = slicePage(containers, startingIndex, requestedCount)
            return BrowseOutput(
                didlLiteXml = wrapDidlLite(slice.joinToString("")),
                numberReturned = slice.size,
                totalMatches = containers.size,
                updateId = snapshot.systemUpdateId,
            )
        }

        val rawItems = when (objectId) {
            UpnpConstants.CONTAINER_ALL -> snapshot.items
            UpnpConstants.CONTAINER_VIDEO -> snapshot.items.filter { it.mediaType == MediaType.VIDEO }
            UpnpConstants.CONTAINER_AUDIO -> snapshot.items.filter { it.mediaType == MediaType.AUDIO }
            UpnpConstants.CONTAINER_IMAGE -> snapshot.items.filter { it.mediaType == MediaType.IMAGE }
            else -> return null
        }

        val items = sortItems(rawItems, sortCriteria)
        val page = slicePage(items, startingIndex, requestedCount)
        val xmlBuilder = StringBuilder(page.size * 256)
        for (item in page) {
            xmlBuilder.append(buildItemXml(item = item, parentId = objectId, baseUrl = baseUrl))
        }
        return BrowseOutput(
            didlLiteXml = wrapDidlLite(xmlBuilder.toString()),
            numberReturned = page.size,
            totalMatches = items.size,
            updateId = snapshot.systemUpdateId,
        )
    }

    internal fun sortItems(items: List<MediaItem>, sortCriteria: String): List<MediaItem> {
        if (items.size <= 1 || sortCriteria.isBlank()) return items
        val tokens = sortCriteria.split(',')
            .map { it.trim() }
            .filter { it.length >= 2 && (it[0] == '+' || it[0] == '-') }
            .mapNotNull { token ->
                val asc = token[0] == '+'
                val prop = token.substring(1).trim().lowercase()
                if (prop == "dc:title" || prop == "upnp:class") prop to asc else null
            }
        if (tokens.isEmpty()) return items

        return items.sortedWith { a, b ->
            for ((prop, asc) in tokens) {
                val cmp = when (prop) {
                    "dc:title" -> a.displayName.lowercase().compareTo(b.displayName.lowercase())
                    "upnp:class" -> upnpClassFor(a).compareTo(upnpClassFor(b))
                    else -> 0
                }
                if (cmp != 0) return@sortedWith if (asc) cmp else -cmp
            }
            a.id.compareTo(b.id)
        }
    }

    private fun upnpClassFor(item: MediaItem): String {
        val spec = MimeAndDlnaProfile.resolve(item.displayName, item.mimeType)
            ?: MimeAndDlnaProfile.resolveByMime(item.mimeType)
        return spec.upnpClass
    }

    private fun buildRootContainers(
        snapshot: MediaIndexSnapshot,
        labels: ContainerLabels,
    ): List<String> = buildList {
        if (snapshot.counts.total > 0) {
            add(buildContainerXml(UpnpConstants.CONTAINER_ALL, UpnpConstants.CONTAINER_ROOT, labels.all, snapshot.counts.total))
        }
        if (snapshot.counts.videos > 0) {
            add(buildContainerXml(UpnpConstants.CONTAINER_VIDEO, UpnpConstants.CONTAINER_ROOT, labels.videos, snapshot.counts.videos))
        }
        if (snapshot.counts.audio > 0) {
            add(buildContainerXml(UpnpConstants.CONTAINER_AUDIO, UpnpConstants.CONTAINER_ROOT, labels.audio, snapshot.counts.audio))
        }
        if (snapshot.counts.images > 0) {
            add(buildContainerXml(UpnpConstants.CONTAINER_IMAGE, UpnpConstants.CONTAINER_ROOT, labels.images, snapshot.counts.images))
        }
    }

    private fun <T> slicePage(list: List<T>, startingIndex: Int, requestedCount: Int): List<T> {
        if (startingIndex >= list.size) return emptyList()
        val endExclusive = if (requestedCount == 0) {
            list.size
        } else {
            (startingIndex.toLong() + requestedCount.toLong()).coerceAtMost(list.size.toLong()).toInt()
        }
        return list.subList(startingIndex, endExclusive)
    }

    private fun parentContainerFor(type: MediaType): String = when (type) {
        MediaType.VIDEO -> UpnpConstants.CONTAINER_VIDEO
        MediaType.AUDIO -> UpnpConstants.CONTAINER_AUDIO
        MediaType.IMAGE -> UpnpConstants.CONTAINER_IMAGE
    }

    private fun wrapDidlLite(content: String): String =
        """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">$content</DIDL-Lite>"""

    private fun buildContainerXml(id: String, parentId: String, title: String, childCount: Int): String =
        """<container id="${XmlEscaper.escape(id)}" parentID="${XmlEscaper.escape(parentId)}" restricted="1" searchable="0" childCount="$childCount"><dc:title>${XmlEscaper.escape(title)}</dc:title><upnp:class>object.container.storageFolder</upnp:class></container>"""

    private fun buildItemXml(item: MediaItem, parentId: String, baseUrl: String): String {
        val spec = MimeAndDlnaProfile.resolve(item.displayName, item.mimeType)
            ?: MimeAndDlnaProfile.resolveByMime(item.mimeType)
        val encodedFileName = URLEncoder.encode(item.displayName, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        val mediaUrl = "${baseUrl.trimEnd('/')}${UpnpConstants.PATH_MEDIA_PREFIX}${item.id}/$encodedFileName"
        val sizeAttr = if (item.sizeBytes >= 0L) """ size="${item.sizeBytes}"""" else ""
        return """<item id="${XmlEscaper.escape(item.id)}" parentID="${XmlEscaper.escape(parentId)}" restricted="1"><dc:title>${XmlEscaper.escape(item.displayName)}</dc:title><upnp:class>${spec.upnpClass}</upnp:class><res protocolInfo="${XmlEscaper.escape(spec.protocolInfo)}"$sizeAttr>${XmlEscaper.escape(mediaUrl)}</res></item>"""
    }

    fun buildSoapResponse(serviceType: String, actionName: String, bodyElementsXml: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:${actionName}Response xmlns:u="$serviceType">
      $bodyElementsXml
    </u:${actionName}Response>
  </s:Body>
</s:Envelope>"""

    fun buildSoapFault(errorCode: Int, errorDescription: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <s:Fault>
      <faultcode>s:Client</faultcode>
      <faultstring>UPnPError</faultstring>
      <detail>
        <UPnPError xmlns="urn:schemas-upnp-org:control-1-0">
          <errorCode>$errorCode</errorCode>
          <errorDescription>${XmlEscaper.escape(errorDescription)}</errorDescription>
        </UPnPError>
      </detail>
    </s:Fault>
  </s:Body>
</s:Envelope>"""
}
