package com.kaori.shared.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.kaori.shared.core.cache.stableCoverCacheKey
import com.kaori.shared.core.model.Album
import com.kaori.shared.core.model.Track
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.SegmentedListShapes
import com.kaori.shared.ui.icons.KaoriIcons

@Composable
fun KaoriCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(SegmentedListShapes.OuterCorner),
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val borderColor = AppSurfaces.surfaceBorderColor
    val border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor)
    Surface(
        modifier = modifier,
        shape = shape,
        color = AppSurfaces.cardContainerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = border,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (trailing != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = AppAccents.filledButtonColors(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(8.dp))
        }
        Text(text = text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun AccentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 14.dp,
) {
    val colors = AppAccents.chipColors()
    val container by animateColorAsState(
        targetValue = if (selected) colors.selectedContainerColor else colors.containerColor,
        label = "AccentChipContainer",
    )
    val content by animateColorAsState(
        targetValue = if (selected) colors.selectedContentColor else colors.contentColor,
        label = "AccentChipContent",
    )
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(container, shape)
            .border(
                width = if (selected) 0.dp else 1.dp,
                color = if (selected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
fun ArtworkCover(
    artworkUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp? = 52.dp,
    cornerRadius: Dp = 12.dp,
    placeholderMemoryCacheKey: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .then(if (size != null) Modifier.size(size) else Modifier)
            .clip(shape)
            .background(AppSurfaces.insetActiveContainerColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            val context = LocalPlatformContext.current
            val cacheKey = stableCoverCacheKey(artworkUrl)
            val placeholderKey = placeholderMemoryCacheKey
                ?.takeIf { it.isNotBlank() }
                ?.let(::stableCoverCacheKey)
                ?.takeIf { it != cacheKey }
            val model = remember(context, artworkUrl, cacheKey, placeholderKey) {
                ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .memoryCacheKey(cacheKey)
                    .diskCacheKey(cacheKey)
                    .apply {
                        if (placeholderKey != null) {
                            placeholderMemoryCacheKey(placeholderKey)
                        }
                    }
                    .build()
            }
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = KaoriIcons.MusicNote,
                contentDescription = null,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size((size ?: 64.dp) * 0.42f),
            )
        }
    }
}

@Composable
fun ArtworkTile(
    track: Track,
    modifier: Modifier = Modifier,
    size: Dp? = 52.dp,
    cornerRadius: Dp = 12.dp,
) {
    ArtworkCover(
        artworkUrl = track.artworkUrl,
        contentDescription = "${track.title} 封面",
        modifier = modifier,
        size = size,
        cornerRadius = cornerRadius,
    )
}

@Composable
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KaoriCard(
        modifier = modifier.clickable(onClick = onClick),
        contentPadding = PaddingValues(10.dp),
    ) {
        ArtworkCover(
            artworkUrl = album.artworkUrl,
            contentDescription = "${album.name} 封面",
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            size = null,
            cornerRadius = 16.dp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = album.subtitle.ifBlank { "未知艺人" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
fun ProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
    activeColor: Color = MaterialTheme.colorScheme.primary,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(modifier = modifier.height(4.dp)) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, cornerRadius = radius)
        drawRoundRect(
            color = activeColor,
            size = Size(size.width * clamped, size.height),
            cornerRadius = radius,
        )
    }
}

@Composable
fun TrackRow(
    track: Track,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    isPlaying: Boolean = false,
    showDuration: Boolean = true,
    showArtwork: Boolean = true,
    indexLabel: String? = null,
    subtitleOverride: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    showDivider: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (active) AppSurfaces.insetActiveContainerColor else Color.Transparent, shape)
                .then(clickModifier)
                .hoverFeedback(interactionSource = interactionSource, shape = shape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (indexLabel != null) {
                Text(
                    text = indexLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.width(26.dp),
                )
            } else if (showArtwork) {
                ArtworkTile(track = track, size = 48.dp, cornerRadius = 12.dp)
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title.ifBlank { "未命名曲目" },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) scheme.primary else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val outerArtist = track.outerArtist
                val subtitle = subtitleOverride ?: when {
                    outerArtist.isBlank() && track.album.isBlank() -> ""
                    track.album.isBlank() -> outerArtist
                    outerArtist.isBlank() -> track.album
                    else -> "$outerArtist · ${track.album}"
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (active) {
                Icon(
                    imageVector = if (isPlaying) KaoriIcons.Pause else KaoriIcons.MusicNote,
                    contentDescription = if (isPlaying) "正在播放" else null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            if (showDuration) {
                Text(
                    text = track.durationLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(6.dp))
                trailing()
            }
        }
        if (showDivider) {
            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
        }
    }
}

@Composable
fun Badge(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 16.sp,
            ).comfortableLineHeight(16.sp),
            color = color,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

internal fun TextStyle.comfortableLineHeight(lineHeight: TextUnit = this.lineHeight): TextStyle =
    copy(
        lineHeight = lineHeight,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        ),
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> KaoriSegmentedControl(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = ToggleButtonDefaults.colors(
        containerColor = AppSurfaces.insetContainerColor,
        contentColor = scheme.onSurfaceVariant,
        checkedContainerColor = scheme.primaryFixedDim,
        checkedContentColor = scheme.onPrimaryFixed,
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val shapes: ToggleButtonShapes = when {
                options.size <= 1 -> ToggleButtonShapes(
                    shape = ToggleButtonDefaults.shape,
                    pressedShape = ToggleButtonDefaults.pressedShape,
                    checkedShape = ToggleButtonDefaults.checkedShape,
                )
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { onSelect(option) },
                modifier = Modifier.weight(1f),
                shapes = shapes,
                colors = colors,
                elevation = null,
                content = {
                    Text(
                        text = label(option),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (option == selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingCard(
    message: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    KaoriCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LoadingIndicator(
                modifier = Modifier.size(22.dp),
                color = scheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun MessageCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    isError: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    KaoriCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (isError) scheme.error else scheme.onSurface,
        )
        if (body.isNotBlank()) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            AccentChip(
                label = actionLabel,
                selected = false,
                onClick = onAction,
            )
        }
    }
}
