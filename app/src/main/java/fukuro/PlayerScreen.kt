package fukuro

import android.os.Bundle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

// Player chrome follows the selected app theme. Dark mode keeps the high-contrast white
// treatment over artwork; light mode uses the same Material foregrounds as the rest of the app.
private val TxtPrimary: Color
    @Composable @ReadOnlyComposable get() =
        if (Fukuro.colors.isDark) Color.White else Fukuro.colors.onBackground
private val TxtSecondary: Color
    @Composable @ReadOnlyComposable get() =
        if (Fukuro.colors.isDark) Color(0xB3FFFFFF) else Fukuro.colors.onSurfaceVariant.copy(alpha = 0.82f)
private val PanelBg: Color
    @Composable @ReadOnlyComposable get() =
        if (Fukuro.colors.isDark) Color(0x59000000) else Fukuro.colors.surface.copy(alpha = 0.90f)
private val PlayerTrack: Color
    @Composable @ReadOnlyComposable get() =
        if (Fukuro.colors.isDark) Color(0x40FFFFFF) else Color.Black.copy(alpha = 0.16f)

private fun androidx.media3.common.Player.isPlaybackLoading(): Boolean =
    playerError == null && playWhenReady &&
        (playbackState == androidx.media3.common.Player.STATE_IDLE ||
            playbackState == androidx.media3.common.Player.STATE_BUFFERING)

/**
 * The book page. Doubles as the now-playing screen:
 *  - [itemId] null  -> shows whatever is currently loaded in the player
 *  - [itemId] set   -> shows that book; if it isn't the one playing, the transport
 *                      collapses to a single Play button that starts it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    vm: ShelfViewModel,
    controller: MediaController?,
    itemId: String? = null,
    onBack: () -> Unit,
    onPlayBook: (String, Double?) -> Unit = { _, _ -> },
    onOpenBook: (String) -> Unit = {},
    onOpenSeries: (String) -> Unit = {},
    onOpenAuthor: (String) -> Unit = {},
    onOpenRecommendation: (BookRecommendation) -> Unit = {},
) {
    val state by vm.state.collectAsState()
    val dlna by DlnaOutput.selected.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val skipBack by vm.store.skipBackFlow.collectAsState(initial = 10)
    val skipFwd by vm.store.skipForwardFlow.collectAsState(initial = 30)
    val trackScope by vm.store.trackScopeFlow.collectAsState(initial = "book")
    val swipeAction by vm.store.swipeActionFlow.collectAsState(initial = "chapter")
    var playingId by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<LibraryItem?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var showLoadingSpinner by remember { mutableStateOf(false) }
    // absolute book position/duration from the service: the controller's own position is
    // scoped to whatever the progress bars show, so it can't be used for this
    var livePosSec by remember { mutableStateOf<Double?>(null) }
    var liveDurSec by remember { mutableStateOf(0.0) }
    var sleepRemaining by remember { mutableLongStateOf(0L) }
    var sleepChaptersRemaining by remember { mutableIntStateOf(0) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(1.0f) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var chaptersExpanded by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var similarBooks by remember { mutableStateOf<List<BookRecommendation>>(emptyList()) }
    var similarBooksLoading by remember { mutableStateOf(false) }
    var similarBooksLoaded by remember { mutableStateOf(false) }
    var similarRefreshRequest by remember { mutableIntStateOf(0) }
    var handledSimilarRefresh by remember { mutableIntStateOf(0) }
    var similarBooksForId by remember { mutableStateOf<String?>(null) }

    androidx.compose.runtime.DisposableEffect(controller) {
        val activeController = controller
        if (activeController == null) {
            onDispose { }
        } else {
            val listener = object : androidx.media3.common.Player.Listener {
                override fun onEvents(
                    player: androidx.media3.common.Player,
                    events: androidx.media3.common.Player.Events,
                ) {
                    val newPlayingId = player.currentMediaItem?.mediaId
                        ?.takeIf { it.startsWith(PlayerService.BOOK_PREFIX) }
                        ?.removePrefix(PlayerService.BOOK_PREFIX)?.substringBefore('#')
                    if (playingId != newPlayingId) {
                        // A position response for the previous queue can arrive after this
                        // event. Do not show that old chapter on the newly selected book.
                        livePosSec = null
                        liveDurSec = 0.0
                    }
                    playingId = newPlayingId
                    // `isPlaying` drops to false while a seek re-buffers. Keep the
                    // transport on Pause when playback is still queued to resume.
                    isPlaying = player.playWhenReady
                    isLoading = player.isPlaybackLoading()
                }
            }
            activeController.addListener(listener)
            playingId = activeController.currentMediaItem?.mediaId
                ?.takeIf { it.startsWith(PlayerService.BOOK_PREFIX) }
                ?.removePrefix(PlayerService.BOOK_PREFIX)?.substringBefore('#')
            isPlaying = activeController.playWhenReady
            isLoading = activeController.isPlaybackLoading()
            onDispose { activeController.removeListener(listener) }
        }
    }

    LaunchedEffect(isLoading) {
        showLoadingSpinner = false
        if (isLoading) {
            delay(1000)
            showLoadingSpinner = true
        }
    }

    LaunchedEffect(controller) {
        while (true) {
            controller?.let { c ->
                val currentPlayingId = c.currentMediaItem?.mediaId
                    ?.takeIf { it.startsWith(PlayerService.BOOK_PREFIX) }
                    ?.removePrefix(PlayerService.BOOK_PREFIX)?.substringBefore('#')
                if (playingId != currentPlayingId) {
                    livePosSec = null
                    liveDurSec = 0.0
                }
                playingId = currentPlayingId
                speed = c.playbackParameters.speed
                val p = c.sendCustomCommand(
                    SessionCommand(PlayerService.CMD_BOOK_POSITION, Bundle.EMPTY), Bundle.EMPTY
                )
                p.addListener({
                    try {
                        val b = p.get().extras
                        val responseBookId = b.getString("itemId")
                        val activeBookId = c.currentMediaItem?.mediaId
                            ?.takeIf { it.startsWith(PlayerService.BOOK_PREFIX) }
                            ?.removePrefix(PlayerService.BOOK_PREFIX)?.substringBefore('#')
                        if (responseBookId == activeBookId) {
                            livePosSec = b.getDouble("posSec", 0.0)
                            liveDurSec = b.getDouble("durSec", 0.0)
                        }
                    } catch (_: Exception) {}
                }, java.util.concurrent.Executor { it.run() })
                val f = c.sendCustomCommand(
                    SessionCommand(PlayerService.CMD_SLEEP_REMAINING, Bundle.EMPTY), Bundle.EMPTY
                )
                f.addListener({
                    try {
                        val b = f.get().extras
                        sleepRemaining = b.getLong("remainingSec", 0)
                        sleepChaptersRemaining = b.getInt("remainingChapters", 0)
                    } catch (_: Exception) {}
                }, java.util.concurrent.Executor { it.run() })
            }
            delay(1000)
        }
    }

    val displayId = itemId ?: playingId
    val isCurrent = displayId != null && displayId == playingId
    val isCurrentLoading = isCurrent && isLoading

    LaunchedEffect(displayId) {
        detail = null
        livePosSec = null
        val id = displayId ?: return@LaunchedEffect
        // a downloaded book reads from disk first: the page fills in at once and still
        // works with no server. The server copy then replaces it when there is one.
        detail = withContext(Dispatchers.IO) { vm.downloads.localItem(id) }
        if (detail == null || vm.state.value.serverOnline) {
            runCatching { vm.api.item(id) }.getOrNull()?.let {
                detail = it
                vm.cachePlayableItem(it)
                vm.prefetchBook(id)
            }
        }
    }

    if (displayId == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Nothing playing") }
        return
    }

    val libItem = state.items.firstOrNull { it.id == displayId }
    val meta = libItem?.media?.metadata ?: detail?.media?.metadata
    val title = meta?.title ?: ""
    val author = meta?.authorName ?: ""
    val coverUrl = vm.coverModel(displayId)
    // Blend into the player surface and normalize for whichever foreground the selected
    // theme uses, so the light page remains readable without changing other consumers.
    val artworkBackground =
        rememberArtworkUiColor(
            displayId,
            state.coverRevision,
            coverUrl,
            Fukuro.colors.playerBase,
            lightForeground = !Fukuro.colors.isDark,
        )
    // Pure black remains true black; regular light/dark themes use their own page base.
    val playerBase = Fukuro.colors.playerBase
    val playerBackground by androidx.compose.animation.animateColorAsState(
        artworkBackground ?: playerBase,
        animationSpec = tween(500),
        label = "playerArtworkBackground",
    )
    val seriesOfBook = state.series.firstOrNull { s -> s.books.any { b -> b.id == displayId } }
    val recommendationSeed = detail ?: libItem
    val playerListState = rememberLazyListState()
    var titleAboveBar by remember(displayId) { mutableStateOf(false) }
    val showCompactPlayer = titleAboveBar || playerListState.firstVisibleItemIndex > 0
    val titleBarLimit = with(LocalDensity.current) { 96.dp.toPx() }
    val shouldLoadSimilarBooks by remember(displayId) {
        derivedStateOf {
            playerListState.firstVisibleItemIndex > 0 ||
                playerListState.firstVisibleItemScrollOffset > 240
        }
    }
    val saved = state.progress[displayId]
    val bookDuration = detail?.media?.duration ?: libItem?.media?.duration ?: 0.0

    val absolutePosSec =
        if (isCurrent) livePosSec ?: saved?.currentTime ?: 0.0
        else saved?.currentTime ?: 0.0
    val chapters = detail?.media?.chapters ?: emptyList()
    val totalBookSec = (if (bookDuration > 0) bookDuration else liveDurSec).coerceAtLeast(1.0)
    val bookFraction = (absolutePosSec / totalBookSec).toFloat().coerceIn(0f, 1f)
    val currentChapter = chapters.firstOrNull {
        absolutePosSec >= it.start && absolutePosSec < it.end
    }
    val showCoverBookProgress = trackScope == "chapter_cover" && currentChapter != null

    LaunchedEffect(
        displayId,
        shouldLoadSimilarBooks,
        similarRefreshRequest,
        recommendationSeed?.tags,
        recommendationSeed?.media?.metadata?.genres,
    ) {
        if (similarBooksForId != displayId) {
            similarBooksForId = displayId
            similarBooks = emptyList()
            similarBooksLoaded = false
            similarBooksLoading = false
        }
        if (!shouldLoadSimilarBooks) return@LaunchedEffect
        val seed = recommendationSeed ?: return@LaunchedEffect
        val force = similarRefreshRequest != handledSimilarRefresh
        handledSimilarRefresh = similarRefreshRequest
        similarBooksLoading = true
        val result = runCatching { vm.similarRecommendations(seed, force = force) }
        if (result.isSuccess) similarBooks = result.getOrDefault(emptyList())
        similarBooksLoading = false
        similarBooksLoaded = true
    }

    fun seekAbsolute(sec: Double) {
        // the service owns the track layout; hand it book seconds and let it land the seek
        controller?.sendCustomCommand(
            SessionCommand(PlayerService.CMD_SEEK_ABS, Bundle.EMPTY),
            Bundle().apply { putDouble("posSec", sec.coerceAtLeast(0.0)) }
        )
        livePosSec = sec
    }

    // pull down to dismiss: only takes over once the content can't scroll up any further
    val scope = rememberCoroutineScope()
    val dismissPx = with(LocalDensity.current) { 96.dp.toPx() }
    val flingAssistPx = with(LocalDensity.current) { 24.dp.toPx() }
    // plain float state: updated synchronously during scroll. Using an Animatable here
    // meant launching a coroutine per scroll event, which made scrolling stutter.
    var dragPx by remember { mutableFloatStateOf(0f) }
    val dismissConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // close the gap first when scrolling back up
                if (dragPx > 0f && available.y < 0f) {
                    val take = minOf(dragPx, -available.y)
                    dragPx -= take
                    return Offset(0f, -take)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput) {
                    // Follow the finger directly. The old half-speed movement made the
                    // sheet feel heavy and forced an unnecessarily long gesture.
                    dragPx += available.y
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragPx > dismissPx || (dragPx > flingAssistPx && available.y > 900f)) {
                    onBack()
                } else if (dragPx > 0f) {
                    animate(dragPx, 0f, animationSpec = tween(130)) { v, _ -> dragPx = v }
                }
                return Velocity.Zero
            }
        }
    }

    // corners round off as the sheet is pulled away from the top of the screen
    // Sideways swipe: chapter to chapter, or book to book inside a series when the
    // setting says so. A standalone book always falls back to chapters, since there is
    // nothing to move between. The detector is attached to the cover below: putting it
    // on this full-page Box made it compete with both scrubbers and pull-to-dismiss.
    val swipePx = with(LocalDensity.current) { 64.dp.toPx() }
    val slide = rememberSwipeSlide(displayId to swipeAction)
    fun onSwipe(forward: Boolean) {
        val sibling = if (swipeAction == "book") vm.siblingInSeries(displayId, forward) else null
        if (sibling != null) onPlayBook(sibling, null)
        else controller?.sendCustomCommand(
            SessionCommand(PlayerService.CMD_SKIP_CHAPTER, Bundle.EMPTY),
            Bundle().apply { putInt("dir", if (forward) 1 else -1) }
        )
    }

    Box(
        Modifier.fillMaxSize()
            .nestedScroll(dismissConnection)
            .offset { IntOffset(0, dragPx.roundToInt()) }
            .clip(
                RoundedCornerShape(
                    topStart = (dragPx / dismissPx * 28f).coerceIn(0f, 28f).dp,
                    topEnd = (dragPx / dismissPx * 28f).coerceIn(0f, 28f).dp
                )
            )
            .background(playerBase)
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                val compactProgressColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                TopAppBar(
                    modifier = if (showCompactPlayer) {
                        Modifier.drawBehind {
                            drawRect(playerBase)
                            drawRect(
                                compactProgressColor,
                                size = androidx.compose.ui.geometry.Size(size.width * bookFraction, size.height),
                            )
                        }
                    } else Modifier,
                    title = {
                        if (showCompactPlayer) {
                            Column {
                                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, color = TxtPrimary)
                                Text(
                                    currentChapter?.title?.takeIf { it.isNotBlank() } ?: author,
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, color = TxtSecondary,
                                )
                            }
                        } else seriesOfBook?.name?.takeIf { it.isNotBlank() }?.let { seriesName ->
                            Text(
                                seriesName,
                                style = MaterialTheme.typography.titleSmall,
                                color = TxtPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                "Close",
                                Modifier.size(32.dp),
                                tint = TxtPrimary,
                            )
                        }
                    },
                    actions = {
                        if (showCompactPlayer && isCurrent) {
                            IconButton(onClick = {
                                controller?.let { it.seekTo((it.currentPosition - skipBack * 1000L).coerceAtLeast(0)) }
                            }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Replay10, "Back $skipBack seconds", tint = TxtPrimary)
                            }
                            IconButton(onClick = {
                                if (isPlaying) controller?.pause() else controller?.play()
                            }, modifier = Modifier.size(36.dp)) {
                                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    if (isPlaying) "Pause" else "Play", tint = TxtPrimary)
                            }
                            IconButton(onClick = {
                                controller?.let { it.seekTo(it.currentPosition + skipFwd * 1000L) }
                            }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Forward30, "Forward $skipFwd seconds", tint = TxtPrimary)
                            }
                        }
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, "More", tint = TxtPrimary)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            }
        ) { pad ->
            // the list runs the full height, under the transparent top bar, so the
            // artwork wash starts at the very top of the screen; the bar's height is
            // held by a spacer inside the washed block instead.
            LazyColumn(
                Modifier.fillMaxSize(),
                state = playerListState,
                contentPadding = PaddingValues(bottom = pad.calculateBottomPadding()),
            ) {
                item {
                    Column(
                        Modifier.fillMaxWidth()
                            // the wash belongs to this block and scrolls with it: on the
                            // page background it stayed put under the moving content and
                            // read as parallax. Full strength behind the cover, letting
                            // go into black by the end of the transport.
                            .background(
                                Brush.verticalGradient(
                                    0f to playerBackground,
                                    0.30f to lerp(playerBase, playerBackground, 0.62f),
                                    0.62f to lerp(playerBase, playerBackground, 0.20f),
                                    1f to playerBase,
                                )
                            )
                    ) {
                        Spacer(Modifier.height(pad.calculateTopPadding()))
                        if (showCoverBookProgress) {
                            // whole-book timings sit above the artwork: on the cover they
                            // collided with the title block and were easy to miss
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .padding(bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(fmtMs((absolutePosSec * 1000).toLong()),
                                    style = MaterialTheme.typography.bodySmall, color = TxtSecondary)
                                Text(
                                    "${chapters.indexOf(currentChapter) + 1} / ${chapters.size}",
                                    style = MaterialTheme.typography.bodySmall, color = TxtSecondary,
                                )
                                Text("-${fmtMs(((totalBookSec - absolutePosSec).coerceAtLeast(0.0) * 1000).toLong())}",
                                    style = MaterialTheme.typography.bodySmall, color = TxtSecondary)
                            }
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxWidth()
                                // Artwork and the controls under it shift down as one
                                // block, away from the fixed top bar.
                                .padding(top = if (showCoverBookProgress) 16.dp else 24.dp)
                                // exactly the shape every other cover in the app takes.
                                // A fixed extra strip under the artwork used to make this
                                // panel longer than 2:3, which read as the wrong ratio.
                                .aspectRatio(BOOK_COVER_ASPECT_RATIO)
                                .clip(RoundedCornerShape(20.dp))
                                // Chapter/book navigation belongs to the artwork only.
                                // Keeping this before the visual transform also gives the
                                // cover a stable hit area while it follows the finger.
                                .swipeSlideInput(
                                    state = slide,
                                    key = displayId to swipeAction,
                                    thresholdPx = swipePx,
                                    travelPx = swipePx * 1.6f,
                                    onCommit = { forward -> onSwipe(forward) }
                                )
                                .swipeSlideVisual(slide)
                            ) {
                            CoverImage(
                                model = coverUrl,
                                contentDescription = title,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (showCoverBookProgress) {
                                // book progress on the cover follows the same choice the
                                // shelves do, so one setting governs every cover in the app
                                if (state.progressStyle == "circle") {
                                    CoverProgressRing(
                                        progress = bookFraction,
                                        boxScope = this,
                                        // artwork here fills the screen, where the shelves'
                                        // 26dp ring would read as a speck
                                        size = 48.dp,
                                        padding = 16.dp,
                                        alignment = Alignment.TopEnd,
                                    )
                                } else {
                                    // Keep the book bar inside the cover's rounded top
                                    // corners. Unlike Material's indicator, this has a
                                    // stable, single-colour track and a clean accent fill.
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .padding(horizontal = 20.dp)
                                            .height(5.dp)
                                            .align(Alignment.TopCenter)
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(PlayerTrack)
                                    ) {
                                        if (bookFraction > 0f) {
                                            Box(
                                                Modifier.fillMaxWidth(bookFraction)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(1.dp))
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                        }
                                    }
                                }
                            }
                            // All now-playing controls live on the cover. The scrim follows the
                            // theme so light mode keeps dark, readable labels over the artwork.
                            Box(
                                Modifier.fillMaxSize().background(
                                    run {
                                        val scrim = if (Fukuro.colors.isDark) Color.Black else Color.White
                                        Brush.verticalGradient(
                                            0f to Color.Transparent,
                                            0.28f to Color.Transparent,
                                            0.58f to scrim.copy(alpha = 0.62f),
                                            1f to scrim.copy(alpha = 0.92f),
                                        )
                                    }
                                )
                            )
                            Column(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                    .padding(16.dp)
                            ) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = TxtPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    // the output control moved below the transport, so the
                                    // title keeps the full width to itself
                                    modifier = Modifier.fillMaxWidth()
                                        .onGloballyPositioned {
                                            titleAboveBar = it.positionInRoot().y + it.size.height <= titleBarLimit
                                        }
                                        .basicMarquee(iterations = Int.MAX_VALUE),
                                )
                                if (author.isNotBlank()) {
                                    Text(author, style = MaterialTheme.typography.bodyMedium, color = TxtSecondary)
                                }
                                if (saved?.isFinished == true) {
                                    Text("Finished ✓", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary)
                                }
                                if (sleepRemaining > 0 || sleepChaptersRemaining > 0) {
                                    Text(
                                        if (sleepRemaining > 0) {
                                            "Sleep in ${sleepRemaining / 60}:${"%02d".format(sleepRemaining % 60)}"
                                        } else {
                                            "Sleep after $sleepChaptersRemaining ${if (sleepChaptersRemaining == 1) "chapter" else "chapters"}"
                                        },
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))

                                // The scrubber spans either the whole book or just the current
                                // chapter, per the Settings choice. Positions stay absolute.
                                val perChapter = trackScope != "book" && currentChapter != null
                                val spanStart = if (perChapter) currentChapter!!.start else 0.0
                                val spanLen = if (perChapter) {
                                    (currentChapter!!.end - currentChapter.start).coerceAtLeast(1.0)
                                } else totalBookSec
                                // A non-playing book needs its real duration before a manual
                                // bookmark can be placed; otherwise totalBookSec is its 1s UI
                                // fallback while details are still loading.
                                val canSetProgress = isCurrent || bookDuration > 0.0
                                val accent = MaterialTheme.colorScheme.primary
                                var dragSec by remember(displayId) { mutableStateOf<Float?>(null) }
                                val shownSec = (dragSec?.toDouble() ?: (absolutePosSec - spanStart))
                                    .coerceIn(0.0, spanLen)
                                val frac = (shownSec / spanLen).toFloat().coerceIn(0f, 1f)

                                if (trackScope == "chapter_stacked" && currentChapter != null) {
                                    var bookDragSec by remember(displayId) { mutableStateOf<Float?>(null) }
                                    val bookShownSec = (bookDragSec?.toDouble() ?: absolutePosSec)
                                        .coerceIn(0.0, totalBookSec)
                                    Scrubber(
                                        fraction = (bookShownSec / totalBookSec).toFloat(),
                                        enabled = canSetProgress,
                                        accent = accent,
                                        onScrub = { f -> bookDragSec = f * totalBookSec.toFloat() },
                                        onScrubEnd = { f ->
                                            val position = f * totalBookSec
                                            if (isCurrent) seekAbsolute(position) else vm.setManualProgress(displayId, position)
                                            bookDragSec = null
                                        },
                                        onScrubCancel = { bookDragSec = null },
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(fmtMs((bookShownSec * 1000).toLong()),
                                            style = MaterialTheme.typography.bodySmall, color = TxtSecondary)
                                        Text("-${fmtMs(((totalBookSec - bookShownSec) * 1000).toLong())}",
                                            style = MaterialTheme.typography.bodySmall, color = TxtSecondary)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                }

                                currentChapter?.title?.takeIf { it.isNotBlank() }?.let { chapterNow ->
                                    Text(
                                        chapterNow,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TxtSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                    )
                                }
                                Scrubber(
                                    fraction = frac,
                                    enabled = canSetProgress,
                                    accent = accent,
                                    onScrub = { f -> dragSec = f * spanLen.toFloat() },
                                    onScrubEnd = { f ->
                                        val position = spanStart + f * spanLen
                                        if (isCurrent) seekAbsolute(position) else vm.setManualProgress(displayId, position)
                                        dragSec = null
                                    },
                                    onScrubCancel = { dragSec = null },
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(fmtMs((shownSec * 1000).toLong()),
                                        style = MaterialTheme.typography.bodySmall, color = TxtSecondary)
                                    Text(
                                        if (perChapter) "-${fmtMs(((spanLen - shownSec) * 1000).toLong())}"
                                        else fmtMs((spanLen * 1000).toLong()),
                                        style = MaterialTheme.typography.bodySmall, color = TxtSecondary
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(72.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    // speed and sleep are the row's two edge controls, so
                                    // they get the same 48dp box: their contents then sit
                                    // the same distance in from either side
                                    TextButton(
                                        onClick = {
                                            if (dlna != null) android.widget.Toast.makeText(
                                                context, "DLNA playback uses normal speed", android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                            else showSpeedDialog = true
                                        },
                                        modifier = Modifier.align(Alignment.CenterStart).size(48.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        shape = FukuroButtonShape,
                                    ) {
                                        Text(
                                            "${fmtSpeed(speed)}x",
                                            maxLines = 1, softWrap = false,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (abs(speed - 1f) > 0.01f) MaterialTheme.colorScheme.primary
                                            else TxtSecondary
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.align(Alignment.Center),
                                        verticalAlignment = Alignment.CenterVertically,
                                        // Keep the transport compact enough to leave clear,
                                        // balanced space around speed and sleep at the edges.
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        IconButton(
                                            enabled = isCurrent,
                                            modifier = Modifier.size(56.dp),
                                            onClick = {
                                                controller?.let {
                                                    it.seekTo((it.currentPosition - skipBack * 1000L).coerceAtLeast(0))
                                                }
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.Replay10, "Back $skipBack seconds", Modifier.size(44.dp),
                                                tint = if (isCurrent) TxtPrimary else TxtPrimary.copy(alpha = 0.35f)
                                            )
                                        }
                                        PlayPauseKnockout(
                                            isPlaying = isCurrent && isPlaying,
                                            isLoading = isCurrentLoading && showLoadingSpinner,
                                            onClick = {
                                                if (!isCurrent) onPlayBook(displayId, null)
                                                else if (isCurrentLoading) controller?.pause()
                                                else {
                                                    val shouldPlay = !isPlaying
                                                    isPlaying = shouldPlay
                                                    if (shouldPlay) controller?.play() else controller?.pause()
                                                }
                                            }
                                        )
                                        IconButton(
                                            enabled = isCurrent,
                                            modifier = Modifier.size(56.dp),
                                            onClick = {
                                                controller?.let { it.seekTo(it.currentPosition + skipFwd * 1000L) }
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.Forward30, "Forward $skipFwd seconds", Modifier.size(44.dp),
                                                tint = if (isCurrent) TxtPrimary else TxtPrimary.copy(alpha = 0.35f)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showSleepDialog = true },
                                        modifier = Modifier.align(Alignment.CenterEnd).size(48.dp),
                                    ) {
                                        Icon(
                                            Icons.Filled.Bedtime, "Sleep timer", Modifier.size(22.dp),
                                            tint = if (sleepRemaining > 0 || sleepChaptersRemaining > 0) MaterialTheme.colorScheme.primary
                                            else TxtSecondary
                                        )
                                    }
                                }
                            }
                        }
                        }
                        // these belong to the transport above them, so they sit right
                        // under it rather than a screen away
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PlaybackOutputLabel(
                                tint = TxtSecondary,
                                labelColor = TxtSecondary,
                                modifier = Modifier.weight(1f, fill = false),
                                controller = controller,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FavoriteHeart(
                                    favorite = displayId in state.favorites,
                                    onToggle = { vm.toggleFavorite(displayId) },
                                    tint = if (displayId in state.favorites) MaterialTheme.colorScheme.primary else TxtPrimary,
                                )
                                DownloadIconButton(vm, displayId)
                            }
                        }
                        // one rhythm down the page: the same gap that separates the
                        // transport from the actions separates them from what follows
                        Spacer(Modifier.height(8.dp))
                    }
                }

                // ----- chapters -----
                if (chapters.isNotEmpty()) {
                    val currentCh = chapters.firstOrNull { absolutePosSec >= it.start && absolutePosSec < it.end }
                    item {
                        Row(
                            Modifier.fillMaxWidth().clickable { chaptersExpanded = !chaptersExpanded }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Chapters (${chapters.size})", style = MaterialTheme.typography.titleMedium,
                                color = TxtPrimary, modifier = Modifier.weight(1f)
                            )
                            val rot by animateFloatAsState(if (chaptersExpanded) 180f else 0f, label = "chevron")
                            Icon(
                                Icons.Filled.ExpandMore, if (chaptersExpanded) "Collapse" else "Expand",
                                tint = TxtSecondary, modifier = Modifier.rotate(rot)
                            )
                        }
                    }
                    if (!chaptersExpanded) {
                        currentCh?.let { ch ->
                            item {
                                val inChapter = absolutePosSec - ch.start
                                val chLen = (ch.end - ch.start).coerceAtLeast(1.0)
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                                        .clip(RoundedCornerShape(10.dp)).background(PanelBg)
                                        .clickable { chaptersExpanded = true }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        ch.title.ifBlank { "Chapter ${chapters.indexOf(ch) + 1}" },
                                        style = MaterialTheme.typography.bodyMedium, color = TxtPrimary,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${fmtMs((inChapter * 1000).toLong())} / ${fmtMs((chLen * 1000).toLong())} in this chapter",
                                        style = MaterialTheme.typography.bodySmall, color = TxtSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        items(chapters.size) { i ->
                            val ch: Chapter = chapters[i]
                            val current = absolutePosSec >= ch.start && absolutePosSec < ch.end
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        if (isCurrent) seekAbsolute(ch.start)
                                        else onPlayBook(displayId, ch.start)
                                    }
                                    .background(if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent)
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    ch.title.ifBlank { "Chapter ${i + 1}" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (current) MaterialTheme.colorScheme.primary else TxtPrimary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    // per-chapter mode cares about how long each chapter
                                    // is; whole-book mode wants where it starts
                                    if (trackScope != "book") fmtMs(((ch.end - ch.start) * 1000).toLong())
                                    else fmtMs((ch.start * 1000).toLong()),
                                    style = MaterialTheme.typography.bodySmall, color = TxtSecondary
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(8.dp)) }
                }

                // ----- series -----
                if (seriesOfBook != null) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpenSeries(seriesOfBook.id) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Series", style = MaterialTheme.typography.titleMedium, color = TxtPrimary)
                                Text(
                                    "${seriesOfBook.name} • ${seriesOfBook.books.size} books",
                                    style = MaterialTheme.typography.bodyMedium, color = TxtSecondary
                                )
                            }
                            Text("View", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(seriesOfBook.books, key = { it.id }) { b ->
                                val progress = state.progress[b.id]
                                CarouselCell(
                                    title = b.media.metadata.title ?: "",
                                    meta = null,
                                    cover = vm.coverModel(b.id),
                                    progress = progress?.progress?.toFloat() ?: 0f,
                                    finished = progress?.isFinished == true,
                                    coverSize = state.coverSize,
                                    onClick = {
                                        vm.prefetchBook(b.id)
                                        onOpenBook(b.id)
                                    },
                                    modifier = Modifier,
                                    progressStyle = state.progressStyle,
                                )
                            }
                        }
                    }
                }

                // ----- author -----
                if (author.isNotBlank()) {
                    item {
                        Row(
                            // co-authors live in one string; open the first one's page
                            Modifier.fillMaxWidth()
                                .clickable { onOpenAuthor(author.split(',', ';', '&').first().trim()) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Author", style = MaterialTheme.typography.titleMedium, color = TxtPrimary)
                                Text(author, style = MaterialTheme.typography.bodyMedium, color = TxtSecondary)
                            }
                            Text("View", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                // ----- strictly similar books -----
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Different books like this",
                                style = MaterialTheme.typography.titleMedium,
                                color = TxtPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                enabled = !similarBooksLoading,
                                onClick = { similarRefreshRequest += 1 },
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    "Reload similar books",
                                    tint = if (similarBooksLoading) TxtSecondary.copy(alpha = 0.45f)
                                    else TxtPrimary,
                                )
                            }
                        }
                        Text(
                            "Strict matches based only on this book's tags and author",
                            style = MaterialTheme.typography.bodySmall,
                            color = TxtSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                        )
                        when {
                            similarBooksLoading -> Box(
                                Modifier.fillMaxWidth().height(96.dp),
                                contentAlignment = Alignment.Center,
                            ) { CircularProgressIndicator(Modifier.size(28.dp)) }
                            similarBooks.isNotEmpty() -> LazyRow(
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(similarBooks, key = { recommendationFeedbackKey(it) }) { book ->
                                    CarouselCell(
                                        title = book.title,
                                        meta = book.reason.substringAfter(": ", book.reason),
                                        cover = book.coverUrl,
                                        progress = 0f,
                                        finished = false,
                                        coverSize = state.coverSize,
                                        onClick = { onOpenRecommendation(book) },
                                        progressStyle = state.progressStyle,
                                    )
                                }
                            }
                            similarBooksLoaded -> Text(
                                "No sufficiently close matches found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TxtSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                            )
                        }
                    }
                }

                // ----- about -----
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("About", style = MaterialTheme.typography.titleMedium, color = TxtPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            listOfNotNull(
                                bookDuration.takeIf { it > 0 }?.let { fmtSec(it) },
                                meta?.narratorName?.takeIf { it.isNotBlank() }?.let { "Narrated by $it" },
                                meta?.publishedYear?.takeIf { it.isNotBlank() }
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall, color = TxtSecondary
                        )
                        meta?.description?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = TxtSecondary)
                        }
                    }
                }
                item { Spacer(Modifier.height(48.dp)) }
            }
        }
    }

    if (menuOpen) {
        BookOptionsSheet(
            vm, displayId,
            onDismiss = { menuOpen = false },
            onResetSeek = { if (isCurrent) controller?.seekTo(0, 0) }
        )
    }
    if (showSpeedDialog) {
        var customSpeed by remember { mutableStateOf("") }
        val customValue = customSpeed.replace(',', '.').toFloatOrNull()
        ModalBottomSheet(onDismissRequest = { showSpeedDialog = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 32.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Playback speed", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Text("${fmtSpeed(speed)}x", style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(16.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f).forEach { s ->
                        FilterChip(
                            selected = abs(speed - s) < 0.01f,
                            onClick = { controller?.setPlaybackSpeed(s) },
                            label = { Text("${fmtSpeed(s)}x") }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        customSpeed, { customSpeed = it }, singleLine = true,
                        label = { Text("Custom (0.1x – 10x)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            customValue?.let { v ->
                                controller?.setPlaybackSpeed(v.coerceIn(0.1f, 10.0f)); customSpeed = ""
                            }
                        },
                        enabled = customValue != null && customValue > 0f,
                        shape = FukuroButtonShape,
                    ) { Text("Set") }
                }
                if (customValue != null && customValue > 10f) {
                    Text("Capped at 10x", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showSleepDialog) {
        var customSleep by remember { mutableStateOf("") }
        var customChapters by remember { mutableStateOf("") }
        val customMin = customSleep.toIntOrNull()
        val customChapterCount = customChapters.toIntOrNull()
        fun setTimer(minutes: Int) {
            controller?.sendCustomCommand(
                SessionCommand(PlayerService.CMD_SLEEP_TIMER, Bundle.EMPTY),
                Bundle().apply { putInt("minutes", minutes) })
        }
        fun setChapterTimer(chapters: Int) {
            controller?.sendCustomCommand(
                SessionCommand(PlayerService.CMD_SLEEP_TIMER, Bundle.EMPTY),
                Bundle().apply { putInt("chapters", chapters) })
        }
        ModalBottomSheet(onDismissRequest = { showSleepDialog = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 32.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Sleep timer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (sleepRemaining > 0) {
                        Text("${sleepRemaining / 60}:${"%02d".format(sleepRemaining % 60)} left",
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    } else if (sleepChaptersRemaining > 0) {
                        Text(
                            "$sleepChaptersRemaining ${if (sleepChaptersRemaining == 1) "chapter" else "chapters"} left",
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Time timers fade out before pausing. Chapter timers pause at the chapter end.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Text("Time", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 20, 30, 45, 60, 90, 120).forEach { min ->
                        FilterChip(selected = false, onClick = { setTimer(min); showSleepDialog = false },
                            label = { Text("$min min") })
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        customSleep, { customSleep = it }, singleLine = true,
                        label = { Text("Custom minutes") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { customMin?.let { m -> setTimer(m.coerceIn(1, 720)); showSleepDialog = false } },
                        enabled = customMin != null && customMin > 0,
                        shape = FukuroButtonShape,
                    ) { Text("Start") }
                }
                Spacer(Modifier.height(20.dp))
                Text("Chapters", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 5).forEach { count ->
                        FilterChip(
                            selected = false,
                            onClick = { setChapterTimer(count); showSleepDialog = false },
                            label = { Text("$count ${if (count == 1) "chapter" else "chapters"}") }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        customChapters, { customChapters = it }, singleLine = true,
                        label = { Text("Custom chapters") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            customChapterCount?.let { count ->
                                setChapterTimer(count.coerceIn(1, 99))
                                showSleepDialog = false
                            }
                        },
                        enabled = customChapterCount != null && customChapterCount > 0,
                        shape = FukuroButtonShape,
                    ) { Text("Start") }
                }
                if (sleepRemaining > 0 || sleepChaptersRemaining > 0) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { setTimer(0); showSleepDialog = false },
                        modifier = Modifier.fillMaxWidth(), shape = FukuroButtonShape) { Text("Cancel timer") }
                }
            }
        }
    }
}

/**
 * Progress bar + position dot, drawn from scratch. Material's Slider forces its own
 * track height and thumb padding, which left the dot sitting above the line.
 */
@Composable
private fun Scrubber(
    fraction: Float,
    enabled: Boolean,
    accent: Color,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
    onScrubCancel: () -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    var localFrac by remember { mutableStateOf<Float?>(null) }
    val shown = (localFrac ?: fraction).coerceIn(0f, 1f)
    val dot = 11.dp
    val dotPx = with(LocalDensity.current) { dot.toPx() }
    val scrub by rememberUpdatedState(onScrub)
    val finishScrub by rememberUpdatedState(onScrubEnd)
    val cancelScrub by rememberUpdatedState(onScrubCancel)

    Box(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .then(
                if (!enabled) Modifier else Modifier.pointerInput(enabled) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun update(x: Float) {
                            val f = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            localFrac = f
                            scrub(f)
                        }
                        // Claim the gesture on touch down so player swipes cannot take it
                        // while the finger is still within the horizontal touch slop.
                        down.consume()
                        update(down.position.x)
                        var finished = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                change.consume()
                                update(change.position.x)
                                if (!change.pressed) {
                                    finished = true
                                    localFrac?.let(finishScrub)
                                    break
                                }
                            }
                        } finally {
                            localFrac = null
                            if (!finished) cancelScrub()
                        }
                    }
                }
            ),
        contentAlignment = Alignment.CenterStart // keeps the dot centred on the line
    ) {
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(PlayerTrack))
        Box(Modifier.fillMaxWidth(shown).height(3.dp).clip(CircleShape).background(accent))
        val x = (widthPx * shown - dotPx / 2f).roundToInt().coerceIn(0, (widthPx - dotPx).toInt().coerceAtLeast(0))
        Box(Modifier.offset { IntOffset(x, 0) }.size(dot).clip(CircleShape).background(accent))
    }
}

/** One row in a bottom sheet: icon + label. */
@Composable
private fun SheetAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Download / downloading / downloaded-tap-to-remove, as a single icon button. */
@Composable
private fun DownloadIconButton(vm: ShelfViewModel, itemId: String) {
    val state by vm.state.collectAsState()
    val dlStates by vm.downloadStates.collectAsState()
    val dl = dlStates[itemId]
    val isDownloaded = itemId in state.downloadedIds
    var confirmRemove by remember { mutableStateOf(false) }

    if (confirmRemove) {
        val mb = remember(itemId) { vm.downloads.sizeOnDisk(itemId) / 1_000_000 }
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove download?") },
            text = { Text("Deletes the offline copy from this device and frees $mb MB. The book stays on your server.") },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; vm.deleteDownload(itemId) }, shape = FukuroButtonShape) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }, shape = FukuroButtonShape) { Text("Cancel") } }
        )
    }

    when {
        dl != null && dl.error == null -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { dl.progress },
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.5.dp,
                trackColor = PlayerTrack
            )
        }
        dl?.error != null -> IconButton(onClick = { vm.downloads.clearError(itemId); vm.download(itemId) }) {
            Icon(Icons.Rounded.Download, "Retry download", tint = MaterialTheme.colorScheme.error)
        }
        isDownloaded -> IconButton(onClick = { confirmRemove = true }) {
            Icon(Icons.Rounded.DownloadDone, "Downloaded — tap to remove", tint = MaterialTheme.colorScheme.primary)
        }
        else -> IconButton(onClick = { vm.download(itemId) }) {
            Icon(Icons.Rounded.Download, "Download for offline", tint = TxtPrimary)
        }
    }
}

/**
 * Accent-filled disc with the play/pause glyph punched straight through it, so the
 * artwork behind shows in the glyph.
 */
@Composable
private fun PlayPauseKnockout(isPlaying: Boolean, isLoading: Boolean, onClick: () -> Unit) {
    val buttonColor = if (Fukuro.colors.isDark) Color.White else MaterialTheme.colorScheme.primary
    val spinnerColor = if (Fukuro.colors.isDark) Fukuro.colors.playerBase else MaterialTheme.colorScheme.onPrimary
    Box(
        Modifier
            .size(72.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawBehind {
                drawCircle(buttonColor)
                val cx = size.width / 2f
                val cy = size.height / 2f
                val glyph = size.minDimension * 0.42f
                if (isLoading) return@drawBehind
                if (isPlaying) {
                    val barW = glyph * 0.32f
                    val gap = glyph * 0.30f
                    listOf(cx - gap / 2f - barW, cx + gap / 2f).forEach { left ->
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = Offset(left, cy - glyph / 2f),
                            size = Size(barW, glyph),
                            cornerRadius = CornerRadius(barW * 0.3f),
                            blendMode = BlendMode.DstOut
                        )
                    }
                } else {
                    val w = glyph * 0.9f
                    val nudge = w * 0.12f
                    val path = Path().apply {
                        moveTo(cx - w / 2f + nudge, cy - glyph / 2f)
                        lineTo(cx + w / 2f + nudge, cy)
                        lineTo(cx - w / 2f + nudge, cy + glyph / 2f)
                        close()
                    }
                    drawPath(path, Color.Black, blendMode = BlendMode.DstOut)
                }
            },
        contentAlignment = Alignment.Center,
    )
    {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(30.dp),
                color = spinnerColor,
                strokeWidth = 3.dp,
            )
        }
    }

}

private fun fmtSpeed(f: Float): String = "%.2f".format(f).trimEnd('0').trimEnd('.', ',')

private fun fmtMs(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

private fun fmtSec(sec: Double): String {
    val s = sec.toLong()
    val h = s / 3600; val m = (s % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

/**
 * Sideways swipe with the content following the finger.
 *
 * Without movement a swipe was invisible: the chapter changed and nothing said so. The
 * content now tracks the drag, and on release past [thresholdPx] it slides the rest of
 * the way out, dims, swaps, and returns from the opposite edge — so the change reads as
 * travel in the direction you pushed. A short drag springs back and does nothing.
 *
 * [travelPx] is how far the content may move; the dimming carries the rest, which keeps
 * the full player from dragging a wide empty band across the screen.
 */
class SwipeSlide internal constructor() {
    // Plain float state, written synchronously while dragging. An Animatable here would
    // launch a coroutine per pointer event, which is what made the dismiss drag stutter.
    internal var dx by mutableFloatStateOf(0f)
    internal var fade by mutableFloatStateOf(1f)
}

@Composable
fun rememberSwipeSlide(key: Any?): SwipeSlide = remember(key) { SwipeSlide() }

/**
 * Moves whatever it is attached to. Kept apart from [swipeSlideInput] so the gesture can
 * cover a whole page while only one piece of it - the artwork - actually travels.
 */
fun Modifier.swipeSlideVisual(state: SwipeSlide): Modifier =
    graphicsLayer { translationX = state.dx; alpha = state.fade }

/** Picks up the gesture. Attach to the area that should respond to a swipe. */
@Composable
fun Modifier.swipeSlideInput(
    state: SwipeSlide,
    key: Any?,
    thresholdPx: Float,
    travelPx: Float,
    minAlpha: Float = 0.25f,
    onCommit: (forward: Boolean) -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()

    fun springBack() {
        scope.launch {
            animate(
                state.dx, 0f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)
            ) { v, _ -> state.dx = v }
        }
    }

    return this.pointerInput(key) {
        detectHorizontalDragGestures(
            onDragCancel = { springBack() },
            onDragEnd = {
                if (abs(state.dx) < thresholdPx) {
                    springBack()
                } else {
                    val forward = state.dx < 0f
                    val out = if (forward) -travelPx else travelPx
                    scope.launch {
                        launch {
                            animate(state.fade, minAlpha, animationSpec = tween(120)) { v, _ -> state.fade = v }
                        }
                        animate(state.dx, out, animationSpec = tween(120)) { v, _ -> state.dx = v }
                        // swap while the content is out of the way
                        onCommit(forward)
                        state.dx = -out
                        launch {
                            animate(minAlpha, 1f, animationSpec = tween(200)) { v, _ -> state.fade = v }
                        }
                        animate(
                            state.dx, 0f,
                            animationSpec = tween(240, easing = FastOutSlowInEasing)
                        ) { v, _ -> state.dx = v }
                    }
                }
            },
            // a little resistance, and never further than the slide itself travels
            onHorizontalDrag = { _, amount ->
                state.dx = (state.dx + amount * 0.7f).coerceIn(-travelPx, travelPx)
            }
        )
    }
}


/**
 * The favourite heart, with a pop when it fills.
 *
 * Driven by the state rather than the tap, so a book favourited from the options sheet
 * also pops in the players. Filling gets a loose, bouncy spring; emptying gets a smaller,
 * tighter one - taking something away shouldn't celebrate.
 */
@Composable
fun FavoriteHeart(
    favorite: Boolean,
    onToggle: () -> Unit,
    tint: Color,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
    filled: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Favorite,
    outlined: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.FavoriteBorder,
) {
    val scale = remember { Animatable(1f) }
    var settled by remember { mutableStateOf(false) }

    LaunchedEffect(favorite) {
        if (!settled) { settled = true; return@LaunchedEffect } // don't pop on first draw
        scale.snapTo(if (favorite) 0.6f else 0.85f)
        scale.animateTo(
            1f,
            spring(
                dampingRatio = if (favorite) 0.32f else 0.55f,
                stiffness = Spring.StiffnessMedium
            )
        )
    }

    IconButton(onClick = onToggle, modifier = modifier) {
        Icon(
            if (favorite) filled else outlined,
            if (favorite) "Remove favorite" else "Add favorite",
            Modifier.size(iconSize).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
            tint = tint
        )
    }
}
