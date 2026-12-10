/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.components.lyrics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.metrolist.shared.api.lyrics.romanizer.RubySegment

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RubyLyricsText(
    segments: List<RubySegment>,
    style: TextStyle,
    color: Color,
    rubyColor: Color = color.copy(alpha = 0.8f),
    textAlign: TextAlign = style.textAlign,
    modifier: Modifier = Modifier,
) {
    val arrangement =
        when (textAlign) {
            TextAlign.Center -> Arrangement.Center
            TextAlign.Right, TextAlign.End -> Arrangement.End
            else -> Arrangement.Start
        }
    val rubyFontSize = (style.fontSize * 0.42f)
    val rubyLineHeight = (rubyFontSize * 1.25f)
    val rubyStyle =
        remember(style, rubyColor) {
            style.copy(
                fontSize = rubyFontSize,
                lineHeight = rubyLineHeight,
                fontWeight = FontWeight.Medium,
                color = rubyColor,
                textAlign = TextAlign.Center,
            )
        }
    val hasAnyRuby = remember(segments) { segments.any { !it.ruby.isNullOrBlank() } }
    val rubySlotHeight = with(LocalDensity.current) { rubyLineHeight.toDp() }
    val baseStyle = remember(style) { style.copy(textAlign = TextAlign.Center) }

    FlowRow(
        modifier = modifier,
        horizontalArrangement = arrangement,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        segments.forEach { segment ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (hasAnyRuby) {
                    val rubyText = segment.ruby
                    if (!rubyText.isNullOrBlank()) {
                        Text(
                            text = rubyText,
                            style = rubyStyle,
                            color = rubyColor,
                            maxLines = 1,
                        )
                    } else {
                        Spacer(Modifier.height(rubySlotHeight))
                    }
                }
                Text(
                    text = segment.base,
                    style = baseStyle,
                    color = color,
                )
            }
        }
    }
}
