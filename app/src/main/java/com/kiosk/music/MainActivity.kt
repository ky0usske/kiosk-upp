package com.kiosk.music

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext

private val Ink = Color(0xFF101010)
private val Panel = Color(0xFF202020)
private val Green = Color(0xFF1ED760)
private val Muted = Color(0xFFB3B3B3)

data class Track(val uri: Uri, val title: String, val artist: String = "Локальный файл")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { KioskApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KioskApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tracks = remember { mutableStateListOf<Track>() }
    var selected by remember { mutableIntStateOf(0) }
    var lyrics by remember { mutableStateOf("Здесь будут отображаться тексты песен.\\n\\nДобавь файл .lrc рядом с аудио или вставь текст вручную.") }
    var showLyrics by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<SuggestedTrack>>(emptyList()) }
    var loadingSuggestions by remember { mutableStateOf(false) }
    var suggestionsError by remember { mutableStateOf<String?>(null) }
    var showSuggestions by remember { mutableStateOf(false) }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentTitle by remember { mutableStateOf("Выбери свою музыку") }
    val scope = rememberCoroutineScope()

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            controller = future.get()
        }, MoreExecutors.directExecutor())
        onDispose { MediaController.releaseFuture(future) }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: "Без названия"
            val metadata = runCatching {
                val retriever = android.media.MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val artist = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST)
                retriever.release()
                artist?.takeIf { it.isNotBlank() } ?: "Локальный файл"
            }.getOrDefault("Локальный файл")
            tracks.add(Track(uri, name.substringBeforeLast("."), metadata))
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Green, onPrimary = Ink, background = Ink, surface = Panel,
            onBackground = Color.White, onSurface = Color.White, secondary = Muted
        )
    ) {
        if (showSuggestions) {
            AlertDialog(
                onDismissRequest = { showSuggestions = false },
                containerColor = Panel,
                title = { Text("Похожие песни", fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.heightIn(max = 420.dp)) {
                        when {
                            loadingSuggestions -> CircularProgressIndicator(color = Green)
                            suggestionsError != null -> Text(suggestionsError!!, color = Muted)
                            else -> LazyColumn {
                                items(suggestions) { item ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            item.preview?.let { preview ->
                                                controller?.let { c ->
                                                    c.setMediaItem(MediaItem.fromUri(preview))
                                                    c.prepare()
                                                    c.play()
                                                    currentTitle = item.title
                                                    isPlaying = true
                                                }
                                            }
                                        }.padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(Modifier.size(42.dp).background(Color(0xFF343434), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Album, tint = Green, contentDescription = null)
                                        }
                                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                            Text(item.artist, color = Muted, fontSize = 12.sp, maxLines = 1)
                                        }
                                        Icon(Icons.Default.PlayArrow, tint = Green, contentDescription = "Прослушать preview")
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSuggestions = false }) { Text("Закрыть", color = Green) }
                }
            )
        }
        Scaffold(
            containerColor = Ink,
            topBar = {
                TopAppBar(
                    title = { Text("Kiosk", fontWeight = FontWeight.Black, fontSize = 27.sp) },
                    actions = {
                        IconButton(onClick = {
                            val artist = tracks.getOrNull(selected)?.artist ?: ""
                            showSuggestions = true
                            loadingSuggestions = true
                            suggestionsError = null
                            scope.launch {
                                try {
                                    suggestions = RecommendationRepository.findSimilar(artist)
                                    if (suggestions.isEmpty()) suggestionsError = "Не удалось найти рекомендации. Проверь имя исполнителя и подключение к интернету."
                                } catch (_: Exception) {
                                    suggestionsError = "Не удалось загрузить рекомендации. Проверь подключение к интернету."
                                } finally { loadingSuggestions = false }
                            }
                        }) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "Похожие песни", tint = Green)
                        }
                        IconButton(onClick = { picker.launch(arrayOf("audio/*")) }) {
                            Icon(Icons.Default.Add, contentDescription = "Добавить музыку", tint = Green)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink)
                )
            },
            bottomBar = {
                if (tracks.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().background(Panel).clickable { showLyrics = !showLyrics }.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(42.dp).background(Color(0xFF343434), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Album, tint = Green, contentDescription = null)
                            }
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(currentTitle, maxLines = 1, fontWeight = FontWeight.SemiBold)
                                Text("Локальная музыка", color = Muted, fontSize = 12.sp)
                            }
                            IconButton(onClick = {
                                controller?.let {
                                    if (it.isPlaying) it.pause() else it.play()
                                    isPlaying = it.isPlaying
                                }
                            }) {
                                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play/Pause", tint = Green)
                            }
                            IconButton(onClick = { controller?.seekToNextMediaItem() }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Следующая")
                            }
                        }
                        if (showLyrics) {
                            Spacer(Modifier.height(8.dp))
                            Text("ТЕКСТ ПЕСНИ", color = Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(lyrics, color = Muted, fontSize = 13.sp, maxLines = 5)
                        }
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(14.dp))
                Text("ТВОЯ МУЗЫКА", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("Слушай своё.", fontSize = 29.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Недавно добавленные", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${tracks.size} треков", color = Muted, fontSize = 12.sp)
                        if (tracks.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Default.AutoAwesome, contentDescription = "Похожие песни", tint = Green,
                                modifier = Modifier.size(18.dp).clickable {
                                    val artist = tracks.getOrNull(selected)?.artist ?: ""
                                    showSuggestions = true
                                    loadingSuggestions = true
                                    suggestionsError = null
                                    scope.launch {
                                        try { suggestions = RecommendationRepository.findSimilar(artist)
                                            if (suggestions.isEmpty()) suggestionsError = "Похожих треков не найдено."
                                        } catch (_: Exception) { suggestionsError = "Ошибка сети. Проверь интернет." }
                                        finally { loadingSuggestions = false }
                                    }
                                })
                        }
                    }
                }
                if (tracks.isEmpty()) {
                    Spacer(Modifier.height(38.dp))
                    Box(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(24.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = Green, modifier = Modifier.size(52.dp))
                            Spacer(Modifier.height(12.dp))
                            Text("Твоя библиотека пока пуста", fontWeight = FontWeight.Bold)
                            Text("Добавь аудиофайлы с телефона", color = Muted, fontSize = 13.sp)
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = { picker.launch(arrayOf("audio/*")) }, colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Ink)) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Text(" Добавить музыку")
                            }
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        itemsIndexed(tracks) { index, track ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    selected = index
                                    currentTitle = track.title
                                    controller?.let { c ->
                                        val items = tracks.map { t ->
                                            MediaItem.Builder().setUri(t.uri).setMediaMetadata(
                                                MediaMetadata.Builder().setTitle(t.title).setArtist(t.artist).build()
                                            ).build()
                                        }
                                        c.setMediaItems(items, index, 0)
                                        c.prepare()
                                        c.play()
                                        isPlaying = true
                                    }
                                }.padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(48.dp).background(Panel, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.MusicNote, tint = Green, contentDescription = null)
                                }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(track.artist, color = Muted, fontSize = 12.sp)
                                }
                                IconButton(onClick = {
                                    currentTitle = track.title
                                    controller?.let { c ->
                                        val item = MediaItem.fromUri(track.uri)
                                        c.setMediaItem(item); c.prepare(); c.play()
                                        isPlaying = true
                                    }
                                }) { Icon(Icons.Default.PlayArrow, tint = Green, contentDescription = "Воспроизвести") }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text("KIOSK • OFFLINE PLAYER", color = Color(0xFF666666), fontSize = 10.sp, letterSpacing = 1.5.sp)
            }
        }
    }
}
