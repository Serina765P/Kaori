package com.kaori.shared.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.usesDarkSurfaces
import com.kaori.shared.ui.platform.ConfigureAppDialogWindow

/** 全应用模态容器的视觉默认值，保证普通深色与纯黑模式都能与底层内容拉开层次。 */
object AppDialogDefaults {
    val containerColor: Color
        @Composable
        get() = AppSurfaces.modalContainerColor

    val outlineColor: Color
        @Composable
        get() = AppSurfaces.surfaceBorderColor

    /** 深色底与模态底只差三档明度，遮罩要压得比 Material 默认的 32% 更深才能把二者拉开。 */
    val scrimAlpha: Float
        @Composable
        get() = if (MaterialTheme.colorScheme.usesDarkSurfaces()) 0.48f else 0.32f
}

/** Material [AlertDialog] 的应用级入口，统一标题字重，并在深色模式提升模态层级。 */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val shape = AlertDialogDefaults.shape
    val scrimAlpha = AppDialogDefaults.scrimAlpha
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            ConfigureAppDialogWindow(scrimAlpha = scrimAlpha)
            confirmButton()
        },
        modifier = modifier.appDialogBorder(shape),
        dismissButton = dismissButton,
        icon = icon,
        title = title?.let { titleContent ->
            {
                ProvideTextStyle(LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)) {
                    titleContent()
                }
            }
        },
        text = text,
        shape = shape,
        containerColor = AppDialogDefaults.containerColor,
        properties = properties,
    )
}

/** 日期选择器与普通对话框共用同一套模态表面、边缘和背景遮罩。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = DatePickerDefaults.shape
    val scrimAlpha = AppDialogDefaults.scrimAlpha
    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            ConfigureAppDialogWindow(scrimAlpha = scrimAlpha)
            confirmButton()
        },
        modifier = modifier.appDialogBorder(shape),
        dismissButton = dismissButton,
        shape = shape,
        colors = DatePickerDefaults.colors(containerColor = AppDialogDefaults.containerColor),
        properties = properties,
        content = content,
    )
}

/** 自定义对话框与浮层面板容器使用此修饰符，标准对话框已由 [AppAlertDialog] 自动应用。 */
@Composable
fun Modifier.appDialogBorder(shape: Shape): Modifier {
    val outlineColor = AppDialogDefaults.outlineColor
    return if (outlineColor == Color.Transparent) {
        this
    } else {
        border(BorderStroke(1.dp, outlineColor), shape)
    }
}
