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
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.formatData;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getAppMobileDataUsage;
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
import android.content.pm.ApplicationInfo;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.RemoteException;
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
import java.util.ArrayList;
import java.util.List;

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
    private static final String ACTION_CHECK_APP_LIMITS = "com.drnoob.datamonitor.action.CHECK_APP_LIMITS";

    @Override
    public void onCreate() {
        super.onCreate();
        startForegroundCompat();
        startMonitor(this);
        // Run the first check immediately; subsequent checks use the user's inexact interval.
        sendBroadcast(new Intent(this, AppDataMonitor.class).setAction(ACTION_CHECK_APP_LIMITS));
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
    }

    public static void startMonitor(Context context) {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.setPriority(100);
        intentFilter.addAction(Intent.ACTION_BOOT_COMPLETED);
        intentFilter.addAction(Intent.ACTION_SCREEN_ON);
        intentFilter.addAction(ACTION_CHECK_APP_LIMITS);
        try {
            context.registerReceiver(appDataMonitor, intentFilter);
        } catch (IllegalArgumentException alreadyRegistered) {
            Log.d(TAG, "startMonitor: receiver already registered");
        }
    }

    public static void stopMonitor(Context context) {
        AlarmManager manager = (AlarmManager) context.getSystemService(ALARM_SERVICE);
        if (manager != null) {
            manager.cancel(getMonitorPendingIntent(context));
        }
        try {
            context.unregisterReceiver(appDataMonitor);
        } catch (IllegalArgumentException notRegistered) {
            Log.d(TAG, "stopMonitor: receiver was not registered");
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
        int interval = SharedPreferences.getAppDataLimitPrefs(context)
                .getInt("app_data_monitor_interval", 300000);
        manager.set(AlarmManager.RTC, System.currentTimeMillis() + Math.max(60000, interval),
                getMonitorPendingIntent(context));
    }

    public static class AppDataMonitor extends BroadcastReceiver {
        List<AppDataUsageModel> mList = new ArrayList<>();

        @Override
        public void onReceive(Context context, Intent intent) {
            android.content.SharedPreferences appPrefs = SharedPreferences.getAppDataLimitPrefs(context);
            Type type = TypeToken.getParameterized(List.class, AppDataUsageModel.class).getType();
            Gson gson = new Gson();
            String s = appPrefs.getString("monitor_apps_list", null);
            List<AppDataUsageModel> list = gson.fromJson(s, type);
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
            AppDataUsageModel model = null;
            {
                    long periodEnd = 0L;
                    try {
                        periodEnd = getTimePeriod(context, SESSION_TODAY, 1)[1];
                    } catch (ParseException e) {
                        e.printStackTrace();
                    }
                    for (int i = 0; i < list.size(); i++) {
                        String jsonText = appPrefs.getString(list.get(i).getPackageName(), null);
                        if (jsonText != null) {
                            String[] data = gson.fromJson(jsonText, String[].class);
                            model = list.get(i);
                            model.setDataLimit(data[1]);
                            model.setDataType(data[2]);
                            model.setIsAppsList(false);
                            String isNotificationShown;
                            if (data.length > 3) {
                                isNotificationShown = data[3];
                            }
                            else {
                                isNotificationShown = "no";
                            }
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
                                ApplicationInfo appInfo = context.getPackageManager()
                                        .getApplicationInfo(list.get(i).getPackageName(), 0);
                                Long[] appUsage = getAppMobileDataUsage(context, appInfo.uid, SESSION_TODAY);
                                String totalData = formatData(appUsage[0], appUsage[1])[2];
                                String totalDataType = totalData.split("\\s+")[1];
                                Float totalDataUsed = Float.parseFloat(totalData.split("\\s+")[0]);
                                // The limit is stored as the text the reader typed, and the input
                                // accepts decimals (layout_app_data_limit_add.xml, numberDecimal),
                                // so this was a NumberFormatException waiting for "1.5".
                                float dataLimit = Float.parseFloat(model.getDataLimit());

                                if (totalDataType.equals(context.getString(R.string.data_type_gb))) {
                                    totalDataUsed = totalDataUsed * 1024;
                                }
                                if (model.getDataType().equals("1")) {
                                    dataLimit = dataLimit * 1024;
                                }

                                if (totalDataUsed >= dataLimit) {
                                    if (isNotificationShown.equals("no")) {
                                        // The reader typed the limit, so the usage is rendered in the
                                        // limit's own unit and the two numbers compare at a glance.
                                        boolean limitInGb = model.getDataType().equals("1");
                                        String limitText = model.getDataLimit() + " " + context.getString(
                                                limitInGb ? R.string.data_type_gb : R.string.data_type_mb);
                                        String usedText = String.format("%.2f", limitInGb ? totalDataUsed / 1024f : totalDataUsed)
                                                + " " + context.getString(limitInGb ? R.string.data_type_gb : R.string.data_type_mb);
                                        if (showNotification(context, model.getAppName(), model.getPackageName(), usedText, limitText)) {
                                            data = new String[] {data[0], data[1], data[2], "yes", String.valueOf(periodEnd)};
                                            jsonText = gson.toJson(data, String[].class);
                                            appPrefs.edit().putString(model.getPackageName(), jsonText).apply();
                                        }
                                    }
                                    else {

                                    }

                                }



                                Log.e(TAG, "onReceive: " + totalDataUsed + " " + model.getDataLimit() + "  " + model.getDataType() );

                            } catch (RemoteException e) {
                                e.printStackTrace();
                            } catch (ParseException e) {
                                e.printStackTrace();
                            } catch (PackageManager.NameNotFoundException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                    setRepeating(context);
                }
            }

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

        private void restartMonitor(Context context) {
            Intent intent = new Intent(context, AppDataUsageMonitor.AppDataMonitor.class);
            PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_ONE_SHOT|PendingIntent.FLAG_IMMUTABLE);
            AlarmManager manager = (AlarmManager) context.getSystemService(ALARM_SERVICE);
            com.drnoob.datamonitor.Common.setExactCompat(manager, AlarmManager.RTC, System.currentTimeMillis(), pendingIntent);
        }
    }
}
