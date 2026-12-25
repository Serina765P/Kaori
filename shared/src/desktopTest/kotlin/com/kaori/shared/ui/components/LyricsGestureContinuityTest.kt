package com.kaori.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.kaori.shared.core.lyrics.LyricsSourceKind
import com.kaori.shared.core.lyrics.RichLyricLine
import com.kaori.shared.core.lyrics.RichLyrics
import com.kaori.shared.core.settings.LyricsAlignment
import com.kaori.shared.core.settings.LyricsFontScale
import com.kaori.shared.theme.AppearanceSettings
import com.kaori.shared.theme.AppSurfaces
import com.kaori.shared.theme.NaviGlassTheme
import com.kaori.shared.theme.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class LyricsGestureContinuityTest {
    private val lyrics = RichLyrics(
        source = LyricsSourceKind.Server,
        synced = true,
        lines = List(20) { index ->
            RichLyricLine(
                startMillis = index * 3000L,
                endMillis = (index + 1) * 3000L,
                text = List(6) { "Line " + (index + 1) }.joinToString(" "),
                translation = List(3) { "Translation " + (index + 1) }.joinToString(" "),
            )
        },
    )

    @Test
    fun touchHandoffDuringFollowPreservesVisualContinuity() = runTest {
        for (startFrame in listOf(1, 3)) {
            verifyHandoff(startFrame, 1f)
        }
    }

    @Test
    fun touchHandoffWithDisabledMotionHasNoResidualDisplacement() = runTest {
        verifyHandoff(1, 0f)
        verifyHandoff(3, 0f)
    }

    private fun TestScope.verifyHandoff(startFrame: Int, durationScale: Float) {
        val positions = List(2) { mutableLongStateOf(9000L) }
        val scenes = positions.map { createScene(it, durationScale) }
        try {
            advanceFrames(scenes, 90)
            positions.forEach { it.longValue = 12000L }
            advanceFrames(scenes, startFrame)
            val centers = scenes.map { mutableListOf(lineCenter(it)) }
            val scrollBefore = scenes.map(::scrollPosition)
            val dragged = scenes[1]
            dragged.sendPointerEvent(
                PointerEventType.Press,
                Offset(210f, 500f),
                type = PointerType.Touch,
                timeMillis = testScheduler.currentTime,
            )
            var pointerY = 500f
            repeat(9) { step ->
                pointerY -= if (step < 3) 8f else 2f
                dragged.sendPointerEvent(
                    PointerEventType.Move,
                    Offset(210f, pointerY),
                    type = PointerType.Touch,
                    timeMillis = testScheduler.currentTime,
                )
                advanceFrames(scenes, 1)
                scenes.forEachIndexed { index, scene -> centers[index] += lineCenter(scene) }
            }
            val scrollAfter = scenes.map(::scrollPosition)
            assertTrue(scrollAfter[1] > scrollBefore[1] + 8f)
            assertTrue(abs(scrollAfter[0] - scrollBefore[0]) < 1f)
            val controlSteps = centers[0].zipWithNext { before, after -> after - before }
            val draggedSteps = centers[1].zipWithNext { before, after -> after - before }
            assertTrue(draggedSteps.zip(controlSteps).all { (drag, control) -> abs(drag - control) < 45f })
            dragged.sendPointerEvent(
                PointerEventType.Release,
                Offset(210f, pointerY),
                type = PointerType.Touch,
                timeMillis = testScheduler.currentTime,
            )
        } finally {
            scenes.forEach { it.close() }
        }
    }

    private fun TestScope.createScene(position: MutableLongState, durationScale: Float): ImageComposeScene {
        val scale = object : MotionDurationScale {
            override val scaleFactor: Float = durationScale
        }
        return ImageComposeScene(420, 700, Density(1f), coroutineContext = coroutineContext + scale) {
            NaviGlassTheme(AppearanceSettings(themeMode = ThemeMode.Light)) {
                DynamicLyricsView(
                    richLyrics = lyrics,
                    loading = false,
                    isPlaying = false,
                    positionMillisProvider = { position.longValue },
                    onSeekTo = {},
                    japaneseFuriganaEnabled = false,
                    repeatJapaneseFurigana = true,
                    showTranslation = true,
                    fontScale = LyricsFontScale.Large,
                    alignment = LyricsAlignment.Start,
                    manualOffsetMillis = 0L,
                    modifier = Modifier.fillMaxSize().background(AppSurfaces.pageContainerColor),
                )
            }
        }
    }

    private fun TestScope.advanceFrames(scenes: List<ImageComposeScene>, count: Int) {
        repeat(count) {
            testScheduler.advanceTimeBy(16L)
            testScheduler.runCurrent()
            scenes.forEach { it.render(testScheduler.currentTime * 1_000_000L).close() }
        }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun descendants(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::descendants)
        return scene.semanticsOwners.flatMap { descendants(it.unmergedRootSemanticsNode) }
    }

    private fun lineCenter(scene: ImageComposeScene): Float = nodes(scene).first { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == lyrics.lines[4].text } == true
    }.boundsInRoot.center.y

    private fun scrollPosition(scene: ImageComposeScene): Float = nodes(scene).firstNotNullOf { node ->
        node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()
    }
}
