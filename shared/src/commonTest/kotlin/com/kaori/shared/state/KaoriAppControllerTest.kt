package com.kaori.shared.state

import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPaletteId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KaoriAppControllerTest {
    @Test
    fun appearanceChangesAreEmittedThroughStateFlow() {
        val controller = KaoriAppController()
        assertEquals(ThemeMode.System, controller.state.value.appearance.themeMode)

        controller.setThemeMode(ThemeMode.Dark)
        controller.selectPalette(KaoriPaletteId.Sakura)
        controller.setDynamicColorEnabled(true)
        controller.setAmoledPureBlack(true)
        controller.setGlassBottomBarEnabled(false)
        controller.setGlassPanelsEnabled(false)
        controller.setGlassBottomBarWidthFraction(0.65f)

        val appearance = controller.state.value.appearance
        assertEquals(ThemeMode.Dark, appearance.themeMode)
        assertEquals(KaoriPaletteId.Sakura, appearance.paletteId)
        assertTrue(appearance.dynamicColorEnabled)
        assertTrue(appearance.amoledPureBlack)
        assertFalse(appearance.glassBottomBarEnabled)
        assertFalse(appearance.glassPanelsEnabled)
        assertEquals(0.65f, appearance.effectiveGlassBottomBarWidthFraction)

        controller.setGlassBottomBarWidthFraction(2f)
        assertEquals(1f, controller.state.value.appearance.effectiveGlassBottomBarWidthFraction)
        controller.setGlassBottomBarWidthFraction(0f)
        assertEquals(0.6f, controller.state.value.appearance.effectiveGlassBottomBarWidthFraction)
        controller.close()
    }

    @Test
    fun sleepTimerSetsRemainingSecondsAndClearsWhenDisabled() {
        val controller = KaoriAppController(
            initialState = KaoriUiState(queue = emptyList(), currentTrackIndex = -1),
        )
        try {
            assertNull(controller.state.value.sleepTimerRemainingSeconds)
            controller.setSleepTimer(30)
            assertEquals(1_800, controller.state.value.sleepTimerRemainingSeconds)
            controller.setSleepTimer(null)
            assertNull(controller.state.value.sleepTimerRemainingSeconds)
            controller.setSleepTimer(15)
            assertEquals(900, controller.state.value.sleepTimerRemainingSeconds)
            controller.setSleepTimer(0)
            assertNull(controller.state.value.sleepTimerRemainingSeconds)
        } finally {
            controller.close()
        }
    }

    @Test
    fun searchAndLibraryFiltersAreDerivedFromState() {
        val controller = KaoriAppController()
        assertTrue(controller.state.value.searchResults.isEmpty())

        controller.setSearchQuery("tide")
        assertEquals(listOf("Low Tide"), controller.state.value.searchResults.map { it.title })

        controller.setSearchQuery("jazz")
        assertTrue(controller.state.value.searchResults.isEmpty())

        controller.setLibraryFilter("Indie")
        assertTrue(controller.state.value.libraryTracks.isNotEmpty())
        assertTrue(controller.state.value.libraryTracks.all { it.genre == "Indie" })
    }

    @Test
    fun playbackQueueAndNavigationActionsUpdateState() {
        val controller = KaoriAppController()
        assertEquals(KaoriTab.Home, controller.state.value.selectedTab)

        controller.selectTab(KaoriTab.Library)
        assertEquals(KaoriTab.Library, controller.state.value.selectedTab)

        controller.playTrack(2)
        assertEquals("Low Tide", controller.state.value.currentTrack?.title)
        assertTrue(controller.state.value.isPlaying)

        controller.nextTrack()
        assertEquals("Paper Moon", controller.state.value.currentTrack?.title)
        controller.previousTrack()
        controller.previousTrack()
        assertEquals("Glass Garden", controller.state.value.currentTrack?.title)

        controller.toggleQueue()
        assertTrue(controller.state.value.queueOpen)
        controller.closeQueue()
        assertFalse(controller.state.value.queueOpen)
    }

    @Test
    fun emptyQueueNavigationAndPlaybackAreNoOps() {
        val controller = KaoriAppController(
            initialState = KaoriUiState(queue = emptyList(), currentTrackIndex = -1),
        )
        assertFalse(controller.state.value.isPlaying)

        controller.togglePlayback()
        assertFalse(controller.state.value.isPlaying)

        controller.toggleQueue()
        assertFalse(controller.state.value.queueOpen)

        controller.playTrack(0)
        controller.selectTrack(2)
        controller.nextTrack()
        controller.previousTrack()

        val state = controller.state.value
        assertEquals(-1, state.currentTrackIndex)
        assertNull(state.currentTrack)
        assertFalse(state.isPlaying)
        assertFalse(state.queueOpen)
        controller.close()
    }
}
