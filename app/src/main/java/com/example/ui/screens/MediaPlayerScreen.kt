package com.example.ui.screens

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.example.R
import com.example.data.MediaCategory
import com.example.data.formatDuration
import com.example.ui.PlayerTarget
import com.example.ui.components.FormatBadge
import com.example.ui.components.shareMediaOrLink
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sin

private val speedOptions = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@Composable
fun MediaPlayerScreen(
    target: PlayerTarget,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current

    var isPrepared by remember(target.uriString) { mutableStateOf(false) }
    var isPlaying by remember(target.uriString) { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(false) }
    var speedIndex by remember { mutableIntStateOf(1) }
    var videoAspectRatio by remember(target.uriString) { mutableFloatStateOf(16f / 9f) }
    var currentPositionMs by remember(target.uriString) { mutableLongStateOf(0L) }
    var durationMs by remember(target.uriString) { mutableLongStateOf(0L) }
    var errorText by remember(target.uriString) { mutableStateOf<String?>(null) }
    var showControls by remember { mutableStateOf(true) }

    // Image pinch-zoom state
    var imageScale by remember(target.uriString) { mutableFloatStateOf(1f) }
    var imageOffset by remember(target.uriString) { mutableStateOf(Offset.Zero) }

    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var activeMediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val speed = speedOptions[speedIndex]

    fun applyMediaParams(mp: MediaPlayer?, applySpeedNow: Boolean) {
        mp ?: return
        try {
            val vol = if (isMuted) 0f else 1f
            mp.setVolume(vol, vol)
            mp.isLooping = isLooping
            // Only apply PlaybackParams speed while actively playing so paused media doesn't auto-resume
            if (applySpeedNow && mp.isPlaying) {
                mp.playbackParams = PlaybackParams().setSpeed(speed)
            }
        } catch (_: Exception) {
            // Some OEM codecs reject speed updates mid-prepare
        }
    }

    // Dedicated MediaPlayer for audio mode
    DisposableEffect(target.uriString, target.category) {
        if (target.category == MediaCategory.AUDIO) {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setOnPreparedListener { prepared ->
                    durationMs = prepared.duration.toLong().coerceAtLeast(0L)
                    isPrepared = true
                    prepared.start()
                    isPlaying = true
                    applyMediaParams(prepared, applySpeedNow = true)
                }
                setOnCompletionListener {
                    if (!isLooping) isPlaying = false
                }
                setOnErrorListener { _, what, _ ->
                    errorText = "Unable to play audio stream (code $what)"
                    isPrepared = true
                    true
                }
                try {
                    setDataSource(context, target.uriString.toUri())
                    prepareAsync()
                } catch (e: Exception) {
                    errorText = e.message ?: "Cannot open audio source"
                    isPrepared = true
                }
            }
            activeMediaPlayer = mp
            onDispose {
                try {
                    mp.stop()
                } catch (_: Exception) {
                }
                mp.release()
                activeMediaPlayer = null
            }
        } else {
            onDispose {}
        }
    }

    LaunchedEffect(isMuted, isLooping, speedIndex) {
        applyMediaParams(activeMediaPlayer, applySpeedNow = isPlaying)
    }

    // Position ticker
    LaunchedEffect(target.uriString, isPrepared) {
        while (true) {
            if (isPrepared && errorText == null && isPlaying) {
                val pos = when (target.category) {
                    MediaCategory.VIDEO -> videoViewRef?.currentPosition?.toLong() ?: currentPositionMs
                    MediaCategory.AUDIO -> activeMediaPlayer?.currentPosition?.toLong() ?: currentPositionMs
                    else -> 0L
                }
                if (pos >= 0L) currentPositionMs = pos
            }
            delay(300L)
        }
    }

    fun togglePlayPause() {
        when (target.category) {
            MediaCategory.VIDEO -> {
                val vv = videoViewRef ?: return
                if (vv.isPlaying) {
                    vv.pause()
                    isPlaying = false
                } else {
                    vv.start()
                    isPlaying = true
                    applyMediaParams(activeMediaPlayer, applySpeedNow = true)
                }
            }
            MediaCategory.AUDIO -> {
                val mp = activeMediaPlayer ?: return
                if (mp.isPlaying) {
                    mp.pause()
                    isPlaying = false
                } else {
                    mp.start()
                    isPlaying = true
                    applyMediaParams(mp, applySpeedNow = true)
                }
            }
            else -> Unit
        }
    }

    fun seekToMs(newPos: Long) {
        val clamped = newPos.coerceIn(0L, durationMs.coerceAtLeast(1L))
        currentPositionMs = clamped
        when (target.category) {
            MediaCategory.VIDEO -> videoViewRef?.seekTo(clamped.toInt())
            MediaCategory.AUDIO -> activeMediaPlayer?.seekTo(clamped.toInt())
            else -> Unit
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF06080C))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (target.category == MediaCategory.VIDEO) {
                    showControls = !showControls
                }
            }
    ) {
        when (target.category) {
            MediaCategory.IMAGE -> {
                AsyncImage(
                    model = target.uriString,
                    contentDescription = target.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 72.dp)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (imageScale * zoom).coerceIn(1f, 4f)
                                imageScale = newScale
                                imageOffset = if (newScale > 1f) imageOffset + pan else Offset.Zero
                            }
                        }
                        .graphicsLayer(
                            scaleX = imageScale,
                            scaleY = imageScale,
                            translationX = imageOffset.x,
                            translationY = imageOffset.y
                        )
                )
            }

            MediaCategory.AUDIO -> {
                AudioVisualizerStage(
                    isPlaying = isPlaying && errorText == null,
                    title = target.title,
                    formatLabel = target.formatLabel,
                    isRemote = target.isRemoteStream,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 96.dp)
                )
            }

            else -> {
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(videoAspectRatio.coerceIn(0.55f, 2.35f))
                        .align(Alignment.Center),
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setOnPreparedListener { mp ->
                                activeMediaPlayer = mp
                                if (mp.videoWidth > 0 && mp.videoHeight > 0) {
                                    videoAspectRatio = mp.videoWidth.toFloat() / mp.videoHeight.toFloat()
                                }
                                durationMs = mp.duration.toLong().coerceAtLeast(0L)
                                isPrepared = true
                                isPlaying = true
                                start()
                                applyMediaParams(mp, applySpeedNow = true)
                            }
                            setOnCompletionListener {
                                if (!isLooping) isPlaying = false
                            }
                            setOnErrorListener { _, what, _ ->
                                errorText = "Video playback error (code $what)"
                                isPrepared = true
                                true
                            }
                            setVideoURI(target.uriString.toUri())
                            videoViewRef = this
                        }
                    }
                )
                DisposableEffect(Unit) {
                    onDispose {
                        videoViewRef?.stopPlayback()
                        videoViewRef = null
                    }
                }
            }
        }

        if (!isPrepared && target.category != MediaCategory.IMAGE && errorText == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        if (errorText != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xCC1E1216),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Text(
                    text = errorText ?: "",
                    color = Color(0xFFFFB4C2),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        // Top Bar
        AnimatedVisibility(
            visible = showControls || target.category != MediaCategory.VIDEO,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xD906080C), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("player_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FormatBadge(text = target.formatLabel, category = target.category)
                        Text(
                            text = if (target.isRemoteStream) "Streaming" else "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB8C4DA)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        shareMediaOrLink(context, target.title, target.sourceUrl)
                    },
                    modifier = Modifier.testTag("player_share_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.cd_share),
                        tint = Color.White
                    )
                }
            }
        }

        // Bottom Controls
        if (target.category != MediaCategory.IMAGE) {
            AnimatedVisibility(
                visible = showControls || target.category == MediaCategory.AUDIO,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xE606080C), Color(0xF506080C))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Slider(
                        value = if (durationMs > 0L) currentPositionMs.toFloat() else 0f,
                        onValueChange = { seekToMs(it.toLong()) },
                        valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDuration(currentPositionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                        Text(
                            text = formatDuration(durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFB8C4DA)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { isMuted = !isMuted }) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = stringResource(R.string.cd_mute),
                                tint = if (isMuted) MaterialTheme.colorScheme.primary else Color.White
                            )
                        }

                        IconButton(onClick = { seekToMs(currentPositionMs - 10_000L) }) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = stringResource(R.string.cd_seek_back),
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        FilledIconButton(
                            onClick = { togglePlayPause() },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .size(64.dp)
                                .testTag("player_play_pause_btn")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        IconButton(onClick = { seekToMs(currentPositionMs + 10_000L) }) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = stringResource(R.string.cd_seek_forward),
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        IconButton(onClick = { isLooping = !isLooping }) {
                            Icon(
                                imageVector = if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                contentDescription = stringResource(R.string.cd_loop),
                                tint = if (isLooping) MaterialTheme.colorScheme.secondary else Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { speedIndex = (speedIndex + 1) % speedOptions.size }
                                .testTag("player_speed_btn")
                        ) {
                            Text(
                                text = "Speed ${speed}x",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioVisualizerStage(
    isPlaying: Boolean,
    title: String,
    formatLabel: String,
    isRemote: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "audio_spin")
    val angle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "disc_rotation"
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.283f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_audio_art)
    } else null

    val coral = MaterialTheme.colorScheme.primary
    val cyan = MaterialTheme.colorScheme.secondary

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(228.dp)
                .clip(CircleShape)
                .rotate(if (isPlaying) angle else 0f),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = R.drawable.img_audio_art,
                contentDescription = stringResource(R.string.cd_audio_art),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF06080C))
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "$formatLabel • ${if (isRemote) "Online Stream" else "Offline Audio"}",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFA3B1C8)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .height(44.dp)
        ) {
            val barCount = 26
            val gap = size.width / (barCount * 2f)
            val barWidth = gap
            for (i in 0 until barCount) {
                val factor = if (isPlaying) {
                    (0.3f + 0.7f * abs(sin(wavePhase + i * 0.45f))).coerceIn(0.15f, 1f)
                } else {
                    0.18f
                }
                val barHeight = size.height * factor
                val x = i * (barWidth + gap) + gap / 2f
                val y = (size.height - barHeight) / 2f
                val color = if (i % 2 == 0) coral else cyan
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
    }
}
