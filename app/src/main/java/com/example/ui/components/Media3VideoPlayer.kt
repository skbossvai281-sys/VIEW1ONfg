package com.example.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import kotlinx.coroutines.delay

private const val NOVA_PLAYER_LOG_TAG = "NOVA-Player"
private const val PLAYBACK_PREFS_NAME = "nova_playback_positions"

private sealed interface RealQualityOption {
    val label: String
    data class TrackCap(override val label: String, val maxHeight: Int) : RealQualityOption
    data class StreamVariant(override val label: String, val url: String) : RealQualityOption
}

private fun savePlaybackResumePosition(context: Context, key: String?, positionMs: Long, durationMs: Long) {
    if (key.isNullOrBlank()) return
    val prefs = context.getSharedPreferences(PLAYBACK_PREFS_NAME, Context.MODE_PRIVATE)
    val shouldClear = positionMs < 2_000L || (durationMs > 0L && positionMs >= durationMs - 4_000L)
    if (shouldClear) {
        prefs.edit().remove(key).apply()
    } else {
        prefs.edit().putLong(key, positionMs).apply()
    }
}

private fun readPlaybackResumePosition(context: Context, key: String?): Long {
    if (key.isNullOrBlank()) return 0L
    return context.getSharedPreferences(PLAYBACK_PREFS_NAME, Context.MODE_PRIVATE).getLong(key, 0L)
}

@OptIn(UnstableApi::class)
fun buildView1onExoPlayer(
    context: Context,
    videoUrl: String,
    autoPlay: Boolean,
    repeatMode: Int = Player.REPEAT_MODE_OFF
): ExoPlayer {
    val httpFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(15_000)
        .setUserAgent("VIEW1ON-Android/1.0")
    val dataSourceFactory = DefaultDataSource.Factory(context.applicationContext, httpFactory)
    val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            15_000, // minBufferMs
            45_000, // maxBufferMs
            1_500,  // fast start playback threshold on slower networks
            2_500   // bufferForPlaybackAfterRebufferMs
        )
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    return ExoPlayer.Builder(context)
        .setMediaSourceFactory(mediaSourceFactory)
        .setLoadControl(loadControl)
        .build()
        .apply {
            this.repeatMode = repeatMode
            if (videoUrl.isNotBlank()) {
                setMediaItem(MediaItem.fromUri(videoUrl))
                playWhenReady = autoPlay
                prepare()
            }
        }
}

@OptIn(UnstableApi::class)
@Composable
fun rememberView1onExoPlayer(
    videoUrl: String,
    autoPlay: Boolean = true,
    repeatMode: Int = Player.REPEAT_MODE_OFF
): ExoPlayer {
    val context = LocalContext.current
    val exoPlayer = remember(videoUrl) {
        buildView1onExoPlayer(
            context = context,
            videoUrl = videoUrl,
            autoPlay = autoPlay,
            repeatMode = repeatMode
        )
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    return exoPlayer
}

@OptIn(UnstableApi::class)
@Composable
fun View1onVideoPlayer(
    videoUrl: String,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    autoPlay: Boolean = true,
    useTextureView: Boolean = false,
    compactOverlay: Boolean = false,
    externalPlayer: ExoPlayer? = null,
    playbackKey: String? = null,
    originalVideoUrl: String? = null,
    hlsVideoUrl: String? = null,
    autoPlayNextEnabled: Boolean = false,
    onToggleAutoPlayNext: (() -> Unit)? = null,
    onPreviousVideo: (() -> Unit)? = null,
    onNextVideo: (() -> Unit)? = null,
    onVideoEnded: (() -> Unit)? = null,
    onActivePlaybackProgress: (accumulatedActiveMs: Long, durationMs: Long) -> Unit = { _, _ -> }
) {
    if (videoUrl.isBlank() && externalPlayer == null) {
        Box(
            modifier = modifier
                .background(Color.Black)
                .padding(16.dp)
                .testTag("view1on_video_player_root"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Invalid or missing video URL",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("player_error_text")
            )
        }
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ownsPlayer = externalPlayer == null
    val exoPlayer = remember(videoUrl, externalPlayer) {
        externalPlayer ?: buildView1onExoPlayer(
            context = context,
            videoUrl = videoUrl,
            autoPlay = autoPlay
        )
    }

    val hasDistinctOriginal = remember(videoUrl, originalVideoUrl) {
        val orig = originalVideoUrl?.trim().orEmpty()
        orig.isNotBlank() && orig != videoUrl.trim()
    }
    val hasDistinctHls = remember(videoUrl, hlsVideoUrl) {
        val hls = hlsVideoUrl?.trim().orEmpty()
        hls.isNotBlank() && hls != videoUrl.trim()
    }

    var isPlaying by remember(exoPlayer, videoUrl) { mutableStateOf(exoPlayer.isPlaying) }
    var isBuffering by remember(exoPlayer, videoUrl) {
        mutableStateOf(
            videoUrl.isNotBlank() &&
                exoPlayer.playbackState != Player.STATE_READY &&
                exoPlayer.playbackState != Player.STATE_ENDED &&
                exoPlayer.playerError == null
        )
    }
    var playerError by remember(exoPlayer, videoUrl) {
        mutableStateOf(exoPlayer.playerError?.localizedMessage)
    }
    var currentPosMs by remember(exoPlayer, videoUrl) {
        mutableLongStateOf(exoPlayer.currentPosition.coerceAtLeast(0L))
    }
    var durationMs by remember(exoPlayer, videoUrl) {
        mutableLongStateOf(exoPlayer.duration.coerceAtLeast(0L))
    }
    var accumulatedActiveMs by remember(videoUrl) { mutableLongStateOf(0L) }
    var volumeLevel by remember(exoPlayer, videoUrl) {
        mutableFloatStateOf(exoPlayer.volume.coerceIn(0f, 1f))
    }
    var isMuted by remember(exoPlayer, videoUrl) { mutableStateOf(exoPlayer.volume <= 0.01f) }
    var playbackSpeed by remember(exoPlayer, videoUrl) {
        mutableFloatStateOf(exoPlayer.playbackParameters.speed)
    }
    var selectedQuality by remember(videoUrl) {
        mutableStateOf(if (hasDistinctOriginal) "Optimized" else "Auto")
    }
    var availableQualityOptions by remember(videoUrl, hasDistinctOriginal, hasDistinctHls) {
        mutableStateOf<List<RealQualityOption>>(
            buildList {
                if (hasDistinctHls && hlsVideoUrl != null) {
                    add(RealQualityOption.StreamVariant("Auto (HLS)", hlsVideoUrl.trim()))
                }
                if (hasDistinctOriginal && originalVideoUrl != null) {
                    add(RealQualityOption.StreamVariant("Optimized", videoUrl))
                    add(RealQualityOption.StreamVariant("Original", originalVideoUrl))
                } else {
                    add(RealQualityOption.TrackCap("Auto", Int.MAX_VALUE))
                }
            }
        )
    }
    var hasSubtitles by remember(exoPlayer, videoUrl) { mutableStateOf(false) }
    var subtitlesEnabled by remember(exoPlayer, videoUrl) { mutableStateOf(false) }
    var restoredResumeOnce by remember(playbackKey, videoUrl) { mutableStateOf(false) }
    var showControls by remember(videoUrl) { mutableStateOf(true) }
    var interactionNonce by remember(videoUrl) { mutableIntStateOf(0) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    val latestOnProgress by rememberUpdatedState(onActivePlaybackProgress)
    val latestOnEnded by rememberUpdatedState(onVideoEnded)

    // Auto-hide player controls after 3.5s of inactivity while actively playing
    LaunchedEffect(showControls, isPlaying, showSpeedMenu, showQualityMenu, playerError, interactionNonce) {
        if (showControls && isPlaying && !showSpeedMenu && !showQualityMenu && playerError == null) {
            delay(3_500L)
            showControls = false
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner, playbackKey, videoUrl) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    playerError = null
                    if (!restoredResumeOnce) {
                        restoredResumeOnce = true
                        val savedMs = readPlaybackResumePosition(context, playbackKey)
                        if (savedMs in 2_000L until (durationMs - 4_000L)) {
                            exoPlayer.seekTo(savedMs)
                            currentPosMs = savedMs
                            Log.d(NOVA_PLAYER_LOG_TAG, "Resumed playback for $playbackKey at ${savedMs}ms")
                        }
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    currentPosMs = exoPlayer.duration.coerceAtLeast(currentPosMs)
                    savePlaybackResumePosition(context, playbackKey, 0L, durationMs)
                    latestOnEnded?.invoke()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val detectedHeights = mutableSetOf<Int>()
                var textTrackFound = false
                for (group in tracks.groups) {
                    if (group.type == C.TRACK_TYPE_VIDEO) {
                        for (i in 0 until group.length) {
                            if (group.isTrackSupported(i)) {
                                val h = group.getTrackFormat(i).height
                                if (h > 0) detectedHeights.add(h)
                            }
                        }
                    } else if (group.type == C.TRACK_TYPE_TEXT) {
                        textTrackFound = true
                    }
                }
                hasSubtitles = textTrackFound
                val nextOptions = buildList {
                    if (hasDistinctHls && hlsVideoUrl != null) {
                        add(RealQualityOption.StreamVariant("Auto (HLS)", hlsVideoUrl.trim()))
                    }
                    if (hasDistinctOriginal && originalVideoUrl != null) {
                        add(RealQualityOption.StreamVariant("Optimized", videoUrl))
                        add(RealQualityOption.StreamVariant("Original", originalVideoUrl))
                    } else {
                        add(RealQualityOption.TrackCap("Auto", Int.MAX_VALUE))
                    }
                    if (detectedHeights.size > 1) {
                        detectedHeights.sortedDescending().forEach { h ->
                            add(RealQualityOption.TrackCap("${h}p", h))
                        }
                    }
                }
                availableQualityOptions = nextOptions
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) {
                    savePlaybackResumePosition(context, playbackKey, exoPlayer.currentPosition, exoPlayer.duration)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                isPlaying = false
                val msg = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Network interrupted while buffering. Check your connection and tap Retry."
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Video stream unavailable right now. Tap Retry."
                    else -> error.localizedMessage ?: "Unable to stream this video."
                }
                playerError = msg
                Log.w(
                    NOVA_PLAYER_LOG_TAG,
                    "PlaybackException key=$playbackKey code=${error.errorCodeName} host=${videoUrl.substringBefore('?').take(64)}"
                )
            }
        }

        // Network recovery listener: auto-resumes stream after temporary network drop on the Main thread
        val mainHandler = Handler(Looper.getMainLooper())
        var isDisposed = false
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = connectivityManager?.getNetworkCapabilities(network)
                val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                if (!online) return
                mainHandler.post {
                    if (isDisposed) return@post
                    if (playerError != null || exoPlayer.playbackState == Player.STATE_IDLE) {
                        val resumeAt = exoPlayer.currentPosition.coerceAtLeast(currentPosMs)
                        exoPlayer.prepare()
                        if (resumeAt > 0L) exoPlayer.seekTo(resumeAt)
                        exoPlayer.playWhenReady = autoPlay
                        playerError = null
                        Log.i(NOVA_PLAYER_LOG_TAG, "Recovered stream after network reconnection at ${resumeAt}ms")
                    }
                }
            }
        }
        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                savePlaybackResumePosition(context, playbackKey, exoPlayer.currentPosition, exoPlayer.duration)
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                }
            }
        }

        exoPlayer.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            isDisposed = true
            mainHandler.removeCallbacksAndMessages(null)
            savePlaybackResumePosition(context, playbackKey, exoPlayer.currentPosition, exoPlayer.duration)
            runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            if (ownsPlayer) {
                exoPlayer.release()
            }
        }
    }

    LaunchedEffect(exoPlayer, isPlaying, isBuffering) {
        var lastTick = SystemClock.elapsedRealtime()
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            val now = SystemClock.elapsedRealtime()
            val delta = (now - lastTick).coerceIn(0L, 1_000L)
            lastTick = now
            if (isPlaying && !isBuffering && playerError == null) {
                accumulatedActiveMs += delta
                latestOnProgress(accumulatedActiveMs, durationMs)
            }
            delay(500L)
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable { showControls = !showControls }
            .testTag("view1on_video_player_root")
    ) {
        if (videoUrl.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Invalid or missing video URL",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("player_error_text")
                )
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    val playerView = if (useTextureView) {
                        LayoutInflater.from(ctx).inflate(
                            R.layout.view1on_texture_player_view,
                            null,
                            false
                        ) as PlayerView
                    } else {
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    }
                    playerView.apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isBuffering && playerError == null && videoUrl.isNotBlank()) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("player_loading_indicator"),
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (playerError != null && videoUrl.isNotBlank()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(12.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = playerError ?: "Playback error",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("player_error_text")
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        playerError = null
                        isBuffering = true
                        exoPlayer.stop()
                        exoPlayer.setMediaItem(MediaItem.fromUri(videoUrl))
                        exoPlayer.prepare()
                        exoPlayer.playWhenReady = true
                        exoPlayer.play()
                    },
                    modifier = Modifier.testTag("player_retry_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Retry")
                }
            }
        }

        AnimatedVisibility(
            visible = showControls && playerError == null && videoUrl.isNotBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.45f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
            ) {
                if (!compactOverlay) {
                    // Top right Auto-Play + Speed + Subtitle toggle + Quality controls
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onToggleAutoPlayNext != null) {
                            Surface(
                                color = if (autoPlayNextEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.88f) else Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clickable {
                                        interactionNonce++
                                        onToggleAutoPlayNext()
                                    }
                                    .testTag("player_autoplay_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = "Toggle Auto-Play Next", tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (autoPlayNextEnabled) "Auto On" else "Auto Off", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        if (hasSubtitles) {
                            Surface(
                                color = if (subtitlesEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clickable {
                                        interactionNonce++
                                        subtitlesEnabled = !subtitlesEnabled
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesEnabled)
                                            .build()
                                    }
                                    .testTag("player_subtitle_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.ClosedCaption, contentDescription = "Toggle subtitles", tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("CC", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        Box {
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clickable {
                                        interactionNonce++
                                        showSpeedMenu = true
                                    }
                                    .testTag("player_speed_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Speed, contentDescription = "Playback speed", tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("${playbackSpeed}x", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                    DropdownMenuItem(
                                        text = { Text("${speed}x") },
                                        onClick = {
                                            interactionNonce++
                                            playbackSpeed = speed
                                            exoPlayer.setPlaybackSpeed(speed)
                                            showSpeedMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        Box {
                            Surface(
                                color = Color.Black.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .clickable {
                                        interactionNonce++
                                        showQualityMenu = true
                                    }
                                    .testTag("player_quality_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Settings, contentDescription = "Video quality", tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(selectedQuality, color = Color.White, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            DropdownMenu(expanded = showQualityMenu, onDismissRequest = { showQualityMenu = false }) {
                                availableQualityOptions.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        onClick = {
                                            interactionNonce++
                                            selectedQuality = option.label
                                            when (option) {
                                                is RealQualityOption.TrackCap -> {
                                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                        .buildUpon()
                                                        .setMaxVideoSize(Int.MAX_VALUE, option.maxHeight)
                                                        .build()
                                                }
                                                is RealQualityOption.StreamVariant -> {
                                                    val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
                                                    val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
                                                    exoPlayer.setMediaItem(MediaItem.fromUri(option.url))
                                                    exoPlayer.prepare()
                                                    if (resumePos > 0L) exoPlayer.seekTo(resumePos)
                                                    exoPlayer.playWhenReady = wasPlaying
                                                }
                                            }
                                            showQualityMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Center Transport Cluster: Previous / -10s / Play-Pause / +10s / Next
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!compactOverlay && onPreviousVideo != null) {
                        IconButton(
                            onClick = {
                                interactionNonce++
                                onPreviousVideo()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("player_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = "Previous video",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    if (!compactOverlay) {
                        IconButton(
                            onClick = {
                                interactionNonce++
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                currentPosMs = target
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("player_seek_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Replay10,
                                contentDescription = "Seek backward 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            interactionNonce++
                            if (exoPlayer.isPlaying) {
                                exoPlayer.playWhenReady = false
                                exoPlayer.pause()
                            } else {
                                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                    exoPlayer.seekTo(0L)
                                }
                                if (exoPlayer.playbackState == Player.STATE_IDLE) {
                                    exoPlayer.prepare()
                                }
                                exoPlayer.playWhenReady = true
                                exoPlayer.play()
                            }
                        },
                        modifier = Modifier
                            .size(58.dp)
                            .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                            .testTag(if (isPlaying) "video_pause_button" else "video_play_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause video" else "Play video",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    if (!compactOverlay) {
                        IconButton(
                            onClick = {
                                interactionNonce++
                                val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                exoPlayer.seekTo(target)
                                currentPosMs = target
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("player_seek_forward_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Forward10,
                                contentDescription = "Seek forward 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    if (!compactOverlay && onNextVideo != null) {
                        IconButton(
                            onClick = {
                                interactionNonce++
                                onNextVideo()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("player_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = "Next video",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }

                // Bottom seekbar + time + volume slider + fullscreen
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    Slider(
                        value = (currentPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { fraction ->
                            interactionNonce++
                            val target = (fraction * safeDuration).toLong()
                            exoPlayer.seekTo(target)
                            currentPosMs = target
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .height(24.dp)
                            .testTag("player_progress_slider")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${formatDuration(currentPosMs / 1000L)} / ${formatDuration(durationMs / 1000L)}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    interactionNonce++
                                    if (isMuted) {
                                        val restored = if (volumeLevel > 0.05f) volumeLevel else 1f
                                        volumeLevel = restored
                                        isMuted = false
                                        exoPlayer.volume = restored
                                    } else {
                                        isMuted = true
                                        exoPlayer.volume = 0f
                                    }
                                },
                                modifier = Modifier.testTag("player_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = if (isMuted) "Unmute" else "Mute",
                                    tint = Color.White
                                )
                            }
                            if (!compactOverlay) {
                                Slider(
                                    value = if (isMuted) 0f else volumeLevel,
                                    onValueChange = { v ->
                                        interactionNonce++
                                        val clamped = v.coerceIn(0f, 1f)
                                        volumeLevel = clamped
                                        isMuted = clamped <= 0.01f
                                        exoPlayer.volume = clamped
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = Color.White,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier
                                        .width(74.dp)
                                        .height(22.dp)
                                        .testTag("player_volume_slider")
                                )
                            }
                            IconButton(
                                onClick = {
                                    interactionNonce++
                                    onToggleFullscreen()
                                },
                                modifier = Modifier.testTag("fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun ShortVideoPlayer(
    videoUrl: String,
    isActivePage: Boolean,
    modifier: Modifier = Modifier,
    onActivePlaybackProgress: (accumulatedActiveMs: Long, durationMs: Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isBuffering by remember(videoUrl) { mutableStateOf(videoUrl.isNotBlank()) }
    var isPlaying by remember(videoUrl) { mutableStateOf(false) }
    var currentPosMs by remember(videoUrl) { mutableLongStateOf(0L) }
    var durationMs by remember(videoUrl) { mutableLongStateOf(0L) }
    var isUserPaused by remember(videoUrl) { mutableStateOf(false) }
    var isMuted by remember(videoUrl) { mutableStateOf(false) }
    var errorMessage by remember(videoUrl) { mutableStateOf<String?>(null) }
    var accumulatedActiveMs by remember(videoUrl) { mutableLongStateOf(0L) }
    val latestOnProgress by rememberUpdatedState(onActivePlaybackProgress)

    val exoPlayer = remember(videoUrl) {
        buildView1onExoPlayer(
            context = context,
            videoUrl = videoUrl,
            autoPlay = isActivePage,
            repeatMode = Player.REPEAT_MODE_ONE
        )
    }

    LaunchedEffect(isActivePage, isUserPaused, exoPlayer) {
        if (isActivePage && !isUserPaused && videoUrl.isNotBlank()) {
            if (exoPlayer.playbackState == Player.STATE_IDLE) {
                exoPlayer.prepare()
            }
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        } else {
            exoPlayer.playWhenReady = false
            exoPlayer.pause()
        }
    }

    LaunchedEffect(exoPlayer, isActivePage, isPlaying, isBuffering) {
        var lastTick = SystemClock.elapsedRealtime()
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            val now = SystemClock.elapsedRealtime()
            val delta = (now - lastTick).coerceIn(0L, 1_000L)
            lastTick = now
            if (isActivePage && isPlaying && !isBuffering && errorMessage == null) {
                accumulatedActiveMs += delta
                latestOnProgress(accumulatedActiveMs, durationMs)
            }
            delay(500L)
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    errorMessage = null
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                isPlaying = false
                errorMessage = error.localizedMessage ?: "Unable to stream Short."
            }
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            } else if (event == Lifecycle.Event.ON_RESUME && isActivePage && !isUserPaused) {
                exoPlayer.playWhenReady = true
                exoPlayer.play()
            }
        }
        exoPlayer.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable { isUserPaused = !isUserPaused }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    player = exoPlayer
                }
            },
            update = { view -> view.player = exoPlayer },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering && errorMessage == null && videoUrl.isNotBlank()) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .testTag("shorts_loading_indicator"),
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (isUserPaused && errorMessage == null) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Paused Short",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .padding(14.dp)
            )
        }

        IconButton(
            onClick = {
                isMuted = !isMuted
                exoPlayer.volume = if (isMuted) 0f else 1f
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(12.dp)
                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                .testTag("shorts_mute_button")
        ) {
            Icon(
                imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (isMuted) "Unmute Short" else "Mute Short",
                tint = Color.White
            )
        }

        if (durationMs > 0L) {
            LinearProgressIndicator(
                progress = { (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.25f)
            )
        }

        if (errorMessage != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(12.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = errorMessage ?: "Playback failed",
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        errorMessage = null
                        isBuffering = true
                        exoPlayer.stop()
                        if (videoUrl.isNotBlank()) {
                            exoPlayer.setMediaItem(MediaItem.fromUri(videoUrl))
                            exoPlayer.prepare()
                            exoPlayer.playWhenReady = true
                            exoPlayer.play()
                        }
                    },
                    modifier = Modifier.testTag("shorts_retry_button")
                ) {
                    Text("Retry")
                }
            }
        }
    }
}

