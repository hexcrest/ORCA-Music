package com.orca.music.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrcaSemanticLayoutTest {
    @Test
    fun clearanceAccountsForActualInsetAndEachVisibleBar() {
        assertEquals(24.dp, OrcaLayout.chromeClearance(0.dp, tabs = false, player = false))
        assertEquals(108.dp, OrcaLayout.chromeClearance(20.dp, tabs = true, player = false))
        assertEquals(112.dp, OrcaLayout.chromeClearance(20.dp, tabs = false, player = true))
        assertEquals(176.dp, OrcaLayout.chromeClearance(20.dp, tabs = true, player = true))
        assertEquals(114.dp, OrcaLayout.chromeClearance(20.dp, tabs = true, player = true, classic = true))
        assertEquals(110.dp, OrcaLayout.chromeClearance(20.dp, tabs = true, player = true, compact = true))
        assertEquals(112.dp, OrcaLayout.chromeClearance(20.dp, tabs = false, player = true, compact = true))
        assertEquals(48.dp, OrcaLayout.touch)
    }

    @Test
    fun dockHandoffUsesSameInterpolatedSlotOnExitAndReturn() {
        assertEquals(124.dp, OrcaLayout.stackedDockHeight(1f, 0f))
        assertEquals(92.dp, OrcaLayout.stackedDockHeight(0.5f, 0f))
        assertEquals(60.dp, OrcaLayout.stackedDockHeight(0f, 0f))
        assertEquals(58.dp, OrcaLayout.stackedDockHeight(1f, 1f))
        assertEquals(60.dp, OrcaLayout.stackedDockHeight(-0.2f, 0f))
        assertTrue(OrcaLayout.stackedDockHeight(1.2f, 0f) < 127.dp)
    }

    @Test
    fun textAndAccentHaveAccessibleContrastOnBothSchemes() {
        fun ratio(a: Color, b: Color): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
        }
        listOf(OrcaLightPalette, OrcaDarkPalette).forEach { palette ->
            listOf(palette.bgCanvas, palette.bgSurface, palette.bgSurfaceElevated).forEach { surface ->
                listOf(palette.textPrimary, palette.textSecondary, palette.textTertiary).forEach { text ->
                    assertTrue("Contrast on $surface for $text", ratio(text, surface) >= 4.5f)
                }
            }
            assertTrue(ratio(palette.onAccent, palette.accentPrimary) >= 4.5f)
        }
    }
}
