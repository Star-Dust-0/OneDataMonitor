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
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getAppsMobileDataUsageMap;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getTimePeriod;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.Manifest;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;
import android.util.SparseLongArray;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.core.app.NotificationManagerCompat;

import com.drnoob.datamonitor.Common;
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
    private static final AppDataMonitor appDataMonitor = new AppDataMonitor();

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
        startMonitor(this);
        AppExecutors.io().execute(() -> AppDataMonitor.checkAppsNow(getApplicationContext()));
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
        super.onDestroy();
        stopMonitor(this);
        cancelRepeating(this);
    }

    public static void startMonitor(Context context) {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.setPriority(100);
        // The boot-completed broadcast is only delivered to a manifest-declared receiver, so a
        // runtime registration that asks for it never receives it.
        intentFilter.addAction(Intent.ACTION_SCREEN_ON);
        // targetSdk 36: a receiver registered at runtime has to declare its export state.
        ContextCompat.registerReceiver(
                context.getApplicationContext(),
                appDataMonitor,
                intentFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
        );
    }

    public static void stopMonitor(Context context) {
        try {
            context.getApplicationContext().unregisterReceiver(appDataMonitor);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void cancelRepeating(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(ALARM_SERVICE);
        if (manager != null) {
            Intent intent = new Intent(context, AppDataUsageMonitor.AppDataMonitor.class);
            PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            manager.cancel(pendingIntent);
        }
    }

    /** Re-arms the app-limit check after the user changes the monitor interval in Settings. */
    public static void rescheduleMonitor(Context context) {
        if (context == null) {
            return;
        }
        cancelRepeating(context);
        if (Common.isScreenInteractive(context)) {
            AppDataMonitor.setRepeating(context);
        }
    }

    public static class AppDataMonitor extends BroadcastReceiver {
        private static final Type LIST_TYPE = TypeToken.getParameterized(List.class, AppDataUsageModel.class).getType();
        private static final Gson GSON = new Gson();

        @Override
        public void onReceive(Context rawContext, Intent intent) {
            final Context appContext = rawContext.getApplicationContext();
            final PendingResult pendingResult = goAsync();
            AppExecutors.io().execute(() -> {
                try {
                    checkAppsNow(appContext);
                } finally {
                    pendingResult.finish();
                }
            });
        }

        static void checkAppsNow(Context rawContext) {
            Context context = LocaleHelper.wrap(rawContext);
            if (!Common.hasUsageAccess(context)) {
                // The per-app read below would throw for every app in the list. Skip this tick and
                // say why; the receiver is called again on the next schedule.
                Log.w(TAG, "checkAppsNow: usage access is missing, skipping the app monitor check");
                return;
            }
            android.content.SharedPreferences appLimitPrefs = SharedPreferences.getAppDataLimitPrefs(context);
            String s = appLimitPrefs.getString("monitor_apps_list", null);
            List<AppDataUsageModel> list = GSON.fromJson(s, LIST_TYPE);
            if (list == null || list.isEmpty()) {
                stopMonitor(context);
                cancelRepeating(context);
                return;
            }

            long periodEnd = 0L;
            SparseLongArray usageByUid;
            try {
                periodEnd = getTimePeriod(context, SESSION_TODAY, 1)[1];
                // Single native NetworkStatsManager pass for ALL monitored apps instead of 2*N queries.
                usageByUid = getAppsMobileDataUsageMap(context, SESSION_TODAY);
            } catch (ParseException | RemoteException e) {
                e.printStackTrace();
                return;
            }

            PackageManager pm = context.getPackageManager();
            for (int i = 0; i < list.size(); i++) {
                AppDataUsageModel model = list.get(i);
                String jsonText = appLimitPrefs.getString(model.getPackageName(), null);
                if (jsonText == null) {
                    continue;
                }
                String[] data = GSON.fromJson(jsonText, String[].class);
                if (data == null || data.length < 3) {
                    continue;
                }
                model.setDataLimit(data[1]);
                model.setDataType(data[2]);
                model.setIsAppsList(false);
                String isNotificationShown = data.length > 3 ? data[3] : "no";
                long shownPeriodEnd = 0L;
                if (data.length > 4) {
                    try {
                        shownPeriodEnd = Long.parseLong(data[4]);
                    } catch (NumberFormatException e) {
                        shownPeriodEnd = 0L;
                    }
                }
                // The flag only holds for the period it was set in; when the session
                // window rolls over the app is alerted again in the new period.
                if (shownPeriodEnd != periodEnd) {
                    isNotificationShown = "no";
                }

                try {
                    int uid = pm.getApplicationInfo(model.getPackageName(), 0).uid;
                    long totalBytes = usageByUid.get(uid, 0L);

                    boolean limitInGb = "1".equals(model.getDataType());
                    double limitBytes = AppDataLimitCalculator.toBytes(model.getDataLimit(), limitInGb);
                    double totalDataUsedMB = totalBytes / (1024.0 * 1024.0);

                    if (AppDataLimitCalculator.isLimitReached(totalBytes, limitBytes) && "no".equals(isNotificationShown)) {
                        String limitText = model.getDataLimit() + " " + context.getString(
                                limitInGb ? R.string.data_type_gb : R.string.data_type_mb);
                        String usedText = String.format(Locale.getDefault(), "%.2f",
                                limitInGb ? totalDataUsedMB / 1024.0 : totalDataUsedMB)
                                + " " + context.getString(limitInGb ? R.string.data_type_gb : R.string.data_type_mb);
                        if (showNotification(context, model.getAppName(), model.getPackageName(), usedText, limitText)) {
                            data = new String[]{data[0], data[1], data[2], "yes", String.valueOf(periodEnd)};
                            appLimitPrefs.edit().putString(model.getPackageName(), GSON.toJson(data, String[].class)).apply();
                        }
                    }
                } catch (PackageManager.NameNotFoundException | NumberFormatException e) {
                    e.printStackTrace();
                }
            }

            if (Common.isScreenInteractive(context)) {
                setRepeating(context);
            }
        }

        private static boolean showNotification(Context context, String appName, String packageName, String used, String limit) {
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
            Intent intent = new Intent(context, AppDataUsageMonitor.AppDataMonitor.class);
            PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager manager = (AlarmManager) context.getSystemService(ALARM_SERVICE);
            int userInterval = SharedPreferences.getAppDataLimitPrefs(context)
                    .getInt("app_data_monitor_interval", 300000);
            long delayMs = Math.max(60_000L, userInterval);
            Common.setInexactCompat(manager, AlarmManager.RTC,
                    System.currentTimeMillis() + delayMs, 15_000L, pendingIntent);
        }
    }
}
