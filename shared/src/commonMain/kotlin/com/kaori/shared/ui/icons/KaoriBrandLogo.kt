package com.kaori.shared.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private const val KAORI_BRAND_VIEWPORT = 64f

private const val KAORI_NOTE_WING_PATH =
    "M45.28,18.89 C46.78,19.11 48.33,18.77 49.79,18.38 C50.01,18.34 50.22,18.41 50.42,18.51 " +
        "C51.15,19.43 49.88,20.41 49.45,21.21 C48.83,21.99 48.13,22.73 47.30,23.27 " +
        "C46.75,23.75 46.09,24.04 45.43,24.34 C44.58,24.62 43.71,24.97 42.80,24.95 " +
        "C38.95,25.57 34.69,22.29 31.26,25.20 C30.64,25.70 30.23,26.40 29.95,27.13 " +
        "C29.18,35.25 30.25,43.56 29.39,51.68 C28.19,55.18 24.82,57.48 21.37,58.41 " +
        "C19.75,58.81 18.07,59.21 16.40,58.87 C14.55,58.52 12.67,57.84 11.33,56.44 " +
        "C9.83,54.81 9.43,52.35 10.23,50.30 C11.33,47.43 13.96,45.48 16.70,44.30 " +
        "C19.67,43.19 23.06,43.02 26.00,44.30 C26.08,37.03 26.04,29.78 26.03,22.50 " +
        "C26.16,21.23 26.31,19.96 26.75,18.75 C27.19,17.52 27.83,16.36 28.65,15.34 " +
        "C33.53,9.47 41.92,10.94 48.21,7.79 C49.13,7.38 50.01,6.89 50.86,6.36 " +
        "C51.78,5.92 52.70,4.38 53.79,5.28 C54.29,5.74 54.11,6.49 54.16,7.10 " +
        "C54.36,11.70 51.45,16.11 47.33,18.04 C46.66,18.35 45.97,18.65 45.28,18.89 Z"

private const val KAORI_SAKURA_PETAL_PATH =
    "M43.31,26.67 C40.59,30.18 34.81,30.63 31.65,27.44 C31.83,26.97 32.20,26.58 32.61,26.28 " +
        "C33.03,25.96 33.54,25.83 34.04,25.72 C36.74,25.40 39.27,26.88 41.97,26.72 " +
        "C42.41,26.72 42.88,26.59 43.31,26.67 Z"

val KaoriLogoBlue: Color = Color(0xFF274079)
val KaoriLogoSakuraPink: Color = Color(0xFFF2B6CE)

/**
 * Kaori 品牌标识：深蓝八分音符 × 蜂鸟羽翼 × 樱花花瓣点缀（64×64 归一化矢量路径）。
 */
@Composable
fun KaoriBrandLogo(
    modifier: Modifier = Modifier,
    primaryColor: Color = KaoriLogoBlue,
    petalColor: Color = KaoriLogoSakuraPink,
    contentDescription: String? = "Kaori",
) {
    val noteWingPath = remember { PathParser().parsePathString(KAORI_NOTE_WING_PATH).toPath() }
    val sakuraPetalPath = remember { PathParser().parsePathString(KAORI_SAKURA_PETAL_PATH).toPath() }
    val semanticsModifier = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }

    Canvas(modifier = semanticsModifier) {
        val uniformScale = minOf(size.width, size.height) / KAORI_BRAND_VIEWPORT
        val offsetX = (size.width - KAORI_BRAND_VIEWPORT * uniformScale) / 2f
        val offsetY = (size.height - KAORI_BRAND_VIEWPORT * uniformScale) / 2f
        translate(left = offsetX, top = offsetY) {
            scale(scaleX = uniformScale, scaleY = uniformScale, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(path = noteWingPath, color = primaryColor)
                drawPath(path = sakuraPetalPath, color = petalColor)
            }
        }
    }
}
