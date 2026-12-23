package com.kaori.shared.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaori.shared.core.model.AuthMode
import com.kaori.shared.core.model.ServerConfig
import com.kaori.shared.state.ConnectionTestState
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.AppAccents
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPalette
import com.kaori.shared.theme.generated.KaoriPalettes
import com.kaori.shared.theme.isDynamicColorAvailable
import com.kaori.shared.ui.components.AccentChip
import com.kaori.shared.ui.components.Badge
import com.kaori.shared.ui.components.KaoriCard
import com.kaori.shared.ui.components.KaoriSegmentedControl
import com.kaori.shared.ui.components.MessageCard
import com.kaori.shared.ui.components.PrimaryButton
import com.kaori.shared.ui.components.ProgressBar
import com.kaori.shared.ui.components.SectionHeader
import com.kaori.shared.ui.components.rememberLiquidGlassAvailable
import com.kaori.shared.ui.icons.KaoriIcons
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val resolved = LocalKaoriResolvedTheme.current
    val scheme = MaterialTheme.colorScheme
    val dynamicAvailable = remember { isDynamicColorAvailable() }
    val glassAvailable = rememberLiquidGlassAvailable()
    val appearance = state.appearance
    val fillHex = resolved.scheme.primaryFixedDim.toHexString()
    val glassBottomActive = appearance.glassBottomBarEnabled && glassAvailable
    val glassPanelsActive = appearance.glassPanelsEnabled && glassAvailable

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column {
            Text(
                text = "设置",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Text(
                text = "服务器配置与外观修改会立即生效并保存在本机。",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        ServerSettingsSection(state = state, controller = controller)

        SectionHeader(title = "外观", subtitle = "配色引擎、明暗模式与液态玻璃")
        AppearancePreviewCard(
            fillHex = fillHex,
            dynamicActive = resolved.usingDynamicColor,
            amoledActive = resolved.amoledApplied,
            darkTheme = resolved.darkTheme,
            paletteName = "${resolved.palette.displayName} · ${resolved.palette.localizedName}",
            onPreviewPlay = controller::togglePlayback,
        )

        KaoriCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(
                text = "显示模式",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            ThemeModeSelector(
                selected = appearance.themeMode,
                onSelect = controller::setThemeMode,
            )
        }

        KaoriCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
        ) {
            Text(
                text = "内置配色",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Text(
                text = if (resolved.usingDynamicColor) {
                    "动态取色开启中；关闭动态取色后可从下方 13 套配色中选择。"
                } else {
                    "色块展示各配色的固定填充色 primaryFixedDim，深浅模式保持一致。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 3.dp, bottom = 14.dp),
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val columns = (maxWidth.value / 82f).toInt().coerceIn(4, KaoriPalettes.all.size)
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    KaoriPalettes.all.chunked(columns).forEach { rowPalettes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowPalettes.forEach { palette ->
                                PaletteSwatch(
                                    palette = palette,
                                    selected = palette.id == appearance.paletteId,
                                    enabled = !resolved.usingDynamicColor,
                                    onClick = { controller.selectPalette(palette.id) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - rowPalettes.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        KaoriCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        ) {
            SettingSwitchRow(
                title = "动态取色",
                subtitle = if (dynamicAvailable) {
                    "Android 12+ 从系统壁纸生成完整配色方案"
                } else {
                    "仅 Android 12+ 支持，当前平台不可用"
                },
                checked = appearance.dynamicColorEnabled && dynamicAvailable,
                enabled = dynamicAvailable,
                onCheckedChange = controller::setDynamicColorEnabled,
            )
            SettingsDivider()
            SettingSwitchRow(
                title = "AMOLED 纯黑",
                subtitle = "仅深色模式生效：页面 #000000 · 卡片 #171717 · 内嵌 #101010 · 模态 #1F1F1F",
                checked = appearance.amoledPureBlack,
                enabled = true,
                onCheckedChange = controller::setAmoledPureBlack,
            )
            SettingsDivider()
            SettingSwitchRow(
                title = "液态玻璃底栏",
                subtitle = if (glassAvailable) {
                    "窄屏悬浮底栏支持拖动切换；关闭后平滑降级为不透明 Material 表面"
                } else {
                    "当前设备不支持实时着色器，已自动使用不透明 Material 表面"
                },
                checked = glassBottomActive,
                enabled = glassAvailable,
                onCheckedChange = controller::setGlassBottomBarEnabled,
            )
            SettingsDivider()
            SettingSwitchRow(
                title = "液态玻璃面板",
                subtitle = if (glassAvailable) {
                    "迷你播放条、宽屏播放栏与播放队列面板；关闭后平滑降级"
                } else {
                    "当前设备不支持实时着色器，已自动使用不透明 Material 表面"
                },
                checked = glassPanelsActive,
                enabled = glassAvailable,
                onCheckedChange = controller::setGlassPanelsEnabled,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Suppress("DEPRECATION")
@Composable
private fun ServerSettingsSection(
    state: KaoriUiState,
    controller: KaoriAppController,
) {
    val scheme = MaterialTheme.colorScheme
    var formVisible by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var authMode by remember { mutableStateOf(AuthMode.Password) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    fun resetForm() {
        editingId = null
        name = ""
        baseUrl = ""
        authMode = AuthMode.Password
        username = ""
        password = ""
        apiKey = ""
        formError = null
    }

    fun fillForm(config: ServerConfig) {
        editingId = config.id
        name = config.name
        baseUrl = config.baseUrl
        authMode = config.authMode
        username = config.username
        password = config.password
        apiKey = config.apiKey
        formError = null
    }

    val draft = ServerConfig(
        id = editingId ?: "",
        name = name,
        baseUrl = baseUrl,
        authMode = authMode,
        username = username,
        password = password,
        apiKey = apiKey,
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = "Navidrome 服务器",
            subtitle = "支持多服务器切换、用户名密码与 API Key 双认证",
            trailing = {
                AccentChip(
                    label = if (formVisible) "收起表单" else "添加服务器",
                    selected = formVisible,
                    onClick = {
                        if (formVisible) {
                            formVisible = false
                            resetForm()
                            controller.clearConnectionTest()
                        } else {
                            resetForm()
                            formVisible = true
                            controller.clearConnectionTest()
                        }
                    },
                )
            },
        )

        if (state.servers.isEmpty() && !formVisible) {
            MessageCard(
                title = "尚未添加服务器",
                body = "点击“添加服务器”，填写地址与凭据并测试连接。连接成功后主页与曲库会自动载入。",
                actionLabel = "添加服务器",
                onAction = {
                    resetForm()
                    formVisible = true
                    controller.clearConnectionTest()
                },
            )
        }

        state.servers.forEach { config ->
            ServerCard(
                config = config,
                active = config.id == state.activeServerId,
                onSwitch = { controller.selectServer(config.id) },
                onEdit = {
                    fillForm(config)
                    formVisible = true
                    controller.clearConnectionTest()
                },
                onDelete = { controller.deleteServer(config.id) },
            )
        }

        if (formVisible) {
            KaoriCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
            ) {
                Text(
                    text = if (editingId == null) "添加服务器" else "编辑服务器",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(12.dp))

                FieldLabel("名称（可选）")
                ServerTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        formError = null
                    },
                    placeholder = "家里的 Navidrome",
                )
                Spacer(Modifier.height(10.dp))

                FieldLabel("服务器地址")
                ServerTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        formError = null
                    },
                    placeholder = "http://192.168.1.10:4533",
                )
                Spacer(Modifier.height(12.dp))

                FieldLabel("认证方式")
                KaoriSegmentedControl(
                    options = AuthMode.entries.toList(),
                    selected = authMode,
                    label = { it.label },
                    onSelect = {
                        authMode = it
                        formError = null
                    },
                )
                Spacer(Modifier.height(12.dp))

                if (authMode == AuthMode.Password) {
                    FieldLabel("用户名")
                    ServerTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            formError = null
                        },
                        placeholder = "Navidrome 用户名",
                    )
                    Spacer(Modifier.height(10.dp))
                    FieldLabel("密码")
                    SecretTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            formError = null
                        },
                        placeholder = "仅保存在本机，不会写入日志",
                        resetKey = editingId,
                    )
                    if (password != password.trim()) {
                        CredentialWhitespaceHint(modifier = Modifier.padding(top = 6.dp))
                    }
                } else {
                    FieldLabel("API Key")
                    SecretTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            formError = null
                        },
                        placeholder = "nds_...",
                        resetKey = editingId,
                    )
                    if (apiKey != apiKey.trim()) {
                        CredentialWhitespaceHint(modifier = Modifier.padding(top = 6.dp))
                    }
                    Text(
                        text = "使用 Navidrome API Key（通常以 nds_ 开头），认证时仅发送 apiKey 参数。",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))
                ConnectionTestStatus(state.connectionTest)
                if (formError != null) {
                    Text(
                        text = formError ?: "",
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
                    AccentChip(
                        label = "测试连接",
                        selected = false,
                        onClick = {
                            val validation = draft.validationError()
                            if (validation != null) {
                                formError = validation
                            } else {
                                formError = null
                                controller.testConnection(draft)
                            }
                        },
                    )
                    PrimaryButton(
                        text = if (editingId == null) "保存并使用" else "保存并切换",
                        onClick = {
                            val validation = draft.validationError()
                            if (validation != null) {
                                formError = validation
                            } else {
                                formError = null
                                if (controller.saveServer(draft)) {
                                    formVisible = false
                                    resetForm()
                                    controller.clearConnectionTest()
                                } else {
                                    formError = "保存失败，请检查输入。"
                                }
                            }
                        },
                    )
                    AccentChip(
                        label = "取消",
                        selected = false,
                        onClick = {
                            formVisible = false
                            resetForm()
                            controller.clearConnectionTest()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerCard(
    config: ServerConfig,
    active: Boolean,
    onSwitch: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    KaoriCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = config.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (active) {
                        Spacer(Modifier.width(8.dp))
                        Badge(text = "当前")
                    }
                }
                Text(
                    text = config.normalizedBaseUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                val credentialLabel = when (config.authMode) {
                    AuthMode.Password -> config.username.ifBlank { "未填写用户名" }
                    AuthMode.ApiKey -> "API Key 已保存"
                }
                Text(
                    text = "${config.authMode.label} · $credentialLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!active) {
                AccentChip(label = "切换", selected = false, onClick = onSwitch)
            }
            AccentChip(label = "编辑", selected = false, onClick = onEdit)
            AccentChip(label = "删除", selected = false, onClick = onDelete)
        }
    }
}

@Composable
private fun ConnectionTestStatus(state: ConnectionTestState) {
    val scheme = MaterialTheme.colorScheme
    when (state) {
        ConnectionTestState.Idle -> Unit
        ConnectionTestState.Testing -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = scheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "正在测试连接，先探测扩展再 ping…",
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
                val extensionNames = info.extensions.joinToString(", ") { it.name }
                Text(
                    text = buildString {
                        append("协议 ${info.apiVersion} · ")
                        append(if (info.openSubsonic) "OpenSubsonic 已启用" else "标准 Subsonic")
                        append(" · ${info.extensions.size} 项扩展")
                        if (extensionNames.isNotBlank()) append("（$extensionNames）")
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
    val shape = RoundedCornerShape(18.dp)
    BasicTextField(
        value = value,
        onValueChange = { raw -> onValueChange(raw.filterNot { it == '\r' || it == '\n' }) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = visualTransformation,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
        cursorBrush = SolidColor(scheme.primary),
        decorationBox = { innerTextField ->
            val field: @Composable () -> Unit = {
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    innerTextField()
                }
            }
            val containerModifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(AppSurfaces.insetContainerColor)
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), shape)
                .padding(horizontal = 14.dp, vertical = 11.dp)
            if (trailing == null) {
                Box(modifier = containerModifier, contentAlignment = Alignment.CenterStart) {
                    field()
                }
            } else {
                Row(modifier = containerModifier, verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        field()
                    }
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

@Composable
private fun AppearancePreviewCard(
    fillHex: String,
    dynamicActive: Boolean,
    amoledActive: Boolean,
    darkTheme: Boolean,
    paletteName: String,
    onPreviewPlay: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    KaoriCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(AppAccents.fill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = KaoriIcons.Palette,
                    contentDescription = null,
                    tint = AppAccents.onFill,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = paletteName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                val modeText = buildString {
                    append(if (darkTheme) "深色" else "浅色")
                    if (amoledActive) append(" · AMOLED 纯黑")
                    if (dynamicActive) append(" · 动态取色")
                }
                Text(
                    text = "$modeText · 固定填充 $fillHex",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Badge(text = if (dynamicActive) "动态" else "固定")
        }
        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton(
                text = "主按钮",
                onClick = onPreviewPlay,
                leadingIcon = {
                    Icon(
                        imageVector = KaoriIcons.Play,
                        contentDescription = null,
                        tint = AppAccents.onFill,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppAccents.fill)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(
                    text = "选中胶囊",
                    style = MaterialTheme.typography.labelLarge,
                    color = AppAccents.onFill,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "强调文字 / 进度",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(12.dp))
            ProgressBar(progress = 0.62f, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ThemeModeSelector(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val containerShape = RoundedCornerShape(22.dp)
    val itemShape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(AppSurfaces.insetContainerColor)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ThemeMode.entries.forEach { mode ->
            val isSelected = mode == selected
            val container by animateColorAsState(
                targetValue = if (isSelected) scheme.primaryFixedDim else Color.Transparent,
                label = "ThemeModeContainer",
            )
            val content by animateColorAsState(
                targetValue = if (isSelected) scheme.onPrimaryFixed else scheme.onSurfaceVariant,
                label = "ThemeModeContent",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(itemShape)
                    .background(container, itemShape)
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onSelect(mode) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = content,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PaletteSwatch(
    palette: KaoriPalette,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val swatchShape = RoundedCornerShape(18.dp)
    val fill = palette.light.primaryFixedDim
    val onFill = palette.light.onPrimaryFixed
    val borderColor = if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.5f)

    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.48f)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(swatchShape)
                .background(fill, swatchShape)
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = borderColor,
                    shape = swatchShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = KaoriIcons.Check,
                    contentDescription = "已选择",
                    tint = onFill,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = palette.localizedName,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) scheme.primary else scheme.onSurface,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
        Text(
            text = palette.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(if (enabled) 1f else 0.55f),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = AppAccents.switchColors(),
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

private fun Color.toHexString(): String {
    fun part(value: Float): String =
        (value.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255).toString(16).uppercase().padStart(2, '0')
    return "#" + part(red) + part(green) + part(blue)
}
