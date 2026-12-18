/*
 * Copyright (C) 2021 Dr.NooB
 *
 * This file is a part of Data Monitor <https://github.com/itsdrnoob/DataMonitor>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.drnoob.datamonitor.utils;

import static com.drnoob.datamonitor.core.Values.APP_DATA_USAGE_WARNING_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_NOTIFICATION_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.APP_DATA_USAGE_WARNING_NOTIFICATION_ID;
import static com.drnoob.datamonitor.core.Values.SESSION_TODAY;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getAppMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getTimePeriod;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.Manifest;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.core.app.NotificationManagerCompat;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.data.AppDataUsageModel;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.text.ParseException;
import java.util.List;
import java.util.Locale;

public class AppDataUsageMonitor extends Service {
    private static final String TAG = AppDataUsageMonitor.class.getSimpleName();

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /** The monitor's own ongoing notification, required for it to run as a foreground service. */
    // Kept above the per-app alert ids (190 + hash & 0x7FFF, so at most 32757) so the two
    // can never overwrite each other in the notification shade.
    private static final int MONITOR_NOTIFICATION_ID = 0x8000;

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundCompat();
        // Run the first check immediately; subsequent checks use the user's inexact interval.
        AlarmManager manager = (AlarmManager) getSystemService(ALARM_SERVICE);
        if (manager != null) {
            manager.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime(),
                    getMonitorPendingIntent(this));
        }
    }

    private void startForegroundCompat() {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this,
                DATA_USAGE_NOTIFICATION_CHANNEL_ID);
        builder.setSmallIcon(R.drawable.ic_mobile_data)
                .setContentTitle(getString(R.string.setup_app_data_usage_alert))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .setShowWhen(false);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(MONITOR_NOTIFICATION_ID, builder.build(),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(MONITOR_NOTIFICATION_ID, builder.build());
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        // The alarm is owned by the manifest receiver, not by this foreground service.
        // Keep it scheduled if Android reclaims the service while limits are still saved.
        super.onDestroy();
    }

    public static void stopMonitor(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(getMonitorPendingIntent(context));
        }
    }

    private static PendingIntent getMonitorPendingIntent(Context context) {
        Intent intent = new Intent(context, AppDataMonitor.class);
        return PendingIntent.getBroadcast(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Re-arms the app-limit check after the selected interval without requiring exact alarms. */
    public static void rescheduleMonitor(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(ALARM_SERVICE);
        if (manager == null) return;
        manager.cancel(getMonitorPendingIntent(context));
        String savedApps = SharedPreferences.getAppDataLimitPrefs(context)
                .getString("monitor_apps_list", null);
        if (savedApps == null || savedApps.trim().isEmpty() || "[]".equals(savedApps.trim())) {
            manager.cancel(getMonitorPendingIntent(context));
            return;
        }
        int interval = SharedPreferences.getAppDataLimitPrefs(context)
                .getInt("app_data_monitor_interval", 300000);
        manager.set(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + Math.max(60000, interval),
                getMonitorPendingIntent(context));
    }

    public static class AppDataMonitor extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            android.content.SharedPreferences appPrefs = SharedPreferences.getAppDataLimitPrefs(context);
            Type type = TypeToken.getParameterized(List.class, AppDataUsageModel.class).getType();
            Gson gson = new Gson();
            String s = appPrefs.getString("monitor_apps_list", null);
            List<AppDataUsageModel> list;
            try {
                list = gson.fromJson(s, type);
            } catch (RuntimeException invalidSavedList) {
                Log.w(TAG, "onReceive: saved app-limit list is invalid; stopping monitor", invalidSavedList);
                stopMonitor(context);
                context.stopService(new Intent(context, AppDataUsageMonitor.class));
                return;
            }
            if (list == null || list.isEmpty()) {
                stopMonitor(context);
                context.stopService(new Intent(context, AppDataUsageMonitor.class));
                return;
            }
            if (!com.drnoob.datamonitor.Common.hasUsageAccess(context)) {
                Log.w(TAG, "onReceive: usage access is missing, skipping this app-limit check");
                rescheduleMonitor(context);
                return;
            }
            final long periodEnd;
            try {
                periodEnd = getTimePeriod(context, SESSION_TODAY, 1)[1];
            } catch (ParseException e) {
                Log.w(TAG, "onReceive: unable to determine the current usage period; retrying later", e);
                rescheduleMonitor(context);
                return;
            }

            for (AppDataUsageModel appModel : list) {
                if (appModel == null || appModel.getPackageName() == null) {
                    Log.w(TAG, "onReceive: invalid monitored-app entry; skipping it");
                    continue;
                }

                String jsonText = appPrefs.getString(appModel.getPackageName(), null);
                if (jsonText == null) {
                    continue;
                }

                final String[] data;
                try {
                    data = gson.fromJson(jsonText, String[].class);
                } catch (RuntimeException parseError) {
                    Log.w(TAG, "onReceive: invalid saved limit for " + appModel.getPackageName(), parseError);
                    continue;
                }
                if (data == null || data.length < 3) {
                    Log.w(TAG, "onReceive: incomplete saved limit for " + appModel.getPackageName());
                    continue;
                }

                appModel.setDataLimit(data[1]);
                appModel.setDataType(data[2]);
                appModel.setIsAppsList(false);

                String isNotificationShown = data.length > 3 ? data[3] : "no";
                long shownPeriodEnd = 0L;
                if (data.length > 4) {
                    try {
                        shownPeriodEnd = Long.parseLong(data[4]);
                    } catch (NumberFormatException ignored) {
                        shownPeriodEnd = 0L;
                    }
                }
                if (shownPeriodEnd != periodEnd) {
                    isNotificationShown = "no";
                }

                try {
                    ApplicationInfo appInfo = context.getPackageManager()
                            .getApplicationInfo(appModel.getPackageName(), 0);
                    Long[] appUsage = getAppMobileDataUsage(context, appInfo.uid, SESSION_TODAY);
                    if (appUsage == null || appUsage.length < 3
                            || appUsage[0] == null || appUsage[1] == null || appUsage[2] == null) {
                        Log.w(TAG, "onReceive: NetworkStats returned an incomplete usage snapshot");
                        continue;
                    }

                    // Compare raw bytes rather than rounded, locale-formatted display text.
                    boolean limitInGb = "1".equals(appModel.getDataType());
                    double limitBytes = AppDataLimitCalculator.toBytes(appModel.getDataLimit(), limitInGb);
                    long usedBytes = appUsage[2];

                    if (AppDataLimitCalculator.isLimitReached(usedBytes, limitBytes)
                            && "no".equals(isNotificationShown)) {
                        String unit = context.getString(
                                limitInGb ? R.string.data_type_gb : R.string.data_type_mb);
                        String limitText = appModel.getDataLimit() + " " + unit;
                        double divisor = limitInGb ? 1073741824d : 1048576d;
                        String usedText = String.format(Locale.getDefault(), "%.2f", usedBytes / divisor)
                                + " " + unit;

                        if (showNotification(context, appModel.getAppName(), appModel.getPackageName(),
                                usedText, limitText)) {
                            String[] updatedData = new String[]{
                                    data[0], data[1], data[2], "yes", String.valueOf(periodEnd)
                            };
                            appPrefs.edit().putString(appModel.getPackageName(),
                                    gson.toJson(updatedData, String[].class)).apply();
                        }
                    }

                    Log.d(TAG, "App limit check: " + appModel.getPackageName()
                            + ", used bytes=" + usedBytes + ", limit bytes=" + (long) limitBytes);
                } catch (RemoteException | ParseException | PackageManager.NameNotFoundException
                         | NumberFormatException e) {
                    Log.w(TAG, "onReceive: app limit check failed for " + appModel.getPackageName(), e);
                } catch (SecurityException e) {
                    Log.w(TAG, "onReceive: usage access was revoked during the check", e);
                }
            }

            setRepeating(context);
        }

        private boolean showNotification(Context context, String appName, String packageName, String used, String limit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, APP_DATA_USAGE_WARNING_CHANNEL_ID);
            builder.setContentTitle(context.getString(R.string.title_data_warning_notification))
                    .setContentText(context.getString(R.string.body_app_data_limit_reached, appName, used, limit))
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setSmallIcon(R.drawable.ic_info)
                    .setVibrate(new long[]{0, 100, 1000, 300});
            NotificationManagerCompat managerCompat = NotificationManagerCompat.from(context);
            managerCompat.notify(APP_DATA_USAGE_WARNING_NOTIFICATION_ID + (packageName.hashCode() & 0x7FFF), builder.build());
            return true;
        }

        private static void setRepeating(Context context) {
            rescheduleMonitor(context);
        }

    }
}
