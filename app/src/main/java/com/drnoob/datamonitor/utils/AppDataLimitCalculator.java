package com.drnoob.datamonitor.utils;

/** Pure byte-limit calculations shared by app-data monitoring and unit tests. */
final class AppDataLimitCalculator {

    private AppDataLimitCalculator() {
    }

    static double toBytes(String configuredLimit, boolean limitInGb) {
        if (configuredLimit == null) {
            throw new NumberFormatException("App data limit is missing");
        }

        // Decimal keyboards use a locale-specific separator in some Android locales.
        String normalized = configuredLimit.trim()
                .replace(',', '.')
                .replace('٫', '.');
        double limit = Double.parseDouble(normalized);
        if (!Double.isFinite(limit) || limit < 0d) {
            throw new NumberFormatException("App data limit must be a finite non-negative number");
        }
        return limit * 1048576d * (limitInGb ? 1024d : 1d);
    }

    static boolean isLimitReached(long usedBytes, double limitBytes) {
        return usedBytes >= limitBytes;
    }
}
