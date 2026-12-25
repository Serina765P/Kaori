package com.kaori.shared.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.kaori.shared.core.lyrics.RubySegment

/**
 * Pixel bounds of a single visual wrapped row laid out by [RubyText].
 */
data class RubyLineBound(
    val top: Float,
    val bottom: Float,
    val left: Float,
    val right: Float,
)

internal data class RubyRowItemMetrics(val height: Int, val baseline: Int)

internal data class RubyRowVerticalLayout(val height: Int, val offsets: List<Int>)

internal fun computeRubyRowVerticalLayout(items: List<RubyRowItemMetrics>): RubyRowVerticalLayout {
    val ascent = (items.maxOfOrNull { it.baseline } ?: 0).coerceAtLeast(0)
    val descent = (items.maxOfOrNull { it.height - it.baseline } ?: 0).coerceAtLeast(0)
    return RubyRowVerticalLayout(ascent + descent, items.map { ascent - it.baseline })
}

/**
 * Renders pre-annotated Japanese furigana segments with wrapping and a shared base-text baseline per row.
 * Callers should invoke [com.kaori.shared.core.lyrics.annotateJapaneseFurigana] off the main thread.
 */
@Composable
fun RubyText(
    segments: List<RubySegment>,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    rowSpacing: Dp = 4.dp,
    onLineBoundsChanged: ((List<RubyLineBound>) -> Unit)? = null,
) {
    if (segments.isEmpty()) return

    val mergedStyle = LocalTextStyle.current.merge(style)
    val baseColor = color.takeOrElse { mergedStyle.color.takeOrElse { LocalContentColor.current } }
    val hasRuby = remember(segments) { segments.any { !it.furigana.isNullOrEmpty() } }

    if (!hasRuby) {
        val plainText = remember(segments) { segments.joinToString("") { it.text } }
        val textAlign = when (horizontalAlignment) {
            Alignment.CenterHorizontally -> TextAlign.Center
            Alignment.End -> TextAlign.End
            else -> TextAlign.Start
        }
        Text(
            text = plainText,
            modifier = modifier,
            color = baseColor,
            style = mergedStyle.copy(textAlign = textAlign),
            onTextLayout = onLineBoundsChanged?.let { callback ->
                { result ->
                    val bounds = List(result.lineCount) { lineIndex ->
                        RubyLineBound(
                            top = result.getLineTop(lineIndex),
                            bottom = result.getLineBottom(lineIndex),
                            left = result.getLineLeft(lineIndex),
                            right = result.getLineRight(lineIndex),
                        )
                    }
                    callback(bounds)
                }
            },
        )
        return
    }

    val baseFontSize = if (mergedStyle.fontSize.isSpecified) mergedStyle.fontSize else 16.sp
    val rubyFontSize = if (baseFontSize.isSp) {
        (baseFontSize.value * 0.42f).sp
    } else {
        (baseFontSize.value * 0.42f).em
    }
    val rubyLineHeight = if (rubyFontSize.isSp) {
        (rubyFontSize.value * 1.15f).sp
    } else {
        (rubyFontSize.value * 1.15f).em
    }
    val rubyColor = baseColor.copy(alpha = baseColor.alpha * 0.78f)
    val baseStyle = mergedStyle.copy(
        color = baseColor,
        fontSize = baseFontSize,
    )
    val rubyStyle = mergedStyle.copy(
        color = rubyColor,
        fontSize = rubyFontSize,
        lineHeight = rubyLineHeight,
        letterSpacing = 0.sp,
        fontWeight = mergedStyle.fontWeight ?: FontWeight.Medium,
        textDecoration = TextDecoration.None,
        background = Color.Unspecified,
    )

    Layout(
        content = {
            segments.forEach { segment ->
                val furigana = segment.furigana
                if (furigana.isNullOrEmpty()) {
                    Text(
                        text = segment.text,
                        color = baseColor,
                        style = baseStyle,
                        softWrap = true,
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = furigana,
                            color = rubyColor,
                            style = rubyStyle,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = segment.text,
                            color = baseColor,
                            style = baseStyle,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val rowSpacingPx = rowSpacing.roundToPx()

        val rows = mutableListOf<MutableList<Placeable>>()
        val rowWidths = mutableListOf<Int>()

        var currentRow = mutableListOf<Placeable>()
        var currentRowWidth = 0

        for (measurable in measurables) {
            val placeable = measurable.measure(childConstraints)
            if (currentRow.isNotEmpty() && currentRowWidth + placeable.width > maxWidth) {
                rows += currentRow
                rowWidths += currentRowWidth
                currentRow = mutableListOf()
                currentRowWidth = 0
            }
            currentRow += placeable
            currentRowWidth += placeable.width
        }
        if (currentRow.isNotEmpty()) {
            rows += currentRow
            rowWidths += currentRowWidth
        }
        val rowLayouts = rows.map { row ->
            computeRubyRowVerticalLayout(
                row.map { placeable ->
                    RubyRowItemMetrics(
                        height = placeable.height,
                        // A ruby column's last baseline belongs to its base text, rather than its annotation.
                        baseline = placeable[LastBaseline].takeUnless { it == AlignmentLine.Unspecified }
                            ?: placeable.height,
                    )
                },
            )
        }

        val widestRow = rowWidths.maxOrNull() ?: 0
        val totalHeight = if (rows.isEmpty()) {
            0
        } else {
            rowLayouts.sumOf { it.height } + rowSpacingPx * (rows.size - 1)
        }
        val layoutWidth = widestRow.coerceIn(constraints.minWidth, constraints.maxWidth)
        val layoutHeight = totalHeight.coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(layoutWidth, layoutHeight) {
            val bounds = if (onLineBoundsChanged != null) ArrayList<RubyLineBound>(rows.size) else null
            var y = 0
            rows.forEachIndexed { rowIndex, row ->
                val rowWidth = rowWidths[rowIndex]
                val rowLayout = rowLayouts[rowIndex]
                val rowHeight = rowLayout.height
                val rowStartX = horizontalAlignment.align(rowWidth, layoutWidth, layoutDirection)
                var x = rowStartX
                row.forEachIndexed { childIndex, placeable ->
                    val childY = y + rowLayout.offsets[childIndex]
                    placeable.place(x, childY)
                    x += placeable.width
                }
                bounds?.add(
                    RubyLineBound(
                        top = y.toFloat(),
                        bottom = (y + rowHeight).toFloat(),
                        left = rowStartX.toFloat(),
                        right = (rowStartX + rowWidth).toFloat(),
                    ),
                )
                y += rowHeight + rowSpacingPx
            }
            if (bounds != null) {
                onLineBoundsChanged?.invoke(bounds)
            }
        }
    }
}
