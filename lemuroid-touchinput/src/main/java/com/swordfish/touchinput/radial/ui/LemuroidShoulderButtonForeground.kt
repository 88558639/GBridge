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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.common.compose.textUnit
import com.swordfish.touchinput.radial.LocalLemuroidPadTheme

/**
 * Foreground of a SHOULDER key (L / R).
 *
 * The shape copies the reference handset: a wide, flat key cap whose INNER
 * end is cut away by a big convex sweep, so the cap looks like a shoulder
 * button rather than a plain rectangle. The outer end keeps the rounded
 * rectangle outline of the other flat keys.
 *
 * Measured on the reference image (key cap 581 x 137 px):
 *   - the sweep starts 49 px (8% of the width) before the inner edge,
 *   - it reaches the inner edge after 65 px (47% of the height),
 *   - the inner edge is a straight vertical line from there down.
 *
 * The cap is pinned to the TOP of the control, the same way
 * [LemuroidFlatButtonForeground] does it, so the invisible remainder of the
 * control can act as a bigger touch target.
 */
@Composable
fun LemuroidShoulderButtonForeground(
    modifier: Modifier = Modifier,
    pressed: State<Boolean>,
    label: String,
    /**
     * Mirrors the key cap horizontally. The base shape is drawn for a LEFT
     * shoulder key (sweep on the right hand side), so the portrait key cap
     * row uses false for L and true for R, while the GBA landscape layout
     * swaps the two.
     */
    mirrored: Boolean,
    barHeight: Dp = 15.dp,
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
                            drawShoulderCap(
                                mirrored = mirrored,
                                faceColor = faceColor,
                                outlineColor = outlineColor,
                                outlineWidth = outlineWidth.toPx(),
                            )
                        }
                        .padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = letterColor,
                    fontSize = fontSize.textUnit(),
                    lineHeight = fontSize.textUnit(),
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    // Custom build: the letter is centred in the key cap.
                    // It used to be pushed 5 dp towards the inner end, which
                    // made it look off centre on every emulator.
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Outline of one shoulder key cap, drawn in the current [DrawScope] size.
 *
 * The path is built for a LEFT shoulder key (sweep on the right hand side)
 * and mirrored horizontally when [mirrored] is set.
 */
private fun DrawScope.drawShoulderCap(
    mirrored: Boolean,
    faceColor: Color,
    outlineColor: Color,
    outlineWidth: Float,
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    // Geometry, taken from the reference key cap.
    val outerRadius = h * 0.34f // rounded outer end
    val innerRadius = h * 0.16f // small radius of the inner bottom corner
    val sweepStart = w * 0.92f // where the sweep leaves the top edge
    val sweepEnd = h * 0.47f // where the sweep reaches the inner edge

    val path = Path().apply {
        moveTo(outerRadius, 0f)
        lineTo(sweepStart, 0f)
        // Convex sweep of the inner end.
        cubicTo(
            w * 0.972f,
            h * 0.04f,
            w * 0.996f,
            h * 0.22f,
            w,
            sweepEnd,
        )
        lineTo(w, h - innerRadius)
        quadraticTo(w, h, w - innerRadius, h)
        lineTo(outerRadius, h)
        quadraticTo(0f, h, 0f, h - outerRadius)
        lineTo(0f, outerRadius)
        quadraticTo(0f, 0f, outerRadius, 0f)
        close()
    }

    if (mirrored) {
        scale(scaleX = -1f, scaleY = 1f, pivot = Offset(w / 2f, h / 2f)) {
            drawPath(path = path, color = faceColor)
            drawPath(path = path, color = outlineColor, style = Stroke(width = outlineWidth))
        }
    } else {
        drawPath(path = path, color = faceColor)
        drawPath(path = path, color = outlineColor, style = Stroke(width = outlineWidth))
    }
}
