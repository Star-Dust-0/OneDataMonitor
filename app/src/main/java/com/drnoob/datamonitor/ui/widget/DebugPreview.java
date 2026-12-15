/*
 * DEBUG-only previews, for screenshots of sheets that normally need a real run:
 *   adb shell am start -n com.onedatamonitor.app/com.drnoob.datamonitor.ui.activities.MainActivity \
 *       --es oneui_preview download_server
 * Everything here is behind BuildConfig.DEBUG, so a release build ignores the extra.
 */
package com.drnoob.datamonitor.ui.widget;

import android.app.Activity;
import android.content.Context;

import com.drnoob.datamonitor.BuildConfig;
import com.drnoob.datamonitor.adapters.data.DiagnosticsHistoryModel;
import com.drnoob.datamonitor.core.Values;
import com.drnoob.datamonitor.utils.SharedPreferences;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class DebugPreview {

    public static final String EXTRA = "oneui_preview";

    public static final String DOWNLOAD_SERVER = "download_server";
    public static final String UPLOAD_SERVER = "upload_server";
    public static final String DATA_WARNING_TRIGGER = "data_warning_trigger";
    public static final String HISTORY_SEED = "history_seed";
    public static final String CHART_SEED = "chart_seed";
    public static final String CHART_SEED_CLEAR = "chart_seed_clear";

    /** Mobile/wifi megabytes for the seven chart days, 0.4 to 1.9 GB so the bars differ. */
    private static final float[] CHART_SEED_MB = {
            410, 1520,
            1840, 620,
            760, 1210,
            1290, 480,
            540, 1880,
            1660, 900,
            980, 1730,
    };
    private static final String CHART_SEED_KEY = "debug_chart_seed_mb";

    public static String requested(Activity activity) {
        if (!BuildConfig.DEBUG || activity == null || activity.getIntent() == null) {
            return null;
        }
        return activity.getIntent().getStringExtra(EXTRA);
    }

    /**
     * Seeds or clears the chart when the intent asks for it. The overview reads the seed while it
     * inflates, which happens as soon as the activity sets its content view, so this has to run
     * before that rather than with the other previews at the end of onCreate.
     */
    public static void applyChartSeedFromIntent(Activity activity) {
        String preview = requested(activity);
        if (CHART_SEED.equals(preview)) {
            seedChart(activity);
        } else if (CHART_SEED_CLEAR.equals(preview)) {
            clearChartSeed(activity);
        }
    }

    /** Writes the fake chart numbers, so the overview shows seven columns of different heights. */
    public static void seedChart(Context context) {
        if (!BuildConfig.DEBUG || context == null) {
            return;
        }
        StringBuilder csv = new StringBuilder();
        for (int i = 0; i < CHART_SEED_MB.length; i++) {
            if (i > 0) {
                csv.append(',');
            }
            csv.append(CHART_SEED_MB[i]);
        }
        android.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(CHART_SEED_KEY, csv.toString())
                .apply();
    }

    public static void clearChartSeed(Context context) {
        if (!BuildConfig.DEBUG || context == null) {
            return;
        }
        android.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
                .remove(CHART_SEED_KEY)
                .apply();
    }

    /** The seeded chart numbers as 14 values (mobile, wifi per day), or null when not seeded. */
    public static float[] chartSeed(Context context) {
        if (!BuildConfig.DEBUG || context == null) {
            return null;
        }
        String csv = android.preference.PreferenceManager.getDefaultSharedPreferences(context)
                .getString(CHART_SEED_KEY, null);
        if (csv == null || csv.isEmpty()) {
            return null;
        }
        String[] parts = csv.split(",");
        float[] values = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                values[i] = Float.parseFloat(parts[i].trim());
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return values;
    }

    /** One fake history row, so the delete confirmation can be opened without a diagnostics run. */
    public static void seedHistory(Context context) {
        if (!BuildConfig.DEBUG || context == null) {
            return;
        }
        Gson gson = new Gson();
        Type type = TypeToken.getParameterized(List.class, DiagnosticsHistoryModel.class).getType();
        List<DiagnosticsHistoryModel> rows = new ArrayList<>();
        rows.add(new DiagnosticsHistoryModel(System.currentTimeMillis(),
                "14 Dec 2026, 11:40 PM",
                "24.6 Mbps down, 8.1 Mbps up",
                "24.6 Mbps", "8.1 Mbps", "12 ms", "18 ms",
                "102.44.12.9", "Example ISP", "Server 1", "Cairo"));
        SharedPreferences.getDiagnosticsHistoryPrefs(context).edit()
                .putString(Values.DIAGNOSTICS_HISTORY_LIST, gson.toJson(rows, type))
                .apply();
    }
}
