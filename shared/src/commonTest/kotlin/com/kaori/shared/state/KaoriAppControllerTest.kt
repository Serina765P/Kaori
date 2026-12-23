package com.kaori.shared.state

import com.kaori.shared.theme.ThemeMode
import com.kaori.shared.theme.generated.KaoriPaletteId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

        val appearance = controller.state.value.appearance
        assertEquals(ThemeMode.Dark, appearance.themeMode)
        assertEquals(KaoriPaletteId.Sakura, appearance.paletteId)
        assertTrue(appearance.dynamicColorEnabled)
        assertTrue(appearance.amoledPureBlack)
        assertFalse(appearance.glassBottomBarEnabled)
        assertFalse(appearance.glassPanelsEnabled)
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
        assertEquals("Low Tide", controller.state.value.currentTrack.title)
        assertTrue(controller.state.value.isPlaying)

        controller.nextTrack()
        assertEquals("Paper Moon", controller.state.value.currentTrack.title)
        controller.previousTrack()
        controller.previousTrack()
        assertEquals("Glass Garden", controller.state.value.currentTrack.title)

        controller.toggleQueue()
        assertTrue(controller.state.value.queueOpen)
        controller.closeQueue()
        assertFalse(controller.state.value.queueOpen)
    }
}
