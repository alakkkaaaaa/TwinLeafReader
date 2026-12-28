package com.localreader.twinleaf.stats

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingChartMathTest {
    @Test fun barFractionIsRelativeWithNonZeroFloor() {
        assertEquals(0f, ReadingStatsMath.barFraction(0, 100), 0f)
        assertEquals(.5f, ReadingStatsMath.barFraction(50, 100), .0001f)
        assertEquals(.04f, ReadingStatsMath.barFraction(1, 1000), .0001f)
        assertEquals(0f, ReadingStatsMath.barFraction(10, 0), 0f)
    }

    @Test fun heatLevelUsesQuarterBands() {
        assertEquals(0, ReadingStatsMath.heatLevel(0, 100))
        assertEquals(1, ReadingStatsMath.heatLevel(25, 100))
        assertEquals(2, ReadingStatsMath.heatLevel(50, 100))
        assertEquals(3, ReadingStatsMath.heatLevel(75, 100))
        assertEquals(4, ReadingStatsMath.heatLevel(76, 100))
        assertEquals(4, ReadingStatsMath.heatLevel(100, 100))
        assertEquals(0, ReadingStatsMath.heatLevel(10, 0))
    }
}
