package com.example.movierecap

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

@Composable
fun PlayerScreen(back: () -> Unit) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    var video by remember { mutableStateOf(prefs.getString("video", "")!!) }
    var my by remember { mutableStateOf(prefs.getString("sub_my", "")!!) }
    var en by remember { mutableStateOf(prefs.getString("sub_en", "")!!) }
    var speed by remember { mutableFloatStateOf(1f) }
    val player = remember { ExoPlayer.Builder(context).build() }

    fun savePosition() {
        val id = player.currentMediaItem?.mediaId ?: return
        val pos = if (player.playbackState == 4) 0L else player.currentPosition // 4 = ပြီးဆုံး
        prefs.edit().putLong("pos_$id", pos).apply()
    }

    LaunchedEffect(video, my, en) {
        if (video.isEmpty()) return@LaunchedEffect
        savePosition()
        val subs = listOf("my" to my, "en" to en).filter { it.second.isNotEmpty() }.map { (lang, uri) ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(uri))
                .setMimeType(MimeTypes.APPLICATION_SUBRIP)
                .setLanguage(lang)
                .setSelectionFlags(if (lang == "my") C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        val item = MediaItem.Builder().setUri(video).setMediaId(video).setSubtitleConfigurations(subs).build()
        player.setMediaItem(item, prefs.getLong("pos_$video", 0L))
        player.prepare()
        player.play()
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) { savePosition(); player.pause() }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            savePosition()
            player.release()
        }
    }

    fun keep(uri: Uri?, name: String, set: (String) -> Unit) {
        if (uri == null) return
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        prefs.edit().putString(name, "$uri").apply()
        set("$uri")
    }
    val pickVideo = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            savePosition()
            prefs.edit().remove("sub_my").remove("sub_en").apply()
            my = ""
            en = ""
            keep(uri, "video") { video = it }
        }
    }
    val pickMy = rememberLauncherForActivityResult(OpenDocument()) { u -> keep(u, "sub_my") { my = it } }
    val pickEn = rememberLauncherForActivityResult(OpenDocument()) { u -> keep(u, "sub_en") { en = it } }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(back) { Text("← နောက်သို့") }
        AndroidView({ PlayerView(it).apply { this.player = player; setShowSubtitleButton(true) } },
            Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f, 1f, 1.5f, 2f).forEach { s ->
                FilterChip(speed == s, { speed = s; player.setPlaybackSpeed(s) }, { Text("${s}x") })
            }
        }
        Button({ pickVideo.launch(arrayOf("video/*")) }) { Text("Video ရွေးရန်") }
        OutlinedButton({ pickMy.launch(arrayOf("*/*")) }) { Text("မြန်မာ SRT ထည့်ရန်") }
        OutlinedButton({ pickEn.launch(arrayOf("*/*")) }) { Text("English SRT ထည့်ရန်") }
    }
}
