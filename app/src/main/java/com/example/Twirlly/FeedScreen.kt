package com.cipher.twirlly

import android.content.Intent
import androidx.activity.compose.BackHandler
import android.text.format.DateUtils
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.delay

fun fmt(n: Int) = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000f)
    n >= 1_000 -> "%.1fK".format(n / 1_000f)
    else -> "$n"
}

@Composable
fun FeedScreen(vm: AppViewModel, onOpenProfile: () -> Unit, onUser: (Video) -> Unit, paused: Boolean = false) {
    val ctx0 = LocalContext.current
    val flags by Features.flags.collectAsState()
    var showHub by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<Pair<List<Long>, Int>?>(null) }
    LaunchedEffect(Unit) { Features.load(ctx0); Features.refresh(ctx0); MiniAppsRepo.load(ctx0); MiniAppsRepo.refresh(ctx0) }
    val allLocal by vm.videos.collectAsState()
    val remoteList by vm.remote.collectAsState()
    val all = remoteList.filter { r -> allLocal.none { it.cloudId != null && it.cloudId == r.cloudId } } + allLocal
    LaunchedEffect(Unit) { while (true) { vm.refreshRemote(); delay(45_000) } }
    val following by vm.following.collectAsState()
    var forYou by remember { mutableStateOf(true) }
    val hiddenIds by vm.hidden.collectAsState()
    val blockedUsers by vm.blocked.collectAsState()
    val covers = all.filter { (it.seriesId == null || it.episodeNo <= 1) && !it.story && it.id !in hiddenIds && it.user !in blockedUsers }
    val list = if (forYou) covers else covers.filter { it.user in following }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PushHost()
        CrashHost()
        RemixHost(vm)
        VerifiedSync(vm)
        AiVideoHost(vm)
        NoticeHost()
        FeedPager(vm, list, 0, null, onOpenProfile, onUser, paused, ads = Features.on("ads", flags), onApps = if (Features.on("miniapps", flags)) ({ showHub = true }) else null)
        if (showHub) MiniAppsScreen(vm, onClose = { showHub = false }, onOpen = { ids, st -> showHub = false; viewer = ids to st })
        viewer?.let { (ids, st) ->
            val vids = ids.mapNotNull { id -> all.firstOrNull { it.id == id } }
            BackHandler(enabled = true) { viewer = null }
            Box(Modifier.fillMaxSize().background(Color.Black)) { FeedPager(vm, vids, st, onClose = { viewer = null }) }
        }
        if (!ClearDisplay.on) Row(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text("Following", color = if (!forYou) Color.White else Color.LightGray,
                fontWeight = if (!forYou) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.clickable { forYou = false })
            Text("For You", color = if (forYou) Color.White else Color.LightGray,
                fontWeight = if (forYou) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.clickable { forYou = true })
        }
    }
}

@Composable
fun FeedPager(
    vm: AppViewModel, list: List<Video>, start: Int,
    onClose: (() -> Unit)?, onProfile: (() -> Unit)? = null, onUser: (Video) -> Unit = {}, paused: Boolean = false,
    ads: Boolean = false, onApps: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val settings by vm.settings.collectAsState()
    val profile by vm.profile.collectAsState()
    val adList by AdRepo.ads.collectAsState()
    val adEvery by AdRepo.every.collectAsState()
    val adsOn by AdRepo.enabled.collectAsState()
    LaunchedEffect(ads) { if (ads) { AdRepo.load(ctx); AdRepo.refresh(ctx) } }
    // an ad after every N videos (never in kids mode, never in viewers opened from a profile)
    val items = remember(list, adList, adEvery, adsOn, ads, settings.kidsMode) {
        if (ads) withAds(list, adList, adEvery, adsOn && !settings.kidsMode) else list.map { FeedItem.Post(it) as FeedItem }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (items.isEmpty()) {
            if (onClose != null) LaunchedEffect(Unit) { onClose() }
            Text("Nothing to show yet. Follow creators to fill this feed.", color = Color.White,
                modifier = Modifier.align(Alignment.Center).padding(24.dp))
        } else {
            val pager = rememberPagerState(initialPage = start.coerceIn(0, items.lastIndex)) { items.size }
            // scrolling to the next video brings the buttons back after "Clear display"
            LaunchedEffect(pager.currentPage) { ClearDisplay.on = false }
            VerticalPager(
                pager, Modifier.fillMaxSize(),
                key = { i -> when (val item = items[i]) { is FeedItem.Post -> "p" + item.v.id; is FeedItem.Sponsored -> "a" + item.ad.id + "_" + i } }
            ) { page ->
                when (val item = items[page]) {
                    is FeedItem.Post -> VideoPage(item.v, pager.currentPage == page && !paused, vm, onUser)
                    is FeedItem.Sponsored -> AdPage(item.ad, pager.currentPage == page && !paused)
                }
            }
        }
        if (!ClearDisplay.on) Row(
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.updateSettings { it.copy(muted = !it.muted) } }) {
                Icon(
                    if (settings.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    "Mute", tint = Color.White
                )
            }
            if (onApps != null) {
                IconButton(onClick = onApps) { Icon(Icons.Default.Apps, "Apps and more", tint = Color.White) }
            } else if (onProfile != null) {
                Avatar(
                    profile.avatar, profile.name, 36.dp,
                    Modifier.border(1.5.dp, Color.White, CircleShape).clickable { onProfile() }
                )
            }
        }
        if (onClose != null) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding()) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
        }
    }
}

@Composable
fun PlayerLayer(v: Video, playing: Boolean, muted: Boolean, onProgress: (Float) -> Unit) {
    val ctx = LocalContext.current
    var failed by remember(v.id) { mutableStateOf(false) }
    val player = remember(v.id) {
        val base: DataSource.Factory = DefaultDataSource.Factory(ctx)
        ExoPlayer.Builder(ctx)
            .setMediaSourceFactory(DefaultMediaSourceFactory(base))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(mediaUri(v.url)))
                repeatMode = Player.REPEAT_MODE_ONE
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) { failed = true }
                    override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) failed = false }
                })
                prepare()
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    val shouldPlay = playing && AppState.foreground
    LaunchedEffect(shouldPlay) { player.playWhenReady = shouldPlay }
    LaunchedEffect(muted) { player.volume = if (muted) 0f else 1f }
    LaunchedEffect(shouldPlay) {
        while (shouldPlay) {
            val d = player.duration
            onProgress(if (d > 0) player.currentPosition.toFloat() / d else 0f)
            delay(250)
        }
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    this.player = player
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (failed) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Can't load this video. Check your connection.", color = Color.White)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { failed = false; player.prepare() }) { Text("Retry") }
            }
        }
    }
}

/** Plays a song file (from the device) in the background of a photo post. */
@Composable
fun AudioLayer(uri: Uri, playing: Boolean, muted: Boolean) {
    val ctx = LocalContext.current
    val player = remember(uri) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = Player.REPEAT_MODE_ALL
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(playing) { player.playWhenReady = playing }
    LaunchedEffect(muted) { player.volume = if (muted) 0f else 1f }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPage(v: Video, active: Boolean, vm: AppViewModel, onUser: (Video) -> Unit) {
    val ctx = LocalContext.current
    val following by vm.following.collectAsState()
    val settings by vm.settings.collectAsState()
    val profile by vm.profile.collectAsState()
    val photos = if (v.images.isNotEmpty()) v.images else listOf(v.url)
    val audioPath = v.audio
    val proj = v.project
    val isAlbum = v.isImage && (photos.size > 1 || audioPath != null)
    val canAuto = settings.autoplay
    var paused by remember(v.id) { mutableStateOf(!canAuto) }
    var heart by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val vids by vm.videos.collectAsState()
    val people by vm.people.collectAsState()
    val dramaOpen by vm.drama.collectAsState()
    val breakOn by vm.breakDue.collectAsState()
    val landscapeOn by vm.landscape.collectAsState()
    var showJoin by remember { mutableStateOf(false) }
    var openedId by remember { mutableStateOf<Long?>(null) }
    val remoteAll by vm.remote.collectAsState()
    var showReact by remember { mutableStateOf(false) }
    var showGift by remember { mutableStateOf(false) }
    val duetMeta by produceState<PostMeta.Meta?>(null, v.cloudId) { value = v.cloudId?.let { PostMeta.get(it) } }
    var duetOrig by remember(v.id) { mutableStateOf<Video?>(null) }
    LaunchedEffect(duetMeta?.duetOf) {
        duetMeta?.duetOf?.let { p0 -> vm.openLinkedPost(p0)?.let { id0 -> duetOrig = (vm.videos.value + vm.remote.value).firstOrNull { x -> x.id == id0 } } }
    }
    val awakeView = androidx.compose.ui.platform.LocalView.current
    val awake = active && !paused && dramaOpen == null && !breakOn && !landscapeOn && AppState.foreground
    DisposableEffect(awake) { awakeView.keepScreenOn = awake; onDispose { awakeView.keepScreenOn = false } }
    val isDrama = v.seriesTitle != null
    val sid = v.seriesId ?: v.id
    val epCount = if (isDrama) vids.count { it.seriesId == sid } else 0
    val totalMs = remember(v.project) { try { v.project?.let { projectFromJson(it).totalMs() } ?: 0L } catch (e: Exception) { 0L } }
    val scope = rememberCoroutineScope()
    var pendingLike by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(heart) { if (heart) { delay(700); heart = false } }

    Box(
        Modifier.fillMaxSize().pointerInput(v.id) {
            detectTapGestures(
                onTap = {
                    if (ClearDisplay.on) { ClearDisplay.on = false }
                    else if (isDrama && pendingLike?.isActive == true) { pendingLike?.cancel(); heart = false; vm.openDrama(sid, vm.lastEpisode(sid) ?: maxOf(1, v.episodeNo)) }
                    else if (!v.isImage || isAlbum) paused = !paused
                },
                onLongPress = { showShare = true },
                onDoubleTap = {
                    heart = true
                    if (isDrama) pendingLike = scope.launch { delay(900); vm.doubleTapLike(v.id) }
                    else vm.doubleTapLike(v.id)
                }
            )
        }
    ) {
        val duet = duetOrig
        val duetSide = duet != null && (duetMeta?.duetLayout ?: "side") == "side"
        val duetPip = duet != null && !duetSide
        val duetPlaying = active && !paused && dramaOpen == null && !breakOn && !landscapeOn
        if (duet != null && duetSide) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.5f)) { DuetOriginal(duet, duetPlaying) }
        Box(if (duetSide) Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f) else Modifier.fillMaxSize()) {
        if (proj != null) {
            ProjectPlayer(proj, v.id, active && !paused && dramaOpen == null && !breakOn && !landscapeOn, settings.muted) { progress = it }
        } else if (v.isImage) {
            val pager = rememberPagerState { photos.size }
            LaunchedEffect(active, paused, photos.size) {
                while (active && !paused && dramaOpen == null && !breakOn && !landscapeOn && photos.size > 1) {
                    delay(3000)
                    pager.animateScrollToPage((pager.currentPage + 1) % photos.size)
                }
            }
            HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                AsyncImage(
                    model = mediaModel(photos[i]), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                )
            }
            if (photos.size > 1) {
                Row(
                    Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    repeat(photos.size) { i ->
                        Box(
                            Modifier.size(6.dp).clip(CircleShape)
                                .background(if (i == pager.currentPage) Color.White else Color.White.copy(alpha = .4f))
                        )
                    }
                }
            }
            if (audioPath != null) {
                AudioLayer(mediaUri(audioPath), active && !paused && dramaOpen == null && !breakOn && !landscapeOn && AppState.foreground, settings.muted)
            }
        } else {
            PlayerLayer(v, active && !paused && dramaOpen == null && !breakOn && !landscapeOn, settings.muted) { progress = it }
        }
        }
        if (duet != null && duetPip) Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = 96.dp, start = 12.dp).size(118.dp, 168.dp).clip(RoundedCornerShape(14.dp))) { DuetOriginal(duet, duetPlaying) }
        LiveReactionsLayer(v.cloudId, active, showReact) { showReact = false }
        if (paused && (!v.isImage || isAlbum)) Icon(Icons.Default.PlayArrow, null, tint = Color.White.copy(alpha = .7f),
            modifier = Modifier.align(Alignment.Center).size(88.dp))
        AnimatedVisibility(heart, Modifier.align(Alignment.Center), enter = scaleIn(), exit = fadeOut()) {
            Icon(Icons.Default.Favorite, null, tint = Color(0xFFFF2D87), modifier = Modifier.size(110.dp))
        }

        if (!ClearDisplay.on) Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 16.dp, end = 90.dp)) {
            if (isDrama) {
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(Color(0xFFFF2D87), Color(0xFF7B2FF7))))
                        .clickable { vm.openDrama(sid, vm.lastEpisode(sid) ?: maxOf(1, v.episodeNo)) }.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Movie, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text((if (vm.lastEpisode(sid) != null) "CONTINUE EPISODE " + vm.lastEpisode(sid) + " of " + maxOf(1, epCount) else "DRAMA - " + maxOf(1, epCount) + " episodes - triple-tap"), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
            }
            Text("@${v.user}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            val isAi by produceState(false, v.cloudId) { value = v.cloudId?.let { AiLabel.isAi(it) } ?: false }
            if (isAi) { Spacer(Modifier.height(4.dp)); AiTag() }
            val postMeta by produceState<PostMeta.Meta?>(null, v.cloudId) { value = v.cloudId?.let { PostMeta.get(it) } }
            postMeta?.let { pm ->
                val orig = pm.remixOf
                if (orig != null) Text("🔁 Remix of @" + (pm.remixOfUser ?: ""), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).clickable { scope.launch { vm.openLinkedPost(orig)?.let { openedId = it } } }.padding(horizontal = 9.dp, vertical = 3.dp))
                if (pm.actCount > 0) Text("🗳 Join in", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color(0xCCFF2D87)).clickable { showJoin = true }.padding(horizontal = 9.dp, vertical = 3.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(v.caption, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.MusicNote, null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text(v.music, color = Color.White, fontSize = 13.sp, maxLines = 1)
            }
        }

        if (!ClearDisplay.on) Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(contentAlignment = Alignment.BottomCenter) {
                Avatar(if (v.local) profile.avatar else people[v.user]?.avatarUrl, v.user, 48.dp, Modifier.clickable { onUser(v) })
                if (!v.local && v.user !in following) Box(
                    Modifier.offset(y = 9.dp).size(20.dp).clip(CircleShape)
                        .background(Color(0xFFFF2D87)).clickable { vm.toggleFollow(v.user) },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Add, "Follow", tint = Color.White, modifier = Modifier.size(14.dp)) }
            }
            Action(Icons.Default.Favorite, fmt(v.likes), if (v.liked) Color(0xFFFF2D87) else Color.White) { vm.toggleLike(v.id) }
            Action(Icons.Default.ChatBubble, fmt(v.comments.size), Color.White) { showComments = true }
            Action(Icons.Default.Bookmark, if (v.saved) "Saved" else "Save", if (v.saved) Color(0xFFFFC107) else Color.White) { vm.toggleSave(v.id) }
            if (v.cloudId != null) Action(Icons.Default.EmojiEmotions, "React", Color.White) { showReact = !showReact }
            if (v.cloudId != null && !v.local) Action(Icons.Default.CardGiftcard, "Gift", Color(0xFFFFD740)) { showGift = true }
            Action(Icons.Default.Poll, "Join", Color.White) {
                if (v.cloudId != null) showJoin = true
                else android.widget.Toast.makeText(ctx, "Votes, ideas and remixes work on videos that are posted online. This video is not online yet.", android.widget.Toast.LENGTH_LONG).show()
            }
            Action(Icons.Default.Share, fmt(v.shares), Color.White) { showShare = true }
        }

        EndMark(progress, totalMs, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 16.dp, top = 60.dp))
        if (!v.isImage) LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp),
            color = Color.White, trackColor = Color.White.copy(alpha = .2f)
        )
    }

    if (showShare) ShareSheet(v, vm) { showShare = false }
    if (showGift) GiftSheet(v) { showGift = false }
    if (showJoin) InteractiveSheet(v, vm, onOpenPost = { cid -> showJoin = false; scope.launch { vm.openLinkedPost(cid)?.let { openedId = it } } }, onDismiss = { showJoin = false })
    openedId?.let { oid ->
        val vlist = (vids + remoteAll).filter { it.id == oid }
        androidx.compose.ui.window.Dialog(onDismissRequest = { openedId = null }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) { FeedPager(vm, vlist, 0, onClose = { openedId = null }) }
        }
    }
    if (showComments) {
        ModalBottomSheet(onDismissRequest = { showComments = false }, containerColor = Color(0xFF1A1A1A)) {
            CommentsSheet(v, vm)
        }
    }
}

@Composable
fun Action(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(32.dp))
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}
