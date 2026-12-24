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
import kotlin.math.max

/**
 * Renders pre-annotated Japanese furigana segments with wrapping and bottom-aligned base text.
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
        val rowHeights = mutableListOf<Int>()

        var currentRow = mutableListOf<Placeable>()
        var currentRowWidth = 0
        var currentRowHeight = 0

        for (measurable in measurables) {
            val placeable = measurable.measure(childConstraints)
            if (currentRow.isNotEmpty() && currentRowWidth + placeable.width > maxWidth) {
                rows += currentRow
                rowWidths += currentRowWidth
                rowHeights += currentRowHeight
                currentRow = mutableListOf()
                currentRowWidth = 0
                currentRowHeight = 0
            }
            currentRow += placeable
            currentRowWidth += placeable.width
            currentRowHeight = max(currentRowHeight, placeable.height)
        }
        if (currentRow.isNotEmpty()) {
            rows += currentRow
            rowWidths += currentRowWidth
            rowHeights += currentRowHeight
        }

        val widestRow = rowWidths.maxOrNull() ?: 0
        val totalHeight = if (rows.isEmpty()) {
            0
        } else {
            rowHeights.sum() + rowSpacingPx * (rows.size - 1)
        }
        val layoutWidth = widestRow.coerceIn(constraints.minWidth, constraints.maxWidth)
        val layoutHeight = totalHeight.coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(layoutWidth, layoutHeight) {
            var y = 0
            rows.forEachIndexed { rowIndex, row ->
                val rowWidth = rowWidths[rowIndex]
                val rowHeight = rowHeights[rowIndex]
                var x = horizontalAlignment.align(rowWidth, layoutWidth, layoutDirection)
                row.forEach { placeable ->
                    val childY = y + (rowHeight - placeable.height)
                    placeable.place(x, childY)
                    x += placeable.width
                }
                y += rowHeight + rowSpacingPx
            }
        }
    }
}
