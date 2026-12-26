package com.example.movierecap

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFFB300))) {
                var favs by remember {
                    mutableStateOf(prefs.getStringSet("favs", emptySet())!!.toSet())
                }
                var screen by rememberSaveable { mutableStateOf("home") }
                var openId by rememberSaveable { mutableStateOf<Int?>(null) }
                val toggle = { id: Int ->
                    val key = id.toString()
                    favs = if (key in favs) favs - key else favs + key
                    prefs.edit().putStringSet("favs", favs).apply()
                }
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding()) {
                        val movie = movies.find { it.id == openId }
                        if (screen != "home") {
                            BackHandler { screen = "home" }
                            if (screen == "ai") AiScreen { screen = "home" }
                            else PlayerScreen { screen = "home" }
                        } else if (movie == null) Home(favs, toggle, { screen = it }) {
                            val views = "views_$it"
                            prefs.edit().putInt(views, prefs.getInt(views, 0) + 1).apply()
                            openId = it
                        }
                        else {
                            BackHandler { openId = null }
                            Detail(movie, "${movie.id}" in favs, { toggle(movie.id) }) { openId = null }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Home(favs: Set<String>, toggle: (Int) -> Unit, go: (String) -> Unit, open: (Int) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf("အားလုံး") }
    val genres = listOf("အားလုံး", "❤ အကြိုက်") + movies.map { it.genre }.distinct()
    val shown = movies.filter {
        it.title.contains(query.trim(), ignoreCase = true) && when (genre) {
            "အားလုံး" -> true
            "❤ အကြိုက်" -> "${it.id}" in favs
            else -> it.genre == genre
        }
    }
    val prefs = LocalContext.current.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
    // ကြည့်ဖူးမှုနှင့် အကြိုက်အပေါ် မူတည်၍ အမျိုးအစားအလိုက် အမှတ်ပေးခြင်း
    val score = movies.groupBy { it.genre }.mapValues { (_, list) ->
        list.sumOf { prefs.getInt("views_${it.id}", 0) + if ("${it.id}" in favs) 3 else 0 }
    }
    val picks = movies.filter { prefs.getInt("views_${it.id}", 0) == 0 && (score[it.genre] ?: 0) > 0 }
        .sortedByDescending { score[it.genre] }.take(3)
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("🎬 ရုပ်ရှင်အကျဉ်း", fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ go("ai") }) { Text("✨ AI အကျဉ်းချုပ်") }
                OutlinedButton({ go("player") }) { Text("▶ Video Player") }
            }
        }
        if (picks.isNotEmpty()) item {
            Column {
                Text("သင့်အတွက် အကြံပြုချက်", fontWeight = FontWeight.Bold)
                picks.forEach { m -> TextButton({ open(m.id) }) { Text("${m.emoji} ${m.title}") } }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("ဇာတ်ကားအမည် ရှာရန်") }, singleLine = true)
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(genres) { g -> FilterChip(genre == g, { genre = g }, { Text(g) }) }
            }
        }
        if (shown.isEmpty()) item { Text("ဇာတ်ကား မတွေ့ပါ") }
        items(shown, key = { it.id }) { m ->
            Card(onClick = { open(m.id) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Poster(m, Modifier.size(72.dp, 96.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(m.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("${m.genre} • ${m.year}")
                    }
                    TextButton({ toggle(m.id) }) { Text(if ("${m.id}" in favs) "❤" else "♡", fontSize = 22.sp) }
                }
            }
        }
    }
}

@Composable
fun Poster(m: Movie, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(m.color)), Alignment.Center) {
        Text(m.emoji, fontSize = 36.sp)
    }
}

@Composable
fun Detail(m: Movie, fav: Boolean, toggle: () -> Unit, back: () -> Unit) {
    var spoiler by rememberSaveable(m.id) { mutableStateOf(false) }
    val context = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(back) { Text("← နောက်သို့") }
        Poster(m, Modifier.fillMaxWidth().height(200.dp))
        Text(m.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("${m.genre} • ${m.year}")
        Text(m.recap, fontSize = 17.sp, lineHeight = 30.sp)
        OutlinedButton({ spoiler = !spoiler }) {
            Text(if (spoiler) "အဆုံးသတ် ဝှက်ရန်" else "⚠️ အဆုံးသတ် ကြည့်ရန်")
        }
        if (spoiler) Text(m.ending, lineHeight = 30.sp)
        Button(toggle, Modifier.fillMaxWidth()) {
            Text(if (fav) "❤ အကြိုက်မှ ဖယ်ရန်" else "♡ အကြိုက်ထဲ ထည့်ရန်")
        }
        OutlinedButton({
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "${m.title}\n\n${m.recap}")
            context.startActivity(Intent.createChooser(send, "မျှဝေရန်"))
        }, Modifier.fillMaxWidth()) { Text("မျှဝေရန်") }
    }
}
