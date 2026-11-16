package com.swordfish.touchinput.radial.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.common.compose.textUnit
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme

/**
 * Foreground of a FLAT key.
 *
 * Instead of the round glass bubble used by [LemuroidButtonForeground] this
 * draws a wide, low rounded rectangle (a "keycap") with a thin outline and a
 * centred letter.
 *
 * The cap itself is only [barHeight] tall and is pinned to the TOP of the
 * control, so the invisible remainder of the control can act as a bigger
 * touch target without ever covering the game picture above the key row.
 *
 * The colour scheme stays the grey/white one of the theme: a translucent white
 * face with a dark letter, inverted while the key is pressed. Only the shape
 * changes, never the palette.
 */
@Composable
fun LemuroidFlatButtonForeground(
    modifier: Modifier = Modifier,
    pressed: State<Boolean>,
    label: String,
    barHeight: Dp = 15.dp,
    cornerRadius: Dp = 5.dp,
    contentPadding: Dp = 1.dp,
    outlineWidth: Dp = 1.5.dp,
    labelScale: Float = 1.0f,
) {
    val theme = LocalLemuroidPadTheme.current
    val faceColor = theme.foregroundFill(pressed.value)
    val letterColor = theme.icons(pressed.value)
    val outlineColor = theme.icons(pressed.value)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().height(barHeight),
            contentAlignment = Alignment.Center,
        ) {
            // Never taller than ~62% of the cap and never wider than the space
            // available for the label, so "SELECT" shrinks to fit instead of
            // overflowing.
            val fontSize =
                minOf(
                    (maxHeight - contentPadding * 2) * 0.62f * labelScale,
                    (maxWidth - contentPadding * 2) / label.length * 0.9f * labelScale,
                )
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val radius = CornerRadius(cornerRadius.toPx())
                            drawRoundRect(
                                color = faceColor,
                                size = size,
                                cornerRadius = radius,
                            )
                            drawRoundRect(
                                color = outlineColor,
                                size = size,
                                cornerRadius = radius,
                                style = Stroke(width = outlineWidth.toPx()),
                            )
                        }
                        .padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                // The text is measured with its own height (not the height of
                // the cap) and centred by the parent - forcing it to fill the
                // cap would clip the glyphs on very flat keys.
                Text(
                    text = label,
                    color = letterColor,
                    fontSize = fontSize.textUnit(),
                    lineHeight = fontSize.textUnit(),
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
