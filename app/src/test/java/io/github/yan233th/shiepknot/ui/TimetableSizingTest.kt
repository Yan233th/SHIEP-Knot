package io.github.yan233th.shiepknot.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableSizingTest {
    @Test fun fitsDaytimeOnShortScreensAndShowsMoreOnTallScreens() {
        fun visible(width: Int, height: Int, viewport: Int): Double {
            val grid = timetableHeightPx(height.toFloat() / width, viewport, 13, minOf(width, height))
            return viewport * 13.0 / grid
        }
        val shortScreen = visible(1080, 1920, 1392)
        assertTrue(shortScreen >= 9.5)
        assertTrue(visible(720, 1280, 850) >= 9.5)
        assertEquals(9.5, shortScreen, 0.01)
        assertEquals(11.08, visible(1080, 2160, 1632), 0.01)
        assertEquals(12.5, visible(1440, 3168, 2464), 0.01)
    }

    @Test fun compactWindowRowsScaleWithWindowDimensions() {
        assertEquals(13 * 110, timetableHeightPx(1f, 500, 13, 1100))
        assertEquals(13 * 220, timetableHeightPx(1f, 1000, 13, 2200))
    }
}
