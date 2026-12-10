/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.desktop.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import com.metrolist.desktop.state.playback.LyricsState
import com.metrolist.desktop.state.playback.PlayerState
import com.metrolist.desktop.ui.DesktopDensityProvider
import com.metrolist.desktop.ui.theme.MetrolistTheme
import com.metrolist.desktop.utils.WaylandScale
import com.metrolist.desktop.utils.WindowDragHandle
import com.metrolist.desktop.window.DesktopWindow
import com.metrolist.desktop.window.WindowVisibility
import com.metrolist.desktop.window.restoreWindowPosition
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.floating_lyrics_lock
import com.metrolist.shared.generated.resources.floating_lyrics_unlock
import com.metrolist.shared.generated.resources.floating_lyrics_window_title
import com.metrolist.shared.generated.resources.no_track_playing
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.lyrics.ActiveLyricsLineContent
import com.metrolist.shared.ui.components.lyrics.rememberCaptionLyricsPositionState
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.utils.OsUtil
import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinUser
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import java.awt.GraphicsEnvironment
import java.awt.Window
import kotlin.math.roundToInt

private val FloatingLyricsWindowSize = DpSize(680.dp, 132.dp)

private fun applyDesktopFloatingClickThrough(
    window: Window,
    clickThrough: Boolean,
) {
    runCatching {
        window.isFocusableWindow = !clickThrough
        if (OsUtil.isWindows) {
            val pointer = Native.getComponentPointer(window) ?: return
            val hwnd = HWND(pointer)
            val user32 = User32.INSTANCE
            val exStyle = user32.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE)
            val nextExStyle =
                if (clickThrough) {
                    exStyle or WinUser.WS_EX_LAYERED or WinUser.WS_EX_TRANSPARENT
                } else {
                    exStyle and WinUser.WS_EX_TRANSPARENT.inv()
                }
            if (nextExStyle != exStyle) {
                user32.SetWindowLong(hwnd, WinUser.GWL_EXSTYLE, nextExStyle)
            }
        }
    }
}

@Composable
fun FloatingLyricsWindow() {
    if (!Settings.shared.desktopFloatingLyricsEnabled) return

    val initialPosition =
        remember {
            val displays =
                runCatching {
                    GraphicsEnvironment
                        .getLocalGraphicsEnvironment()
                        .screenDevices
                        .map { it.defaultConfiguration.bounds }
                }.getOrDefault(emptyList())
            restoreWindowPosition(Settings.shared.desktopFloatingLyricsPosition, displays)?.let { point ->
                WindowPosition.Absolute(point.x.dp, point.y.dp)
            } ?: WindowPosition.Aligned(Alignment.BottomCenter)
        }
    val windowState =
        remember {
            WindowState(
                position = initialPosition,
                size = FloatingLyricsWindowSize,
            )
        }
    val transparentWindow = !OsUtil.isLinux
    val clickThrough = Settings.shared.desktopFloatingLyricsClickThrough

    LaunchedEffect(windowState) {
        snapshotFlow {
            val pos = windowState.position
            if (pos.isSpecified) "${pos.x.value.roundToInt()},${pos.y.value.roundToInt()}" else null
        }.distinctUntilChanged().collect { encoded ->
            if (encoded != null) {
                Settings.shared.desktopFloatingLyricsPosition = encoded
            }
        }
    }

    DesktopWindow(
        onCloseRequest = { Settings.shared.desktopFloatingLyricsEnabled = false },
        title = stringResource(Res.string.floating_lyrics_window_title),
        resizable = false,
        visible = true,
        undecorated = true,
        transparent = transparentWindow,
        state = windowState,
        alwaysOnTop = true,
    ) {
        val windowDensity = LocalDensity.current.density
        val frame = awtFrame
        val correctHyprlandFrame =
            frame != null && OsUtil.isLinux && WaylandScale.isWayland() &&
                !Settings.shared.disableWaylandScaleFix && WaylandScale.isHyprland()

        DisposableEffect(awtWindow, clickThrough) {
            val window = awtWindow
            if (window != null) {
                applyDesktopFloatingClickThrough(window, clickThrough)
            }
            onDispose {
                if (window != null) {
                    applyDesktopFloatingClickThrough(window, clickThrough = false)
                }
            }
        }

        MetrolistTheme {
            DesktopDensityProvider(useWindowOriginForScale = correctHyprlandFrame) {
                val scale = LocalDensity.current.density
                val awtTransform = if (correctHyprlandFrame) frame?.graphicsConfiguration?.defaultTransform else null
                val scaleX = scale / (awtTransform?.scaleX?.toFloat() ?: windowDensity)
                val scaleY = scale / (awtTransform?.scaleY?.toFloat() ?: windowDensity)
                LaunchedEffect(scaleX, scaleY) {
                    windowState.size =
                        DpSize(
                            FloatingLyricsWindowSize.width * scaleX,
                            FloatingLyricsWindowSize.height * scaleY,
                        )
                }
                WindowVisibility(this@DesktopWindow, windowState) {
                    val content: @Composable () -> Unit = {
                        FloatingLyricsContent(
                            transparentWindow = transparentWindow,
                            clickThrough = clickThrough,
                            onToggleClickThrough = {
                                Settings.shared.desktopFloatingLyricsClickThrough = !clickThrough
                            },
                            onClose = { Settings.shared.desktopFloatingLyricsEnabled = false },
                        )
                    }
                    if (clickThrough) {
                        content()
                    } else {
                        WindowDragHandle(isMaximized = false, onRestoreFromMaximized = {}) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingLyricsContent(
    transparentWindow: Boolean,
    clickThrough: Boolean,
    onToggleClickThrough: () -> Unit,
    onClose: () -> Unit,
) {
    val currentTrack = PlayerState.currentTrack
    LaunchedEffect(
        currentTrack?.id,
        Settings.shared.lyricsProviderOrder,
        Settings.shared.lyricsEnabledProviders,
        Settings.shared.lyricsYoutubeCaptionsEnabled,
    ) {
        if (currentTrack != null) {
            LyricsState.fetchLyrics(currentTrack)
        }
    }

    val lyrics = LyricsState.currentLyricsEntries
    val hasSynced = LyricsUtils.hasPlaybackTiming(lyrics)
    val castFlags =
        remember {
            PlayerState.castManager.state
                .map { it.isConnected to it.isBuffering }
                .distinctUntilChanged()
        }
    val castState = PlayerState.castManager.state.value
    val castStatus by castFlags.collectAsState(castState.isConnected to castState.isBuffering)
    val isPlaying = PlayerState.isPlaying
    val timingOffsetMs = LyricsState.currentLyricsOffsetMs
    val playbackSpeed =
        PlayerState.player.playbackSpeed
            .collectAsState()
            .value
    val lyricsPositionState =
        rememberCaptionLyricsPositionState(
            lyrics = lyrics,
            currentPositionFlow = PlayerState.playbackPosition,
            positionReader = PlayerState::currentMediaPositionMs,
            playbackSpeed = playbackSpeed,
            isPlaying = isPlaying,
            songId = currentTrack?.id,
            timingOffsetMs = timingOffsetMs,
            isCasting = castStatus.first,
            isBuffering = castStatus.second,
            enabled = hasSynced,
        )
    val currentLineIndex by remember(lyrics, lyricsPositionState, hasSynced) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (hasSynced) LyricsUtils.findCurrentLineIndex(lyrics, lyricsPositionState.value) else -1
        }
    }
    val currentLine = lyrics.getOrNull(currentLineIndex)
    val nextLine = lyrics.getOrNull(currentLineIndex + 1)
    val lineEndTime =
        currentLine?.let {
            LyricsUtils.getLineEndTime(it, nextLine, LyricsUtils.FINAL_DYNAMIC_LINE_DURATION_MS)
        } ?: 0L

    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val opacity = Settings.shared.floatingLyricsOpacity.coerceIn(0.2f, 1f)
    val containerColor =
        if (transparentWindow) {
            Color.Black.copy(alpha = opacity)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val textColor = if (transparentWindow) Color.White else MaterialTheme.colorScheme.onSurface

    Surface(
        modifier = Modifier.fillMaxSize().hoverable(interactionSource),
        shape = RoundedCornerShape(if (transparentWindow) 20.dp else 0.dp),
        color = containerColor,
        border =
            if (!clickThrough) {
                BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            } else {
                null
            },
        tonalElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (hasSynced && currentLine != null) {
                AnimatedContent(
                    targetState = currentLine to lineEndTime,
                    transitionSpec = {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    },
                    label = "floatingLyricsLineSwitch",
                ) { (line, displayedLineEndTime) ->
                    val style =
                        MaterialTheme.typography.titleLarge.copy(
                            fontSize = Settings.shared.floatingLyricsFontSize.sp,
                            lineHeight = (Settings.shared.floatingLyricsFontSize * 1.28f).sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    val isActive by remember(line, displayedLineEndTime, lyricsPositionState) {
                        derivedStateOf(structuralEqualityPolicy()) { lyricsPositionState.value in line.time..displayedLineEndTime }
                    }
                    ActiveLyricsLineContent(
                        entry = line,
                        isActive = isActive,
                        positionProvider = { lyricsPositionState.value },
                        lineEndTimeMs = displayedLineEndTime,
                        isPlaying = isPlaying,
                        textColor = textColor,
                        lyricStyle = style,
                        textMeasurer = rememberTextMeasurer(),
                        alignment = TextAlign.Center,
                        maxLines = 2,
                        fillWidth = true,
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = currentTrack?.title ?: stringResource(Res.string.no_track_playing),
                        color = textColor,
                        fontSize = Settings.shared.floatingLyricsFontSize.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    currentTrack?.artists?.takeIf { it.isNotEmpty() }?.let { artists ->
                        Text(
                            text = artists.joinToString { it.name },
                            color = textColor.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isHovered && !clickThrough,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(120)),
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = onToggleClickThrough,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = if (clickThrough) MetrolistIcons.Rounded.Lock else MetrolistIcons.Rounded.LockOpen,
                            contentDescription =
                                stringResource(
                                    if (clickThrough) Res.string.floating_lyrics_unlock else Res.string.floating_lyrics_lock,
                                ),
                            tint = textColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.Outlined.Close,
                            contentDescription = stringResource(Res.string.close),
                            tint = textColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
