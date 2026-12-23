package com.kaori.shared.theme

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SwitchColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

data class FabColors(
    val containerColor: Color,
    val contentColor: Color,
)

data class ChipColors(
    val selectedContainerColor: Color,
    val selectedContentColor: Color,
    val containerColor: Color,
    val contentColor: Color,
)

/**
 * 强调色按承载方式分两类：
 * - 固定填充面 fill = primaryFixedDim / onFill = onPrimaryFixed：主按钮、选中胶囊、滑条已选段、
 *   深色模式的 Switch / Checkbox / FAB。深浅模式同色，设置页色块所见即所得。
 * - 模式相关强调色 accent = primary：链接、强调文字/图标、进度条、液态玻璃底栏选中项，
 *   以及浅色模式的 Switch / Checkbox。随模式变深或变浅以保证阅读对比度。
 */
object AppAccents {
    val fill: Color
        @Composable get() = MaterialTheme.colorScheme.primaryFixedDim

    val onFill: Color
        @Composable get() = MaterialTheme.colorScheme.onPrimaryFixed

    val accent: Color
        @Composable get() = MaterialTheme.colorScheme.primary

    val onAccent: Color
        @Composable get() = MaterialTheme.colorScheme.onPrimary

    fun inactiveTrackColor(scheme: ColorScheme): Color =
        if (scheme.usesDarkSurfaces() && !scheme.usesPureBlackSurfaces()) {
            scheme.surfaceContainerHigh
        } else {
            scheme.surfaceContainerHighest
        }

    fun filledButtonColors(scheme: ColorScheme): ButtonColors = ButtonColors(
        containerColor = scheme.primaryFixedDim,
        contentColor = scheme.onPrimaryFixed,
        disabledContainerColor = scheme.primaryFixedDim.copy(alpha = 0.38f).compositeOver(scheme.surface),
        disabledContentColor = scheme.onPrimaryFixed.copy(alpha = 0.38f),
    )

    @Composable
    fun filledButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = fill,
        contentColor = onFill,
        disabledContainerColor = fill.copy(alpha = 0.38f).compositeOver(MaterialTheme.colorScheme.surface),
        disabledContentColor = onFill.copy(alpha = 0.38f),
    )

    fun chipColors(scheme: ColorScheme): ChipColors {
        val dark = scheme.usesDarkSurfaces()
        val glassAccent = scheme.primary
        return ChipColors(
            selectedContainerColor = scheme.primaryFixedDim,
            selectedContentColor = scheme.onPrimaryFixed,
            containerColor = AppSurfaces.insetContainerColor(scheme),
            contentColor = if (dark) scheme.onSurfaceVariant else glassAccent,
        )
    }

    @Composable
    fun chipColors(): ChipColors = chipColors(MaterialTheme.colorScheme)

    fun switchColors(scheme: ColorScheme): SwitchColors {
        val dark = scheme.usesDarkSurfaces()
        val pureBlack = scheme.usesPureBlackSurfaces()
        val inactiveTrack = inactiveTrackColor(scheme)
        val checkedTrack = if (dark) scheme.primaryFixedDim else scheme.primary
        val checkedThumb = if (dark) scheme.onPrimaryFixed else scheme.onPrimary
        val checkedContent = if (dark) scheme.onPrimaryFixed else scheme.onPrimary
        val uncheckedThumb = scheme.outline
        val uncheckedContent = scheme.surfaceContainerHighest
        val disabled = 0.38f

        fun disabledColor(color: Color): Color = color.copy(alpha = disabled).compositeOver(scheme.surface)

        return SwitchColors(
            checkedThumbColor = checkedThumb,
            checkedTrackColor = checkedTrack,
            checkedBorderColor = Color.Transparent,
            checkedIconColor = checkedContent,
            uncheckedThumbColor = uncheckedThumb,
            uncheckedTrackColor = inactiveTrack,
            uncheckedBorderColor = if (pureBlack) scheme.outline else Color.Transparent,
            uncheckedIconColor = uncheckedContent,
            disabledCheckedThumbColor = disabledColor(checkedThumb),
            disabledCheckedTrackColor = disabledColor(checkedTrack),
            disabledCheckedBorderColor = Color.Transparent,
            disabledCheckedIconColor = disabledColor(checkedContent),
            disabledUncheckedThumbColor = disabledColor(uncheckedThumb),
            disabledUncheckedTrackColor = disabledColor(inactiveTrack),
            disabledUncheckedBorderColor = Color.Transparent,
            disabledUncheckedIconColor = disabledColor(uncheckedContent),
        )
    }

    @Composable
    fun switchColors(): SwitchColors = switchColors(MaterialTheme.colorScheme)

    fun checkboxColors(scheme: ColorScheme): CheckboxColors {
        val dark = scheme.usesDarkSurfaces()
        val checked = if (dark) scheme.primaryFixedDim else scheme.primary
        val checkmark = if (dark) scheme.onPrimaryFixed else scheme.onPrimary
        val disabled = 0.38f

        fun disabledColor(color: Color): Color = color.copy(alpha = disabled).compositeOver(scheme.surface)

        return CheckboxColors(
            checkedCheckmarkColor = checkmark,
            uncheckedCheckmarkColor = Color.Transparent,
            checkedBoxColor = checked,
            uncheckedBoxColor = Color.Transparent,
            disabledCheckedBoxColor = disabledColor(checked),
            disabledUncheckedBoxColor = Color.Transparent,
            disabledIndeterminateBoxColor = disabledColor(checked),
            checkedBorderColor = checked,
            uncheckedBorderColor = scheme.outline,
            disabledBorderColor = disabledColor(checked),
            disabledUncheckedBorderColor = disabledColor(scheme.outline),
            disabledIndeterminateBorderColor = disabledColor(checked),
            disabledCheckmarkColor = disabledColor(checkmark),
        )
    }

    @Composable
    fun checkboxColors(): CheckboxColors = checkboxColors(MaterialTheme.colorScheme)

    fun sliderColors(scheme: ColorScheme): SliderColors {
        val dark = scheme.usesDarkSurfaces()
        val fill = scheme.primaryFixedDim
        val onFill = scheme.onPrimaryFixed
        val inactiveTrack = inactiveTrackColor(scheme)
        val disabled = 0.38f

        fun disabledColor(color: Color): Color = color.copy(alpha = disabled).compositeOver(scheme.surface)

        return SliderColors(
            thumbColor = if (dark) fill else onFill,
            activeTrackColor = fill,
            activeTickColor = onFill,
            inactiveTrackColor = inactiveTrack,
            inactiveTickColor = scheme.onSurfaceVariant,
            disabledThumbColor = disabledColor(if (dark) fill else onFill),
            disabledActiveTrackColor = disabledColor(fill),
            disabledActiveTickColor = disabledColor(onFill),
            disabledInactiveTrackColor = disabledColor(inactiveTrack),
            disabledInactiveTickColor = disabledColor(scheme.onSurfaceVariant),
        )
    }

    @Composable
    fun sliderColors(): SliderColors = sliderColors(MaterialTheme.colorScheme)

    fun fabColors(scheme: ColorScheme): FabColors {
        val dark = scheme.usesDarkSurfaces()
        return if (dark) {
            FabColors(containerColor = scheme.primaryFixedDim, contentColor = scheme.onPrimaryFixed)
        } else {
            FabColors(containerColor = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer)
        }
    }

    @Composable
    fun fabColors(): FabColors = fabColors(MaterialTheme.colorScheme)
}
