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
import static com.drnoob.datamonitor.core.Values.ICON_DATA_USAGE;
import static com.drnoob.datamonitor.core.Values.ICON_NETWORK_SPEED;
import static com.drnoob.datamonitor.core.Values.NETWORK_SIGNAL_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.NETWORK_SIGNAL_NOTIFICATION_GROUP;
import static com.drnoob.datamonitor.core.Values.NETWORK_SIGNAL_NOTIFICATION_ID;
import static com.drnoob.datamonitor.core.Values.NOTIFICATION_MOBILE_DATA;
import static com.drnoob.datamonitor.core.Values.NOTIFICATION_REFRESH_INTERVAL;
import static com.drnoob.datamonitor.core.Values.NOTIFICATION_WIFI;
import static com.drnoob.datamonitor.core.Values.SESSION_TODAY;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.formatData;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceWifiDataUsage;

import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TrafficStats;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.Toast;

import dev.oneuiproject.oneui.widget.SemToast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.ui.activities.MainActivity;

import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class CompoundNotification extends Service {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    private static final String TAG = CompoundNotification.class.getSimpleName();

    public static volatile boolean isServiceRunning;
    private static volatile WeakReference<CompoundNotification> sInstanceRef = new WeakReference<>(null);

    private ScheduledFuture<?> mScheduledTask;
    public long previousTotalBytes, previousUpBytes, previousDownBytes;
    private Intent mActivityIntent;
    private PendingIntent mActivityPendingIntent;
    private NotificationCompat.Builder mBuilder;
    private final CompoundNotificationReceiver compoundNotificationReceiver = new CompoundNotificationReceiver();
    private NetworkChangeMonitor mNetworkChangeMonitor;
    private volatile boolean isNetworkConnected;
    private volatile boolean isTaskPaused = false;
    private volatile boolean isNotificationReceiverRegistered = false;
    private String mobileDataUsage, wifiDataUsage, totalDataUsage;
    private IconCompat dataUsageIcon, networkSpeedIcon;
    private String dataUsageIconKey = "default";
    private final ConcurrentHashMap<Network, LinkProperties> linkPropertiesHashMap = new ConcurrentHashMap<>();
    private volatile boolean serviceRestart = true;

    // Cached hot-path SharedPreferences values updated via listener (zero per-second lookups)
    private SharedPreferences sharedPreferences;
    private volatile boolean prefCombineNotifications;
    private volatile boolean prefLockscreenNotification;
    private volatile boolean prefAutoHideNetworkSpeed;
    private volatile boolean prefShowMobileData = true;
    private volatile boolean prefShowWifi = true;
    private volatile String prefCombinedNotificationIcon = ICON_NETWORK_SPEED;
    private volatile int prefRefreshIntervalSec = 300;
    private volatile float prefDataLimit = -1f;

    private final SharedPreferences.OnSharedPreferenceChangeListener prefChangeListener = (prefs, key) -> {
        if (key == null) {
            refreshCachedPrefs(prefs);
            resetLastPostedState();
            return;
        }
        switch (key) {
            case "combine_notifications":
                prefCombineNotifications = prefs.getBoolean("combine_notifications", false);
                break;
            case "lockscreen_notification":
                prefLockscreenNotification = prefs.getBoolean("lockscreen_notification", false);
                resetLastPostedState();
                break;
            case "auto_hide_network_speed":
                prefAutoHideNetworkSpeed = prefs.getBoolean("auto_hide_network_speed", false);
                resetLastPostedState();
                break;
            case NOTIFICATION_MOBILE_DATA:
                prefShowMobileData = prefs.getBoolean(NOTIFICATION_MOBILE_DATA, true);
                resetLastPostedState();
                break;
            case NOTIFICATION_WIFI:
                prefShowWifi = prefs.getBoolean(NOTIFICATION_WIFI, true);
                resetLastPostedState();
                break;
            case "combined_notification_icon":
                prefCombinedNotificationIcon = prefs.getString("combined_notification_icon", ICON_NETWORK_SPEED);
                if (prefCombinedNotificationIcon == null) {
                    prefCombinedNotificationIcon = ICON_NETWORK_SPEED;
                }
                resetLastPostedState();
                break;
            case NOTIFICATION_REFRESH_INTERVAL:
                prefRefreshIntervalSec = Math.max(1, prefs.getInt(NOTIFICATION_REFRESH_INTERVAL, 300000) / 1000);
                break;
            case DATA_LIMIT:
                prefDataLimit = prefs.getFloat(DATA_LIMIT, -1f);
                resetLastPostedState();
                break;
            default:
                break;
        }
    };

    // Last posted notification state for idle/change-detection suppression
    private volatile String lastSpeedText;
    private String lastDownText;
    private String lastUpText;
    private String lastUsageText;
    private String lastMobileUsageText;
    private String lastWifiUsageText;
    private String lastIconKey;
    private Boolean lastLockscreenVisibility;
    private Integer lastSpeedVisibility;
    private Boolean lastShowMobileData;
    private Boolean lastShowWifi;

    private void refreshCachedPrefs(SharedPreferences prefs) {
        prefCombineNotifications = prefs.getBoolean("combine_notifications", false);
        prefLockscreenNotification = prefs.getBoolean("lockscreen_notification", false);
        prefAutoHideNetworkSpeed = prefs.getBoolean("auto_hide_network_speed", false);
        prefShowMobileData = prefs.getBoolean(NOTIFICATION_MOBILE_DATA, true);
        prefShowWifi = prefs.getBoolean(NOTIFICATION_WIFI, true);
        String iconPref = prefs.getString("combined_notification_icon", ICON_NETWORK_SPEED);
        prefCombinedNotificationIcon = iconPref != null ? iconPref : ICON_NETWORK_SPEED;
        prefRefreshIntervalSec = Math.max(1, prefs.getInt(NOTIFICATION_REFRESH_INTERVAL, 300000) / 1000);
        prefDataLimit = prefs.getFloat(DATA_LIMIT, -1f);
    }

    private synchronized void cancelScheduledTask() {
        if (mScheduledTask != null) {
            mScheduledTask.cancel(false);
            mScheduledTask = null;
        }
    }

    private synchronized void resetLastPostedState() {
        lastSpeedText = null;
        lastDownText = null;
        lastUpText = null;
        lastUsageText = null;
        lastMobileUsageText = null;
        lastWifiUsageText = null;
        lastIconKey = null;
        lastLockscreenVisibility = null;
        lastSpeedVisibility = null;
        lastShowMobileData = null;
        lastShowWifi = null;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public CompoundNotification() {
        // Empty constructor
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstanceRef = new WeakReference<>(this);
        resetLastPostedState();

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        refreshCachedPrefs(sharedPreferences);
        sharedPreferences.registerOnSharedPreferenceChangeListener(prefChangeListener);

        previousDownBytes = 0L;
        previousUpBytes = 0L;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            synchronized (linkPropertiesHashMap) {
                for (LinkProperties linkProperties : linkPropertiesHashMap.values()) {
                    final String iface = linkProperties.getInterfaceName();
                    if (iface == null) {
                        continue;
                    }
                    previousUpBytes += TrafficStats.getTxBytes(iface);
                    previousDownBytes += TrafficStats.getRxBytes(iface);
                }
            }
        } else {
            previousDownBytes = TrafficStats.getTotalRxBytes();
            previousUpBytes = TrafficStats.getTotalTxBytes();
        }
        previousTotalBytes = previousDownBytes + previousUpBytes;

        mActivityIntent = new Intent(Intent.ACTION_MAIN);
        mActivityIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        mActivityIntent.setComponent(new ComponentName(getPackageName(), MainActivity.class.getName()));
        mActivityPendingIntent = PendingIntent.getActivity(this, 0, mActivityIntent,
                PendingIntent.FLAG_IMMUTABLE);
        mBuilder = new NotificationCompat.Builder(this, NETWORK_SIGNAL_CHANNEL_ID);
        mNetworkChangeMonitor = new NetworkChangeMonitor(this);
        mNetworkChangeMonitor.startMonitor();

        totalDataUsage = getString(R.string.title_data_usage_notification,
                getString(R.string.body_data_usage_notification_loading));
        mobileDataUsage = getString(R.string.notification_mobile_data_usage,
                getString(R.string.body_data_usage_notification_loading));
        wifiDataUsage = getString(R.string.notification_wifi_data_usage,
                getString(R.string.body_data_usage_notification_loading));

        RemoteViews initialContentView = new RemoteViews(getPackageName(), R.layout.layout_data_usage_notification);
        RemoteViews initialBigContentView = new RemoteViews(getPackageName(), R.layout.layout_data_usage_notification_expanded);

        initialContentView.setTextViewText(R.id.data_usage_title, totalDataUsage);
        initialContentView.setTextViewText(R.id.network_speed_title, getString(R.string.network_speed_title, "0 KB/s"));

        initialBigContentView.setTextViewText(R.id.data_usage_title, totalDataUsage);
        initialBigContentView.setTextViewText(R.id.data_usage_mobile, mobileDataUsage);
        initialBigContentView.setTextViewText(R.id.data_usage_wifi, wifiDataUsage);
        initialBigContentView.setTextViewText(R.id.network_speed_title, getString(R.string.network_speed_title, "0 KB/s"));
        initialBigContentView.setTextViewText(R.id.network_speed_upload, getString(R.string.network_speed_upload, "0 KB/s"));
        initialBigContentView.setTextViewText(R.id.network_speed_download, getString(R.string.network_speed_download, "0 KB/s"));

        mBuilder.setSmallIcon(StatusBarIconRenderer.createSpeedIcon(this, "0 KB/s"));
        mBuilder.setContentTitle(getString(R.string.app_name));
        mBuilder.setOngoing(true);
        mBuilder.setPriority(NotificationCompat.PRIORITY_DEFAULT);
        mBuilder.setStyle(new NotificationCompat.DecoratedCustomViewStyle());
        mBuilder.setShowWhen(false);
        if (prefLockscreenNotification) {
            mBuilder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        } else {
            mBuilder.setVisibility(NotificationCompat.VISIBILITY_SECRET);
        }
        mBuilder.setContentIntent(mActivityPendingIntent);
        mBuilder.setAutoCancel(false);
        mBuilder.setGroup(NETWORK_SIGNAL_NOTIFICATION_GROUP);
        mBuilder.setCustomContentView(initialContentView);
        mBuilder.setCustomBigContentView(initialBigContentView);
        mBuilder.setSortKey("0");
        mBuilder.setDefaults(NotificationCompat.DEFAULT_ALL);
        mBuilder.setOnlyAlertOnce(true);
        mBuilder.setSound(Uri.EMPTY);

        if (isServiceRunning) {
            return;
        }

        startScheduledLoop(false);

        if (!isNotificationReceiverRegistered && !isTaskPaused) {
            registerNetworkReceiver();
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NETWORK_SIGNAL_NOTIFICATION_ID, mBuilder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NETWORK_SIGNAL_NOTIFICATION_ID, mBuilder.build());
            }
            isServiceRunning = true;
        } catch (Exception e) {
            Log.e(TAG, "onCreate: startForeground failed", e);
        }
    }

    private void startScheduledLoop(boolean restart) {
        serviceRestart = restart;
        resetLastPostedState();
        cancelScheduledTask();
        final AtomicInteger interval = new AtomicInteger(0);
        mScheduledTask = AppExecutors.scheduled().scheduleAtFixedRate(() -> {
            try {
                if (prefCombineNotifications) {
                    int current = interval.getAndIncrement();
                    updateNotification(current);
                    serviceRestart = false;
                    int elapsedTime = prefRefreshIntervalSec;
                    if (interval.get() > elapsedTime) {
                        interval.set(1);
                    }
                } else {
                    Log.d(TAG, "run: aborted");
                    cancelScheduledTask();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(Service.STOP_FOREGROUND_REMOVE);
                    } else {
                        stopForeground(true);
                    }
                    stopSelf();
                }
            } catch (Throwable t) {
                Log.e(TAG, "tick failed", t);
            }
        }, 0, 1, TimeUnit.SECONDS);
    }

    @Override
    public void onDestroy() {
        Log.d(TAG, "onDestroy: stopped");
        cancelScheduledTask();
        if (sharedPreferences != null) {
            sharedPreferences.unregisterOnSharedPreferenceChangeListener(prefChangeListener);
            sharedPreferences = null;
        }
        if (mNetworkChangeMonitor != null) {
            mNetworkChangeMonitor.stopMonitor();
            mNetworkChangeMonitor = null;
        }
        unregisterNetworkReceiver();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(Service.STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        isServiceRunning = false;
        mBuilder = null;
        sInstanceRef.clear();
        super.onDestroy();
    }

    private void updateNotification(int interval) {
        Context context = this;
        String[] speeds;
        NotificationManagerCompat managerCompat = NotificationManagerCompat.from(context);

        boolean showMobileData = prefShowMobileData;
        boolean showWifi = prefShowWifi;
        boolean autoHide = prefAutoHideNetworkSpeed;
        String notificationIcon = prefCombinedNotificationIcon;
        int elapsedTime = prefRefreshIntervalSec;
        int percent = 0;

        if (interval == 0 || interval == elapsedTime) {
            float dataLimit = prefDataLimit;
            boolean showPercent = dataLimit > 0;

            try {
                Long[] mobile = getDeviceMobileDataUsage(context, SESSION_TODAY, 1);
                String[] mobileData = formatData(mobile[0], mobile[1]);

                Long[] wifi = getDeviceWifiDataUsage(context, SESSION_TODAY);
                String[] wifiData = formatData(wifi[0], wifi[1]);

                long totalSent = mobile[0] + wifi[0];
                long totalReceived = mobile[1] + wifi[1];

                if (!showMobileData) {
                    totalSent = totalSent - mobile[0];
                    totalReceived = totalReceived - mobile[1];
                }
                if (!showWifi) {
                    totalSent = totalSent - wifi[0];
                    totalReceived = totalReceived - wifi[1];
                }

                String[] total = formatData(totalSent, totalReceived);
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

            if (showPercent) {
                dataUsageIcon = StatusBarIconRenderer.createPercentIcon(context, percent);
                dataUsageIconKey = "percent:" + percent;
            } else {
                dataUsageIcon = IconCompat.createWithResource(context, R.drawable.ic_mobile_data);
                dataUsageIconKey = "resource:ic_mobile_data";
            }
        }

        if (isNetworkConnected) {
            if (!isNotificationReceiverRegistered) {
                registerNetworkReceiver();
            }
            if (serviceRestart) {
                updateInitialData();
                serviceRestart = false;
            }

            long currentUpBytes = 0L;
            long currentDownBytes = 0L;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                synchronized (linkPropertiesHashMap) {
                    for (LinkProperties linkProperties : linkPropertiesHashMap.values()) {
                        final String iface = linkProperties.getInterfaceName();
                        if (iface == null) {
                            continue;
                        }
                        currentUpBytes += TrafficStats.getTxBytes(iface);
                        currentDownBytes += TrafficStats.getRxBytes(iface);
                    }
                }
            } else {
                currentUpBytes = TrafficStats.getTotalTxBytes();
                currentDownBytes = TrafficStats.getTotalRxBytes();
            }

            long currentTotalBytes = currentDownBytes + currentUpBytes;
            long upSpeed = currentUpBytes - previousUpBytes;
            long downSpeed = currentDownBytes - previousDownBytes;

            if (upSpeed < 0L) {
                upSpeed = 0L;
            }
            if (downSpeed < 0L) {
                downSpeed = 0L;
            }

            long totalSpeed = upSpeed + downSpeed;

            speeds = formatNetworkSpeed(upSpeed, downSpeed, totalSpeed);

            previousUpBytes = currentUpBytes;
            previousDownBytes = currentDownBytes;
            previousTotalBytes = currentTotalBytes;
        } else {
            speeds = new String[]{"0 KB/s", "0 KB/s", "0 KB/s"};
            serviceRestart = true;
        }

        int speedVisibility = (!isNetworkConnected && autoHide) ? View.GONE : View.VISIBLE;
        boolean showOnLockscreen = prefLockscreenNotification;

        boolean useDataUsageIcon = ICON_DATA_USAGE.equals(notificationIcon) || (!isNetworkConnected && autoHide);
        String iconKey = useDataUsageIcon ? dataUsageIconKey : ("speed:" + speeds[2]);

        // Idle suppression: skip RemoteViews allocation and NotificationManager IPC when state is unchanged
        if (Objects.equals(lastSpeedText, speeds[2])
                && Objects.equals(lastDownText, speeds[1])
                && Objects.equals(lastUpText, speeds[0])
                && Objects.equals(lastUsageText, totalDataUsage)
                && Objects.equals(lastMobileUsageText, mobileDataUsage)
                && Objects.equals(lastWifiUsageText, wifiDataUsage)
                && Objects.equals(lastIconKey, iconKey)
                && Objects.equals(lastLockscreenVisibility, showOnLockscreen)
                && Objects.equals(lastSpeedVisibility, speedVisibility)
                && Objects.equals(lastShowMobileData, showMobileData)
                && Objects.equals(lastShowWifi, showWifi)) {
            return;
        }

        if (mBuilder == null) {
            mBuilder = new NotificationCompat.Builder(context, NETWORK_SIGNAL_CHANNEL_ID);
        }

        // Instantiate fresh RemoteViews per posted update so RemoteViews.mActions never accumulates
        RemoteViews contentView = new RemoteViews(context.getPackageName(), R.layout.layout_data_usage_notification);
        RemoteViews bigContentView = new RemoteViews(context.getPackageName(), R.layout.layout_data_usage_notification_expanded);

        contentView.setTextViewText(R.id.network_speed_title, context.getString(R.string.network_speed_title, speeds[2]));
        contentView.setTextViewText(R.id.data_usage_title, totalDataUsage);

        bigContentView.setTextViewText(R.id.data_usage_title, totalDataUsage);
        bigContentView.setTextViewText(R.id.network_speed_title, context.getString(R.string.network_speed_title, speeds[2]));
        bigContentView.setTextViewText(R.id.network_speed_upload, context.getString(R.string.network_speed_upload, speeds[0]));
        bigContentView.setTextViewText(R.id.network_speed_download, context.getString(R.string.network_speed_download, speeds[1]));

        if (showMobileData && showWifi) {
            bigContentView.setTextViewText(R.id.data_usage_mobile, mobileDataUsage);
            bigContentView.setTextViewText(R.id.data_usage_wifi, wifiDataUsage);
            bigContentView.setViewVisibility(R.id.data_usage_mobile, View.VISIBLE);
            bigContentView.setViewVisibility(R.id.data_usage_wifi, View.VISIBLE);
        } else if (!showMobileData && showWifi) {
            bigContentView.setTextViewText(R.id.data_usage_wifi, wifiDataUsage);
            bigContentView.setViewVisibility(R.id.data_usage_mobile, View.GONE);
            bigContentView.setViewVisibility(R.id.data_usage_wifi, View.VISIBLE);
        } else if (showMobileData) {
            bigContentView.setTextViewText(R.id.data_usage_mobile, mobileDataUsage);
            bigContentView.setViewVisibility(R.id.data_usage_mobile, View.VISIBLE);
            bigContentView.setViewVisibility(R.id.data_usage_wifi, View.GONE);
        } else {
            bigContentView.setViewVisibility(R.id.data_usage_mobile, View.GONE);
            bigContentView.setViewVisibility(R.id.data_usage_wifi, View.GONE);
        }

        contentView.setViewVisibility(R.id.network_speed_title, speedVisibility);
        bigContentView.setViewVisibility(R.id.network_speed_title, speedVisibility);
        bigContentView.setViewVisibility(R.id.network_speed_upload, speedVisibility);
        bigContentView.setViewVisibility(R.id.network_speed_download, speedVisibility);

        if (useDataUsageIcon) {
            mBuilder.setSmallIcon(dataUsageIcon != null ? dataUsageIcon : IconCompat.createWithResource(context, R.drawable.ic_mobile_data));
        } else {
            networkSpeedIcon = StatusBarIconRenderer.createSpeedIcon(context, speeds[2]);
            mBuilder.setSmallIcon(networkSpeedIcon);
        }

        mBuilder.setStyle(new NotificationCompat.DecoratedCustomViewStyle());
        mBuilder.setWhen(System.currentTimeMillis() + 1000);
        if (showOnLockscreen) {
            mBuilder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        } else {
            mBuilder.setVisibility(NotificationCompat.VISIBILITY_SECRET);
        }
        mBuilder.setCustomContentView(contentView);
        mBuilder.setCustomBigContentView(bigContentView);

        try {
            postNotification(context, managerCompat, mBuilder, NETWORK_SIGNAL_NOTIFICATION_ID);
            lastSpeedText = speeds[2];
            lastDownText = speeds[1];
            lastUpText = speeds[0];
            lastUsageText = totalDataUsage;
            lastMobileUsageText = mobileDataUsage;
            lastWifiUsageText = wifiDataUsage;
            lastIconKey = iconKey;
            lastLockscreenVisibility = showOnLockscreen;
            lastSpeedVisibility = speedVisibility;
            lastShowMobileData = showMobileData;
            lastShowWifi = showWifi;
        } catch (Exception e) {
            resetLastPostedState();
            e.printStackTrace();
        }
    }

    private void updateInitialData() {
        long up = 0L;
        long down = 0L;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            synchronized (linkPropertiesHashMap) {
                for (LinkProperties linkProperties : linkPropertiesHashMap.values()) {
                    final String iface = linkProperties.getInterfaceName();
                    if (iface == null) {
                        continue;
                    }
                    up += TrafficStats.getTxBytes(iface);
                    down += TrafficStats.getRxBytes(iface);
                }
            }
        } else {
            down = TrafficStats.getTotalRxBytes();
            up = TrafficStats.getTotalTxBytes();
        }
        previousUpBytes = up;
        previousDownBytes = down;
        previousTotalBytes = previousDownBytes + previousUpBytes;
    }

    private void registerNetworkReceiver() {
        IntentFilter intentFilter = new IntentFilter();
        // The boot-completed broadcast is only delivered to a manifest-declared receiver, so a
        // runtime registration that asks for it never receives it.
        intentFilter.addAction(Intent.ACTION_SCREEN_ON);
        intentFilter.addAction(Intent.ACTION_SCREEN_OFF);
        intentFilter.setPriority(100);
        if (!isNotificationReceiverRegistered) {
            // targetSdk 36: a receiver registered at runtime has to declare its export state.
            ContextCompat.registerReceiver(
                    getApplicationContext(),
                    compoundNotificationReceiver,
                    intentFilter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
            );
            isNotificationReceiverRegistered = true;
            Log.d(TAG, "registerNetworkReceiver: registered");
        }
    }

    private void unregisterNetworkReceiver() {
        if (!isNotificationReceiverRegistered) {
            return;
        }
        try {
            getApplicationContext().unregisterReceiver(compoundNotificationReceiver);
            isNotificationReceiverRegistered = false;
            Log.d(TAG, "unregisterNetworkReceive: stopped");
        } catch (Exception e) {
            isNotificationReceiverRegistered = false;
            e.printStackTrace();
        }
    }

    private void pauseOnScreenOff() {
        cancelScheduledTask();
        isServiceRunning = false;
    }

    private void resumeOnScreenOn() {
        if (!isServiceRunning) {
            if (!isNotificationReceiverRegistered) {
                registerNetworkReceiver();
            }
            startScheduledLoop(false);
            isServiceRunning = true;
        }
    }

    public static class CompoundNotificationReceiver extends BroadcastReceiver {

        public CompoundNotificationReceiver() {
            // Empty constructor
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            CompoundNotification service = sInstanceRef.get();
            if (service == null || intent == null) {
                return;
            }
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                service.pauseOnScreenOff();
            } else {
                service.resumeOnScreenOn();
            }
        }
    }

    private static String[] formatNetworkSpeed(long upSpeed, long downSpeed, long totalSpeed) {
        int upSpeedKB = (int) (upSpeed / 1024L);
        int downSpeedKB = (int) (downSpeed / 1024L);
        int totalSpeedKB = (int) (totalSpeed / 1024L);
        String upData, downData, totalData;
        float upSpeedMB, downSpeedMB, totalSpeedMB;

        if (upSpeedKB >= 1000 && upSpeedKB < 1024) {
            upData = "1.0 MB/s";
        } else if (upSpeedKB >= 1024) {
            upSpeedMB = upSpeedKB / 1024f;
            if (upSpeedMB < 10f) {
                upData = String.format("%.1f", upSpeedMB) + " MB/s";
            } else {
                upData = (upSpeedKB / 1024) + " MB/s";
            }
        } else {
            upData = upSpeedKB + " KB/s";
        }

        if (downSpeedKB >= 1000 && downSpeedKB < 1024) {
            downData = "1.0 MB/s";
        } else if (downSpeedKB >= 1024) {
            downSpeedMB = downSpeedKB / 1024f;
            if (downSpeedMB < 10f) {
                downData = String.format("%.1f", downSpeedMB) + " MB/s";
            } else {
                downData = (downSpeedKB / 1024) + " MB/s";
            }
        } else {
            downData = downSpeedKB + " KB/s";
        }

        if (totalSpeedKB >= 1000 && totalSpeedKB < 1024) {
            totalData = "1.0 MB/s";
        } else if (totalSpeedKB >= 1024) {
            totalSpeedMB = totalSpeedKB / 1024f;
            if (totalSpeedMB < 10f) {
                totalData = String.format("%.1f", totalSpeedMB) + " MB/s";
            } else {
                totalData = (totalSpeedKB / 1024) + " MB/s";
            }
        } else {
            totalData = totalSpeedKB + " KB/s";
        }
        return new String[]{upData, downData, totalData};
    }

    private class NetworkChangeMonitor extends ConnectivityManager.NetworkCallback {
        final NetworkRequest networkRequest;

        private ConnectivityManager connectivityManager;
        private final Context context;

        public NetworkChangeMonitor(Context context) {
            this.context = context.getApplicationContext();
            connectivityManager = (ConnectivityManager) this.context.getSystemService(Context.CONNECTIVITY_SERVICE);
            networkRequest = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                    .build();
        }

        public void startMonitor() {
            if (connectivityManager == null) {
                connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            }
            if (connectivityManager != null) {
                try {
                    connectivityManager.registerNetworkCallback(networkRequest, this);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }

        public void stopMonitor() {
            if (connectivityManager == null) {
                connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            }
            if (connectivityManager != null) {
                try {
                    connectivityManager.unregisterNetworkCallback(this);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }

        @Override
        public void onAvailable(@NonNull Network network) {
            super.onAvailable(network);
            isNetworkConnected = true;
            if (isTaskPaused && mBuilder != null) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        startForeground(
                                NETWORK_SIGNAL_NOTIFICATION_ID,
                                mBuilder.build(),
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                        );
                    } else {
                        startForeground(NETWORK_SIGNAL_NOTIFICATION_ID, mBuilder.build());
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                    AppExecutors.postMain(() ->
                            SemToast.makeText(context, context.getString(R.string.error_network_monitor_start),
                                    Toast.LENGTH_LONG).show());
                }
                startScheduledLoop(true);
                isServiceRunning = true;
                isTaskPaused = false;
            }
        }

        @Override
        public void onLost(@NonNull Network network) {
            super.onLost(network);
            isNetworkConnected = false;
            linkPropertiesHashMap.remove(network);
        }

        @Override
        public void onLinkPropertiesChanged(@NonNull Network network, @NonNull LinkProperties linkProperties) {
            super.onLinkPropertiesChanged(network, linkProperties);
            linkPropertiesHashMap.put(network, linkProperties);
        }
    }
}
