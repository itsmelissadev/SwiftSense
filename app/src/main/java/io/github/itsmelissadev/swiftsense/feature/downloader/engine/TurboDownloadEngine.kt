package io.github.itsmelissadev.swiftsense.feature.downloader.engine

import android.content.Context
import android.os.Environment
import android.util.Log
import io.github.itsmelissadev.swiftsense.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

object TurboDownloadEngine {

    private const val TAG = "TurboDownloadEngine"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val cancelledTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val pausedTaskIds = ConcurrentHashMap.newKeySet<String>()

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private data class ProbeInfo(
        val fileName: String,
        val fileSize: Long,
        val rangeSupported: Boolean,
        val resolvedUrl: String
    )

    fun getDownloadDir(context: Context): File {
        return try {
            val publicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val dir = File(publicDir, "SwiftSense")
            if (!dir.exists()) {
                dir.mkdirs()
            }
            if (dir.exists() && dir.canWrite()) {
                val testFile = File(dir, ".probe_${System.currentTimeMillis()}")
                if (testFile.createNewFile()) {
                    testFile.delete()
                    dir
                } else {
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                }
            } else {
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
            }
        } catch (e: Exception) {
            Log.w(TAG, "Falling back to app-specific downloads dir", e)
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        }
    }

    fun openReliableConnection(
        rawUrl: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        maxRedirects: Int = 10
    ): Pair<HttpURLConnection, String> {
        var currentUrl = rawUrl
        var redirects = 0
        var cookies: String? = null

        while (redirects < maxRedirects) {
            if (BuildConfig.IS_PLAY_STORE && currentUrl.startsWith("http://", ignoreCase = true)) {
                throw SecurityException("Unencrypted HTTP downloads are blocked in Play Store builds")
            }

            val url = URL(currentUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = false
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                )
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Language", "en-US,en;q=0.9,tr;q=0.8")
                setRequestProperty("Accept-Encoding", "identity")
                if (!cookies.isNullOrBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }

            val setCookie = conn.getHeaderField("Set-Cookie")
            if (!setCookie.isNullOrBlank()) {
                val cookiePart = setCookie.substringBefore(";")
                cookies = if (cookies == null) cookiePart else "$cookies; $cookiePart"
            }

            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                runCatching { conn.disconnect() }
                if (!location.isNullOrBlank()) {
                    currentUrl = if (location.startsWith("http://", ignoreCase = true) || location.startsWith("https://", ignoreCase = true)) {
                        location
                    } else {
                        URL(url, location).toString()
                    }
                    Log.d(TAG, "Redirect ($code) -> $currentUrl")
                    redirects++
                    continue
                }
            }
            return Pair(conn, currentUrl)
        }
        throw IOException("Too many redirects ($maxRedirects)")
    }

    private suspend fun probeUrlInternal(rawUrl: String): Result<ProbeInfo> = withContext(Dispatchers.IO) {
        try {
            var resolvedUrl = rawUrl
            var size = -1L
            var disposition: String? = null
            var rangeSupported = false

            try {
                val (headConn, finalUrl) = openReliableConnection(rawUrl, "HEAD")
                resolvedUrl = finalUrl
                val code = headConn.responseCode
                Log.d(TAG, "HEAD $resolvedUrl -> HTTP $code, length=${headConn.contentLengthLong}")
                if (code in 200..299) {
                    size = headConn.contentLengthLong
                    disposition = headConn.getHeaderField("Content-Disposition")
                    val acceptRanges = headConn.getHeaderField("Accept-Ranges")
                    if (acceptRanges.equals("bytes", ignoreCase = true)) {
                        rangeSupported = true
                    }
                }
                runCatching { headConn.disconnect() }
            } catch (e: SecurityException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "HEAD probe failed for $rawUrl: ${e.message}")
            }

            if (size <= 0 || !rangeSupported) {
                try {
                    val (getConn, finalUrl) = openReliableConnection(
                        resolvedUrl,
                        "GET",
                        mapOf("Range" to "bytes=0-0")
                    )
                    resolvedUrl = finalUrl
                    val code = getConn.responseCode
                    Log.d(TAG, "Range probe $resolvedUrl -> HTTP $code, Content-Range=${getConn.getHeaderField("Content-Range")}")
                    if (code == HttpURLConnection.HTTP_PARTIAL) {
                        rangeSupported = true
                        val contentRange = getConn.getHeaderField("Content-Range")
                        if (contentRange != null && contentRange.contains("/")) {
                            val totalStr = contentRange.substringAfter("/").trim()
                            if (totalStr != "*") {
                                size = totalStr.toLongOrNull() ?: size
                            }
                        }
                    } else if (code == HttpURLConnection.HTTP_OK && size <= 0) {
                        size = getConn.contentLengthLong
                    }
                    if (disposition.isNullOrBlank()) {
                        disposition = getConn.getHeaderField("Content-Disposition")
                    }
                    runCatching { getConn.disconnect() }
                } catch (e: SecurityException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Range probe failed for $resolvedUrl: ${e.message}")
                }
            }

            var fileName = extractFileName(disposition, resolvedUrl)
            if (fileName.isBlank()) {
                fileName = "download_" + System.currentTimeMillis()
            }
            fileName = sanitizeFileName(fileName)

            Result.success(
                ProbeInfo(
                    fileName = fileName,
                    fileSize = size,
                    rangeSupported = rangeSupported,
                    resolvedUrl = resolvedUrl
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "probeUrl failed for $rawUrl", e)
            Result.failure(e)
        }
    }

    fun startDownload(
        context: Context,
        url: String,
        suggestedName: String? = null,
        threadCount: Int = 8
    ): String {
        val id = UUID.randomUUID().toString()
        cancelledTaskIds.remove(id)
        pausedTaskIds.remove(id)
        val initialCategory = detectCategory(suggestedName ?: url)
        val fallbackName = extractFileName(null, url).ifBlank { "download_${System.currentTimeMillis()}" }
        val sanitizedFallback = sanitizeFileName(fallbackName)

        val initialTask = DownloadTask(
            id = id,
            url = url,
            fileName = suggestedName ?: sanitizedFallback,
            fileSize = 0L,
            downloadedBytes = 0L,
            status = DownloadStatus.CONNECTING,
            speedBytesPerSec = 0L,
            threadCount = threadCount.coerceIn(1, 16),
            category = initialCategory
        )

        updateTask(initialTask)

        val job = scope.launch {
            executeDownload(context.applicationContext, id, url, suggestedName, threadCount.coerceIn(1, 16))
        }
        activeJobs[id] = job
        return id
    }

    fun pauseDownload(id: String) {
        pausedTaskIds.add(id)
        val job = activeJobs.remove(id)
        job?.cancel()
        val current = _tasks.value.find { it.id == id } ?: return
        if (current.status == DownloadStatus.DOWNLOADING || current.status == DownloadStatus.CONNECTING) {
            updateTask(current.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
        }
    }

    fun resumeDownload(context: Context, id: String) {
        val current = _tasks.value.find { it.id == id } ?: return
        if (current.status != DownloadStatus.PAUSED && current.status != DownloadStatus.FAILED) return

        cancelledTaskIds.remove(id)
        pausedTaskIds.remove(id)

        val job = scope.launch {
            executeDownload(context.applicationContext, id, current.url, current.fileName, current.threadCount)
        }
        activeJobs[id] = job
    }

    fun cancelDownload(id: String) {
        cancelledTaskIds.add(id)
        pausedTaskIds.remove(id)
        val job = activeJobs.remove(id)
        val filePath = _tasks.value.find { it.id == id }?.filePath
        _tasks.value = _tasks.value.filter { it.id != id }

        scope.launch {
            runCatching { job?.cancelAndJoin() }
            if (!filePath.isNullOrBlank()) {
                runCatching { File(filePath).delete() }
            }
        }
    }

    private suspend fun executeDownload(
        context: Context,
        taskId: String,
        rawUrl: String,
        customName: String?,
        requestedThreads: Int
    ) = withContext(Dispatchers.IO) {
        var task = _tasks.value.find { it.id == taskId } ?: return@withContext
        updateTask(task.copy(status = DownloadStatus.CONNECTING, errorMessage = null))

        val probeResult = probeUrlInternal(rawUrl)
        val probeException = probeResult.exceptionOrNull()
        if (probeException is SecurityException) {
            Log.e(TAG, "Blocked HTTP download in Play Store build: $rawUrl", probeException)
            updateTask(
                task.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = probeException.message,
                    speedBytesPerSec = 0L
                )
            )
            activeJobs.remove(taskId)
            return@withContext
        }

        val probe = probeResult.getOrNull()
        val targetUrl = probe?.resolvedUrl ?: rawUrl
        val candidateName = customName?.takeIf { it.isNotBlank() } ?: probe?.fileName ?: ("file_" + System.currentTimeMillis())
        val finalFileName = sanitizeFileName(candidateName)
        val fileSize = probe?.fileSize ?: -1L
        val rangeSupported = probe?.rangeSupported ?: false
        val downloadDir = getDownloadDir(context)
        val destinationFile = File(downloadDir, finalFileName)
        val category = detectCategory(finalFileName)

        if (fileSize <= 0 || !rangeSupported || requestedThreads <= 1 || fileSize < 1024 * 1024) {
            downloadSingleStream(
                taskId = taskId,
                rawUrl = targetUrl,
                destinationFile = destinationFile,
                category = category,
                fileName = finalFileName,
                knownSize = fileSize,
                resetFile = task.segments.isNotEmpty()
            )
            return@withContext
        }

        val existingSegments = task.segments
        val segments = if (existingSegments.isNotEmpty() && existingSegments.size == requestedThreads && destinationFile.exists() && destinationFile.length() == fileSize) {
            existingSegments
        } else {
            createSegments(fileSize, requestedThreads)
        }

        task = task.copy(
            fileName = finalFileName,
            fileSize = fileSize,
            category = category,
            filePath = destinationFile.absolutePath,
            segments = segments,
            status = DownloadStatus.DOWNLOADING,
            errorMessage = null
        )
        updateTask(task)

        val totalDownloaded = AtomicLong(segments.sumOf { it.downloadedBytes })
        var lastDownloaded = totalDownloaded.get()
        var lastTime = System.currentTimeMillis()

        val speedTrackerJob = launch {
            while (isActive) {
                delay(1000)
                val current = totalDownloaded.get()
                val now = System.currentTimeMillis()
                val timeDiff = (now - lastTime).coerceAtLeast(1)
                val speed = ((current - lastDownloaded) * 1000) / timeDiff
                lastDownloaded = current
                lastTime = now

                val t = _tasks.value.find { it.id == taskId } ?: break
                if (t.status == DownloadStatus.DOWNLOADING) {
                    updateTask(t.copy(downloadedBytes = current, speedBytesPerSec = speed, segments = segments.toList()))
                }
            }
        }

        val segmentFailure = AtomicReference<Throwable?>(null)

        try {
            destinationFile.parentFile?.mkdirs()
            RandomAccessFile(destinationFile, "rw").use { raf ->
                if (raf.length() != fileSize) {
                    raf.setLength(fileSize)
                }
            }

            val workerJobs = segments.map { segment ->
                launch {
                    var conn: HttpURLConnection? = null
                    var targetRaf: RandomAccessFile? = null
                    try {
                        val remainingStart = segment.startByte + segment.downloadedBytes
                        if (remainingStart > segment.endByte) return@launch

                        val (openedConn, _) = openReliableConnection(
                            rawUrl = targetUrl,
                            method = "GET",
                            headers = mapOf("Range" to "bytes=$remainingStart-${segment.endByte}")
                        )
                        conn = openedConn

                        val code = openedConn.responseCode
                        if (code != HttpURLConnection.HTTP_PARTIAL && code != HttpURLConnection.HTTP_OK) {
                            throw IOException("Segment ${segment.index} HTTP $code ${openedConn.responseMessage.orEmpty()}".trim())
                        }

                        targetRaf = RandomAccessFile(destinationFile, "rw")
                        targetRaf.seek(remainingStart)

                        openedConn.inputStream.use { stream ->
                            val buffer = ByteArray(16384)
                            while (isActive) {
                                val bytesRead = stream.read(buffer)
                                if (bytesRead == -1) break
                                targetRaf.write(buffer, 0, bytesRead)
                                segment.downloadedBytes += bytesRead
                                totalDownloaded.addAndGet(bytesRead.toLong())
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        if (isActive && !cancelledTaskIds.contains(taskId) && !pausedTaskIds.contains(taskId)) {
                            Log.e(TAG, "Segment ${segment.index} failed for $targetUrl", t)
                            segmentFailure.compareAndSet(null, t)
                        }
                    } finally {
                        runCatching { targetRaf?.close() }
                        runCatching { conn?.disconnect() }
                    }
                }
            }

            workerJobs.forEach { it.join() }
            speedTrackerJob.cancel()

            if (cancelledTaskIds.contains(taskId)) {
                return@withContext
            }

            if (pausedTaskIds.contains(taskId)) {
                val latest = _tasks.value.find { it.id == taskId } ?: task
                updateTask(latest.copy(downloadedBytes = totalDownloaded.get(), status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, segments = segments.toList()))
                return@withContext
            }

            val failure = segmentFailure.get()
            if (failure != null) {
                Log.w(TAG, "Multi-segment failed, falling back to single stream for $targetUrl: ${failure.message}")
                downloadSingleStream(
                    taskId = taskId,
                    rawUrl = targetUrl,
                    destinationFile = destinationFile,
                    category = category,
                    fileName = finalFileName,
                    knownSize = fileSize,
                    resetFile = true
                )
                return@withContext
            }

            val finalDownloaded = totalDownloaded.get()
            if (finalDownloaded >= fileSize) {
                val latest = _tasks.value.find { it.id == taskId } ?: task
                updateTask(
                    latest.copy(
                        downloadedBytes = fileSize,
                        status = DownloadStatus.COMPLETED,
                        speedBytesPerSec = 0L,
                        segments = segments.toList()
                    )
                )
            } else {
                Log.w(TAG, "Incomplete multi-segment ($finalDownloaded / $fileSize), falling back to single stream")
                downloadSingleStream(
                    taskId = taskId,
                    rawUrl = targetUrl,
                    destinationFile = destinationFile,
                    category = category,
                    fileName = finalFileName,
                    knownSize = fileSize,
                    resetFile = true
                )
            }
        } catch (e: CancellationException) {
            speedTrackerJob.cancel()
            if (!cancelledTaskIds.contains(taskId)) {
                val latest = _tasks.value.find { it.id == taskId } ?: task
                updateTask(latest.copy(downloadedBytes = totalDownloaded.get(), status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, segments = segments.toList()))
            }
        } catch (e: Throwable) {
            speedTrackerJob.cancel()
            if (cancelledTaskIds.contains(taskId)) return@withContext
            Log.e(TAG, "Download failed for $targetUrl", e)
            val latest = _tasks.value.find { it.id == taskId } ?: task
            updateTask(
                latest.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = e.message ?: e.javaClass.simpleName,
                    speedBytesPerSec = 0L
                )
            )
        } finally {
            activeJobs.remove(taskId)
        }
    }

    private suspend fun downloadSingleStream(
        taskId: String,
        rawUrl: String,
        destinationFile: File,
        category: FileCategory,
        fileName: String,
        knownSize: Long = -1L,
        resetFile: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (cancelledTaskIds.contains(taskId)) return@withContext

        if (resetFile && destinationFile.exists()) {
            runCatching { destinationFile.delete() }
        }

        val existingLength = if (destinationFile.exists()) destinationFile.length() else 0L
        var task = _tasks.value.find { it.id == taskId } ?: return@withContext
        task = task.copy(
            fileName = fileName,
            fileSize = knownSize,
            category = category,
            filePath = destinationFile.absolutePath,
            segments = emptyList(),
            status = DownloadStatus.DOWNLOADING,
            errorMessage = null
        )
        updateTask(task)

        val totalDownloaded = AtomicLong(0L)
        var lastDownloaded = 0L
        var lastTime = System.currentTimeMillis()

        val speedTrackerJob = launch {
            while (isActive) {
                delay(1000)
                val current = totalDownloaded.get()
                val now = System.currentTimeMillis()
                val timeDiff = (now - lastTime).coerceAtLeast(1)
                val speed = ((current - lastDownloaded) * 1000) / timeDiff
                lastDownloaded = current
                lastTime = now

                val t = _tasks.value.find { it.id == taskId } ?: break
                if (t.status == DownloadStatus.DOWNLOADING) {
                    updateTask(t.copy(downloadedBytes = current, speedBytesPerSec = speed))
                }
            }
        }

        var conn: HttpURLConnection? = null
        var fos: FileOutputStream? = null

        try {
            destinationFile.parentFile?.mkdirs()

            val headers = mutableMapOf<String, String>()
            if (existingLength > 0 && (knownSize <= 0 || existingLength < knownSize)) {
                headers["Range"] = "bytes=$existingLength-"
            }

            val (openedConn, finalUrl) = openReliableConnection(rawUrl, "GET", headers)
            conn = openedConn

            val code = openedConn.responseCode
            Log.d(TAG, "GET $finalUrl -> HTTP $code")
            if (code !in 200..299) {
                throw IOException("HTTP $code ${openedConn.responseMessage.orEmpty()}".trim())
            }

            val append = existingLength > 0 && code == HttpURLConnection.HTTP_PARTIAL
            if (append) {
                totalDownloaded.set(existingLength)
                lastDownloaded = existingLength
            }

            val contentLength = openedConn.contentLengthLong
            val actualSize = when {
                knownSize > 0 -> knownSize
                append && contentLength > 0 -> existingLength + contentLength
                contentLength > 0 -> contentLength
                else -> -1L
            }

            fos = FileOutputStream(destinationFile, append)
            openedConn.inputStream.use { input ->
                val buffer = ByteArray(16384)
                while (isActive) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    fos.write(buffer, 0, read)
                    totalDownloaded.addAndGet(read.toLong())
                }
            }
            fos.flush()

            speedTrackerJob.cancel()

            if (cancelledTaskIds.contains(taskId)) {
                return@withContext
            }

            if (pausedTaskIds.contains(taskId) || !isActive) {
                val latest = _tasks.value.find { it.id == taskId } ?: task
                updateTask(latest.copy(downloadedBytes = totalDownloaded.get(), status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
                return@withContext
            }

            val finalBytes = totalDownloaded.get()
            val latest = _tasks.value.find { it.id == taskId } ?: task
            updateTask(
                latest.copy(
                    downloadedBytes = finalBytes,
                    fileSize = if (actualSize > 0) actualSize else finalBytes,
                    status = DownloadStatus.COMPLETED,
                    speedBytesPerSec = 0L
                )
            )
        } catch (e: CancellationException) {
            speedTrackerJob.cancel()
            if (!cancelledTaskIds.contains(taskId)) {
                val latest = _tasks.value.find { it.id == taskId } ?: task
                updateTask(latest.copy(downloadedBytes = totalDownloaded.get(), status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
            }
        } catch (e: Throwable) {
            speedTrackerJob.cancel()
            if (cancelledTaskIds.contains(taskId)) return@withContext
            Log.e(TAG, "Single-stream download failed for $rawUrl", e)
            val latest = _tasks.value.find { it.id == taskId } ?: task
            updateTask(
                latest.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = e.message ?: e.javaClass.simpleName,
                    speedBytesPerSec = 0L
                )
            )
        } finally {
            runCatching { fos?.close() }
            runCatching { conn?.disconnect() }
            activeJobs.remove(taskId)
        }
    }

    private fun createSegments(totalSize: Long, count: Int): List<DownloadSegment> {
        val segments = mutableListOf<DownloadSegment>()
        val chunkSize = totalSize / count
        for (i in 0 until count) {
            val start = i * chunkSize
            val end = if (i == count - 1) totalSize - 1 else (start + chunkSize - 1)
            segments.add(DownloadSegment(index = i, startByte = start, endByte = end, downloadedBytes = 0L))
        }
        return segments
    }

    private fun updateTask(newTask: DownloadTask) {
        val currentList = _tasks.value.toMutableList()
        val index = currentList.indexOfFirst { it.id == newTask.id }
        if (index != -1) {
            currentList[index] = newTask
        } else {
            currentList.add(0, newTask)
        }
        _tasks.value = currentList
    }

    fun sanitizeFileName(name: String): String {
        var clean = name.replace("[\\\\/:*?\"<>|]".toRegex(), "_").trim()
        clean = clean.substringBefore("?")
        if (clean.length > 180) {
            val ext = clean.substringAfterLast(".", "")
            val base = clean.substringBeforeLast(".")
            clean = if (ext.isNotEmpty()) "${base.take(170)}.$ext" else base.take(180)
        }
        return clean.ifBlank { "download_${System.currentTimeMillis()}" }
    }

    private fun extractFileName(disposition: String?, urlString: String): String {
        if (!disposition.isNullOrBlank()) {
            val matchUtf = Regex("filename\\*=(?:UTF-8'')?([^;'\"]+)", RegexOption.IGNORE_CASE).find(disposition)
            if (matchUtf != null) {
                try {
                    return URLDecoder.decode(matchUtf.groupValues[1].trim(), "UTF-8")
                } catch (_: Exception) {}
            }
            val match = Regex("filename=['\"]?([^;'\"]+)", RegexOption.IGNORE_CASE).find(disposition)
            if (match != null) {
                try {
                    return URLDecoder.decode(match.groupValues[1].trim(), "UTF-8")
                } catch (_: Exception) {}
            }
        }
        return try {
            val path = URL(urlString).path
            val raw = path.substringAfterLast("/").substringBefore("?")
            if (raw.isNotBlank()) URLDecoder.decode(raw, "UTF-8") else ""
        } catch (_: Exception) {
            ""
        }
    }

    fun detectCategory(fileNameOrUrl: String): FileCategory {
        val ext = fileNameOrUrl.substringBefore("?").substringAfterLast(".", "").lowercase()
        return when (ext) {
            "mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "3gp" -> FileCategory.VIDEO
            "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus" -> FileCategory.AUDIO
            "apk", "xapk", "apks", "apkm" -> FileCategory.APK
            "zip", "rar", "7z", "tar", "gz", "bz2", "xz" -> FileCategory.ARCHIVE
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt" -> FileCategory.DOCUMENT
            else -> FileCategory.OTHER
        }
    }
}
