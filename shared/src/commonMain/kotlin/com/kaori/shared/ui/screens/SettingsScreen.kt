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
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.state.ConnectionTestState
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.theme.ResolvedThemeInfo
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPalette
import com.kaori.shared.theme.generated.KaoriPalettes
import com.kaori.shared.theme.isDynamicColorAvailable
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
import com.kaori.shared.ui.components.collapsingTopBarOffset
import com.kaori.shared.ui.components.rememberLiquidGlassAvailable
import com.kaori.shared.ui.icons.KaoriIcons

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val resolved = LocalKaoriResolvedTheme.current
    val dynamicAvailable = remember { isDynamicColorAvailable() }
    val glassAvailable = rememberLiquidGlassAvailable()
    val form = remember { ServerFormState() }
    val topBarState = rememberTopAppBarState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topBarState)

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
                        .collapsingTopBarOffset { topBarState.heightOffset }
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = MainTopBarExpandedHeight,
                        bottom = 24.dp,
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
                    item(key = "appearance") {
                        AppearanceSettingsSection(
                            state = state,
                            controller = controller,
                            resolved = resolved,
                            dynamicAvailable = dynamicAvailable,
                            glassAvailable = glassAvailable,
                        )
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

@Composable
private fun ServerSettingsSection(
    state: KaoriUiState,
    controller: KaoriAppController,
    form: ServerFormState,
) {
    val scheme = MaterialTheme.colorScheme
    val addIndex = state.servers.size

    SegmentedGroup(title = "Navidrome 服务器") {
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
    glassAvailable: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val appearance = state.appearance
    val glassBottomActive = appearance.glassBottomBarEnabled && glassAvailable
    val glassPanelsActive = appearance.glassPanelsEnabled && glassAvailable

    SegmentedGroup(title = "外观") {
        SegmentedRowContainer(
            isTop = true,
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
                    imageVector = KaoriIcons.Contrast,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = "显示模式",
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurface,
                )
            }
            KaoriSegmentedControl(
                options = listOf(ThemeMode.System, ThemeMode.Light, ThemeMode.Dark),
                selected = appearance.themeMode,
                label = { it.label },
                onSelect = controller::setThemeMode,
                modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 12.dp),
            )
        }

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
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = resolved.palette.localizedName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 56.dp, end = 24.dp, bottom = 12.dp),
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
            subtitle = if (dynamicAvailable) "Android 12+ 从壁纸提取配色" else "当前平台不支持",
            checked = appearance.dynamicColorEnabled && dynamicAvailable,
            enabled = dynamicAvailable,
            onCheckedChange = controller::setDynamicColorEnabled,
            isTop = false,
            isBottom = false,
        )
        SegmentedSwitchItem(
            title = "AMOLED 纯黑",
            subtitle = "深色模式下使用纯黑背景",
            checked = appearance.amoledPureBlack,
            enabled = true,
            onCheckedChange = controller::setAmoledPureBlack,
            isTop = false,
            isBottom = false,
        )
        SegmentedSwitchItem(
            title = "液态玻璃底栏",
            subtitle = "窄屏悬浮导航栏启用折射与拖拽效果",
            checked = glassBottomActive,
            enabled = glassAvailable,
            onCheckedChange = controller::setGlassBottomBarEnabled,
            isTop = false,
            isBottom = false,
        )
        SegmentedSwitchItem(
            title = "液态玻璃面板",
            subtitle = "播放条与队列面板启用折射效果",
            checked = glassPanelsActive,
            enabled = glassAvailable,
            onCheckedChange = controller::setGlassPanelsEnabled,
            isTop = false,
            isBottom = true,
        )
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
            Text(
                text = "仅保存在本机，不会写入日志。",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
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
                            form.formError = "保存失败，请检查输入。"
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
            Column {
                Text(
                    text = "连接成功：${info.serverType.ifBlank { "OpenSubsonic" }} ${info.serverVersion}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.primary,
                )
                Text(
                    text = buildString {
                        append("协议 ${info.apiVersion} · ")
                        append(if (info.openSubsonic) "OpenSubsonic 已启用" else "标准 Subsonic")
                        if (info.extensions.isNotEmpty()) append(" · ${info.extensions.size} 项扩展")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        is ConnectionTestState.Failure -> {
            Text(
                text = "连接失败：${state.message}",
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
) {
    TextButton(
        onClick = onClick,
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
        text = "检测到首尾空白，请确认是否误输入；可点击显隐检查。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = modifier,
    )
}
