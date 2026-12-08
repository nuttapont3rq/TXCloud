package com.txcloud.app

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Read-only client for browsing a public GitHub repository.
 *
 * Network work is always performed on Dispatchers.IO. No access token is
 * stored here; authenticated write operations will be added separately.
 */
data class GitHubEntry(
    val name: String,
    val path: String,
    val type: String,
    val size: Long,
    val sha: String,
    val downloadUrl: String?
) {
    val isDirectory: Boolean get() = type == "dir"
}

class GitHubRepository(
    private val owner: String = "nuttapont3rq",
    private val repository: String = "TXCloud",
    private val branch: String = "main"
) {
    suspend fun listDirectory(path: String = ""): List<GitHubEntry> =
        withContext(Dispatchers.IO) {
            val encodedPath = if (path.isBlank()) "" else "/" + Uri.encode(path, "/")
            val url = URL(
                "https://api.github.com/repos/$owner/$repository/contents$encodedPath" +
                    "?ref=${Uri.encode(branch)}"
            )
            val body = request(url, "application/vnd.github+json")
            val json = JSONArray(body)
            buildList {
                for (index in 0 until json.length()) {
                    val item = json.getJSONObject(index)
                    add(
                        GitHubEntry(
                            name = item.optString("name"),
                            path = item.optString("path"),
                            type = item.optString("type"),
                            size = item.optLong("size"),
                            sha = item.optString("sha"),
                            downloadUrl = item.optString("download_url").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }.sortedWith(compareByDescending<GitHubEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        }

    suspend fun downloadFile(entry: GitHubEntry): ByteArray = withContext(Dispatchers.IO) {
        require(!entry.isDirectory) { "The selected GitHub item is a folder" }
        val downloadUrl = entry.downloadUrl
            ?: throw IOException("GitHub did not provide a download URL for ${entry.name}")
        val connection = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("User-Agent", USER_AGENT)
            instanceFollowRedirects = true
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException("GitHub download failed ($status): ${detail.take(240)}")
            }
            connection.inputStream.use { input ->
                ByteArrayOutputStream().use { output ->
                    input.copyTo(output)
                    output.toByteArray()
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun request(url: URL, accept: String): String {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val detail = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException("GitHub API request failed ($status): ${detail.take(240)}")
            }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val USER_AGENT = "TXCloud-Android"
    }
}
