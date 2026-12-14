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

    public static String requested(Activity activity) {
        if (!BuildConfig.DEBUG || activity == null || activity.getIntent() == null) {
            return null;
        }
        return activity.getIntent().getStringExtra(EXTRA);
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
