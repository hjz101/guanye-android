package com.novelreader.app.feature.settings

import com.novelreader.app.core.theme.AppAppearanceMode
import com.novelreader.app.core.theme.AppSkinKind
import com.novelreader.app.core.theme.ImportedFont
import com.novelreader.app.core.theme.ThemePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeStudioStateTest {

    @Test
    fun defaultsToThreeBuiltInPacksAndPureGlass() {
        val holder = ThemeStudioStateHolder()
        val state = holder.uiState.value
        assertEquals(3, state.builtInPacks.size)
        assertEquals(ThemePack.builtInId(AppSkinKind.PURE_GLASS), state.activePackId)
        assertEquals(AppAppearanceMode.SYSTEM, state.appearanceMode)
    }

    @Test
    fun switchesBuiltInPacksAndAppearancePalette() {
        val holder = ThemeStudioStateHolder()
        val midnightId = ThemePack.builtInId(AppSkinKind.MIDNIGHT_PRISM)
        holder.selectPack(midnightId)
        assertEquals(midnightId, holder.uiState.value.activePack.id)

        holder.selectAppearanceMode(AppAppearanceMode.DARK)
        assertTrue(holder.uiState.value.resolvePalette(systemIsDark = false).isDarkAppearance)

        holder.selectAppearanceMode(AppAppearanceMode.LIGHT)
        assertFalse(holder.uiState.value.resolvePalette(systemIsDark = true).isDarkAppearance)
    }

    @Test
    fun importsCustomThemePackAndFontsCleanly() {
        val holder = ThemeStudioStateHolder()
        val customPack = ThemePack(id = "custom.bamboo", name = "竹影清风")
        holder.addImportedPack(customPack, activate = true)

        assertEquals("custom.bamboo", holder.uiState.value.activePackId)
        assertEquals(1, holder.uiState.value.customPacks.size)

        val font = ImportedFont(
            id = "font-1",
            displayName = "霞鹜文楷",
            postScriptName = "LXGWWenKai",
            filename = "lxgw.ttf",
            fileSizeBytes = 1024L
        )
        holder.addImportedFont(font)
        assertEquals(1, holder.uiState.value.importedFonts.size)

        holder.removeImportedFont("font-1")
        assertTrue(holder.uiState.value.importedFonts.isEmpty())
    }

    @Test
    fun togglesLiveBridgePreviewLifecycle() {
        val holder = ThemeStudioStateHolder()
        assertFalse(holder.uiState.value.liveBridgeRunning)

        holder.toggleLiveBridge(preferredPort = 8765)
        assertTrue(holder.uiState.value.liveBridgeRunning)
        assertNotNull(holder.uiState.value.liveBridgeUrl)
        assertNotNull(holder.uiState.value.liveBridgeToken)

        holder.toggleLiveBridge()
        assertFalse(holder.uiState.value.liveBridgeRunning)
        assertNull(holder.uiState.value.liveBridgeUrl)
    }
}
