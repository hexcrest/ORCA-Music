package com.orca.music.core.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LightModalContrastTest {
    private fun contrast(a: Color, b: Color): Float =
        (maxOf(a.luminance(), b.luminance()) + .05f) / (minOf(a.luminance(), b.luminance()) + .05f)

    @Test fun headingBodyPlaceholderAndControlsHaveReadableContrast() {
        val palette = LightModalStyle
        assertTrue(contrast(palette.title, palette.surface) >= 4.5f)
        assertTrue(contrast(palette.supporting, palette.surface) >= 4.5f)
        assertTrue(contrast(palette.quiet, palette.field) >= 4.5f)
        assertTrue(contrast(palette.quiet, palette.disabled) >= 4.5f)
        assertTrue(contrast(palette.onSelected, palette.selected) >= 4.5f)
        assertTrue(contrast(palette.onSelected, palette.destructive) >= 4.5f)
        assertTrue(contrast(palette.fieldBorder, palette.field) >= 3f)
    }

    @Test fun ordinaryLightWindowsUsePaleSurfaceWhileDarkKeepsItsExistingGlass() {
        val light = resolveORCAPopupColors(true, null, false, false)
        assertEquals(LightModalStyle.surface, light.panel)
        assertTrue(contrast(light.primary, light.panel!!) >= 4.5f)
        val dark = resolveORCAPopupColors(false, null, false, false)
        assertNull(dark.panel)
        assertEquals(Color.White, dark.primary)
    }

    @Test fun explicitSettingsAndArtworkContextsKeepTheirOwnPairing() {
        for (selector in listOf("Theme", "Output Precision", "AutoMix Performance")) {
            val pale = Color(0xFFF9F9FA)
            val mode = resolveORCAPopupColors(true, pale, false, false)
            assertEquals(selector, pale, mode.panel)
            assertTrue(selector, contrast(mode.primary, pale) >= 4.5f)
        }
        val artDark = Color(0xFF16161E)
        val art = resolveORCAPopupColors(true, artDark, false, true)
        assertEquals(artDark, art.panel)
        assertEquals(Color.White, art.primary)
        assertNull(resolveORCAPopupColors(true, null, false, true).panel)
    }

    @Test fun explicitPaleSurfaceUsesDarkTextEvenInDarkAppMode() {
        val pale = Color(0xFFECECF0)
        val color = resolveORCAPopupColors(false, pale, false, false)
        assertEquals(pale, color.panel)
        assertTrue(contrast(color.primary, pale) >= 4.5f)
    }
}
