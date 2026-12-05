package io.github.itsmelissadev.swiftsense.utils

import android.content.Context
import io.github.itsmelissadev.swiftsense.feature.appmanager.UadPackageEntry
import io.github.itsmelissadev.swiftsense.feature.appmanager.UadRemovalLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object UadDatabaseHelper {

    private const val ASSET_FILE_NAME = "uad_lists.json"
    private const val CACHE_FILE_NAME = "uad_lists.json"
    private const val UAD_LIST_URL =
        "https://raw.githubusercontent.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation/main/resources/assets/uad_lists.json"

    private val mutex = Mutex()

    @Volatile
    private var cachedMap: Map<String, UadPackageEntry>? = null

    suspend fun loadDatabase(
        context: Context,
        forceReload: Boolean = false
    ): Map<String, UadPackageEntry> = withContext(Dispatchers.IO) {
        if (!forceReload) {
            cachedMap?.let { return@withContext it }
        }

        mutex.withLock {
            if (!forceReload) {
                cachedMap?.let { return@withLock it }
            }

            val cacheFile = File(context.filesDir, CACHE_FILE_NAME)
            val parsedFromCache = if (cacheFile.exists()) {
                runCatching { parseJson(cacheFile.readText()) }.getOrNull()
            } else {
                null
            }

            val finalMap = if (!parsedFromCache.isNullOrEmpty()) {
                parsedFromCache
            } else {
                runCatching {
                    context.assets.open(ASSET_FILE_NAME).bufferedReader().use { reader ->
                        parseJson(reader.readText())
                    }
                }.getOrDefault(emptyMap())
            }

            cachedMap = finalMap
            finalMap
        }
    }

    suspend fun syncFromGitHub(context: Context): Result<Map<String, UadPackageEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = (URL(UAD_LIST_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 20000
                    setRequestProperty("User-Agent", "SwiftSense-Android-App")
                }

                try {
                    val responseCode = connection.responseCode
                    if (responseCode !in 200..299) {
                        error("HTTP $responseCode")
                    }

                    val rawJson = connection.inputStream.bufferedReader().use { it.readText() }
                    val parsed = parseJson(rawJson)
                    if (parsed.isEmpty()) {
                        error("Empty UAD database")
                    }

                    mutex.withLock {
                        File(context.filesDir, CACHE_FILE_NAME).writeText(rawJson)
                        cachedMap = parsed
                    }
                    parsed
                } finally {
                    connection.disconnect()
                }
            }
        }

    private fun parseJson(rawJson: String): Map<String, UadPackageEntry> {
        val root = JSONObject(rawJson)
        val result = HashMap<String, UadPackageEntry>(root.length())
        val keys = root.keys()

        while (keys.hasNext()) {
            val packageName = keys.next()
            val entryObj = root.optJSONObject(packageName) ?: continue
            result[packageName] = UadPackageEntry(
                packageName = packageName,
                list = entryObj.optString("list", ""),
                description = entryObj.optString("description", "").trim(),
                dependencies = parseStringArray(entryObj.optJSONArray("dependencies")),
                neededBy = parseStringArray(entryObj.optJSONArray("neededBy")),
                removal = UadRemovalLevel.fromRaw(entryObj.optString("removal", ""))
            )
        }

        return result
    }

    private fun parseStringArray(array: JSONArray?): List<String> {
        if (array == null || array.length() == 0) return emptyList()
        val list = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val value = array.optString(i, "").trim()
            if (value.isNotEmpty()) {
                list.add(value)
            }
        }
        return list
    }
}
