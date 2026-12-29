package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.PlayableMediaItem
import com.example.domain.UrlParserAndCommandBuilder
import kotlinx.coroutines.delay
import java.util.Locale

private val PlaybackSpeeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
internal const val MAX_SHORT_DURATION_MS = 180_000L

internal fun isShortVideoPlayback(
    declaredShort: Boolean,
    isAudio: Boolean,
    videoWidth: Int,
    videoHeight: Int,
    pixelWidthHeightRatio: Float,
    durationMs: Long
): Boolean {
    if (isAudio) return false
    if (durationMs > MAX_SHORT_DURATION_MS) return false
    if (videoWidth > 0 && videoHeight > 0) {
        val ratio = if (pixelWidthHeightRatio > 0f) pixelWidthHeightRatio else 1f
        val effectiveWidth = videoWidth * ratio
        return videoHeight > effectiveWidth
    }
    return declaredShort
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(UnstableApi::class)
@Composable
fun OfflineVideoPlayerOverlay(
    playlist: List<PlayableMediaItem>,
    initialIndex: Int,
    onClose: () -> Unit,
    onWatchingItemChanged: ((PlayableMediaItem?) -> Unit)? = null,
    onItemMarkedWatched: ((PlayableMediaItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (playlist.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentIndex by remember(playlist, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, playlist.lastIndex))
    }
    val currentItem = playlist[currentIndex]

    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var loopManuallyToggled by remember(currentItem.id) { mutableStateOf(false) }
    var isLooping by remember(currentItem.id) { mutableStateOf(false) }
    var speedIndex by remember { mutableIntStateOf(1) } // 1.0x
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragMs by remember { mutableFloatStateOf(0f) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var videoWidth by remember(currentItem.id) { mutableIntStateOf(0) }
    var videoHeight by remember(currentItem.id) { mutableIntStateOf(0) }
    var pixelWidthHeightRatio by remember(currentItem.id) { mutableFloatStateOf(1f) }
    var isLandscapeFullscreen by remember { mutableStateOf(false) }
    var zoomToFill by remember { mutableStateOf(false) }
    var dragAccumulated by remember { mutableFloatStateOf(0f) }
    var reportedWatchedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val isShortMode = isShortVideoPlayback(
        declaredShort = currentItem.isShort,
        isAudio = currentItem.isAudio,
        videoWidth = videoWidth,
        videoHeight = videoHeight,
        pixelWidthHeightRatio = pixelWidthHeightRatio,
        durationMs = durationMs
    )

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    // Wire listener
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    playerError = null
                } else if (state == Player.STATE_ENDED) {
                    if (currentItem.id !in reportedWatchedIds) {
                        reportedWatchedIds = reportedWatchedIds + currentItem.id
                        onItemMarkedWatched?.invoke(currentItem)
                    }
                    if (!isLooping && currentIndex < playlist.lastIndex) {
                        currentIndex++
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                    pixelWidthHeightRatio = videoSize.pixelWidthHeightRatio
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = error.localizedMessage ?: "Could not play this offline file."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Pause automatically when app goes to background
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> exoPlayer.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Load current media item whenever index changes
    LaunchedEffect(currentItem.uri) {
        playerError = null
        positionMs = 0L
        durationMs = 0L
        isBuffering = true
        val mediaItem = MediaItem.fromUri(Uri.parse(currentItem.uri))
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exoPlayer.setPlaybackSpeed(PlaybackSpeeds[speedIndex])
        exoPlayer.volume = if (isMuted) 0f else 1f
        exoPlayer.prepare()
        exoPlayer.play()
    }

    LaunchedEffect(isShortMode, loopManuallyToggled) {
        if (!loopManuallyToggled) {
            isLooping = isShortMode
        }
    }

    LaunchedEffect(isLooping) {
        exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    // Apply/restore landscape fullscreen orientation and system bar visibility
    DisposableEffect(activity, view, isLandscapeFullscreen) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (isLandscapeFullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(isMuted) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    LaunchedEffect(speedIndex) {
        exoPlayer.setPlaybackSpeed(PlaybackSpeeds[speedIndex])
    }

    // Track currently watching item & clear when player closes
    DisposableEffect(currentItem.id) {
        onWatchingItemChanged?.invoke(currentItem)
        onDispose {
            onWatchingItemChanged?.invoke(null)
        }
    }

    // Poll playback position and auto-mark watched once >= 80% complete
    LaunchedEffect(exoPlayer, isPlaying, currentItem.id) {
        while (true) {
            if (!isDraggingSlider) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val d = exoPlayer.duration
                if (d > 0L) {
                    durationMs = d
                    if (positionMs >= (d * 80L) / 100L && currentItem.id !in reportedWatchedIds) {
                        reportedWatchedIds = reportedWatchedIds + currentItem.id
                        onItemMarkedWatched?.invoke(currentItem)
                    }
                }
            }
            delay(250L)
        }
    }

    // Auto-hide controls while playing video
    LaunchedEffect(controlsVisible, isPlaying, currentItem.isAudio, isDraggingSlider) {
        if (controlsVisible && isPlaying && !currentItem.isAudio && !isDraggingSlider) {
            delay(3200L)
            controlsVisible = false
        }
    }

    BackHandler {
        if (isLandscapeFullscreen) {
            isLandscapeFullscreen = false
        } else {
            onClose()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(playlist.size, currentIndex, isShortMode) {
                if (!isShortMode || playlist.size <= 1) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { dragAccumulated = 0f },
                    onVerticalDrag = { _, dragAmount -> dragAccumulated += dragAmount },
                    onDragEnd = {
                        if (dragAccumulated < -140f && currentIndex < playlist.lastIndex) {
                            currentIndex++
                        } else if (dragAccumulated > 140f && currentIndex > 0) {
                            currentIndex--
                        }
                        dragAccumulated = 0f
                    }
                )
            }
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {
                controlsVisible = !controlsVisible
            }
            .testTag("offline_player_overlay")
    ) {
        if (currentItem.isAudio) {
            // Audio offline player visual card
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    color = Color(0xFF1A2329),
                    shape = RoundedCornerShape(32.dp),
                    modifier = Modifier.size(168.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = Color(0xFF3CD8C8),
                            modifier = Modifier.size(84.dp)
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    text = currentItem.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = currentItem.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFB8C2CC),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = exoPlayer
                    }
                },
                update = { playerView ->
                    playerView.player = exoPlayer
                    playerView.resizeMode = if (zoomToFill) {
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    } else {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                color = Color(0xFF3CD8C8),
                modifier = Modifier.align(Alignment.Center)
            )
        }

        playerError?.let { err ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = err,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = {
                        AndroidIntentHelpers.openLocalMedia(context, currentItem.uri, currentItem.mimeType)
                    },
                    modifier = Modifier.testTag("player_error_open_external")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open External Player")
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible || currentItem.isAudio || playerError != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top scrim + bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xD9000000), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("player_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Close player",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = Color(0xFF3CD8C8).copy(alpha = 0.22f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = when {
                                        currentItem.isAudio -> "Offline Audio"
                                        isShortMode -> "Short · Offline"
                                        else -> "Video · Offline"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF3CD8C8),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            if (currentItem.sizeBytes > 0L) {
                                Text(
                                    text = UrlParserAndCommandBuilder.formatBytes(currentItem.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFD0D7DE)
                                )
                            }
                        }
                        Text(
                            text = currentItem.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = {
                            AndroidIntentHelpers.shareLocalFile(context, currentItem.uri, currentItem.mimeType, currentItem.title)
                        },
                        modifier = Modifier.testTag("player_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            AndroidIntentHelpers.openLocalMedia(context, currentItem.uri, currentItem.mimeType)
                        },
                        modifier = Modifier.testTag("player_external_button")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Open external", tint = Color.White)
                    }
                }

                // Center transport controls
                if (playerError == null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (currentIndex > 0) currentIndex-- },
                            enabled = currentIndex > 0,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .testTag("player_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = if (currentIndex > 0) Color.White else Color(0x66FFFFFF)
                            )
                        }

                        IconButton(
                            onClick = {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .testTag("player_replay10_button")
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds", tint = Color.White)
                        }

                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF3CD8C8))
                                .testTag("player_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color(0xFF0A1619),
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(
                                    if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                )
                                exoPlayer.seekTo(target)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .testTag("player_forward10_button")
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White)
                        }

                        IconButton(
                            onClick = { if (currentIndex < playlist.lastIndex) currentIndex++ },
                            enabled = currentIndex < playlist.lastIndex,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                                .testTag("player_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = if (currentIndex < playlist.lastIndex) Color.White else Color(0x66FFFFFF)
                            )
                        }
                    }
                }

                // Bottom scrim + seek bar + utility controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color(0xE6000000))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val displayedPos = if (isDraggingSlider) sliderDragMs.toLong() else positionMs
                    val maxRange = durationMs.coerceAtLeast(1L).toFloat()

                    Slider(
                        value = displayedPos.toFloat().coerceIn(0f, maxRange),
                        onValueChange = {
                            isDraggingSlider = true
                            sliderDragMs = it
                        },
                        onValueChangeFinished = {
                            exoPlayer.seekTo(sliderDragMs.toLong())
                            positionMs = sliderDragMs.toLong()
                            isDraggingSlider = false
                        },
                        valueRange = 0f..maxRange,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF3CD8C8),
                            activeTrackColor = Color(0xFF3CD8C8),
                            inactiveTrackColor = Color(0x55FFFFFF)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_seek_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatDurationMs(displayedPos)} / ${formatDurationMs(durationMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Medium
                        )
                        if (playlist.size > 1) {
                            Text(
                                text = "${currentIndex + 1} / ${playlist.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFD0D7DE)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    loopManuallyToggled = true
                                    isLooping = !isLooping
                                },
                                modifier = Modifier.testTag("player_loop_button")
                            ) {
                                Icon(
                                    imageVector = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                    contentDescription = if (isLooping) "Loop on" else "Loop off",
                                    tint = if (isLooping) Color(0xFF3CD8C8) else Color.White
                                )
                            }
                            IconButton(
                                onClick = { isMuted = !isMuted },
                                modifier = Modifier.testTag("player_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = if (isMuted) "Unmute" else "Mute",
                                    tint = Color.White
                                )
                            }
                            Surface(
                                onClick = { speedIndex = (speedIndex + 1) % PlaybackSpeeds.size },
                                color = Color(0x33FFFFFF),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("player_speed_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "${PlaybackSpeeds[speedIndex]}x",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        if (!currentItem.isAudio) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { zoomToFill = !zoomToFill },
                                    modifier = Modifier.testTag("player_aspect_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AspectRatio,
                                        contentDescription = if (zoomToFill) "Fit video" else "Zoom to fill",
                                        tint = if (zoomToFill) Color(0xFF3CD8C8) else Color.White
                                    )
                                }
                                IconButton(
                                    onClick = { isLandscapeFullscreen = !isLandscapeFullscreen },
                                    modifier = Modifier.testTag("player_fullscreen_button")
                                ) {
                                    Icon(
                                        imageVector = if (isLandscapeFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        contentDescription = if (isLandscapeFullscreen) "Exit fullscreen" else "Landscape fullscreen",
                                        tint = if (isLandscapeFullscreen) Color(0xFF3CD8C8) else Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatDurationMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
