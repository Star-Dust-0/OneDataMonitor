package com.drnoob.datamonitor.utils;

/** Pure byte-limit calculations shared by app-data monitoring and unit tests. */
final class AppDataLimitCalculator {

    private AppDataLimitCalculator() {
    }

    static double toBytes(String configuredLimit, boolean limitInGb) {
        double limit = Double.parseDouble(configuredLimit);
        return limit * 1048576d * (limitInGb ? 1024d : 1d);
    }

    static boolean isLimitReached(long usedBytes, String configuredLimit, boolean limitInGb) {
        return usedBytes >= toBytes(configuredLimit, limitInGb);
    }
}
