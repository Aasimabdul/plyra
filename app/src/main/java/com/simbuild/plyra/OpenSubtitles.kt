package com.simbuild.plyra

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SubtitleResult(val fileId: Long, val label: String)

/**
 * Client for the documented OpenSubtitles.com REST API (v1). The user supplies their own API key;
 * none is built in. Call from a background thread.
 */
class OpenSubtitles(private val apiKey: String) {
    private val base = "https://api.opensubtitles.com/api/v1"

    fun search(query: String, language: String): List<SubtitleResult> {
        val url = "$base/subtitles?languages=${encode(language)}&query=${encode(query.lowercase())}"
        val data = JSONObject(request(url, null)).getJSONArray("data")
        return (0 until data.length()).mapNotNull { i ->
            val attributes = data.getJSONObject(i).getJSONObject("attributes")
            val file = attributes.optJSONArray("files")?.optJSONObject(0) ?: return@mapNotNull null
            val release = attributes.optString("release").ifEmpty { file.optString("file_name") }
            SubtitleResult(file.getLong("file_id"), "${attributes.optString("language")} • $release")
        }.take(30)
    }

    /** Downloads the chosen subtitle into [directory] as plain data; nothing is executed. */
    fun download(result: SubtitleResult, directory: File): File {
        val reply = JSONObject(request("$base/download", JSONObject().put("file_id", result.fileId).toString()))
        val link = URL(reply.getString("link"))
        require(link.protocol == "https") { "Insecure download link refused" }
        directory.mkdirs()
        val file = File(directory, "download-${result.fileId}.srt")
        link.openConnection().apply { connectTimeout = 15_000; readTimeout = 15_000 }.getInputStream().use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= 5_000_000) { "Subtitle file is unexpectedly large" }
                    output.write(buffer, 0, read)
                }
            }
        }
        return file
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun request(url: String, body: String?): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Api-Key", apiKey)
            connection.setRequestProperty("User-Agent", "Plyra v0.2.0")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            check(code == 200) {
                when (code) {
                    401, 403 -> "OpenSubtitles rejected the API key"
                    406 -> "Daily download limit reached"
                    429 -> "Too many requests; try again shortly"
                    else -> "OpenSubtitles error $code"
                }
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
