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

import static com.drnoob.datamonitor.Common.postNotification;
import static com.drnoob.datamonitor.core.Values.DATA_LIMIT;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_NOTIFICATION_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_NOTIFICATION_ID;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_NOTIFICATION_NOTIFICATION_GROUP;
import static com.drnoob.datamonitor.core.Values.NOTIFICATION_MOBILE_DATA;
import static com.drnoob.datamonitor.core.Values.NOTIFICATION_REFRESH_INTERVAL;
import static com.drnoob.datamonitor.core.Values.NOTIFICATION_WIFI;
import static com.drnoob.datamonitor.core.Values.SESSION_TODAY;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.formatData;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceWifiDataUsage;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.Common;
import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.ui.activities.MainActivity;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NotificationService extends Service {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    private static final String TAG = NotificationService.class.getSimpleName();
    private static final ExecutorService sExecutor = Executors.newSingleThreadExecutor();
    private static final ConcurrentHashMap<Integer, Integer> sPercentIconCache = new ConcurrentHashMap<>();
    private AlarmManager mAlarmManager;
    private Intent mUpdaterIntent;
    private PendingIntent mUpdaterPendingIntent;
    NotificationUpdater updater = new NotificationUpdater();

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onCreate() {
        super.onCreate();

        android.content.SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        boolean isChecked = prefs.getBoolean("setup_notification", false);
        boolean isCombined = prefs.getBoolean("combine_notifications", false);
        if (isChecked && !isCombined) {
            mAlarmManager = (AlarmManager) getSystemService(ALARM_SERVICE);
            mUpdaterIntent = new Intent(this, NotificationUpdater.class);
            mUpdaterPendingIntent = PendingIntent.getBroadcast(this, 0, mUpdaterIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Intent intent = new Intent(this, MainActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);

            boolean showOnLockscreen = prefs.getBoolean("lockscreen_notification", false);

            NotificationCompat.Builder builder = new NotificationCompat.Builder(this,
                    DATA_USAGE_NOTIFICATION_CHANNEL_ID);
            builder.setSmallIcon(R.drawable.ic_mobile_data);
            builder.setOngoing(true);
            builder.setPriority(NotificationCompat.PRIORITY_LOW);
            builder.setContentTitle(getString(R.string.title_data_usage_notification, getString(R.string.body_data_usage_notification_loading)));
            builder.setContentText(getString(R.string.body_data_usage_notification_loading));
            builder.setShowWhen(false);
            builder.setVisibility(showOnLockscreen ? NotificationCompat.VISIBILITY_PUBLIC : NotificationCompat.VISIBILITY_SECRET);
            builder.setContentIntent(pendingIntent);
            builder.setAutoCancel(false);
            builder.setGroup(DATA_USAGE_NOTIFICATION_NOTIFICATION_GROUP);

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(DATA_USAGE_NOTIFICATION_ID, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                }
                else {
                    startForeground(DATA_USAGE_NOTIFICATION_ID, builder.build());
                }
                startUpdater(getApplicationContext());
            }
            catch (Exception e) {
                e.printStackTrace();
            }

            // Trigger an immediate refresh on the background executor without waking AlarmManager.
            sExecutor.execute(() -> NotificationUpdater.refreshNow(getApplicationContext()));
        }
        else {
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        stopUpdater(getApplicationContext());
        if (mAlarmManager != null && mUpdaterPendingIntent != null) {
            mAlarmManager.cancel(mUpdaterPendingIntent);
        }
    }

    private void startUpdater(Context context) {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(Intent.ACTION_BOOT_COMPLETED);
        intentFilter.addAction(Intent.ACTION_SCREEN_ON);
        intentFilter.setPriority(100);
        context.registerReceiver(updater, intentFilter);
        Log.d(TAG, "startUpdater: started");
    }

    public void stopUpdater(Context context) {
        try {
            context.unregisterReceiver(updater);
            Log.d(TAG, "stopUpdater: stopped");
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static class NotificationUpdater extends BroadcastReceiver {
        private static final String TAG = NotificationUpdater.class.getSimpleName();

        @Override
        public void onReceive(Context rawContext, Intent intent) {
            final Context appContext = rawContext.getApplicationContext();
            final PendingResult pendingResult = goAsync();
            sExecutor.execute(() -> {
                try {
                    refreshNow(appContext);
                } finally {
                    pendingResult.finish();
                }
            });
        }

        static void refreshNow(Context rawContext) {
            Context context = LocaleHelper.wrap(rawContext);
            android.content.SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            boolean isChecked = prefs.getBoolean("setup_notification", false);
            boolean isCombined = prefs.getBoolean("combine_notifications", false);

            if (!isChecked || isCombined) {
                Log.d(TAG, "refreshNow: disabled, skipping");
                return;
            }
            if (!Common.hasUsageAccess(context)) {
                Log.w(TAG, "refreshNow: usage access missing");
                return;
            }

            float dataLimit = prefs.getFloat(DATA_LIMIT, -1f);
            boolean showPercent = dataLimit > 0f;
            int percent = 0;

            boolean showMobileData = prefs.getBoolean(NOTIFICATION_MOBILE_DATA, true);
            boolean showWifi = prefs.getBoolean(NOTIFICATION_WIFI, true);
            boolean alwaysShowTotal = prefs.getBoolean("always_show_total", false);

            String mobileDataUsage = "";
            String wifiDataUsage = "";
            String totalDataUsage = context.getString(R.string.title_data_usage_notification,
                    context.getString(R.string.body_data_usage_notification_loading));

            try {
                Long[] mobile = getDeviceMobileDataUsage(context, SESSION_TODAY, 1);
                String[] mobileData = formatData(mobile[0], mobile[1]);

                Long[] wifi = getDeviceWifiDataUsage(context, SESSION_TODAY);
                String[] wifiData = formatData(wifi[0], wifi[1]);

                long totalSent = mobile[0] + wifi[0];
                long totalReceived = mobile[1] + wifi[1];

                if (!alwaysShowTotal) {
                    if (!showMobileData) {
                        totalSent -= mobile[0];
                        totalReceived -= mobile[1];
                    }
                    if (!showWifi) {
                        totalSent -= wifi[0];
                        totalReceived -= wifi[1];
                    }
                }

                String[] total = formatData(Math.max(0L, totalSent), Math.max(0L, totalReceived));
                totalDataUsage = context.getResources().getString(R.string.title_data_usage_notification, total[2]);
                mobileDataUsage = context.getResources().getString(R.string.notification_mobile_data_usage,
                        mobileData[2]);
                wifiDataUsage = context.getResources().getString(R.string.notification_wifi_data_usage,
                        wifiData[2]);

                if (showPercent) {
                    double mobileMB = mobile[2] / (1024.0 * 1024.0);
                    percent = mobileMB >= dataLimit ? 100 : (int) Math.min(100, Math.max(0, (mobileMB / dataLimit) * 100.0));
                }
            } catch (Exception e) {
                e.printStackTrace();
            }

            Intent activityIntent = new Intent(context, MainActivity.class);
            activityIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, activityIntent, PendingIntent.FLAG_IMMUTABLE);

            boolean showOnLockscreen = prefs.getBoolean("lockscreen_notification", false);

            NotificationCompat.Builder builder = new NotificationCompat.Builder(context,
                    DATA_USAGE_NOTIFICATION_CHANNEL_ID);
            if (showPercent) {
                int iconResID = resolvePercentIcon(context, percent);
                builder.setSmallIcon(IconCompat.createWithResource(context, iconResID));
            } else {
                builder.setSmallIcon(R.drawable.ic_mobile_data);
            }
            builder.setOngoing(true);
            builder.setPriority(NotificationCompat.PRIORITY_LOW);
            builder.setContentTitle(totalDataUsage);
            if (showMobileData && showWifi) {
                builder.setStyle(new NotificationCompat.InboxStyle()
                        .addLine(mobileDataUsage)
                        .addLine(wifiDataUsage));
            } else if (showWifi) {
                builder.setContentText(wifiDataUsage);
            } else if (showMobileData) {
                builder.setContentText(mobileDataUsage);
            }
            builder.setContentIntent(pendingIntent);
            builder.setAutoCancel(false);
            builder.setShowWhen(false);
            builder.setVisibility(showOnLockscreen ? NotificationCompat.VISIBILITY_PUBLIC : NotificationCompat.VISIBILITY_SECRET);
            builder.setGroup(DATA_USAGE_NOTIFICATION_NOTIFICATION_GROUP);

            NotificationManagerCompat managerCompat = NotificationManagerCompat.from(context);
            postNotification(context, managerCompat, builder, DATA_USAGE_NOTIFICATION_ID);

            // Only schedule the next periodic refresh while the screen is awake.
            // When the screen is off, ACTION_SCREEN_ON will immediately refresh and resume.
            if (Common.isScreenInteractive(context)) {
                setRepeating(context);
            }
        }

        private static int resolvePercentIcon(Context context, int percent) {
            int clamped = Math.max(0, Math.min(100, percent));
            Integer cached = sPercentIconCache.get(clamped);
            if (cached != null) {
                return cached;
            }
            int resId = context.getResources().getIdentifier(
                    "ic_data_usage_percent_" + clamped, "drawable", context.getPackageName());
            if (resId == 0) {
                resId = R.drawable.ic_mobile_data;
            }
            sPercentIconCache.put(clamped, resId);
            return resId;
        }

        private static void setRepeating(Context context) {
            Intent i = new Intent(context, NotificationUpdater.class);
            PendingIntent pi = PendingIntent.getBroadcast(context, 0, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            AlarmManager alarmManager = (AlarmManager) context.getSystemService(ALARM_SERVICE);
            int elapsedTime = PreferenceManager.getDefaultSharedPreferences(context)
                    .getInt(NOTIFICATION_REFRESH_INTERVAL, 300000);
            Common.setInexactCompat(alarmManager, AlarmManager.RTC,
                    System.currentTimeMillis() + elapsedTime, 15_000L, pi);
        }
    }

    public static class NotificationRemover extends BroadcastReceiver {
        private static final String TAG = com.drnoob.datamonitor.utils.NotificationService.class.getSimpleName();
        private static final int DATA_USAGE_NOTIFICATION_ID = 0x45;

        @Override
        public void onReceive(Context context, Intent intent) {
            Log.d(TAG, "onReceive: remove ");

            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            manager.cancel(DATA_USAGE_NOTIFICATION_ID);
        }
    }
}
