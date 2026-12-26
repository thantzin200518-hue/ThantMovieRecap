package com.example.movierecap

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.delay
import org.json.JSONObject

private const val BASE = "https://generativelanguage.googleapis.com"

private fun open(url: String, key: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 15000
    readTimeout = 120000
    setRequestProperty("x-goog-api-key", key)
}

/** Video ကို Gemini Files API သို့ တင်ပြီး အသုံးပြုနိုင်သည်အထိ စောင့်သည်။ Dispatchers.IO တွင် ခေါ်ပါ။ */
suspend fun uploadVideo(context: Context, uri: Uri, key: String): JSONObject {
    val size = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
        ?.use { if (it.moveToFirst()) it.getLong(0) else 0L } ?: 0L
    check(size in 1..2_000_000_000L) { "Video အရွယ်အစားသည် 2GB အောက် ဖြစ်ရပါမည်" }
    val mime = context.contentResolver.getType(uri) ?: "video/mp4"

    val start = open("$BASE/upload/v1beta/files", key)
    start.requestMethod = "POST"
    start.doOutput = true
    start.setRequestProperty("X-Goog-Upload-Protocol", "resumable")
    start.setRequestProperty("X-Goog-Upload-Command", "start")
    start.setRequestProperty("X-Goog-Upload-Header-Content-Length", "$size")
    start.setRequestProperty("X-Goog-Upload-Header-Content-Type", mime)
    start.setRequestProperty("Content-Type", "application/json")
    start.outputStream.use { it.write("""{"file":{"display_name":"recap"}}""".toByteArray()) }
    check(start.responseCode == 200) { "Upload error ${start.responseCode}" }
    val uploadUrl = start.getHeaderField("x-goog-upload-url")

    val send = open(uploadUrl, key)
    send.requestMethod = "POST"
    send.doOutput = true
    send.setFixedLengthStreamingMode(size)
    send.setRequestProperty("X-Goog-Upload-Offset", "0")
    send.setRequestProperty("X-Goog-Upload-Command", "upload, finalize")
    context.contentResolver.openInputStream(uri)!!.use { input ->
        send.outputStream.use { input.copyTo(it) }
    }
    check(send.responseCode == 200) { "Upload error ${send.responseCode}" }
    var file = JSONObject(send.inputStream.bufferedReader().readText()).getJSONObject("file")

    var tries = 0
    while (file.optString("state") == "PROCESSING" && tries++ < 180) {
        delay(5000)
        val c = open("$BASE/v1beta/${file.getString("name")}", key)
        file = JSONObject(c.inputStream.bufferedReader().readText())
    }
    check(file.optString("state") == "ACTIVE") { "Video ကို process မလုပ်နိုင်ပါ" }
    return file
}

fun deleteUpload(name: String, key: String) {
    runCatching {
        val c = open("$BASE/v1beta/$name", key)
        c.requestMethod = "DELETE"
        c.responseCode
    }
}
