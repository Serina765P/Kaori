package com.kaori.shared.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.cache.defaultAudioCacheLimitBytes
import com.kaori.shared.core.cache.getAvailableStorageBytes
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.core.playback.ReplayGainMode
import com.kaori.shared.state.ConnectionTestState
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.state.SettingsSection
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.theme.ResolvedThemeInfo
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPalette
import com.kaori.shared.theme.generated.KaoriPalettes
import com.kaori.shared.theme.isDynamicColorAvailable
import com.kaori.shared.ui.LocalKaoriContentBottomPadding
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.AppAlertDialog
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.KaoriSegmentedControl
import com.kaori.shared.ui.components.MainCollapsingTopBar
import com.kaori.shared.ui.components.MainTopBarExpandedHeight
import com.kaori.shared.ui.components.PrimaryButton
import com.kaori.shared.ui.components.SegmentedCardItem
import com.kaori.shared.ui.components.SegmentedGroup
import com.kaori.shared.ui.components.SegmentedRowContainer
import com.kaori.shared.ui.components.SegmentedSwitchItem
import com.kaori.shared.ui.components.SubpageScaffold
import com.kaori.shared.ui.components.collapsingTopBarOffset
import com.kaori.shared.ui.components.rememberLiquidGlassAvailable
import com.kaori.shared.ui.icons.KaoriIcons
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class ReplayGainOption(val label: String, val mode: ReplayGainMode) {
    Off("关闭", ReplayGainMode.Off),
    Track("曲目", ReplayGainMode.Track),
    Album("专辑", ReplayGainMode.Album),
    Smart("智能", ReplayGainMode.Smart),
}

private enum class TranscodeOption(val label: String, val bitRate: Int) {
    Original("原音质", 0),
    Kbps320("320k", 320),
    Kbps256("256k", 256),
    Kbps192("192k", 192),
    Kbps128("128k", 128),
}

private data class CacheLimitPreset(val label: String, val bytes: Long)

private val CacheLimitPresets = listOf(
    CacheLimitPreset("512 MB", 512L * 1024 * 1024),
    CacheLimitPreset("1 GB", 1L * 1024 * 1024 * 1024),
    CacheLimitPreset("2 GB", 2L * 1024 * 1024 * 1024),
    CacheLimitPreset("4 GB", 4L * 1024 * 1024 * 1024),
    CacheLimitPreset("8 GB", 8L * 1024 * 1024 * 1024),
)

private data class SettingsMenuItem(
    val section: SettingsSection,
    val icon: ImageVector,
    val summary: String,
)

private fun defaultCacheLimitBytes(): Long =
    defaultAudioCacheLimitBytes(getAvailableStorageBytes())

private fun replayGainSummary(mode: ReplayGainMode): String = when (mode) {
    ReplayGainMode.Off -> "关闭"
    ReplayGainMode.Track -> "曲目增益"
    ReplayGainMode.Album -> "专辑增益"
    ReplayGainMode.Smart -> "智能增益"
}

private fun transcodeLabel(bitRate: Int?): String = when (bitRate ?: 0) {
    320 -> "320k"
    256 -> "256k"
    192 -> "192k"
    128 -> "128k"
    else -> "原音质"
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb < 1024.0) {
        "${formatOneDecimal(mb)} MB"
    } else {
        "${formatOneDecimal(mb / 1024.0)} GB"
    }
}

private fun formatOneDecimal(value: Double): String {
    val tenths = (value * 10.0).roundToInt()
    val whole = tenths / 10
    val fraction = tenths % 10
    return if (fraction == 0) whole.toString() else "$whole.$fraction"
}

@Stable
private class ServerFormState {
    var visible by mutableStateOf(false)
    var editingId by mutableStateOf<String?>(null)
    var name by mutableStateOf("")
    var baseUrl by mutableStateOf("")
    var authMode by mutableStateOf(AuthMode.Password)
    var username by mutableStateOf("")
    var password by mutableStateOf("")
    var apiKey by mutableStateOf("")
    var formError by mutableStateOf<String?>(null)
    var pendingDelete by mutableStateOf<ServerConfig?>(null)

    fun reset() {
        editingId = null
        name = ""
        baseUrl = ""
        authMode = AuthMode.Password
        username = ""
        password = ""
        apiKey = ""
        formError = null
    }

    fun fill(config: ServerConfig) {
        editingId = config.id
        name = config.name
        baseUrl = config.baseUrl
        authMode = config.authMode
        username = config.username
        password = config.password
        apiKey = config.apiKey
        formError = null
    }
}

@Composable
fun SettingsScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    SettingsHome(state, controller)
}

@Composable
fun SettingsSubpageScreen(
    section: SettingsSection,
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    when (section) {
        SettingsSection.Server -> ServerSettingsPage(state, controller)
        SettingsSection.Playback -> PlaybackSettingsPage(state, controller)
        SettingsSection.Cache -> CacheSettingsPage(state, controller)
        SettingsSection.Appearance -> AppearanceSettingsPage(state, controller)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsHome(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val topBarState = scrollBehavior.state
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    var audioCacheBytes by remember { mutableStateOf(0L) }
    val autoLimit = remember { defaultCacheLimitBytes() }
    val currentLimit = state.playbackPreferences.audioCacheLimitBytes.takeIf { it > 0L } ?: autoLimit

    LaunchedEffect(state.settingsSection, currentLimit) {
        audioCacheBytes = controller.audioCacheSizeBytes()
    }

    val prefs = state.playbackPreferences
    val entries = listOf(
        SettingsMenuItem(
            section = SettingsSection.Server,
            icon = KaoriIcons.Dns,
            summary = state.activeServer?.displayName ?: "未连接",
        ),
        SettingsMenuItem(
            section = SettingsSection.Playback,
            icon = KaoriIcons.GraphicEq,
            summary = "${transcodeLabel(prefs.effectiveTranscodeMaxBitRate)} · ${replayGainSummary(prefs.replayGainMode)}",
        ),
        SettingsMenuItem(
            section = SettingsSection.Cache,
            icon = KaoriIcons.Library,
            summary = "${formatByteSize(audioCacheBytes)} / ${formatByteSize(currentLimit)}",
        ),
        SettingsMenuItem(
            section = SettingsSection.Appearance,
            icon = KaoriIcons.Palette,
            summary = state.appearance.themeMode.label,
        ),
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .collapsingTopBarOffset { topBarState.heightOffset }
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = MainTopBarExpandedHeight,
                        bottom = 24.dp + contentBottomPadding,
                    ),
                ) {
                    item(key = "settingsMenu") {
                        SegmentedGroup {
                            entries.forEachIndexed { index, entry ->
                                SegmentedCardItem(
                                    title = entry.section.title,
                                    subtitle = entry.summary,
                                    leadingIcon = entry.icon,
                                    showChevron = true,
                                    isTop = index == 0,
                                    isBottom = index == entries.lastIndex,
                                    onClick = { controller.openSettingsSection(entry.section) },
                                )
                            }
                        }
                    }
                }
                MainCollapsingTopBar(
                    title = "设置",
                    state = topBarState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart),
                )
            }
        }
    }
}

@Composable
private fun ServerSettingsPage(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val form = remember { ServerFormState() }
    val contentBottomPadding = LocalKaoriContentBottomPadding.current

    SubpageScaffold(
        title = SettingsSection.Server.title,
        onBack = controller::closeSettingsSection,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 24.dp + contentBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "servers") {
                ServerSettingsSection(
                    state = state,
                    controller = controller,
                    form = form,
                )
            }
            if (form.visible) {
                item(key = "serverForm") {
                    ServerFormCard(
                        state = state,
                        controller = controller,
                        form = form,
                    )
                }
            }
        }
    }

    val pendingDelete = form.pendingDelete
    if (pendingDelete != null) {
        AppAlertDialog(
            onDismissRequest = { form.pendingDelete = null },
            title = { Text("删除服务器") },
            text = { Text("确定要删除“${pendingDelete.displayName}”吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        controller.deleteServer(pendingDelete.id)
                        if (form.editingId == pendingDelete.id) {
                            form.visible = false
                            form.reset()
                            controller.clearConnectionTest()
                        }
                        form.pendingDelete = null
                    },
                ) {
                    Text(
                        text = "删除",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { form.pendingDelete = null }) {
                    Text("取消")
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSettingsPage(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val prefs = state.playbackPreferences
    val selectedGainMode = ReplayGainOption.entries
        .firstOrNull { it.mode == prefs.replayGainMode }
        ?: ReplayGainOption.Smart
    val selectedBitRate = prefs.effectiveTranscodeMaxBitRate ?: 0
    val selectedQuality = TranscodeOption.entries
        .firstOrNull { it.bitRate == selectedBitRate }
        ?: TranscodeOption.Original
    val contentBottomPadding = LocalKaoriContentBottomPadding.current

    SubpageScaffold(
        title = SettingsSection.Playback.title,
        onBack = controller::closeSettingsSection,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 24.dp + contentBottomPadding,
            ),
        ) {
            item(key = "playback") {
                SegmentedGroup {
                    ChoiceSettingRow(
                        title = "回放增益",
                        icon = KaoriIcons.GraphicEq,
                        options = ReplayGainOption.entries.map { it.label },
                        selectedIndex = ReplayGainOption.entries.indexOf(selectedGainMode),
                        isTop = true,
                        isBottom = false,
                        onSelect = { index ->
                            val option = ReplayGainOption.entries.getOrNull(index)
                            if (option != null) {
                                controller.updatePlaybackPreferences { prefs ->
                                    prefs.copy(replayGainMode = option.mode)
                                }
                            }
                        },
                    )
                    SegmentedSwitchItem(
                        title = "防削波",
                        subtitle = "限制超标峰值",
                        checked = prefs.replayGainPreventClipping,
                        onCheckedChange = { enabled ->
                            controller.updatePlaybackPreferences {
                                it.copy(replayGainPreventClipping = enabled)
                            }
                        },
                        isTop = false,
                        isBottom = false,
                    )
                    ChoiceSettingRow(
                        title = "播放音质",
                        icon = KaoriIcons.Tune,
                        options = TranscodeOption.entries.map { it.label },
                        selectedIndex = TranscodeOption.entries.indexOf(selectedQuality),
                        isTop = false,
                        isBottom = false,
                        chipHorizontalSpacing = 6.dp,
                        chipHorizontalPadding = 12.dp,
                        onSelect = { index ->
                            val option = TranscodeOption.entries.getOrNull(index)
                            if (option != null) {
                                controller.updatePlaybackPreferences {
                                    it.copy(transcodeMaxBitRate = option.bitRate)
                                }
                            }
                        },
                    )
                    SegmentedSwitchItem(
                        title = "封面取色",
                        subtitle = "正在播放页使用封面氛围色",
                        checked = prefs.artworkDynamicColorEnabled,
                        onCheckedChange = { enabled ->
                            controller.updatePlaybackPreferences {
                                it.copy(artworkDynamicColorEnabled = enabled)
                            }
                        },
                        isTop = false,
                        isBottom = true,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CacheSettingsPage(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val contentBottomPadding = LocalKaoriContentBottomPadding.current
    val autoLimit = remember { defaultCacheLimitBytes() }
    val currentLimit = state.playbackPreferences.audioCacheLimitBytes.takeIf { it > 0L } ?: autoLimit
    val cacheOptions = remember(autoLimit) {
        listOf(CacheLimitPreset("自动", autoLimit)) + CacheLimitPresets
    }
    val selectedLimitLabel = when {
        CacheLimitPresets.firstOrNull { it.bytes == currentLimit } != null ->
            CacheLimitPresets.first { it.bytes == currentLimit }.label
        currentLimit == autoLimit -> "自动"
        else -> "自动"
    }
    val limitLabel = if (selectedLimitLabel == "自动") {
        "自动 · ${formatByteSize(currentLimit)}"
    } else {
        formatByteSize(currentLimit)
    }
    val indexedSubtitle = when {
        !state.hasActiveServer -> "未连接服务器"
        state.indexSyncing -> state.indexSyncProgress?.let { "正在同步 · $it" } ?: "正在同步…"
        else -> "已索引 ${state.indexStats.trackCount} 首 · ${state.indexStats.personCount} 位演职员"
    }
    var audioCacheBytes by remember { mutableStateOf(0L) }
    var coverCacheBytes by remember { mutableStateOf(0L) }
    var pendingClearAudioCache by remember { mutableStateOf(false) }

    LaunchedEffect(state.playbackPreferences.audioCacheLimitBytes) {
        audioCacheBytes = controller.audioCacheSizeBytes()
    }
    LaunchedEffect(Unit) {
        audioCacheBytes = controller.audioCacheSizeBytes()
        coverCacheBytes = controller.coverCacheSize()
    }

    SubpageScaffold(
        title = SettingsSection.Cache.title,
        onBack = controller::closeSettingsSection,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 24.dp + contentBottomPadding,
            ),
        ) {
            item(key = "cache") {
                SegmentedGroup {
                    ChoiceSettingRow(
                        title = "音频缓存上限",
                        icon = KaoriIcons.Dns,
                        options = cacheOptions.map { it.label },
                        selectedIndex = cacheOptions.indexOfFirst { it.label == selectedLimitLabel }
                            .coerceAtLeast(0),
                        isTop = true,
                        isBottom = false,
                        trailingLabel = limitLabel,
                        onSelect = { index ->
                            val option = cacheOptions.getOrNull(index)
                            if (option != null) {
                                controller.updatePlaybackPreferences {
                                    it.copy(audioCacheLimitBytes = option.bytes)
                                }
                            }
                        },
                    )
                    SegmentedCardItem(
                        title = "音频缓存占用",
                        subtitle = formatByteSize(audioCacheBytes),
                        isTop = false,
                        isBottom = false,
                        onClick = null,
                        trailingContent = {
                            ServerActionButton(
                                label = "清空",
                                color = scheme.primary,
                                enabled = audioCacheBytes > 0L,
                                onClick = { pendingClearAudioCache = true },
                            )
                        },
                    )
                    SegmentedCardItem(
                        title = "封面缓存占用",
                        subtitle = formatByteSize(coverCacheBytes),
                        isTop = false,
                        isBottom = false,
                        onClick = null,
                        trailingContent = {
                            ServerActionButton(
                                label = "清空",
                                color = scheme.primary,
                                enabled = coverCacheBytes > 0L,
                                onClick = {
                                    scope.launch {
                                        controller.clearCoverCache()
                                        coverCacheBytes = controller.coverCacheSize()
                                    }
                                },
                            )
                        },
                    )
                    SegmentedCardItem(
                        title = "曲库索引",
                        subtitle = indexedSubtitle,
                        isTop = false,
                        isBottom = true,
                        enabled = state.hasActiveServer,
                        onClick = null,
                        extraContent = {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (state.indexSyncing) {
                                    ServerActionButton(
                                        label = "取消",
                                        color = scheme.primary,
                                        onClick = controller::cancelIndexSync,
                                    )
                                } else {
                                    ServerActionButton(
                                        label = "增量同步",
                                        color = scheme.primary,
                                        enabled = state.hasActiveServer,
                                        onClick = controller::syncLibraryIndex,
                                    )
                                    ServerActionButton(
                                        label = "重建索引",
                                        color = scheme.primary,
                                        enabled = state.hasActiveServer,
                                        onClick = controller::rebuildLibraryIndex,
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    if (pendingClearAudioCache) {
        AppAlertDialog(
            onDismissRequest = { pendingClearAudioCache = false },
            title = { Text("清空音频缓存") },
            text = { Text("确定要清空音频缓存吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingClearAudioCache = false
                        scope.launch {
                            controller.clearAudioCache()
                            audioCacheBytes = controller.audioCacheSizeBytes()
                        }
                    },
                ) {
                    Text(
                        text = "清空",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearAudioCache = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun AppearanceSettingsPage(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val resolved = LocalKaoriResolvedTheme.current
    val dynamicAvailable = remember { isDynamicColorAvailable() }
    val glassAvailable = rememberLiquidGlassAvailable()
    val contentBottomPadding = LocalKaoriContentBottomPadding.current

    SubpageScaffold(
        title = SettingsSection.Appearance.title,
        onBack = controller::closeSettingsSection,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 24.dp + contentBottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "appearance") {
                AppearanceSettingsSection(
                    state = state,
                    controller = controller,
                    resolved = resolved,
                    dynamicAvailable = dynamicAvailable,
                )
            }
            item(key = "glass") {
                GlassSettingsSection(
                    state = state,
                    controller = controller,
                    glassAvailable = glassAvailable,
                )
            }
        }
    }
}

@Composable
private fun ServerSettingsSection(
    state: KaoriUiState,
    controller: KaoriAppController,
    form: ServerFormState,
) {
    val scheme = MaterialTheme.colorScheme
    val addIndex = state.servers.size

    SegmentedGroup {
        state.servers.forEachIndexed { index, config ->
            val active = config.id == state.activeServerId
            SegmentedCardItem(
                title = config.displayName,
                subtitle = "${config.normalizedBaseUrl} · ${config.authMode.label}",
                isTop = index == 0,
                isBottom = false,
                trailingContent = if (active) {
                    { Badge(text = "当前") }
                } else {
                    null
                },
                onClick = null,
                extraContent = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!active) {
                            ServerActionButton(
                                label = "切换",
                                color = scheme.primary,
                                onClick = { controller.selectServer(config.id) },
                            )
                        }
                        ServerActionButton(
                            label = "编辑",
                            color = scheme.primary,
                            onClick = {
                                form.fill(config)
                                form.visible = true
                                controller.clearConnectionTest()
                            },
                        )
                        ServerActionButton(
                            label = "删除",
                            color = scheme.error,
                            onClick = { form.pendingDelete = config },
                        )
                    }
                },
            )
        }
        SegmentedCardItem(
            title = "添加服务器",
            leadingIcon = KaoriIcons.Add,
            isTop = addIndex == 0,
            isBottom = true,
            onClick = {
                if (!(form.visible && form.editingId == null)) {
                    form.reset()
                    form.visible = true
                    controller.clearConnectionTest()
                }
            },
        )
    }
}

@Composable
private fun AppearanceSettingsSection(
    state: KaoriUiState,
    controller: KaoriAppController,
    resolved: ResolvedThemeInfo,
    dynamicAvailable: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val appearance = state.appearance

    SegmentedGroup {
        ChoiceSettingRow(
            title = "显示模式",
            icon = KaoriIcons.Contrast,
            options = ThemeMode.entries.map { it.label },
            selectedIndex = ThemeMode.entries.indexOf(appearance.themeMode),
            isTop = true,
            isBottom = false,
            onSelect = { index ->
                ThemeMode.entries.getOrNull(index)?.let(controller::setThemeMode)
            },
        )

        SegmentedRowContainer(
            isTop = false,
            isBottom = false,
            onClick = null,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = KaoriIcons.Palette,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = "内置配色",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
            }
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(KaoriPalettes.all, key = { it.id.name }) { palette ->
                    PaletteSwatchButton(
                        palette = palette,
                        selected = palette.id == appearance.paletteId,
                        enabled = !resolved.usingDynamicColor,
                        onClick = { controller.selectPalette(palette.id) },
                    )
                }
            }
        }

        SegmentedSwitchItem(
            title = "动态取色",
            subtitle = if (dynamicAvailable) "Android 12+ 跟随壁纸取色" else "当前平台不支持",
            checked = appearance.dynamicColorEnabled && dynamicAvailable,
            enabled = dynamicAvailable,
            onCheckedChange = controller::setDynamicColorEnabled,
            isTop = false,
            isBottom = false,
        )
        SegmentedSwitchItem(
            title = "纯黑背景",
            subtitle = "深色模式下使用纯黑",
            checked = appearance.amoledPureBlack,
            enabled = true,
            onCheckedChange = controller::setAmoledPureBlack,
            isTop = false,
            isBottom = true,
        )
    }
}

@Composable
private fun GlassSettingsSection(
    state: KaoriUiState,
    controller: KaoriAppController,
    glassAvailable: Boolean,
) {
    val appearance = state.appearance
    val glassBottomActive = appearance.glassBottomBarEnabled && glassAvailable
    val glassPanelsActive = appearance.glassPanelsEnabled && glassAvailable

    SegmentedGroup(title = "液态玻璃") {
        SegmentedSwitchItem(
            title = "玻璃底栏",
            subtitle = "底部导航启用玻璃效果",
            checked = glassBottomActive,
            enabled = glassAvailable,
            onCheckedChange = controller::setGlassBottomBarEnabled,
            isTop = true,
            isBottom = false,
        )
        SegmentedSwitchItem(
            title = "玻璃面板",
            subtitle = "播放条与队列启用玻璃效果",
            checked = glassPanelsActive,
            enabled = glassAvailable,
            onCheckedChange = controller::setGlassPanelsEnabled,
            isTop = false,
            isBottom = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceSettingRow(
    title: String,
    icon: ImageVector,
    options: List<String>,
    selectedIndex: Int,
    isTop: Boolean,
    isBottom: Boolean,
    onSelect: (Int) -> Unit,
    trailingLabel: String? = null,
    chipHorizontalSpacing: Dp = 8.dp,
    chipHorizontalPadding: Dp = 14.dp,
) {
    val scheme = MaterialTheme.colorScheme
    SegmentedRowContainer(
        isTop = isTop,
        isBottom = isBottom,
        onClick = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (trailingLabel != null) {
                    Text(
                        text = trailingLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(chipHorizontalSpacing),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.forEachIndexed { index, label ->
                    AccentChip(
                        label = label,
                        selected = index == selectedIndex,
                        onClick = { onSelect(index) },
                        horizontalPadding = chipHorizontalPadding,
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerFormCard(
    state: KaoriUiState,
    controller: KaoriAppController,
    form: ServerFormState,
) {
    val scheme = MaterialTheme.colorScheme
    val draft = ServerConfig(
        id = form.editingId ?: "",
        name = form.name,
        baseUrl = form.baseUrl,
        authMode = form.authMode,
        username = form.username,
        password = form.password,
        apiKey = form.apiKey,
    )

    KaoriCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Text(
            text = if (form.editingId == null) "添加服务器" else "编辑服务器",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
        )
        Spacer(Modifier.height(12.dp))

        FieldLabel("名称（可选）")
        ServerTextField(
            value = form.name,
            onValueChange = {
                form.name = it
                form.formError = null
            },
            placeholder = "家里的 Navidrome",
        )
        Spacer(Modifier.height(10.dp))

        FieldLabel("服务器地址")
        ServerTextField(
            value = form.baseUrl,
            onValueChange = {
                form.baseUrl = it
                form.formError = null
            },
            placeholder = "http://192.168.1.10:4533",
        )
        Spacer(Modifier.height(12.dp))

        FieldLabel("认证方式")
        KaoriSegmentedControl(
            options = AuthMode.entries.toList(),
            selected = form.authMode,
            label = { it.label },
            onSelect = {
                form.authMode = it
                form.formError = null
            },
        )
        Spacer(Modifier.height(12.dp))

        if (form.authMode == AuthMode.Password) {
            FieldLabel("用户名")
            ServerTextField(
                value = form.username,
                onValueChange = {
                    form.username = it
                    form.formError = null
                },
                placeholder = "Navidrome 用户名",
            )
            Spacer(Modifier.height(10.dp))
            FieldLabel("密码")
            SecretTextField(
                value = form.password,
                onValueChange = {
                    form.password = it
                    form.formError = null
                },
                placeholder = "仅保存在本机，不会写入日志",
                resetKey = form.editingId,
            )
            if (form.password != form.password.trim()) {
                CredentialWhitespaceHint(modifier = Modifier.padding(top = 6.dp))
            }
        } else {
            FieldLabel("API Key")
            SecretTextField(
                value = form.apiKey,
                onValueChange = {
                    form.apiKey = it
                    form.formError = null
                },
                placeholder = "粘贴 API Key",
                resetKey = form.editingId,
            )
            if (form.apiKey != form.apiKey.trim()) {
                CredentialWhitespaceHint(modifier = Modifier.padding(top = 6.dp))
            }
        }

        Spacer(Modifier.height(12.dp))
        ConnectionTestStatus(state.connectionTest)
        if (form.formError != null) {
            Text(
                text = form.formError ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PrimaryButton(
                text = if (form.editingId == null) "保存并使用" else "保存并切换",
                onClick = {
                    val validation = draft.validationError()
                    if (validation != null) {
                        form.formError = validation
                    } else {
                        form.formError = null
                        if (controller.saveServer(draft)) {
                            form.visible = false
                            form.reset()
                            controller.clearConnectionTest()
                        } else {
                            form.formError = "请求失败"
                        }
                    }
                },
            )
            AccentChip(
                label = "测试连接",
                selected = false,
                onClick = {
                    val validation = draft.validationError()
                    if (validation != null) {
                        form.formError = validation
                    } else {
                        form.formError = null
                        controller.testConnection(draft)
                    }
                },
            )
            AccentChip(
                label = "取消",
                selected = false,
                onClick = {
                    form.visible = false
                    form.reset()
                    controller.clearConnectionTest()
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectionTestStatus(state: ConnectionTestState) {
    val scheme = MaterialTheme.colorScheme
    when (state) {
        ConnectionTestState.Idle -> Unit
        ConnectionTestState.Testing -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    color = scheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "正在测试连接…",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        is ConnectionTestState.Success -> {
            val info = state.info
            Text(
                text = "已连接 · ${info.serverVersion}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary,
            )
        }
        is ConnectionTestState.Failure -> {
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
            )
        }
    }
}

@Composable
private fun ServerActionButton(
    label: String,
    color: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun PaletteSwatchButton(
    palette: KaoriPalette,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val fill = palette.light.primaryFixedDim
    val checkTint = palette.light.onPrimaryFixed
    val checkScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "PaletteCheckScale",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(fill, CircleShape)
            .semantics { contentDescription = palette.localizedName }
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checkScale > 0.01f) {
            Icon(
                imageVector = KaoriIcons.Check,
                contentDescription = null,
                tint = checkTint,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                        alpha = checkScale.coerceIn(0f, 1f)
                    },
            )
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Suppress("DEPRECATION")
@Composable
private fun ServerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    BasicTextField(
        value = value,
        onValueChange = { raw -> onValueChange(raw.filterNot { it == '\r' || it == '\n' }) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = visualTransformation,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(shape)
                    .background(AppSurfaces.insetContainerColor)
                    .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), shape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
                if (trailing != null) {
                    Spacer(Modifier.width(8.dp))
                    trailing()
                }
            }
        },
    )
}

@Suppress("DEPRECATION")
@Composable
private fun SecretTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    resetKey: Any? = null,
) {
    var visible by remember(resetKey) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    ServerTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { visible = !visible }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (visible) "隐藏" else "显示",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
    )
}

@Composable
private fun CredentialWhitespaceHint(modifier: Modifier = Modifier) {
    Text(
        text = "检测到首尾空格",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = modifier,
    )
}
