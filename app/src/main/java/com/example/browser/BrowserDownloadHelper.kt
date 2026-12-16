package com.example.browser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadStatus

data class SystemDownloadState(
    val status: DownloadStatus,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val localUri: String?
)

object BrowserDownloadHelper {

    fun enqueueDownload(
        context: Context,
        url: String,
        userAgent: String? = null,
        contentDisposition: String? = null,
        mimeType: String? = null
    ): Result<DownloadEntity> {
        return runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val resolvedMime = mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: "application/octet-stream"
            val guessedName = URLUtil.guessFileName(url, contentDisposition, resolvedMime)
                .ifBlank { "download_${System.currentTimeMillis()}" }

            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(guessedName)
                setDescription("Downloading via AA browse")
                setMimeType(resolvedMime)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)

                val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                if (!cookies.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookies)
                }
                if (!userAgent.isNullOrBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, guessedName)
                } else {
                    setDestinationInExternalFilesDir(
                        context,
                        Environment.DIRECTORY_DOWNLOADS,
                        guessedName
                    )
                }
            }

            val downloadId = dm.enqueue(request)
            DownloadEntity(
                systemDownloadId = downloadId,
                url = url,
                fileName = guessedName,
                mimeType = resolvedMime,
                status = DownloadStatus.RUNNING.name
            )
        }
    }

    fun queryDownloadState(context: Context, systemDownloadId: Long): SystemDownloadState? {
        if (systemDownloadId <= 0L) return null
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(systemDownloadId)
        dm.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val bytesIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)

            val rawStatus = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_FAILED
            val downloaded = if (bytesIdx >= 0) cursor.getLong(bytesIdx) else 0L
            val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
            val localUri = if (uriIdx >= 0) cursor.getString(uriIdx) else null

            val status = when (rawStatus) {
                DownloadManager.STATUS_PENDING -> DownloadStatus.PENDING
                DownloadManager.STATUS_RUNNING -> DownloadStatus.RUNNING
                DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.SUCCESSFUL
                else -> DownloadStatus.FAILED
            }

            return SystemDownloadState(
                status = status,
                downloadedBytes = downloaded.coerceAtLeast(0L),
                totalBytes = total,
                localUri = localUri
            )
        }
        return null
    }

    fun openDownloadedFile(context: Context, item: DownloadEntity): Boolean {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val contentUri = runCatching { dm.getUriForDownloadedFile(item.systemDownloadId) }.getOrNull()
            ?: item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: return false

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, item.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun shareDownloadedFile(context: Context, item: DownloadEntity): Boolean {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val contentUri = runCatching { dm.getUriForDownloadedFile(item.systemDownloadId) }.getOrNull()
            ?: item.localUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?: return false

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, item.fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun removeSystemDownload(context: Context, systemDownloadId: Long) {
        if (systemDownloadId <= 0L) return
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        runCatching { dm.remove(systemDownloadId) }
    }
}
