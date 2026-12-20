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

import static android.app.usage.NetworkStats.Bucket.UID_REMOVED;
import static android.app.usage.NetworkStats.Bucket.UID_TETHERING;
import static com.drnoob.datamonitor.core.Values.DATA_RESET;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_END;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_END_HOUR;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_END_MIN;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_START;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_START_HOUR;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_START_MIN;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_DAILY;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_DATE;
import static com.drnoob.datamonitor.core.Values.EXCLUDE_APPS_LIST;
import static com.drnoob.datamonitor.core.Values.SESSION_ALL_TIME;
import static com.drnoob.datamonitor.core.Values.SESSION_CUSTOM;
import static com.drnoob.datamonitor.core.Values.SESSION_CUSTOM_FILTER;
import static com.drnoob.datamonitor.core.Values.SESSION_LAST_MONTH;
import static com.drnoob.datamonitor.core.Values.SESSION_MONTHLY;
import static com.drnoob.datamonitor.core.Values.SESSION_THIS_MONTH;
import static com.drnoob.datamonitor.core.Values.SESSION_THIS_YEAR;
import static com.drnoob.datamonitor.core.Values.SESSION_TODAY;
import static com.drnoob.datamonitor.core.Values.SESSION_YESTERDAY;

import android.annotation.SuppressLint;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.RemoteException;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.util.SparseLongArray;

import androidx.annotation.Nullable;
import androidx.core.util.Pair;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.data.AppModel;
import com.drnoob.datamonitor.adapters.data.OverviewModel;
import com.drnoob.datamonitor.ui.fragments.AppDataUsageFragment;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.gson.reflect.TypeToken;
import com.google.gson.Gson;

import java.lang.reflect.Type;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/* Created by Dr.NooB on 23/09/2021 */

public class NetworkStatsHelper {
    private static final String TAG = NetworkStatsHelper.class.getSimpleName();
    private static Gson gson = new Gson();
    private static Type type = TypeToken.getParameterized(List.class, AppModel.class).getType();

    public static String getSubscriberId(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            TelephonyManager telephonyManager = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
            String subscriberId = "";
            try {
                subscriberId =  telephonyManager.getSubscriberId();
            }
            catch (Exception e) {
                e.printStackTrace();
            }
            return subscriberId;
        } else {
            return null;
        }
    }

    private static Set<Integer> getExcludedUids(Context context) {
        String jsonData = SharedPreferences.getExcludeAppsPrefs(context)
                .getString(EXCLUDE_APPS_LIST, null);
        if (jsonData == null || jsonData.isEmpty()) {
            return Collections.emptySet();
        }
        List<AppModel> excludedAppsList = gson.fromJson(jsonData, type);
        if (excludedAppsList == null || excludedAppsList.isEmpty()) {
            return Collections.emptySet();
        }
        PackageManager pm = context.getPackageManager();
        Set<Integer> uids = new HashSet<>(excludedAppsList.size());
        for (AppModel app : excludedAppsList) {
            if (app == null || app.getPackageName() == null) {
                continue;
            }
            try {
                uids.add(pm.getApplicationInfo(app.getPackageName(), 0).uid);
            } catch (PackageManager.NameNotFoundException ignored) {
                // App was uninstalled; skip without polluting logs.
            }
        }
        return uids;
    }

    /**
     * Single-pass native NetworkStatsManager query summing tx/rx bytes for a specific set of UIDs.
     * Avoids the N+1 IPC storm of querying the entire device once per excluded app.
     */
    private static long[] sumUsageForUids(NetworkStatsManager networkStatsManager,
                                          int networkType,
                                          @Nullable String subscriberId,
                                          long startTime,
                                          long endTime,
                                          Set<Integer> targetUids) throws RemoteException {
        long sent = 0L;
        long received = 0L;
        if (targetUids == null || targetUids.isEmpty() || networkStatsManager == null) {
            return new long[]{0L, 0L};
        }
        NetworkStats networkStats = null;
        try {
            networkStats = networkStatsManager.querySummary(networkType, subscriberId, startTime, endTime);
            if (networkStats != null) {
                NetworkStats.Bucket bucket = new NetworkStats.Bucket();
                while (networkStats.hasNextBucket()) {
                    networkStats.getNextBucket(bucket);
                    if (targetUids.contains(bucket.getUid())) {
                        sent += bucket.getTxBytes();
                        received += bucket.getRxBytes();
                    }
                }
            }
        } finally {
            if (networkStats != null) {
                networkStats.close();
            }
        }
        return new long[]{sent, received};
    }

    public static Long[] getDeviceWifiDataUsage(Context context, int session) throws ParseException, RemoteException {
        Long[] period = getTimePeriod(context, session, 1);
        long resetTimeMillis = period[0];
        long endTimeMillis = period[1];
        String subscriberId = getSubscriberId(context);

        NetworkStatsManager networkStatsManager = (NetworkStatsManager)
                context.getApplicationContext().getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) {
            return new Long[]{0L, 0L, 0L};
        }

        Set<Integer> excludedUids = getExcludedUids(context);
        long[] excluded = sumUsageForUids(networkStatsManager, ConnectivityManager.TYPE_WIFI,
                subscriberId, resetTimeMillis, endTimeMillis, excludedUids);

        NetworkStats.Bucket bucket = networkStatsManager.querySummaryForDevice(
                ConnectivityManager.TYPE_WIFI, subscriberId, resetTimeMillis, endTimeMillis);

        long received = bucket != null ? bucket.getRxBytes() : 0L;
        long sent = bucket != null ? bucket.getTxBytes() : 0L;

        sent = Math.max(0L, sent - excluded[0]);
        received = Math.max(0L, received - excluded[1]);
        long total = sent + received;

        return new Long[]{sent, received, total};
    }

    public static Long[] getDeviceMobileDataUsage(Context context, int session, @Nullable int startDate) throws ParseException, RemoteException {
        NetworkStatsManager networkStatsManager = (NetworkStatsManager)
                context.getApplicationContext().getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) {
            return new Long[]{0L, 0L, 0L};
        }

        Long[] period = getTimePeriod(context, session, startDate);
        long resetTimeMillis = period[0];
        long endTimeMillis = period[1];
        String subscriberId = getSubscriberId(context);

        Set<Integer> excludedUids = getExcludedUids(context);
        long[] excluded = sumUsageForUids(networkStatsManager, ConnectivityManager.TYPE_MOBILE,
                subscriberId, resetTimeMillis, endTimeMillis, excludedUids);

        NetworkStats.Bucket bucket = networkStatsManager.querySummaryForDevice(
                ConnectivityManager.TYPE_MOBILE, subscriberId, resetTimeMillis, endTimeMillis);

        long received = bucket != null ? bucket.getRxBytes() : 0L;
        long sent = bucket != null ? bucket.getTxBytes() : 0L;

        sent = Math.max(0L, sent - excluded[0]);
        received = Math.max(0L, received - excluded[1]);
        long total = sent + received;

        return new Long[]{sent, received, total};
    }

    public static Long[] getTotalAppWifiDataUsage(Context context, int session) throws ParseException, RemoteException {
        Long[] period = getTimePeriod(context, session, 1);
        long resetTimeMillis = period[0];
        long endTimeMillis = period[1];

        NetworkStatsManager networkStatsManager = (NetworkStatsManager)
                context.getApplicationContext().getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) {
            return new Long[]{0L, 0L, 0L};
        }

        Set<Integer> excludedUids = getExcludedUids(context);
        long received = 0L;
        long sent = 0L;
        NetworkStats networkStats = null;
        try {
            networkStats = networkStatsManager.querySummary(ConnectivityManager.TYPE_WIFI,
                    getSubscriberId(context), resetTimeMillis, endTimeMillis);
            if (networkStats != null) {
                NetworkStats.Bucket bucket = new NetworkStats.Bucket();
                while (networkStats.hasNextBucket()) {
                    networkStats.getNextBucket(bucket);
                    if (!excludedUids.contains(bucket.getUid())) {
                        received += bucket.getRxBytes();
                        sent += bucket.getTxBytes();
                    }
                }
            }
        } finally {
            if (networkStats != null) {
                networkStats.close();
            }
        }

        long total = sent + received;
        return new Long[]{sent, received, total};
    }

    public static Long[] getTotalAppMobileDataUsage(Context context, int session, @Nullable int startDate) throws ParseException, RemoteException {
        NetworkStatsManager networkStatsManager = (NetworkStatsManager)
                context.getApplicationContext().getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) {
            return new Long[]{0L, 0L, 0L};
        }

        Long[] period = getTimePeriod(context, session, startDate);
        long resetTimeMillis = period[0];
        long endTimeMillis = period[1];

        Set<Integer> excludedUids = getExcludedUids(context);
        long received = 0L;
        long sent = 0L;
        NetworkStats networkStats = null;
        try {
            networkStats = networkStatsManager.querySummary(ConnectivityManager.TYPE_MOBILE,
                    getSubscriberId(context), resetTimeMillis, endTimeMillis);
            if (networkStats != null) {
                NetworkStats.Bucket bucket = new NetworkStats.Bucket();
                while (networkStats.hasNextBucket()) {
                    networkStats.getNextBucket(bucket);
                    if (!excludedUids.contains(bucket.getUid())) {
                        received += bucket.getRxBytes();
                        sent += bucket.getTxBytes();
                    }
                }
            }
        } finally {
            if (networkStats != null) {
                networkStats.close();
            }
        }

        long total = sent + received;
        return new Long[]{sent, received, total};
    }

    /**
     * Single-pass batched query returning mobile bytes (rx + tx) keyed by UID for the given session.
     * Used by background app-limit monitoring to check all tracked apps in one Binder IPC.
     */
    public static SparseLongArray getAppsMobileDataUsageMap(Context context, int session)
            throws ParseException, RemoteException {
        SparseLongArray usageByUid = new SparseLongArray();
        NetworkStatsManager networkStatsManager = (NetworkStatsManager)
                context.getApplicationContext().getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) {
            return usageByUid;
        }
        Long[] period = getTimePeriod(context, session, 1);
        NetworkStats networkStats = null;
        try {
            networkStats = networkStatsManager.querySummary(ConnectivityManager.TYPE_MOBILE,
                    getSubscriberId(context), period[0], period[1]);
            if (networkStats != null) {
                NetworkStats.Bucket bucket = new NetworkStats.Bucket();
                while (networkStats.hasNextBucket()) {
                    networkStats.getNextBucket(bucket);
                    int uid = bucket.getUid();
                    long bytes = bucket.getRxBytes() + bucket.getTxBytes();
                    usageByUid.put(uid, usageByUid.get(uid, 0L) + bytes);
                }
            }
        } finally {
            if (networkStats != null) {
                networkStats.close();
            }
        }
        return usageByUid;
    }

    public static Long[] getAppWifiDataUsage(Context context, int uid, int session)
            throws ParseException, RemoteException {
        NetworkStatsManager networkStatsManager = (NetworkStatsManager) context.getApplicationContext()
                .getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) {
            return new Long[]{0L, 0L, 0L};
        }

        long sent = 0L;
        long received = 0L;
        Long[] period = getTimePeriod(context, session, 1);

        NetworkStats networkStats = null;
        try {
            networkStats = networkStatsManager.querySummary(ConnectivityManager.TYPE_WIFI,
                    getSubscriberId(context), period[0], period[1]);
            if (networkStats != null) {
                NetworkStats.Bucket bucket = new NetworkStats.Bucket();
                while (networkStats.hasNextBucket()) {
                    networkStats.getNextBucket(bucket);
                    if (bucket.getUid() == uid) {
                        sent += bucket.getTxBytes();
                        received += bucket.getRxBytes();
                    }
                }
            }
        } finally {
            if (networkStats != null) {
                networkStats.close();
            }
        }

        return new Long[]{sent, received, sent + received};
    }

    public static Long[] getAppMobileDataUsage(Context context, int uid, int session) throws RemoteException, ParseException {
        NetworkStatsManager networkStatsManager = (NetworkStatsManager) context.getApplicationContext()
                .getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) {
            return new Long[]{0L, 0L, 0L};
        }

        long sent = 0L;
        long received = 0L;
        Long[] period = getTimePeriod(context, session, 1);

        NetworkStats networkStats = null;
        try {
            networkStats = networkStatsManager.querySummary(ConnectivityManager.TYPE_MOBILE,
                    getSubscriberId(context), period[0], period[1]);
            if (networkStats != null) {
                NetworkStats.Bucket bucket = new NetworkStats.Bucket();
                while (networkStats.hasNextBucket()) {
                    networkStats.getNextBucket(bucket);
                    if (bucket.getUid() == uid) {
                        sent += bucket.getTxBytes();
                        received += bucket.getRxBytes();
                    }
                }
            }
        } finally {
            if (networkStats != null) {
                networkStats.close();
            }
        }

        return new Long[]{sent, received, sent + received};
    }

    public static String[] formatData(Long sent, Long received) {
        Long total = sent + received;
        String[] data;

        Float totalBytes = total / 1024f;
        Float sentBytes = sent / 1024f;
        Float receivedBytes = received / 1024f;
        Float totalMB = totalBytes / 1024f;
        Float totalGB, sentGB, sentMB, receivedGB, receivedMB;
        sentMB = sentBytes / 1024f;
        receivedMB = receivedBytes / 1024f;
        String sentData = "", receivedData = "", totalData;

        if (totalMB > 1024) {
            totalGB = totalMB / 1024f;
            totalData = String.format("%.2f", totalGB) + " GB";
        } else {
            totalData = String.format("%.2f", totalMB) + " MB";
        }
        if (sentMB > 1024) {
            sentGB = sentMB / 1024f;
            sentData = String.format("%.2f", sentGB) + " GB";
        } else {
            sentData = String.format("%.2f", sentMB) + " MB";
        }

        if (receivedMB > 1024) {
            receivedGB = receivedMB / 1024f;
            receivedData = String.format("%.2f", receivedGB) + " GB";
        } else {
            receivedData = String.format("%.2f", receivedMB) + " MB";
        }

        data = new String[]{sentData, receivedData, totalData};
        return data;
    }

    public static List<OverviewModel> updateOverview(Context context, int[] days) throws ParseException, RemoteException {
        NetworkStatsManager networkStatsManager = (NetworkStatsManager)
                context.getApplicationContext().getSystemService(Context.NETWORK_STATS_SERVICE);
        List<OverviewModel> list = new ArrayList<>(days.length);
        if (networkStatsManager == null) {
            for (int i = 0; i < days.length; i++) {
                list.add(new OverviewModel(0L, 0L));
            }
            return list;
        }

        String subscriberId = getSubscriberId(context);
        Calendar dayStart = Calendar.getInstance();
        dayStart.set(Calendar.HOUR_OF_DAY, 0);
        dayStart.set(Calendar.MINUTE, 0);
        dayStart.set(Calendar.SECOND, 0);
        dayStart.set(Calendar.MILLISECOND, 0);

        for (int i = 0; i < days.length; i++) {
            Calendar startCal = (Calendar) dayStart.clone();
            startCal.add(Calendar.DAY_OF_YEAR, -i);
            long resetTimeMillis = startCal.getTimeInMillis();

            Calendar endCal = (Calendar) startCal.clone();
            endCal.add(Calendar.DAY_OF_YEAR, 1);
            long endTimeMillis = endCal.getTimeInMillis();

            NetworkStats.Bucket mobileBucket = networkStatsManager.querySummaryForDevice(
                    ConnectivityManager.TYPE_MOBILE, subscriberId, resetTimeMillis, endTimeMillis);
            long totalMobile = mobileBucket != null
                    ? ((mobileBucket.getTxBytes() + mobileBucket.getRxBytes()) / 1024L) / 1024L
                    : 0L;

            NetworkStats.Bucket wifiBucket = networkStatsManager.querySummaryForDevice(
                    ConnectivityManager.TYPE_WIFI, subscriberId, resetTimeMillis, endTimeMillis);
            long totalWifi = wifiBucket != null
                    ? ((wifiBucket.getTxBytes() + wifiBucket.getRxBytes()) / 1024L) / 1024L
                    : 0L;

            list.add(new OverviewModel(totalMobile, totalWifi));
        }
        Log.d(TAG, "updateOverview: " + list.size());
        Collections.reverse(list);

        return list;
    }

    public static Long[] getTetheringDataUsage(Context context, int session) throws ParseException, RemoteException {
        return getSpecialUidUsage(context, ConnectivityManager.TYPE_MOBILE, UID_TETHERING, session);
    }

    public static Long[] getDeletedAppsMobileDataUsage(Context context, int session) throws RemoteException, ParseException {
        return getSpecialUidUsage(context, ConnectivityManager.TYPE_MOBILE, UID_REMOVED, session);
    }

    public static Long[] getDeletedAppsWifiDataUsage(Context context, int session) throws RemoteException, ParseException {
        return getSpecialUidUsage(context, ConnectivityManager.TYPE_WIFI, UID_REMOVED, session);
    }

    private static Long[] getSpecialUidUsage(Context context, int networkType, int targetUid, int session)
            throws RemoteException, ParseException {
        NetworkStatsManager networkStatsManager = (NetworkStatsManager) context.getApplicationContext()
                .getSystemService(Context.NETWORK_STATS_SERVICE);
        if (networkStatsManager == null) {
            return new Long[]{0L, 0L, 0L};
        }

        long sent = 0L;
        long received = 0L;
        Long[] period = getTimePeriod(context, session, 1);

        NetworkStats networkStats = null;
        try {
            networkStats = networkStatsManager.querySummary(networkType,
                    getSubscriberId(context), period[0], period[1]);
            if (networkStats != null) {
                NetworkStats.Bucket bucket = new NetworkStats.Bucket();
                while (networkStats.hasNextBucket()) {
                    networkStats.getNextBucket(bucket);
                    if (bucket.getUid() == targetUid) {
                        sent += bucket.getTxBytes();
                        received += bucket.getRxBytes();
                    }
                }
            }
        } finally {
            if (networkStats != null) {
                networkStats.close();
            }
        }

        return new Long[]{sent, received, sent + received};
    }

    @SuppressLint("SimpleDateFormat")
    public static Long[] getTimePeriod(Context context, int session, @Nullable int startDate) throws ParseException {
        int year, month, day;
        long resetTimeMillis = 0l,
                endTimeMillis = 0l;

        Long planStartDateMillis, planEndDateMillis;
        try {
            planStartDateMillis = PreferenceManager.getDefaultSharedPreferences(context)
                    .getLong(DATA_RESET_CUSTOM_DATE_START, MaterialDatePicker.todayInUtcMilliseconds());
            planEndDateMillis = PreferenceManager.getDefaultSharedPreferences(context)
                    .getLong(DATA_RESET_CUSTOM_DATE_END, MaterialDatePicker.todayInUtcMilliseconds());
        }
        catch (ClassCastException e) {
            int planStartIntValue = PreferenceManager.getDefaultSharedPreferences(context)
                    .getInt(DATA_RESET_CUSTOM_DATE_START, -1);
            int planEndIntValue = PreferenceManager.getDefaultSharedPreferences(context)
                    .getInt(DATA_RESET_CUSTOM_DATE_END, -1);
            planStartDateMillis = ((Number) planStartIntValue).longValue();
            planEndDateMillis = ((Number) planEndIntValue).longValue();
        }

        int resetHour = PreferenceManager.getDefaultSharedPreferences(context)
                .getInt("reset_hour", 0);
        int resetMin = PreferenceManager.getDefaultSharedPreferences(context)
                .getInt("reset_min", 0);

        if (!PreferenceManager.getDefaultSharedPreferences(context).getString(DATA_RESET, "null")
                .equals(DATA_RESET_DAILY)) {
            resetHour = 0;
            resetMin = 0;
        }

        int customStartHour = PreferenceManager.getDefaultSharedPreferences(context)
                .getInt(DATA_RESET_CUSTOM_DATE_START_HOUR,0);
        int customStartMin = PreferenceManager.getDefaultSharedPreferences(context)
                .getInt(DATA_RESET_CUSTOM_DATE_START_MIN,0);
        int customEndHour = PreferenceManager.getDefaultSharedPreferences(context)
                .getInt(DATA_RESET_CUSTOM_DATE_END_HOUR,11);
        int customEndMin = PreferenceManager.getDefaultSharedPreferences(context)
                .getInt(DATA_RESET_CUSTOM_DATE_END_MIN,59);

        Date date = new Date();
        SimpleDateFormat yearFormat = new SimpleDateFormat("yyyy");
        SimpleDateFormat monthFormat = new SimpleDateFormat("MM");
        SimpleDateFormat dayFormat = new SimpleDateFormat("dd");
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss");

        String startTime, endTime;
        Date resetDate, endDate;
        Calendar calendar = Calendar.getInstance();
        int monthlyResetDate = PreferenceManager.getDefaultSharedPreferences(context).getInt(DATA_RESET_DATE, 1);
        int today = calendar.get(Calendar.DAY_OF_MONTH) + 1;

        switch (session) {
            case SESSION_TODAY:
                year = Integer.parseInt(yearFormat.format(date));
                month = Integer.parseInt(monthFormat.format(date));
                day = Integer.parseInt(dayFormat.format(date));

                startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                resetDate = dateFormat.parse(startTime);
                resetTimeMillis = resetDate.getTime();
                day = Integer.parseInt(dayFormat.format(date)) + 1;
                endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                endDate = dateFormat.parse(endTime);
                endTimeMillis = endDate.getTime();
                calendar.add(Calendar.DATE, 1);
//                endTimeMillis = calendar.getTimeInMillis();
//                endTimeMillis = System.currentTimeMillis();
                break;

            case SESSION_YESTERDAY:
                year = Integer.parseInt(yearFormat.format(date));
                month = Integer.parseInt(monthFormat.format(date));
                day = Integer.parseInt(dayFormat.format(date)) - 1;
                startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                resetDate = dateFormat.parse(startTime);
                resetTimeMillis = resetDate.getTime();

                day = Integer.parseInt(dayFormat.format(date));
                endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                endDate = dateFormat.parse(endTime);
                endTimeMillis = endDate.getTime();

                break;

            case SESSION_THIS_MONTH:
                year = Integer.parseInt(yearFormat.format(date));
                month = Integer.parseInt(monthFormat.format(date));
                day = startDate;
                startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                resetDate = dateFormat.parse(startTime);
                resetTimeMillis = resetDate.getTime();
                day = Integer.parseInt(dayFormat.format(date)) + 1;
                endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                endDate = dateFormat.parse(endTime);
                endTimeMillis = endDate.getTime();
                break;

            case SESSION_LAST_MONTH:
//                year = Integer.parseInt(yearFormat.format(date));
//                month = Integer.parseInt(monthFormat.format(date)) - 1;
//                day = 1;
//                startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
//                resetDate = dateFormat.parse(startTime);
//                resetTimeMillis = resetDate.getTime();
//
//                month = Integer.parseInt(monthFormat.format(date));
//                endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
//                endDate = dateFormat.parse(endTime);
//                endTimeMillis = endDate.getTime();


                /*
                 * When data reset date is ahead of today's date, reducing 1 from the current month will
                 * only give the month when the current plan started.
                 * So to get the last month's period, 2 has to be subtracted to get the starting month
                 * and 1 to get the ending month
                 * For eg: Today is 4th of August and plan resets on 8th of August, subtracting 2 & 1
                 * respectively will wive the period of June 8th to July 8th, i.e period of last month.
                 */

                if (monthlyResetDate >= today) {
                    // Time period from reset date of previous month till today
                    year = Integer.parseInt(yearFormat.format(date));
                    month = Integer.parseInt(monthFormat.format(date)) - 2;
                    day = monthlyResetDate;
                    startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                    resetDate = dateFormat.parse(startTime);
                    resetTimeMillis = resetDate.getTime();

                    month = Integer.parseInt(monthFormat.format(date)) - 1;
                    day = monthlyResetDate;
                    endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                    endDate = dateFormat.parse(endTime);
                    endTimeMillis = endDate.getTime();
                }
                else {
                    // Reset date is in the current month.
                    year = Integer.parseInt(yearFormat.format(date));
                    month = Integer.parseInt(monthFormat.format(date)) - 1;
                    day = monthlyResetDate;
                    startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                    resetDate = dateFormat.parse(startTime);
                    resetTimeMillis = resetDate.getTime();

//                    day = monthlyResetDate;
                    month += 1; // To restore back the current month.
                    endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                    endDate = dateFormat.parse(endTime);
                    endTimeMillis = endDate.getTime();
                }
                break;

            case SESSION_THIS_YEAR:
                year = Integer.parseInt(yearFormat.format(date));
                month = 1;
                day = 1;
                startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                resetDate = dateFormat.parse(startTime);
                resetTimeMillis = resetDate.getTime();
                month = Integer.parseInt(monthFormat.format(date));
                day = Integer.parseInt(dayFormat.format(date)) + 1;
                endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                endDate = dateFormat.parse(endTime);
                endTimeMillis = endDate.getTime();
                break;

            case SESSION_ALL_TIME:
                resetTimeMillis = 0l;
                year = Integer.parseInt(yearFormat.format(date));
                month = Integer.parseInt(monthFormat.format(date));
                day = Integer.parseInt(dayFormat.format(date)) + 1;
                endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                endDate = dateFormat.parse(endTime);
                endTimeMillis = endDate.getTime();
                break;

            case SESSION_MONTHLY:
                if (monthlyResetDate >= today) {
                    // Time period from reset date of previous month till today
                    year = Integer.parseInt(yearFormat.format(date));
                    month = Integer.parseInt(monthFormat.format(date)) - 1;
                    day = monthlyResetDate;
                    startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                    resetDate = dateFormat.parse(startTime);
                    resetTimeMillis = resetDate.getTime();

                    month = Integer.parseInt(monthFormat.format(date));
                    day = today;
                    endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                    endDate = dateFormat.parse(endTime);
                    endTimeMillis = endDate.getTime();
                }
                else {
                    // Reset date is in the current month.
                    year = Integer.parseInt(yearFormat.format(date));
                    month = Integer.parseInt(monthFormat.format(date));
                    day = monthlyResetDate;
                    startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                    resetDate = dateFormat.parse(startTime);
                    resetTimeMillis = resetDate.getTime();
                    day = Integer.parseInt(dayFormat.format(date)) + 1;
                    endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                    endDate = dateFormat.parse(endTime);
                    endTimeMillis = endDate.getTime();
                }
                break;

            case SESSION_CUSTOM:
                year = Integer.parseInt(yearFormat.format(planStartDateMillis));;
                month = Integer.parseInt(monthFormat.format(planStartDateMillis));
                day = Integer.parseInt(dayFormat.format(planStartDateMillis));
                startTime = context.getResources()
                        .getString(R.string.reset_time, year, month, day, customStartHour, customStartMin);
                resetDate = dateFormat.parse(startTime);
                resetTimeMillis = resetDate.getTime();

                year = Integer.parseInt(yearFormat.format(planEndDateMillis));
                month = Integer.parseInt(monthFormat.format(planEndDateMillis));
                day = Integer.parseInt(dayFormat.format(planEndDateMillis));
                endTime = context.getResources()
                        .getString(R.string.reset_time, year, month, day, customEndHour, customEndMin);
                endDate = dateFormat.parse(endTime);
                endTimeMillis = endDate.getTime();
                break;

            case SESSION_CUSTOM_FILTER:
                Pair<Long, Long> filter = AppDataUsageFragment.customFilter.getValue();
                resetTimeMillis = filter == null ? 0 : filter.first;

                endTimeMillis = filter == null ? 0 : filter.second;
                break;
        }

        if (resetTimeMillis > System.currentTimeMillis()) {
            year = Integer.parseInt(yearFormat.format(date));
            month = Integer.parseInt(monthFormat.format(date));
            day = Integer.parseInt(dayFormat.format(date));
            day = day - 1;
            startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
            resetDate = dateFormat.parse(startTime);
            resetTimeMillis = resetDate.getTime();

            startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
            resetDate = dateFormat.parse(startTime);
            resetTimeMillis = resetDate.getTime();
            day = Integer.parseInt(dayFormat.format(date));
            endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
            endDate = dateFormat.parse(endTime);
            endTimeMillis = endDate.getTime();
        }
        else {
            if (session == SESSION_TODAY) {
                year = Integer.parseInt(yearFormat.format(date));
                month = Integer.parseInt(monthFormat.format(date));
                day = Integer.parseInt(dayFormat.format(date));
                startTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                resetDate = dateFormat.parse(startTime);
                resetTimeMillis = resetDate.getTime();

                day = Integer.parseInt(dayFormat.format(date)) + 1;
                endTime = context.getResources().getString(R.string.reset_time, year, month, day, resetHour, resetMin);
                endDate = dateFormat.parse(endTime);
                endTimeMillis = endDate.getTime();
            }

        }
        return new Long[]{resetTimeMillis, endTimeMillis};
    }
}
