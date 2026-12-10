/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.android.playback

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.metrolist.android.MainActivity
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.model.LyricsEntry
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.viewmodels.PlayerViewModel
import com.metrolist.shared.viewmodels.SongUiModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import android.provider.Settings as AndroidSettings

internal object FloatingLyricsOverlayController {
    private var monitorJob: Job? = null
    private var tickJob: Job? = null
    private var overlayView: View? = null
    private var primaryTextView: TextView? = null
    private var secondaryTextView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lastPrimaryText: String? = null
    private var lastSecondaryText: String? = null
    private var lastSongLyricsRequested: String? = null
    private var lastFontSize: Float = -1f
    private var lastOpacity: Float = -1f

    fun start(
        context: Context,
        applicationScope: CoroutineScope,
        playerViewModel: () -> PlayerViewModel,
    ) {
        if (monitorJob != null) return
        val appContext = context.applicationContext
        monitorJob =
            applicationScope.launch(Dispatchers.Main.immediate) {
                val foregroundFlow =
                    ProcessLifecycleOwner
                        .get()
                        .lifecycle.currentStateFlow
                        .map { it.isAtLeast(Lifecycle.State.STARTED) }
                        .distinctUntilChanged()
                val enabledFlow =
                    snapshotFlow {
                        Triple(
                            Settings.shared.androidFloatingLyricsEnabled,
                            Settings.shared.floatingLyricsFontSize,
                            Settings.shared.floatingLyricsOpacity,
                        )
                    }.distinctUntilChanged()

                combine(foregroundFlow, enabledFlow, playerViewModel().uiState) { isForeground, (enabled, fontSize, opacity), uiState ->
                    OverlayState(
                        shouldShow =
                            enabled &&
                                !isForeground &&
                                uiState.currentSong != null &&
                                uiState.isPlaying &&
                                AndroidSettings.canDrawOverlays(appContext),
                        fontSize = fontSize,
                        opacity = opacity,
                        song = uiState.currentSong,
                        lyrics = uiState.lyrics,
                        lyricsOffsetMs = uiState.lyricsOffsetMs,
                    )
                }.collectLatest { state ->
                    if (!state.shouldShow) {
                        hideOverlay(appContext)
                        return@collectLatest
                    }
                    val song = state.song ?: return@collectLatest
                    if (state.lyrics.isEmpty() && lastSongLyricsRequested != song.id) {
                        lastSongLyricsRequested = song.id
                        playerViewModel().loadLyrics(song)
                    }
                    showOrUpdateOverlay(appContext, state.fontSize, state.opacity)
                    updateLyricsLoop(playerViewModel(), state)
                }
            }
    }

    private suspend fun updateLyricsLoop(
        viewModel: PlayerViewModel,
        state: OverlayState,
    ) {
        tickJob?.cancel()
        tickJob = null
        val song = state.song ?: return
        val lyrics = state.lyrics
        val hasTimed = LyricsUtils.hasPlaybackTiming(lyrics)
        if (!hasTimed) {
            setOverlayLines(song.title, song.artists.joinToString { it.name })
            return
        }
        val currentCoroutine = kotlinx.coroutines.currentCoroutineContext()
        while (currentCoroutine.isActive) {
            val effectiveOffset =
                LyricsUtils.combinedLyricsOffsetMs(state.lyricsOffsetMs, Settings.shared.globalLyricsOffsetMs)
            val position =
                LyricsUtils.lyricsPositionForOffset(viewModel.currentPositionMs(), effectiveOffset)
            val index = LyricsUtils.findCurrentLineIndex(lyrics, position)
            val entry = lyrics.getOrNull(index)
            if (entry != null) {
                val (primary, secondary) = formatOverlayEntry(entry)
                setOverlayLines(primary, secondary)
            } else {
                setOverlayLines(song.title, song.artists.joinToString { it.name })
            }
            delay(120L)
        }
    }

    private fun formatOverlayEntry(entry: LyricsEntry): Pair<String, String?> {
        val romanizationActive = Settings.shared.isLyricsRomanizationActive
        val romanizeAsMain = romanizationActive && Settings.shared.lyricsRomanizeAsMain
        val romanized = entry.romanizedText?.trim()?.takeIf { it.isNotBlank() && it != entry.text }
        val translated =
            if (Settings.shared.lyricsShowTranslations) {
                entry.translatedText?.trim()?.takeIf { it.isNotBlank() && it != entry.text && it != romanized }
            } else {
                null
            }
        val primary = if (romanizeAsMain && romanized != null) romanized else entry.text
        val secondary =
            when {
                translated != null -> translated
                !romanizeAsMain && romanizationActive && romanized != null -> romanized
                romanizeAsMain && Settings.shared.lyricsShowOriginalLyrics && entry.text.isNotBlank() && romanized != null -> entry.text
                else -> null
            }
        return primary to secondary
    }

    private fun setOverlayLines(
        primary: String,
        secondary: String?,
    ) {
        if (primary != lastPrimaryText) {
            lastPrimaryText = primary
            primaryTextView?.text = primary
        }
        if (secondary != lastSecondaryText) {
            lastSecondaryText = secondary
            secondaryTextView?.apply {
                text = secondary.orEmpty()
                visibility = if (secondary.isNullOrBlank()) View.GONE else View.VISIBLE
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOrUpdateOverlay(
        context: Context,
        fontSize: Float,
        opacity: Float,
    ) {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        if (overlayView == null) {
            val density = context.resources.displayMetrics.density
            val horizontalPad = (16 * density).roundToInt()
            val verticalPad = (10 * density).roundToInt()
            val maxWidth = (context.resources.displayMetrics.widthPixels * 0.9f).roundToInt()

            val container =
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(horizontalPad, verticalPad, (10 * density).roundToInt(), verticalPad)
                }

            val textColumn =
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            val primaryView =
                TextView(context).apply {
                    setTextColor(Color.WHITE)
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }
            val secondaryView =
                TextView(context).apply {
                    setTextColor(Color.argb(200, 255, 255, 255))
                    gravity = Gravity.CENTER
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    visibility = View.GONE
                    setPadding(0, (2 * density).roundToInt(), 0, 0)
                }
            textColumn.addView(
                primaryView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            textColumn.addView(
                secondaryView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )

            val closeView =
                TextView(context).apply {
                    text = "×"
                    setTextColor(Color.argb(210, 255, 255, 255))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                    setPadding(
                        (12 * density).roundToInt(),
                        (2 * density).roundToInt(),
                        (4 * density).roundToInt(),
                        (2 * density).roundToInt(),
                    )
                    setOnClickListener {
                        Settings.shared.androidFloatingLyricsEnabled = false
                    }
                }

            container.addView(
                textColumn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            container.addView(
                closeView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )

            val windowType =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }
            val params =
                LayoutParams(
                    maxWidth,
                    LayoutParams.WRAP_CONTENT,
                    windowType,
                    LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = Settings.shared.androidFloatingLyricsY
                }

            val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
            var downRawY = 0f
            var downY = 0
            var dragging = false
            container.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawY = event.rawY
                        downY = params.y
                        dragging = false
                        true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val deltaY = (event.rawY - downRawY).roundToInt()
                        if (!dragging && abs(deltaY) > touchSlop) {
                            dragging = true
                        }
                        if (dragging) {
                            params.y = (downY + deltaY).coerceAtLeast(0)
                            runCatching { windowManager.updateViewLayout(container, params) }
                        }
                        true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (dragging) {
                            Settings.shared.androidFloatingLyricsY = params.y
                        } else {
                            context.startActivity(
                                Intent(context, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                },
                            )
                        }
                        true
                    }

                    else -> {
                        false
                    }
                }
            }

            overlayView = container
            primaryTextView = primaryView
            secondaryTextView = secondaryView
            layoutParams = params
            lastFontSize = -1f
            lastOpacity = -1f
            lastPrimaryText = null
            lastSecondaryText = null
            runCatching { windowManager.addView(container, params) }
        }

        if (lastFontSize != fontSize) {
            lastFontSize = fontSize
            primaryTextView?.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize)
            secondaryTextView?.setTextSize(TypedValue.COMPLEX_UNIT_SP, (fontSize * 0.78f).coerceAtLeast(11f))
        }
        if (lastOpacity != opacity) {
            lastOpacity = opacity
            val alphaInt = (opacity.coerceIn(0.2f, 1f) * 255).roundToInt()
            val radius = 20f * context.resources.displayMetrics.density
            overlayView?.background =
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radius
                    setColor(Color.argb(alphaInt, 18, 18, 22))
                }
        }
    }

    private fun hideOverlay(context: Context) {
        tickJob?.cancel()
        tickJob = null
        val view = overlayView ?: return
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        runCatching { windowManager?.removeViewImmediate(view) }
        overlayView = null
        primaryTextView = null
        secondaryTextView = null
        layoutParams = null
        lastPrimaryText = null
        lastSecondaryText = null
    }

    private data class OverlayState(
        val shouldShow: Boolean,
        val fontSize: Float,
        val opacity: Float,
        val song: SongUiModel?,
        val lyrics: List<LyricsEntry>,
        val lyricsOffsetMs: Int,
    )
}
