package com.drnoob.datamonitor.Widget;

import static com.drnoob.datamonitor.core.Values.DATA_LIMIT;
import static com.drnoob.datamonitor.core.Values.DATA_RESET;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_END;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_DAILY;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_DATE;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_MONTHLY;
import static com.drnoob.datamonitor.core.Values.SESSION_CUSTOM;
import static com.drnoob.datamonitor.core.Values.SESSION_MONTHLY;
import static com.drnoob.datamonitor.core.Values.SESSION_TODAY;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.formatData;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceWifiDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.updateOverview;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.data.OverviewModel;
import com.drnoob.datamonitor.ui.activities.MainActivity;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Shared data loader and customizable renderer for all OneUI 9 Data Monitor widgets.
 */
public final class OneUiWidgetHelper {

    public static final String PREF_WIDGET_BG_COLOR = "oneui_widget_bg_color";
    public static final String PREF_WIDGET_BG_ALPHA = "oneui_widget_bg_alpha";
    public static final String PREF_WIDGET_BAR_COLOR = "oneui_widget_bar_color";
    public static final String PREF_WIDGET_WIFI_COLOR = "oneui_widget_wifi_color";
    /** What a tap on the widget does: open the app, or refresh the widget in place. */
    public static final String PREF_WIDGET_TAP_ACTION = "oneui_widget_tap_action";
    public static final String TAP_ACTION_OPEN = "open";
    public static final String TAP_ACTION_REFRESH = "refresh";
    /** How often this one widget instance refreshes itself, in milliseconds. */
    public static final String PREF_WIDGET_REFRESH_INTERVAL = "oneui_widget_refresh_interval";
    /** When this widget instance last rendered, so the scheduler knows when it is due again. */
    public static final String PREF_WIDGET_LAST_UPDATE = "oneui_widget_last_update";
    /**
     * The old app-wide interval from the Setup page. Nothing ever scheduled from it (the
     * providers only had the fixed 30-minute updatePeriodMillis), so it survives only as the
     * value a widget inherits until it gets an interval of its own.
     */
    public static final String LEGACY_REFRESH_INTERVAL = "widget_refresh_interval";
    public static final int DEFAULT_REFRESH_INTERVAL_MS = 300000;
    public static final int[] REFRESH_INTERVALS_MS = {60000, 120000, 300000, 600000, 900000};

    public static final int STYLE_BAR_2X1 = 1;
    public static final int STYLE_BAR_2X2 = 2;
    public static final int STYLE_BAR_4X1 = 3;
    public static final int STYLE_BAR_4X2 = 4;
    public static final int STYLE_NUMBERS_2X1 = 5;
    public static final int STYLE_NUMBERS_2X2 = 6;
    public static final int STYLE_NUMBERS_4X1 = 7;
    public static final int STYLE_NUMBERS_4X2 = 8;

    private OneUiWidgetHelper() {}

    public static class WidgetSnapshot {
        public String mobileText = "0 B";
        public String wifiText = "0 B";
        public String limitText = "";
        public String remainingText = "";
        public String cycleLabel = "Today";
        public String daysLeftText = "";
        public int percent = 0;
        public boolean hasPlan = false;
        public long[] weeklyTotals = new long[7];
    }

    public static int resolveBackgroundColor(Context context, int prefColor, int opacityPercent) {
        int baseColor = prefColor;
        if (baseColor == 0) {
            int nightMode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            baseColor = (nightMode == Configuration.UI_MODE_NIGHT_YES) ? 0xFF0A0A0C : 0xFFFFFFFF;
        }
        int alpha = Math.max(0, Math.min(255, Math.round(opacityPercent * 2.55f)));
        return Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor));
    }

    public static boolean isLightColor(int color) {
        double lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0;
        return lum > 0.58;
    }

    /**
     * Evaluates effective luminance of the widget card after blending its translucent background
     * against the active day/night backdrop so text, tracks, and dividers never lose contrast.
     */
    public static boolean isEffectiveBackgroundLight(Context context, int prefColor, int opacityPercent) {
        int nightMode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean isNight = (nightMode == Configuration.UI_MODE_NIGHT_YES);
        int backdrop = isNight ? 0xFF0A0A0C : 0xFFF4F4F7;
        int baseColor = prefColor != 0 ? prefColor : (isNight ? 0xFF0A0A0C : 0xFFFFFFFF);
        float a = Math.max(0f, Math.min(1f, opacityPercent / 100f));
        int r = Math.round(Color.red(baseColor) * a + Color.red(backdrop) * (1f - a));
        int g = Math.round(Color.green(baseColor) * a + Color.green(backdrop) * (1f - a));
        int b = Math.round(Color.blue(baseColor) * a + Color.blue(backdrop) * (1f - a));
        return isLightColor(Color.rgb(r, g, b));
    }

    public static Bitmap renderProgressBarBitmap(int percent, int barColor, int trackColor) {
        return renderProgressBarBitmap(percent, barColor, trackColor, 560, 24);
    }

    /**
     * Draws the bar at the aspect ratio it is shown at. The bitmap used to be a fixed 560 x 24 and
     * the ImageView stretched it with fitXY, which turned the round ends into ellipses: a stadium
     * only stays a stadium when the bitmap and the view have the same width-to-height ratio.
     */
    public static Bitmap renderProgressBarBitmap(int percent, int barColor, int trackColor,
                                                 int widthDp, int heightDp) {
        int width = 560;
        int height = Math.max(2, Math.round(width * (float) heightDp / (float) Math.max(1, widthDp)));
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        float radius = height / 2f;

        Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        trackPaint.setColor(trackColor);
        canvas.drawRoundRect(new RectF(0, 0, width, height), radius, radius, trackPaint);

        int clamped = Math.max(0, Math.min(100, percent));
        if (clamped > 0) {
            float fillWidth = Math.max(height, (width * clamped) / 100f);
            Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            barPaint.setColor(barColor);
            canvas.drawRoundRect(new RectF(0, 0, fillWidth, height), radius, radius, barPaint);
        }
        return bmp;
    }

    public static Bitmap renderDotBitmap(int color) {
        int size = 24;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        canvas.drawCircle(size / 2f, size / 2f, size / 2f - 1f, paint);
        return bmp;
    }

    private static WidgetSnapshot cachedSnapshot;
    private static boolean cachedSnapshotWeekly;
    private static long cachedSnapshotAt;

    public static synchronized void invalidateSnapshotCache() {
        cachedSnapshot = null;
        cachedSnapshotAt = 0L;
    }

    /**
     * The usage snapshot, cached briefly: the settings preview re-renders on every colour and
     * opacity change, and re-querying NetworkStats each time would make the slider stutter.
     * Thirty seconds is well inside the shortest refresh interval, so widgets stay current.
     */
    public static synchronized WidgetSnapshot loadSnapshot(Context context, boolean includeWeeklyChart) {
        long now = System.currentTimeMillis();
        if (cachedSnapshot != null && cachedSnapshotAt > now - 30000L
                && (cachedSnapshotWeekly || !includeWeeklyChart)) {
            return cachedSnapshot;
        }
        WidgetSnapshot snapshot = loadSnapshotUncached(context, includeWeeklyChart);
        cachedSnapshot = snapshot;
        cachedSnapshotWeekly = includeWeeklyChart;
        cachedSnapshotAt = now;
        return snapshot;
    }

    private static WidgetSnapshot loadSnapshotUncached(Context context, boolean includeWeeklyChart) {
        WidgetSnapshot s = new WidgetSnapshot();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String resetMode = prefs.getString(DATA_RESET, "null");
        int resetDate = prefs.getInt(DATA_RESET_DATE, 1);
        float dataLimitMb = prefs.getFloat(DATA_LIMIT, -1f);

        Long[] mobile = new Long[]{0L, 0L, 0L};
        Long[] wifi = new Long[]{0L, 0L, 0L};

        try {
            if (DATA_RESET_MONTHLY.equals(resetMode)) {
                mobile = getDeviceMobileDataUsage(context, SESSION_MONTHLY, resetDate);
                wifi = getDeviceWifiDataUsage(context, SESSION_MONTHLY);
                s.cycleLabel = buildMonthlyCycleLabel(resetDate);
                s.daysLeftText = computeMonthlyDaysLeft(resetDate) + " days left";
            } else if (DATA_RESET_DAILY.equals(resetMode)) {
                mobile = getDeviceMobileDataUsage(context, SESSION_TODAY, 1);
                wifi = getDeviceWifiDataUsage(context, SESSION_TODAY);
                s.cycleLabel = context.getString(R.string.label_today);
                s.daysLeftText = "Resets daily";
            } else if (DATA_RESET_CUSTOM.equals(resetMode)) {
                mobile = getDeviceMobileDataUsage(context, SESSION_CUSTOM, -1);
                wifi = getDeviceWifiDataUsage(context, SESSION_CUSTOM);
                s.cycleLabel = context.getString(R.string.custom);
                s.daysLeftText = computeCustomDaysLeft(prefs);
            } else {
                mobile = getDeviceMobileDataUsage(context, SESSION_TODAY, -1);
                wifi = getDeviceWifiDataUsage(context, SESSION_TODAY);
                s.cycleLabel = context.getString(R.string.label_today);
                s.daysLeftText = context.getString(R.string.label_today);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (mobile != null && mobile.length >= 3) {
            s.mobileText = formatData(mobile[0], mobile[1])[2];
        }
        if (wifi != null && wifi.length >= 3) {
            s.wifiText = formatData(wifi[0], wifi[1])[2];
        }

        if (dataLimitMb > 0f && mobile != null && mobile.length >= 3) {
            s.hasPlan = true;
            long limitBytes = (long) (dataLimitMb * 1048576f);
            long usedBytes = mobile[2];
            s.limitText = formatData(limitBytes / 2, limitBytes / 2)[2];
            s.percent = limitBytes > 0 ? (int) Math.min(100, Math.round((usedBytes * 100.0) / limitBytes)) : 0;
            if (limitBytes >= usedBytes) {
                long rem = limitBytes - usedBytes;
                s.remainingText = formatData(rem / 2, rem / 2)[2] + " left";
            } else {
                long excess = usedBytes - limitBytes;
                s.remainingText = "+" + formatData(excess / 2, excess / 2)[2] + " over";
            }
        } else {
            s.hasPlan = false;
            s.limitText = "No plan";
            s.remainingText = s.cycleLabel;
            s.percent = 0;
        }

        if (includeWeeklyChart) {
            try {
                int[] days = new int[]{
                        Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                        Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY
                };
                List<OverviewModel> list = updateOverview(context, days);
                if (list != null) {
                    for (int i = 0; i < Math.min(7, list.size()); i++) {
                        OverviewModel m = list.get(i);
                        long mob = m.getTotalMobile() != null ? m.getTotalMobile() : 0L;
                        long wif = m.getTotalWifi() != null ? m.getTotalWifi() : 0L;
                        s.weeklyTotals[i] = mob + wif;
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        return s;
    }

    /** Storage key for one widget instance's own setting. */
    public static String keyFor(String base, int appWidgetId) {
        return base + "_" + appWidgetId;
    }

    /** True when this widget has settings of its own rather than the app-wide defaults. */
    public static boolean hasOwnSettings(Context context, int appWidgetId) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .contains(keyFor(PREF_WIDGET_BG_ALPHA, appWidgetId));
    }

    public static void updateWidget(Context context, AppWidgetManager manager, int appWidgetId, int style) {
        manager.updateAppWidget(appWidgetId, buildWidgetViews(context, appWidgetId, style));
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putLong(keyFor(PREF_WIDGET_LAST_UPDATE, appWidgetId), System.currentTimeMillis())
                .apply();
        scheduleWidgetRefresh(context);
    }

    /**
     * Builds the exact RemoteViews this widget shows on the home screen, from its saved
     * settings. The settings preview renders this same object, so the two cannot drift apart.
     */
    public static RemoteViews buildWidgetViews(Context context, int appWidgetId, int style) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        // Per-widget values first (set from that widget's own settings), then the app-wide default.
        int bgColorPref = prefs.getInt(keyFor(PREF_WIDGET_BG_COLOR, appWidgetId),
                prefs.getInt(PREF_WIDGET_BG_COLOR, 0));
        int bgOpacity = prefs.getInt(keyFor(PREF_WIDGET_BG_ALPHA, appWidgetId),
                prefs.getInt(PREF_WIDGET_BG_ALPHA, 80));
        int barColor = prefs.getInt(keyFor(PREF_WIDGET_BAR_COLOR, appWidgetId),
                prefs.getInt(PREF_WIDGET_BAR_COLOR, ContextCompat.getColor(context, R.color.oneui_orange)));
        int wifiColor = prefs.getInt(keyFor(PREF_WIDGET_WIFI_COLOR, appWidgetId),
                prefs.getInt(PREF_WIDGET_WIFI_COLOR, ContextCompat.getColor(context, R.color.oneui_wifi_icon)));
        return buildWidgetViews(context, appWidgetId, style, bgColorPref, bgOpacity, barColor, wifiColor, false, null);
    }

    /**
     * The same home-screen rendering with colours that are not saved yet, for the live preview
     * in this widget's settings: same layout, same real usage snapshot, chosen colours.
     */
    public static RemoteViews buildPreviewViews(Context context, int appWidgetId, int style,
                                                int bgColorPref, int bgOpacity,
                                                int barColor, int wifiColor) {
        return buildWidgetViews(context, appWidgetId, style, bgColorPref, bgOpacity, barColor, wifiColor, true, null);
    }

    public static RemoteViews buildPreviewViews(Context context, int appWidgetId, int style,
                                                int bgColorPref, int bgOpacity,
                                                int barColor, int wifiColor,
                                                WidgetSnapshot preloadedSnapshot) {
        return buildWidgetViews(context, appWidgetId, style, bgColorPref, bgOpacity, barColor, wifiColor, true, preloadedSnapshot);
    }

    private static int resolveProgressWidthDp(Context context, int appWidgetId, float defaultWidthDp, int horizontalOverheadDp) {
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            try {
                android.os.Bundle options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId);
                if (options != null) {
                    int optionWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
                    if (optionWidth > 0) {
                        return Math.max(60, optionWidth - horizontalOverheadDp);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return Math.round(defaultWidthDp);
    }

    private static RemoteViews buildWidgetViews(Context context, int appWidgetId, int style,
                                                int bgColorPref, int bgOpacity,
                                                int barColor, int wifiColor,
                                                boolean colorsOverridden,
                                                WidgetSnapshot preloadedSnapshot) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String barKey = keyFor(PREF_WIDGET_BAR_COLOR, appWidgetId);
        int chartBarColor = colorsOverridden || prefs.contains(barKey) || prefs.contains(PREF_WIDGET_BAR_COLOR)
                ? barColor
                : ContextCompat.getColor(context, R.color.oneui_widget_chart_bar);

        int resolvedBg = resolveBackgroundColor(context, bgColorPref, bgOpacity);
        boolean lightBg = isEffectiveBackgroundLight(context, bgColorPref, bgOpacity);
        int textPrimary = lightBg ? 0xFF111114 : 0xFFFAFAFC;
        int textSecondary = lightBg ? 0xFF5C5C62 : 0xFFA6A6AC;
        int trackColor = lightBg ? 0x1F000000 : 0x26FFFFFF;
        int dividerColor = lightBg ? 0x1A000000 : 0x22FFFFFF;

        boolean needsChart = (style == STYLE_BAR_4X2);
        WidgetSnapshot s = preloadedSnapshot != null ? preloadedSnapshot : loadSnapshot(context, needsChart);
        int layoutRes = getLayoutForStyle(style);
        RemoteViews views = new RemoteViews(context.getPackageName(), layoutRes);

        // Tint the rounded card drawable instead of replacing it with a flat colour.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(R.id.widget_root, "setBackgroundTintList",
                    android.content.res.ColorStateList.valueOf(resolvedBg));
        } else {
            views.setInt(R.id.widget_root, "setBackgroundColor", resolvedBg);
        }

        if (style != STYLE_BAR_2X1 && style != STYLE_BAR_4X1 && style != STYLE_BAR_2X2) {
            views.setImageViewBitmap(R.id.widget_mobile_dot, renderDotBitmap(barColor));
        }
        if (style != STYLE_BAR_2X1 && style != STYLE_BAR_4X1) {
            views.setImageViewBitmap(R.id.widget_wifi_dot, renderDotBitmap(wifiColor));
        }

        views.setTextColor(R.id.widget_mobile_value, textPrimary);
        if (style != STYLE_BAR_4X2) {
            views.setTextColor(R.id.widget_wifi_value, textPrimary);
        }

        String headerTitle = context.getString(R.string.title_data_usage) + " · " + s.cycleLabel;

        switch (style) {
            case STYLE_BAR_2X1:
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextViewText(R.id.widget_percent, s.hasPlan ? (s.percent + "%") : s.cycleLabel);
                views.setImageViewBitmap(R.id.widget_progress, renderProgressBarBitmap(s.percent, barColor, trackColor,
                        resolveProgressWidthDp(context, appWidgetId, PROGRESS_2X1_WIDTH_DP, 28),
                        Math.round(PROGRESS_2X1_HEIGHT_DP)));
                views.setTextViewText(R.id.widget_subtitle,
                        s.hasPlan ? (context.getString(R.string.label_mobile_data) + " · of " + s.limitText)
                                : (context.getString(R.string.label_mobile_data) + " · " + s.cycleLabel));
                views.setTextColor(R.id.widget_title, textSecondary);
                views.setTextColor(R.id.widget_percent, textSecondary);
                views.setTextColor(R.id.widget_subtitle, textSecondary);
                break;

            case STYLE_BAR_2X2:
                views.setTextViewText(R.id.widget_title, headerTitle);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setImageViewBitmap(R.id.widget_progress, renderProgressBarBitmap(s.percent, barColor, trackColor,
                        resolveProgressWidthDp(context, appWidgetId, PROGRESS_2X2_WIDTH_DP, 32),
                        Math.round(PROGRESS_2X2_HEIGHT_DP)));
                views.setTextViewText(R.id.widget_plan_limit, s.hasPlan ? ("of " + s.limitText) : s.cycleLabel);
                views.setTextViewText(R.id.widget_plan_left, s.hasPlan ? s.remainingText : "");
                views.setTextColor(R.id.widget_title, textSecondary);
                views.setTextColor(R.id.widget_plan_limit, textSecondary);
                views.setTextColor(R.id.widget_plan_left, textSecondary);
                views.setTextColor(R.id.widget_wifi_label, textSecondary);
                views.setInt(R.id.widget_divider_1, "setBackgroundColor", dividerColor);
                break;

            case STYLE_BAR_4X1:
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextViewText(R.id.widget_plan_limit, s.hasPlan ? ("of " + s.limitText) : s.cycleLabel);
                views.setTextViewText(R.id.widget_percent, s.hasPlan ? (s.percent + "%") : "");
                views.setImageViewBitmap(R.id.widget_progress, renderProgressBarBitmap(s.percent, barColor, trackColor,
                        resolveProgressWidthDp(context, appWidgetId, PROGRESS_4X1_WIDTH_DP, 170),
                        Math.round(PROGRESS_4X1_HEIGHT_DP)));
                views.setTextColor(R.id.widget_plan_limit, textSecondary);
                views.setTextColor(R.id.widget_percent, textSecondary);
                views.setTextColor(R.id.widget_wifi_label, textSecondary);
                break;

            case STYLE_BAR_4X2:
                views.setTextViewText(R.id.widget_cycle_header, headerTitle);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_plan_limit, s.hasPlan ? ("of " + s.limitText) : "");
                views.setTextViewText(R.id.widget_percent, s.hasPlan ? (s.percent + "%") : "");
                views.setViewVisibility(R.id.widget_plan_limit, s.hasPlan ? View.VISIBLE : View.GONE);
                views.setViewVisibility(R.id.widget_percent, s.hasPlan ? View.VISIBLE : View.GONE);
                views.setImageViewBitmap(R.id.widget_progress, renderProgressBarBitmap(s.percent, barColor, trackColor,
                        resolveProgressWidthDp(context, appWidgetId, PROGRESS_4X2_WIDTH_DP, 32),
                        Math.round(PROGRESS_4X2_HEIGHT_DP)));
                views.setTextViewText(R.id.widget_mobile_legend,
                        context.getString(R.string.label_mobile_data) + " " + s.mobileText);
                views.setTextViewText(R.id.widget_wifi_legend,
                        context.getString(R.string.label_wifi) + " " + s.wifiText);
                views.setTextViewText(R.id.widget_days_left, s.daysLeftText);
                views.setTextColor(R.id.widget_cycle_header, textSecondary);
                views.setTextColor(R.id.widget_plan_limit, textSecondary);
                views.setTextColor(R.id.widget_percent, textSecondary);
                views.setTextColor(R.id.widget_mobile_legend, textSecondary);
                views.setTextColor(R.id.widget_wifi_legend, textSecondary);
                views.setTextColor(R.id.widget_days_left, textSecondary);
                int[] chartSize = chartSizePx(context);
                Bitmap chartBitmap = renderWeeklyChartBitmap(s.weeklyTotals, chartBarColor, wifiColor,
                        chartSize[0], chartSize[1]);
                views.setImageViewBitmap(R.id.widget_weekly_chart, chartBitmap);
                break;

            case STYLE_NUMBERS_2X1:
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextColor(R.id.widget_mobile_label, textSecondary);
                views.setTextColor(R.id.widget_wifi_label, textSecondary);
                break;

            case STYLE_NUMBERS_2X2:
                views.setTextViewText(R.id.widget_cycle_header, headerTitle);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextViewText(R.id.widget_plan_sub,
                        s.hasPlan ? ("of " + s.limitText + " · " + s.remainingText) : "");
                views.setViewVisibility(R.id.widget_plan_sub, s.hasPlan ? View.VISIBLE : View.GONE);
                views.setTextColor(R.id.widget_cycle_header, textSecondary);
                views.setTextColor(R.id.widget_plan_sub, textSecondary);
                views.setTextColor(R.id.widget_mobile_label, textSecondary);
                views.setTextColor(R.id.widget_wifi_label, textSecondary);
                views.setInt(R.id.widget_divider_1, "setBackgroundColor", dividerColor);
                break;

            case STYLE_NUMBERS_4X1:
                views.setTextViewText(R.id.widget_cycle_text, headerTitle);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextColor(R.id.widget_cycle_text, textSecondary);
                views.setTextColor(R.id.widget_mobile_label, textSecondary);
                views.setTextColor(R.id.widget_wifi_label, textSecondary);
                views.setInt(R.id.widget_divider_1, "setBackgroundColor", dividerColor);
                break;

            case STYLE_NUMBERS_4X2:
                views.setTextViewText(R.id.widget_cycle_header, headerTitle);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextViewText(R.id.widget_plan_limit, s.hasPlan ? ("of " + s.limitText + " plan") : "");
                views.setTextViewText(R.id.widget_wifi_sub, s.hasPlan ? s.cycleLabel : "");
                views.setTextViewText(R.id.widget_plan_left, s.hasPlan ? s.remainingText : "");
                views.setViewVisibility(R.id.widget_plan_limit, s.hasPlan ? View.VISIBLE : View.GONE);
                views.setViewVisibility(R.id.widget_wifi_sub, s.hasPlan ? View.VISIBLE : View.GONE);
                views.setViewVisibility(R.id.widget_plan_left, s.hasPlan ? View.VISIBLE : View.GONE);
                views.setTextViewText(R.id.widget_days_left, s.daysLeftText);
                views.setTextColor(R.id.widget_cycle_header, textSecondary);
                views.setTextColor(R.id.widget_plan_limit, textSecondary);
                views.setTextColor(R.id.widget_wifi_sub, textSecondary);
                views.setTextColor(R.id.widget_plan_left, textSecondary);
                views.setTextColor(R.id.widget_days_left, textSecondary);
                views.setTextColor(R.id.widget_mobile_label, textSecondary);
                views.setTextColor(R.id.widget_wifi_label, textSecondary);
                views.setInt(R.id.widget_divider_1, "setBackgroundColor", dividerColor);
                views.setInt(R.id.widget_divider_2, "setBackgroundColor", dividerColor);
                break;
        }

        PendingIntent tapPi;
        if (TAP_ACTION_REFRESH.equals(getTapAction(context, appWidgetId))) {
            // Refresh in place: the tap goes back through the provider, which re-reads the usage
            // and re-renders this widget, so nothing opens on top of the home screen.
            Class<?> provider = providerClassFor(context, appWidgetId);
            Intent refreshIntent = new Intent(context,
                    provider != null ? provider : OneUiBar4x2Widget.class)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[]{appWidgetId});
            tapPi = PendingIntent.getBroadcast(
                    context, style * 100 + appWidgetId, refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        } else {
            Intent appIntent = new Intent(context, MainActivity.class);
            appIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            tapPi = PendingIntent.getActivity(
                    context, style * 100 + appWidgetId, appIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }
        views.setOnClickPendingIntent(R.id.widget_root, tapPi);

        return views;
    }

    /** The provider that owns this widget id, so a refresh broadcast re-renders its own style. */
    private static Class<?> providerClassFor(Context context, int appWidgetId) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        android.appwidget.AppWidgetProviderInfo info = manager.getAppWidgetInfo(appWidgetId);
        if (info != null && info.provider != null) {
            try {
                return Class.forName(info.provider.getClassName());
            } catch (ClassNotFoundException ignored) {
            }
        }
        Class<?>[] providers = new Class<?>[]{
                OneUiBar2x1Widget.class, OneUiBar2x2Widget.class,
                OneUiBar4x1Widget.class, OneUiBar4x2Widget.class,
                OneUiNumbers2x1Widget.class, OneUiNumbers2x2Widget.class,
                OneUiNumbers4x1Widget.class, OneUiNumbers4x2Widget.class
        };
        for (Class<?> provider : providers) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, provider));
            if (ids == null) {
                continue;
            }
            for (int id : ids) {
                if (id == appWidgetId) {
                    return provider;
                }
            }
        }
        return null;
    }

    public static String getTapAction(android.content.Context context, int appWidgetId) {
        android.content.SharedPreferences prefs = androidx.preference.PreferenceManager
                .getDefaultSharedPreferences(context);
        return prefs.getString(keyFor(PREF_WIDGET_TAP_ACTION, appWidgetId),
                prefs.getString(PREF_WIDGET_TAP_ACTION, TAP_ACTION_OPEN));
    }

    public static void setTapAction(android.content.Context context, int appWidgetId, String action) {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putString(keyFor(PREF_WIDGET_TAP_ACTION, appWidgetId), action)
                .apply();
    }

    private static int getLayoutForStyle(int style) {
        switch (style) {
            case STYLE_BAR_2X1: return R.layout.widget_oneui_bar_2x1;
            case STYLE_BAR_2X2: return R.layout.widget_oneui_bar_2x2;
            case STYLE_BAR_4X1: return R.layout.widget_oneui_bar_4x1;
            case STYLE_BAR_4X2: return R.layout.widget_oneui_bar_4x2;
            case STYLE_NUMBERS_2X1: return R.layout.widget_oneui_numbers_2x1;
            case STYLE_NUMBERS_2X2: return R.layout.widget_oneui_numbers_2x2;
            case STYLE_NUMBERS_4X1: return R.layout.widget_oneui_numbers_4x1;
            case STYLE_NUMBERS_4X2: return R.layout.widget_oneui_numbers_4x2;
            default: return R.layout.widget_oneui_bar_2x2;
        }
    }

    // Chart geometry copied from the Samsung One UI 4x2 bar-widget reference as ratios of the card,
    // so it survives any card size the launcher hands us. Reference card: 891 x 429 px.
    //   bar width 27 px = 3.02% of the width    gap 30 px = 3.36% of the width
    //   7 bars + 6 gaps = 399 px = 44.7% of the width
    //   tallest bar 112 px = 26.1% of the height
    private static final float CHART_WIDTH_RATIO = 0.4126f;   // 7 bars + 6 gaps = 41.3% of the width
    private static final float CHART_HEIGHT_RATIO = 0.1071f;  // 24dp of the 224dp card: the chart
                                                              // gives height back to the value, which
                                                              // stays the largest text in the card
    private static final float CARD_WIDTH_DP = 366f;
    private static final float CARD_HEIGHT_DP = 224f;
    // The bar height follows the widget's row count, not its width: Samsung's 2x1 and 4x1 use a
    // ~17dp bar and its 2x2 and 4x2 a ~33dp one, even though the 2x2 and 4x2 cards are 148dp and
    // 339dp wide. Scaled by our cards (1.085x wider), that is 18dp for one row and 35dp for two.
    // The width is the card width minus the layout's side padding, and the bitmap is drawn at that
    // same width-to-height ratio so fitXY cannot turn the round ends into ellipses.
    private static final float PROGRESS_2X1_WIDTH_DP = 156f;   // 183.6 - 14 x 2
    private static final float PROGRESS_2X2_WIDTH_DP = 148f;   // 183.6 - 18 x 2
    private static final float PROGRESS_4X1_WIDTH_DP = 331f;   // 367.2 - 18 x 2
    private static final float PROGRESS_4X2_WIDTH_DP = 334f;   // 367.2 - 16 x 2
    private static final float PROGRESS_2X1_HEIGHT_DP = 10f;   // one row, 10dp: the reference bar is 26px = 9.9dp tall
    private static final float PROGRESS_4X1_HEIGHT_DP = 10f;
    private static final float PROGRESS_2X2_HEIGHT_DP = 10f;   // two rows
    private static final float PROGRESS_4X2_HEIGHT_DP = 10f;

    /**
     * The chart view's size in pixels, taken from the reference proportions applied to our card.
     * The view in the layout is the same size, so the bitmap is never stretched: a bitmap drawn at
     * one aspect and squeezed into another is what flattened every bar into a disc.
     */
    private static int[] chartSizePx(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int width = Math.round(CARD_WIDTH_DP * CHART_WIDTH_RATIO * density);
        int height = Math.round(CARD_HEIGHT_DP * CHART_HEIGHT_RATIO * density);
        return new int[]{width, height};
    }

    private static Bitmap renderWeeklyChartBitmap(long[] totals, int primaryBarColor, int highlightColor,
                                                  int width, int height) {
        width = Math.max(7, width);
        height = Math.max(7, height);
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        Paint mainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        mainPaint.setColor(primaryBarColor);

        Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        accentPaint.setColor(highlightColor);

        long maxVal = 0L;
        for (long v : totals) {
            if (v > maxVal) maxVal = v;
        }

        // Reference proportions: bar width is 47.37% of the pitch (27 px bar, 30 px gap).
        float pitch = width / 6.4737f;
        float barWidth = pitch * 0.4737f;
        float gap = pitch * 0.5263f;
        float cornerRadius = barWidth / 2f;
        // The shortest bar collapses to a circle of the bar width; the tallest fills the chart
        // height. Everything in between is value / max, so the chart always shows the real spread.
        float minBarH = barWidth;
        float maxBarH = height;

        for (int i = 0; i < 7; i++) {
            float ratio = maxVal > 0L ? (float) totals[i] / (float) maxVal : 0f;
            float barH = minBarH + (maxBarH - minBarH) * ratio;
            float left = i * (barWidth + gap);
            float top = height - barH;
            RectF rect = new RectF(left, top, left + barWidth, height);
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, (i == 6) ? accentPaint : mainPaint);
        }

        return bmp;
    }

    private static String buildMonthlyCycleLabel(int resetDay) {
        Calendar now = Calendar.getInstance();
        int today = now.get(Calendar.DAY_OF_MONTH);
        Calendar start = (Calendar) now.clone();
        Calendar end = (Calendar) now.clone();

        if (today >= resetDay) {
            start.set(Calendar.DAY_OF_MONTH, Math.min(resetDay, start.getActualMaximum(Calendar.DAY_OF_MONTH)));
            end.add(Calendar.MONTH, 1);
            end.set(Calendar.DAY_OF_MONTH, Math.min(resetDay, end.getActualMaximum(Calendar.DAY_OF_MONTH)));
            end.add(Calendar.DAY_OF_MONTH, -1);
        } else {
            start.add(Calendar.MONTH, -1);
            start.set(Calendar.DAY_OF_MONTH, Math.min(resetDay, start.getActualMaximum(Calendar.DAY_OF_MONTH)));
            end.set(Calendar.DAY_OF_MONTH, Math.min(resetDay, end.getActualMaximum(Calendar.DAY_OF_MONTH)));
            end.add(Calendar.DAY_OF_MONTH, -1);
        }

        SimpleDateFormat fmt = new SimpleDateFormat("MMM d", Locale.getDefault());
        return fmt.format(start.getTime()) + " – " + fmt.format(end.getTime());
    }

    private static int computeMonthlyDaysLeft(int resetDay) {
        Calendar now = Calendar.getInstance();
        now.set(Calendar.HOUR_OF_DAY, 0);
        now.set(Calendar.MINUTE, 0);
        now.set(Calendar.SECOND, 0);
        now.set(Calendar.MILLISECOND, 0);

        int today = now.get(Calendar.DAY_OF_MONTH);
        int clampedThisMonth = Math.min(Math.max(1, resetDay), now.getActualMaximum(Calendar.DAY_OF_MONTH));

        Calendar nextReset = (Calendar) now.clone();
        if (today >= clampedThisMonth) {
            nextReset.add(Calendar.MONTH, 1);
            int clampedNextMonth = Math.min(Math.max(1, resetDay), nextReset.getActualMaximum(Calendar.DAY_OF_MONTH));
            nextReset.set(Calendar.DAY_OF_MONTH, clampedNextMonth);
        } else {
            nextReset.set(Calendar.DAY_OF_MONTH, clampedThisMonth);
        }
        long diffMs = nextReset.getTimeInMillis() - now.getTimeInMillis();
        int days = (int) Math.round(diffMs / (1000.0 * 60.0 * 60.0 * 24.0));
        return Math.max(1, days);
    }

    private static String computeCustomDaysLeft(SharedPreferences prefs) {
        try {
            long endMillis = prefs.getLong(DATA_RESET_CUSTOM_DATE_END, -1L);
            if (endMillis > System.currentTimeMillis()) {
                long diffDays = (endMillis - System.currentTimeMillis()) / (1000L * 60L * 60L * 24L);
                return Math.max(1, diffDays) + " days left";
            }
        } catch (Exception ignored) {
        }
        return "Custom plan";
    }

    /** Returns the widget style constant for a given appWidgetId, or -1 if unknown. */
    public static int getStyleForWidgetId(Context context, int appWidgetId) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return -1;
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        // AppWidgetInfo names the provider even while the widget is first being configured,
        // before its id shows up in getAppWidgetIds, so the settings page knows which of the
        // eight widgets it is previewing from the very first open.
        android.appwidget.AppWidgetProviderInfo info = manager.getAppWidgetInfo(appWidgetId);
        if (info != null && info.provider != null) {
            int style = styleForProviderClass(info.provider.getClassName());
            if (style != -1) {
                return style;
            }
        }
        Class<?>[] providers = providerClasses();
        int[] styles = providerStyles();
        for (int i = 0; i < providers.length; i++) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, providers[i]));
            if (ids == null) continue;
            for (int id : ids) {
                if (id == appWidgetId) {
                    return styles[i];
                }
            }
        }
        return -1;
    }

    private static Class<?>[] providerClasses() {
        return new Class<?>[]{
                OneUiBar2x1Widget.class, OneUiBar2x2Widget.class,
                OneUiBar4x1Widget.class, OneUiBar4x2Widget.class,
                OneUiNumbers2x1Widget.class, OneUiNumbers2x2Widget.class,
                OneUiNumbers4x1Widget.class, OneUiNumbers4x2Widget.class
        };
    }

    private static int[] providerStyles() {
        return new int[]{
                STYLE_BAR_2X1, STYLE_BAR_2X2, STYLE_BAR_4X1, STYLE_BAR_4X2,
                STYLE_NUMBERS_2X1, STYLE_NUMBERS_2X2, STYLE_NUMBERS_4X1, STYLE_NUMBERS_4X2
        };
    }

    private static int styleForProviderClass(String className) {
        Class<?>[] providers = providerClasses();
        int[] styles = providerStyles();
        for (int i = 0; i < providers.length; i++) {
            if (providers[i].getName().equals(className)) {
                return styles[i];
            }
        }
        return -1;
    }

    /** Nominal home-screen size of a style in dp, {width, height}, for the settings preview. */
    public static int[] nominalSizeDp(int style) {
        switch (style) {
            case STYLE_BAR_2X1:
            case STYLE_NUMBERS_2X1:
                return new int[]{184, 92};
            case STYLE_BAR_4X1:
            case STYLE_NUMBERS_4X1:
                return new int[]{368, 92};
            case STYLE_BAR_4X2:
            case STYLE_NUMBERS_4X2:
                return new int[]{368, 184};
            case STYLE_BAR_2X2:
            case STYLE_NUMBERS_2X2:
            default:
                return new int[]{184, 184};
        }
    }

    // ---- Per-widget refresh interval -----------------------------------------------------
    //
    // Each widget instance carries its own interval. One alarm is kept for whichever widget
    // comes due next; when it fires, only the due widgets re-render and the alarm is re-armed
    // for the next one, so a 1-minute widget and a 15-minute widget keep their own cadence.

    /** This widget's refresh interval, inheriting the old Setup value until it sets its own. */
    public static int getRefreshIntervalMs(Context context, int appWidgetId) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        int interval = prefs.getInt(keyFor(PREF_WIDGET_REFRESH_INTERVAL, appWidgetId),
                prefs.getInt(LEGACY_REFRESH_INTERVAL, DEFAULT_REFRESH_INTERVAL_MS));
        for (int option : REFRESH_INTERVALS_MS) {
            if (interval == option) {
                return interval;
            }
        }
        return DEFAULT_REFRESH_INTERVAL_MS;
    }

    public static void setRefreshIntervalMs(Context context, int appWidgetId, int intervalMs) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putInt(keyFor(PREF_WIDGET_REFRESH_INTERVAL, appWidgetId), intervalMs)
                .apply();
        scheduleWidgetRefresh(context);
    }

    /** Every live widget id across the eight providers. */
    public static int[] allWidgetIds(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        java.util.List<Integer> all = new java.util.ArrayList<>();
        for (Class<?> provider : providerClasses()) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, provider));
            if (ids != null) {
                for (int id : ids) {
                    all.add(id);
                }
            }
        }
        int[] result = new int[all.size()];
        for (int i = 0; i < all.size(); i++) {
            result[i] = all.get(i);
        }
        return result;
    }

    private static PendingIntent refreshPendingIntent(Context context) {
        Intent intent = new Intent(context, WidgetRefreshReceiver.class)
                .setAction(WidgetRefreshReceiver.ACTION_REFRESH_DUE_WIDGETS);
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Arms the single refresh alarm for the next widget that comes due, or cancels it. */
    public static void scheduleWidgetRefresh(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) {
            return;
        }
        int[] ids = allWidgetIds(context);
        if (ids.length == 0) {
            alarmManager.cancel(refreshPendingIntent(context));
            return;
        }
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        long now = System.currentTimeMillis();
        long nextDue = Long.MAX_VALUE;
        for (int id : ids) {
            long last = prefs.getLong(keyFor(PREF_WIDGET_LAST_UPDATE, id), 0L);
            long due = last + getRefreshIntervalMs(context, id);
            if (due < nextDue) {
                nextDue = due;
            }
        }
        // A widget that is already overdue (freshly added, or the phone was off) refreshes
        // almost immediately rather than waiting out a whole interval.
        long triggerAt = Math.max(nextDue, now + 1000L);
        long elapsedTrigger = SystemClock.elapsedRealtime() + (triggerAt - now);
        PendingIntent pendingIntent = refreshPendingIntent(context);
        // Widget refresh is best-effort, not time-critical. Use an inexact, non-wakeup
        // alarm so it can be batched with other work and never wakes the device just for a widget.
        alarmManager.set(AlarmManager.ELAPSED_REALTIME, elapsedTrigger, pendingIntent);
    }

    /** Re-renders the widgets whose own interval has elapsed, then re-arms the alarm. */
    public static void updateDueWidgets(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        long now = System.currentTimeMillis();
        for (int id : allWidgetIds(context)) {
            long last = prefs.getLong(keyFor(PREF_WIDGET_LAST_UPDATE, id), 0L);
            // Small tolerance so an alarm firing a hair early still counts as due.
            if (now - last >= getRefreshIntervalMs(context, id) - 2000L) {
                updateWidgetById(context, id);
            }
        }
        scheduleWidgetRefresh(context);
    }

    /** Drops a removed widget's own settings so they do not outlive it. */
    public static void clearWidgetSettings(Context context, int appWidgetId) {
        SharedPreferences.Editor editor =
                PreferenceManager.getDefaultSharedPreferences(context).edit();
        for (String base : new String[]{PREF_WIDGET_BG_COLOR, PREF_WIDGET_BG_ALPHA,
                PREF_WIDGET_BAR_COLOR, PREF_WIDGET_WIFI_COLOR, PREF_WIDGET_TAP_ACTION,
                PREF_WIDGET_REFRESH_INTERVAL, PREF_WIDGET_LAST_UPDATE}) {
            editor.remove(keyFor(base, appWidgetId));
        }
        editor.apply();
    }

    /** Refreshes one widget instance, whichever of the eight providers owns it. */
    public static void updateWidgetById(Context context, int appWidgetId) {
        int style = getStyleForWidgetId(context, appWidgetId);
        if (style != -1) {
            updateWidget(context, AppWidgetManager.getInstance(context), appWidgetId, style);
        }
    }

    public static void updateAllOneUiWidgets(Context context) {
        invalidateSnapshotCache();
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (Class<?> cls : providerClasses()) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, cls));
            if (ids != null && ids.length > 0) {
                Intent intent = new Intent(context, cls);
                intent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
                intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
                context.sendBroadcast(intent);
            }
        }
    }
}
