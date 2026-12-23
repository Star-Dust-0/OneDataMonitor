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
import static com.drnoob.datamonitor.core.Values.NETWORK_SIGNAL_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.NETWORK_SIGNAL_NOTIFICATION_GROUP;
import static com.drnoob.datamonitor.core.Values.NETWORK_SIGNAL_NOTIFICATION_ID;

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
import android.os.Build;
import android.os.IBinder;
import android.util.Log;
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

public class LiveNetworkMonitor extends Service {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    private static final String TAG = LiveNetworkMonitor.class.getSimpleName();

    public static volatile boolean isServiceRunning;
    private static volatile WeakReference<LiveNetworkMonitor> sInstanceRef = new WeakReference<>(null);

    private ScheduledFuture<?> mScheduledTask;
    public long previousTotalBytes, previousUpBytes, previousDownBytes;
    private Intent mActivityIntent;
    private PendingIntent mActivityPendingIntent;
    private NotificationCompat.Builder mBuilder;
    private final LiveNetworkReceiver liveNetworkReceiver = new LiveNetworkReceiver();
    private volatile boolean isNetworkConnected;
    private NetworkChangeMonitor mNetworkChangeMonitor;
    private volatile boolean isTaskPaused = false;
    private volatile boolean isLiveNetworkReceiverRegistered = false;
    private final ConcurrentHashMap<Network, LinkProperties> linkPropertiesHashMap = new ConcurrentHashMap<>();
    private volatile boolean serviceRestart = true;
    private ConnectivityManager connectivityManager;

    // Cached hot-path SharedPreferences values updated via listener (zero per-second lookups)
    private SharedPreferences sharedPreferences;
    private volatile boolean prefNetworkSignalNotification;
    private volatile boolean prefCombineNotifications;
    private volatile boolean prefLockscreenNotification;
    private volatile boolean prefAutoHideNetworkSpeed;

    private final SharedPreferences.OnSharedPreferenceChangeListener prefChangeListener = (prefs, key) -> {
        if (key == null) {
            refreshCachedPrefs(prefs);
            resetLastPostedState();
            return;
        }
        switch (key) {
            case "network_signal_notification":
                prefNetworkSignalNotification = prefs.getBoolean("network_signal_notification", false);
                break;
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
            default:
                break;
        }
    };

    // Last posted notification state for idle/change-detection suppression
    private volatile String lastSpeedText;
    private String lastDownText;
    private String lastUpText;
    private String lastIconKey;
    private Boolean lastLockscreenVisibility;

    private void refreshCachedPrefs(SharedPreferences prefs) {
        prefNetworkSignalNotification = prefs.getBoolean("network_signal_notification", false);
        prefCombineNotifications = prefs.getBoolean("combine_notifications", false);
        prefLockscreenNotification = prefs.getBoolean("lockscreen_notification", false);
        prefAutoHideNetworkSpeed = prefs.getBoolean("auto_hide_network_speed", false);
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
        lastIconKey = null;
        lastLockscreenVisibility = null;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public LiveNetworkMonitor() {
        // Empty constructor
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstanceRef = new WeakReference<>(this);
        resetLastPostedState();
        connectivityManager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);
        refreshCachedPrefs(sharedPreferences);
        sharedPreferences.registerOnSharedPreferenceChangeListener(prefChangeListener);

        previousDownBytes = 0L;
        previousUpBytes = 0L;

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || isVPNConnected()) {
            previousUpBytes = TrafficStats.getTotalTxBytes();
            previousDownBytes = TrafficStats.getTotalRxBytes();
        } else {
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

        mBuilder.setSmallIcon(StatusBarIconRenderer.createSpeedIcon(this, "0 KB/s"));
        mBuilder.setOngoing(true);
        mBuilder.setPriority(NotificationCompat.PRIORITY_DEFAULT);
        mBuilder.setContentTitle(getString(R.string.network_speed_title, "0 KB/s"));
        mBuilder.setStyle(new NotificationCompat.InboxStyle()
                .addLine(getString(R.string.network_speed_download, "0 KB/s"))
                .addLine(getString(R.string.network_speed_upload, "0 KB/s")));
        mBuilder.setShowWhen(false);
        if (prefLockscreenNotification) {
            mBuilder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        } else {
            mBuilder.setVisibility(NotificationCompat.VISIBILITY_SECRET);
        }
        mBuilder.setContentIntent(mActivityPendingIntent);
        mBuilder.setAutoCancel(false);
        mBuilder.setGroup(NETWORK_SIGNAL_NOTIFICATION_GROUP);
        mBuilder.setSortKey("0");
        mBuilder.setDefaults(NotificationCompat.DEFAULT_ALL);
        mBuilder.setOnlyAlertOnce(true);
        mBuilder.setSound(null);

        if (isServiceRunning) {
            Log.d(TAG, "onCreate: Service in running state.");
            return;
        }

        startScheduledLoop(false);

        if (!isLiveNetworkReceiverRegistered && !isTaskPaused) {
            Log.d(TAG, "onCreate: registering LiveNetworkReceiver");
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
        mScheduledTask = AppExecutors.scheduled().scheduleAtFixedRate(() -> {
            try {
                if (prefNetworkSignalNotification && !prefCombineNotifications) {
                    updateNotification(serviceRestart);
                    serviceRestart = false;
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
        connectivityManager = null;
        sInstanceRef.clear();
        Log.d(TAG, "onDestroy: stopped");
        super.onDestroy();
    }

    private void registerNetworkReceiver() {
        IntentFilter intentFilter = new IntentFilter();
        // The boot-completed broadcast is only delivered to a manifest-declared receiver, so a
        // runtime registration that asks for it never receives it.
        intentFilter.addAction(Intent.ACTION_SCREEN_ON);
        intentFilter.addAction(Intent.ACTION_SCREEN_OFF);
        intentFilter.setPriority(100);
        if (!isLiveNetworkReceiverRegistered) {
            // targetSdk 36: a receiver registered at runtime has to declare its export state.
            ContextCompat.registerReceiver(
                    getApplicationContext(),
                    liveNetworkReceiver,
                    intentFilter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
            );
            isLiveNetworkReceiverRegistered = true;
            Log.d(TAG, "registerNetworkReceiver: registered");
        }
    }

    private void unregisterNetworkReceiver() {
        if (!isLiveNetworkReceiverRegistered) {
            return;
        }
        try {
            getApplicationContext().unregisterReceiver(liveNetworkReceiver);
            isLiveNetworkReceiverRegistered = false;
            Log.d(TAG, "unregisterNetworkReceive: stopped");
        } catch (Exception e) {
            isLiveNetworkReceiverRegistered = false;
            e.printStackTrace();
        }
    }

    private void updateNotification(boolean isRestart) {
        Context context = this;
        String[] speeds;
        NotificationManagerCompat managerCompat = NotificationManagerCompat.from(context);

        boolean showOnLockscreen = prefLockscreenNotification;

        if (isNetworkConnected) {
            if (!isLiveNetworkReceiverRegistered) {
                registerNetworkReceiver();
            }
            if (isRestart) {
                updateInitialData();
            }

            long currentUpBytes = 0L;
            long currentDownBytes = 0L;

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || isVPNConnected()) {
                currentUpBytes = TrafficStats.getTotalTxBytes();
                currentDownBytes = TrafficStats.getTotalRxBytes();
            } else {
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
            if (prefAutoHideNetworkSpeed) {
                cancelScheduledTask();
                stopForeground(true);
                if (isLiveNetworkReceiverRegistered) {
                    unregisterNetworkReceiver();
                }
                resetLastPostedState();
                isTaskPaused = true;
                return;
            } else {
                speeds = new String[]{"0 KB/s", "0 KB/s", "0 KB/s"};
            }
        }

        String iconKey = "speed:" + speeds[2];

        // Idle suppression: skip NotificationManager IPC when state is unchanged
        if (Objects.equals(lastSpeedText, speeds[2])
                && Objects.equals(lastDownText, speeds[1])
                && Objects.equals(lastUpText, speeds[0])
                && Objects.equals(lastIconKey, iconKey)
                && Objects.equals(lastLockscreenVisibility, showOnLockscreen)) {
            return;
        }

        IconCompat icon = StatusBarIconRenderer.createSpeedIcon(context, speeds[2]);
        if (mBuilder == null) {
            mBuilder = new NotificationCompat.Builder(context, NETWORK_SIGNAL_CHANNEL_ID);
        }
        mBuilder.setSmallIcon(icon);
        mBuilder.setContentTitle(context.getString(R.string.network_speed_title, speeds[2]));
        mBuilder.setStyle(new NotificationCompat.InboxStyle()
                .addLine(context.getString(R.string.network_speed_download, speeds[1]))
                .addLine(context.getString(R.string.network_speed_upload, speeds[0])));
        mBuilder.setWhen(System.currentTimeMillis() + 1000);

        if (showOnLockscreen) {
            mBuilder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC);
        } else {
            mBuilder.setVisibility(NotificationCompat.VISIBILITY_SECRET);
        }

        postNotification(context, managerCompat, mBuilder, NETWORK_SIGNAL_NOTIFICATION_ID);
        lastSpeedText = speeds[2];
        lastDownText = speeds[1];
        lastUpText = speeds[0];
        lastIconKey = iconKey;
        lastLockscreenVisibility = showOnLockscreen;
    }

    private boolean isVPNConnected() {
        if (connectivityManager == null) {
            connectivityManager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        }
        if (connectivityManager == null) {
            return false;
        }
        NetworkCapabilities networkCapabilities = connectivityManager
                .getNetworkCapabilities(connectivityManager.getActiveNetwork());
        return networkCapabilities != null &&
                networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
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

    private void pauseOnScreenOff() {
        cancelScheduledTask();
        isServiceRunning = false;
    }

    private void resumeOnScreenOn() {
        if (!isServiceRunning) {
            if (!isLiveNetworkReceiverRegistered) {
                registerNetworkReceiver();
            }
            startScheduledLoop(false);
            isServiceRunning = true;
        }
    }

    private class NetworkChangeMonitor extends ConnectivityManager.NetworkCallback {
        final NetworkRequest networkRequest;

        private ConnectivityManager cm;
        private final Context context;

        public NetworkChangeMonitor(Context context) {
            this.context = context.getApplicationContext();
            cm = (ConnectivityManager) this.context.getSystemService(Context.CONNECTIVITY_SERVICE);
            networkRequest = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                    .build();
        }

        public void startMonitor() {
            if (cm == null) {
                cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            }
            if (cm != null) {
                try {
                    cm.registerNetworkCallback(networkRequest, this);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }

        public void stopMonitor() {
            if (cm == null) {
                cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            }
            if (cm != null) {
                try {
                    cm.unregisterNetworkCallback(this);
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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
                } else {
                    startForeground(NETWORK_SIGNAL_NOTIFICATION_ID, mBuilder.build());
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

    public static class LiveNetworkReceiver extends BroadcastReceiver {

        public LiveNetworkReceiver() {
            // Empty constructor
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            LiveNetworkMonitor service = sInstanceRef.get();
            if (service == null || intent == null) {
                return;
            }
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                // Screen turned off. Pause scheduled task.
                service.pauseOnScreenOff();
            } else {
                service.resumeOnScreenOn();
            }
        }
    }
}
