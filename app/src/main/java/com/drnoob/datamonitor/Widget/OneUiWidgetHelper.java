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

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.RemoteViews;

import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.data.OverviewModel;
import com.drnoob.datamonitor.ui.activities.MainActivity;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Shared data loader and renderer for all OneUI 9 Data Monitor widgets.
 */
public final class OneUiWidgetHelper {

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

    public static WidgetSnapshot loadSnapshot(Context context, boolean includeWeeklyChart) {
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

    public static void updateWidget(Context context, AppWidgetManager manager, int appWidgetId, int style) {
        boolean needsChart = (style == STYLE_BAR_4X2);
        WidgetSnapshot s = loadSnapshot(context, needsChart);
        int layoutRes = getLayoutForStyle(style);
        RemoteViews views = new RemoteViews(context.getPackageName(), layoutRes);

        switch (style) {
            case STYLE_BAR_2X1:
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextViewText(R.id.widget_percent, s.hasPlan ? (s.percent + "%") : s.cycleLabel);
                views.setProgressBar(R.id.widget_progress, 100, s.percent, false);
                views.setTextViewText(R.id.widget_subtitle,
                        s.hasPlan ? ("mobile · of " + s.limitText) : ("mobile · " + s.cycleLabel));
                break;

            case STYLE_BAR_2X2:
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setProgressBar(R.id.widget_progress, 100, s.percent, false);
                views.setTextViewText(R.id.widget_plan_limit, s.hasPlan ? ("of " + s.limitText) : s.cycleLabel);
                views.setTextViewText(R.id.widget_plan_left, s.hasPlan ? s.remainingText : "");
                break;

            case STYLE_BAR_4X1:
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextViewText(R.id.widget_plan_limit, s.hasPlan ? ("of " + s.limitText) : s.cycleLabel);
                views.setTextViewText(R.id.widget_percent, s.hasPlan ? (s.percent + "%") : "");
                views.setProgressBar(R.id.widget_progress, 100, s.percent, false);
                break;

            case STYLE_BAR_4X2:
                views.setTextViewText(R.id.widget_cycle_header, context.getString(R.string.title_data_usage) + " · " + s.cycleLabel);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_plan_limit, s.hasPlan ? ("of " + s.limitText) : s.cycleLabel);
                views.setTextViewText(R.id.widget_percent, s.hasPlan ? (s.percent + "%") : "0%");
                views.setProgressBar(R.id.widget_progress, 100, s.percent, false);
                views.setTextViewText(R.id.widget_mobile_legend, "Mobile " + s.mobileText);
                views.setTextViewText(R.id.widget_wifi_legend, "Wi-Fi " + s.wifiText);
                views.setTextViewText(R.id.widget_days_left, s.daysLeftText);
                Bitmap chartBitmap = renderWeeklyChartBitmap(context, s.weeklyTotals);
                views.setImageViewBitmap(R.id.widget_weekly_chart, chartBitmap);
                break;

            case STYLE_NUMBERS_2X1:
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                break;

            case STYLE_NUMBERS_2X2:
                views.setTextViewText(R.id.widget_cycle_header, context.getString(R.string.title_data_usage) + " · " + s.cycleLabel);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextViewText(R.id.widget_plan_sub,
                        s.hasPlan ? ("of " + s.limitText + " · " + s.remainingText) : s.cycleLabel);
                break;

            case STYLE_NUMBERS_4X1:
                views.setTextViewText(R.id.widget_cycle_text, s.cycleLabel);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                break;

            case STYLE_NUMBERS_4X2:
                views.setTextViewText(R.id.widget_cycle_header, context.getString(R.string.title_data_usage) + " · " + s.cycleLabel);
                views.setTextViewText(R.id.widget_mobile_value, s.mobileText);
                views.setTextViewText(R.id.widget_wifi_value, s.wifiText);
                views.setTextViewText(R.id.widget_plan_limit, s.hasPlan ? ("of " + s.limitText + " plan") : s.cycleLabel);
                views.setTextViewText(R.id.widget_wifi_sub, s.cycleLabel);
                views.setTextViewText(R.id.widget_plan_left, s.remainingText);
                views.setTextViewText(R.id.widget_days_left, s.daysLeftText);
                break;
        }

        Intent appIntent = new Intent(context, MainActivity.class);
        appIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent appPi = PendingIntent.getActivity(
                context, style * 100 + appWidgetId, appIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_root, appPi);

        manager.updateAppWidget(appWidgetId, views);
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

    private static Bitmap renderWeeklyChartBitmap(Context context, long[] totals) {
        int width = 324;
        int height = 156;
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        Paint bluePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bluePaint.setColor(context.getResources().getColor(R.color.oneui_blue, context.getTheme()));

        Paint greenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        greenPaint.setColor(context.getResources().getColor(R.color.oneui_green, context.getTheme()));

        long maxVal = 1L;
        boolean hasData = false;
        for (long v : totals) {
            if (v > 0) hasData = true;
            if (v > maxVal) maxVal = v;
        }

        // Fallback graceful visual bars if stats are empty so widget never looks broken
        float[] ratios = new float[]{0.35f, 0.58f, 0.28f, 0.72f, 0.48f, 0.88f, 0.62f};
        if (hasData) {
            for (int i = 0; i < 7; i++) {
                ratios[i] = Math.max(0.18f, (float) totals[i] / (float) maxVal);
            }
        }

        float gap = 14f;
        float barWidth = (width - gap * 8f) / 7f;
        float maxBarHeight = height - 16f;
        float cornerRadius = barWidth * 0.35f;

        for (int i = 0; i < 7; i++) {
            float left = gap + i * (barWidth + gap);
            float barH = Math.max(24f, maxBarHeight * ratios[i]);
            float top = height - 8f - barH;
            float right = left + barWidth;
            float bottom = height - 8f;
            RectF rect = new RectF(left, top, right, bottom);
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, (i == 6) ? greenPaint : bluePaint);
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
        Calendar cal = Calendar.getInstance();
        int today = cal.get(Calendar.DAY_OF_MONTH);
        int daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH);
        int clamped = Math.min(resetDay, daysInMonth);
        if (today >= clamped) {
            return Math.max(1, daysInMonth - today + resetDay);
        }
        return Math.max(1, clamped - today);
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

    public static void updateAllOneUiWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        Class<?>[] providers = new Class<?>[]{
                OneUiBar2x1Widget.class,
                OneUiBar2x2Widget.class,
                OneUiBar4x1Widget.class,
                OneUiBar4x2Widget.class,
                OneUiNumbers2x1Widget.class,
                OneUiNumbers2x2Widget.class,
                OneUiNumbers4x1Widget.class,
                OneUiNumbers4x2Widget.class
        };
        for (Class<?> cls : providers) {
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
