package com.example.twirlly

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage

/** One video in the Discover grid. The first few on screen play by themselves (silently), the others show a picture. */
@Composable
private fun VideoTile(v: Video, play: Boolean, onClick: () -> Unit) {
    val proj = v.project
    Box(Modifier.fillMaxWidth().aspectRatio(0.62f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF14141C)).clickable(onClick = onClick)) {
        val poster = @Composable {
            AsyncImage(model = mediaModel(if (v.isImage) (v.images.firstOrNull() ?: v.url) else v.url), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        when {
            proj != null -> if (play) ProjectPlayer(proj, v.id, true, true) { } else poster()
            v.isImage -> poster()
            else -> if (play) PlayerLayer(v, true, true) { } else poster()
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(70.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000)))))
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Text("@" + v.user, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("❤ " + fmt(v.likes), color = Color.White, fontSize = 11.sp)
        }
        if (!v.isImage && !play) Text("▶", color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

/**
 * Discover: videos play in their own windows, search for people and videos, trending hashtags,
 * creators to follow, communities, and your QR code.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverScreen(vm: AppViewModel, onUser: (String) -> Unit = {}, onOpen: (List<Long>, Int) -> Unit) {
    val ctx = LocalContext.current
    val local by vm.videos.collectAsState()
    val remote by vm.remote.collectAsState()
    val hidden by vm.hidden.collectAsState()
    val blocked by vm.blocked.collectAsState()
    val following by vm.following.collectAsState()
    val found by vm.found.collectAsState()
    val people by vm.people.collectAsState()
    val profile by vm.profile.collectAsState()
    val settings by vm.settings.collectAsState()
    var q by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("For you") }
    var tag by remember { mutableStateOf<String?>(null) }
    var showQr by remember { mutableStateOf(false) }
    var comms by remember { mutableStateOf<List<Groups.Community>>(emptyList()) }
    var openCommunity by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.refreshRemote(); comms = Groups.discover().take(10) }
    LaunchedEffect(q) { vm.searchPeople(q) }

    val all = (remote.filter { r -> local.none { it.cloudId != null && it.cloudId == r.cloudId } } + local)
        .filter { (it.seriesId == null || it.episodeNo <= 1) && !it.story && it.id !in hidden && it.user !in blocked }
    val tags = all.flatMap { v -> Regex("#\\w+").findAll(v.caption).map { it.value.lowercase() }.toList() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(10).map { it.key }
    val suggested = all.filter { !it.local && it.user !in following && it.user != profile.name }
        .groupBy { it.user }.entries.sortedByDescending { e -> e.value.sumOf { it.likes } }.take(12).map { it.key }
    LaunchedEffect(suggested) { suggested.forEach { vm.loadUserProfile(it) } }
    val base = all.filter { v -> tag == null || v.caption.lowercase().contains(tag!!) }
        .filter { v -> q.isBlank() || v.caption.contains(q.trim(), true) || v.user.contains(q.trim().trimStart('@'), true) }
    val list = when (cat) { "Trending" -> base.sortedByDescending { it.likes }; "New" -> base.reversed(); else -> base }

    val gs = rememberLazyGridState()
    val playing by remember { derivedStateOf { gs.layoutInfo.visibleItemsInfo.filter { it.key is Long }.take(4).map { it.key as Long }.toSet() } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.weight(1f), state = gs, contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Discover", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { scanQr(ctx) { handleScan(ctx, it) } }) { Text("📷", fontSize = 22.sp) }
                        IconButton(onClick = { showQr = true }) { Text("🔳", fontSize = 22.sp) }
                    }
                    OutlinedTextField(q, { q = it.take(40) }, singleLine = true, placeholder = { Text("Search people and videos") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(50))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("For you", "Trending", "New").forEach { c -> FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) }) }
                    }
                    if (tags.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(tags) { t -> FilterChip(selected = tag == t, onClick = { tag = if (tag == t) null else t }, label = { Text(t) }) }
                    }
                    val names = if (q.trim().length >= 2) found.map { it.username } else suggested
                    if (names.isNotEmpty()) {
                        Text(if (q.trim().length >= 2) "People" else "Creators to follow", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(names) { n ->
                                val info = found.firstOrNull { it.username == n } ?: people[n]
                                Column(Modifier.width(72.dp).clickable { onUser(n) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    Avatar(info?.avatarUrl, n, 60.dp)
                                    Text(n, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    if (comms.isNotEmpty() && q.isBlank()) {
                        Text("Communities", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(comms, key = { it.id }) { c ->
                                Column(Modifier.width(110.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x22888888)).clickable { openCommunity = c.id }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (!c.avatarUrl.isNullOrBlank()) AsyncImage(model = c.avatarUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(CircleShape))
                                    else Box(Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(listOf(if (c.accent != 0L) Color(c.accent) else Color(0xFFFF2D87), Color(0xFF7B2FF7)))), contentAlignment = Alignment.Center) {
                                        Text(c.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                                    }
                                    Text(c.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                    Text(c.topic, fontSize = 10.sp, color = Color.Gray, maxLines = 1)
                                }
                            }
                        }
                    }
                    Text("Videos", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
                    if (list.isEmpty()) Text("Nothing here yet.", color = Color.Gray, modifier = Modifier.padding(vertical = 16.dp))
                }
            }
            gridItems(list, key = { it.id }) { v ->
                VideoTile(v, settings.autoplay && v.id in playing) { onOpen(list.map { it.id }, list.indexOf(v)) }
            }
        }
    }
    if (showQr) MyQrDialog(profile.name) { showQr = false }
    openCommunity?.let { id ->
        Dialog(onDismissRequest = { openCommunity = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                CommunityScreen(id, vm, onBack = { openCommunity = null }, onOpen = { ids, st -> openCommunity = null; onOpen(ids, st) })
            }
        }
    }
}
