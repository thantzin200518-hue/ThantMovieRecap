package com.example.movierecap

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private suspend fun generate(key: String, model: String, prompt: String, video: JSONObject? = null) = withContext(Dispatchers.IO) {
    val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
    val c = url.openConnection() as HttpURLConnection
    try {
        c.requestMethod = "POST"
        c.connectTimeout = 15000
        c.readTimeout = 600000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("x-goog-api-key", key)
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        if (video != null) parts.put(JSONObject().put("file_data", JSONObject()
            .put("mime_type", video.getString("mimeType"))
            .put("file_uri", video.getString("uri"))))
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        check(c.responseCode == 200) { "API error ${c.responseCode}" }
        val out = JSONObject(c.inputStream.bufferedReader().readText())
            .getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        (0 until out.length()).joinToString("") { out.getJSONObject(it).optString("text") }
    } finally { c.disconnect() }
}

@Composable
fun AiScreen(back: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("app", Context.MODE_PRIVATE)
    var key by remember { mutableStateOf(prefs.getString("key", "")!!) }
    var model by remember { mutableStateOf(prefs.getString("model", "gemini-3.8-flash")!!) }
    var title by rememberSaveable { mutableStateOf("") }
    var plot by rememberSaveable { mutableStateOf("") }
    var english by rememberSaveable { mutableStateOf(false) }
    var result by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val full = Modifier.fillMaxWidth()
    var video by rememberSaveable { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(OpenDocument()) { if (it != null) video = "$it" }
    val context = LocalContext.current
    val view = LocalView.current
    // Upload လုပ်နေစဉ် မျက်နှာပြင် မပိတ်စေရန်
    DisposableEffect(loading) {
        view.keepScreenOn = loading
        onDispose { view.keepScreenOn = false }
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(back) { Text("← နောက်သို့") }
        OutlinedTextField(key, { key = it }, full, label = { Text("Gemini API Key") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        OutlinedTextField(model, { model = it }, full, label = { Text("Model") }, singleLine = true)
        OutlinedTextField(title, { title = it }, full, label = { Text("ဇာတ်ကားအမည် + ခုနှစ်") })
        OutlinedTextField(plot, { plot = it }, full, label = { Text("ဇာတ်လမ်းအချက်အလက် (ရှိလျှင်)") }, minLines = 3)
        OutlinedButton({ pick.launch(arrayOf("video/*")) }, full, enabled = !loading) {
            Text(if (video.isEmpty()) "🎞 Video ရွေးရန်" else "✅ Video ရွေးပြီး (ပြောင်းရန်)")
        }
        if (video.isNotEmpty()) TextButton({ video = "" }, enabled = !loading) { Text("Video ဖယ်ရန်") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!english, { english = false }, { Text("မြန်မာ") })
            FilterChip(english, { english = true }, { Text("English") })
        }
        Button({
            prefs.edit().putString("key", key.trim()).putString("model", model.trim()).apply()
            loading = true
            scope.launch {
                val language = if (english) "English" else "Burmese (Unicode)"
                val prompt = "Write a movie recap of about 250 words in $language for \"$title\". " +
                    "Notes from the user: $plot\n" +
                    "If you do not reliably know this film and the notes are not enough, say so. Do not invent a plot."
                result = try {
                    if (video.isEmpty()) generate(key.trim(), model.trim(), prompt)
                    else withContext(Dispatchers.IO) {
                        val file = uploadVideo(context, Uri.parse(video), key.trim())
                        try {
                            generate(key.trim(), model.trim(),
                                "Watch and listen to this video, then write a recap in $language: " +
                                "the main characters, the story in order, and the ending. " +
                                "Only describe what is in the video. Notes: $title $plot", file)
                        } finally { deleteUpload(file.getString("name"), key.trim()) }
                    }
                } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e }
                catch (e: Exception) { "မအောင်မြင်ပါ: ${e.message}" }
                loading = false
            }
        }, full, enabled = !loading && key.isNotBlank() && (title.isNotBlank() || video.isNotEmpty())) { Text("အကျဉ်းချုပ် ထုတ်ရန်") }
        if (loading) LinearProgressIndicator(full)
        SelectionContainer { Text(result) }
    }
}
