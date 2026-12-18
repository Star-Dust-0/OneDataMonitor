package com.drnoob.datamonitor.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppDataLimitCalculatorTest {

    @Test
    public void convertsMegabytesToBytes() {
        assertEquals(1048576d, AppDataLimitCalculator.toBytes("1", false), 0d);
        assertEquals(1572864d, AppDataLimitCalculator.toBytes("1.5", false), 0d);
    }

    @Test
    public void convertsGigabytesToBytes() {
        assertEquals(1073741824d, AppDataLimitCalculator.toBytes("1", true), 0d);
        assertEquals(1610612736d, AppDataLimitCalculator.toBytes("1.5", true), 0d);
    }

    @Test
    public void acceptsLocaleDecimalSeparators() {
        assertEquals(1572864d, AppDataLimitCalculator.toBytes("1,5", false), 0d);
        assertEquals(1572864d, AppDataLimitCalculator.toBytes("1٫5", false), 0d);
    }

    @Test(expected = NumberFormatException.class)
    public void rejectsNonFiniteLimits() {
        AppDataLimitCalculator.toBytes("NaN", false);
    }

    @Test
    public void thresholdComparisonUsesUnroundedBytes() {
        double oneAndHalfMb = AppDataLimitCalculator.toBytes("1.5", false);

        assertFalse(AppDataLimitCalculator.isLimitReached(1572863L, oneAndHalfMb));
        assertTrue(AppDataLimitCalculator.isLimitReached(1572864L, oneAndHalfMb));
        assertTrue(AppDataLimitCalculator.isLimitReached(1572865L, oneAndHalfMb));
    }
}
