package com.openupnp.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.openupnp.core.dlna.MimeAndDlnaProfile
import com.openupnp.core.model.MediaIndexSnapshot
import com.openupnp.core.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicInteger

sealed interface SafIndexResult {
    data class Success(val snapshot: MediaIndexSnapshot) : SafIndexResult
    data object FolderMissing : SafIndexResult
    data object FolderInvalidOrRevoked : SafIndexResult
}

class SafMediaIndexer(private val context: Context) {
    private val updateCounter = AtomicInteger(1)
    private val indexMutex = Mutex()

    @Volatile
    private var cachedUri: String? = null

    @Volatile
    private var cachedSubfolders: Boolean = true

    @Volatile
    private var cachedSnapshot: MediaIndexSnapshot = MediaIndexSnapshot()

    fun currentSnapshot(): MediaIndexSnapshot = cachedSnapshot

    fun hasValidPersistedGrant(treeUriString: String?): Boolean {
        if (treeUriString.isNullOrBlank()) return false
        val target = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == target && perm.isReadPermission
        }
    }

    suspend fun indexFolder(
        treeUriString: String?,
        includeSubfolders: Boolean,
        forceRefresh: Boolean = false,
    ): SafIndexResult = indexMutex.withLock {
        withContext(Dispatchers.IO) {
        if (treeUriString.isNullOrBlank()) {
            cachedUri = null
            cachedSnapshot = MediaIndexSnapshot()
            return@withContext SafIndexResult.FolderMissing
        }

        if (!forceRefresh && cachedUri == treeUriString && cachedSubfolders == includeSubfolders && cachedSnapshot.items.isNotEmpty()) {
            return@withContext SafIndexResult.Success(cachedSnapshot)
        }

        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull()
        if (treeUri == null || !hasValidPersistedGrant(treeUriString)) {
            clearCache()
            return@withContext SafIndexResult.FolderInvalidOrRevoked
        }

        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rootDocId == null) {
            clearCache()
            return@withContext SafIndexResult.FolderInvalidOrRevoked
        }

        val items = ArrayList<MediaItem>(64)
        val visitedDirs = HashSet<String>()
        val queue = ArrayDeque<Pair<String, String>>()
        val sha256 = MessageDigest.getInstance("SHA-256")
        queue.add(rootDocId to "")
        visitedDirs.add(rootDocId)

        var rootAccessible = false
        var scannedAnyRoot = false

        while (queue.isNotEmpty() && items.size < MAX_INDEXED_ITEMS) {
            currentCoroutineContext().ensureActive()
            val (currentDocId, relativePrefix) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)

            val querySucceeded = runCatching {
                context.contentResolver.query(
                    childrenUri,
                    DOCUMENT_PROJECTION,
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (!scannedAnyRoot) {
                        rootAccessible = true
                        scannedAnyRoot = true
                    }
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext() && items.size < MAX_INDEXED_ITEMS) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else null
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                        val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L

                        if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                        if (name.startsWith(".")) continue

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (includeSubfolders && visitedDirs.size < MAX_INDEXED_DIRS && visitedDirs.add(docId)) {
                                val nextPrefix = if (relativePrefix.isEmpty()) name else "$relativePrefix/$name"
                                queue.add(docId to nextPrefix)
                            }
                            continue
                        }

                        val spec = MimeAndDlnaProfile.resolve(name, mime) ?: continue
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        items.add(
                            MediaItem(
                                id = stableMediaId(docId, sha256),
                                documentUri = docUri.toString(),
                                displayName = name,
                                mimeType = spec.mimeType,
                                mediaType = spec.mediaType,
                                sizeBytes = size.coerceAtLeast(0L),
                                lastModifiedMs = modified,
                                relativePath = relativePrefix,
                            ),
                        )
                    }
                } != null
            }.getOrDefault(false)

            if (!querySucceeded && !scannedAnyRoot) {
                clearCache()
                return@withContext SafIndexResult.FolderInvalidOrRevoked
            }
        }

        if (!rootAccessible) {
            clearCache()
            return@withContext SafIndexResult.FolderInvalidOrRevoked
        }

        val snapshot = MediaIndexSnapshot.create(
            items = items,
            systemUpdateId = updateCounter.incrementAndGet(),
        )
        cachedUri = treeUriString
        cachedSubfolders = includeSubfolders
        cachedSnapshot = snapshot
        SafIndexResult.Success(snapshot)
        }
    }

    private fun clearCache() {
        cachedUri = null
        cachedSnapshot = MediaIndexSnapshot()
    }

    private fun stableMediaId(documentId: String, sha256: MessageDigest): String {
        sha256.reset()
        val digest = sha256.digest(documentId.toByteArray(StandardCharsets.UTF_8))
        // 128-bit truncated SHA-256 (32 hex chars) provides strong collision resistance.
        val sb = StringBuilder(32)
        for (i in 0 until 16) {
            val v = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    companion object {
        private const val HEX_CHARS = "0123456789abcdef"
        private const val MAX_INDEXED_DIRS = 2_000
        private const val MAX_INDEXED_ITEMS = 25_000

        private val DOCUMENT_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    }
}
