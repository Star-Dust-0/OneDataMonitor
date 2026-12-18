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

package com.drnoob.datamonitor.ui.fragments;

import static com.drnoob.datamonitor.Common.dismissOnClick;
import static com.drnoob.datamonitor.Common.formatOrdinalNumber;
import static com.drnoob.datamonitor.Common.getCurrentLocale;
import static com.drnoob.datamonitor.Common.setDataPlanNotification;
import static com.drnoob.datamonitor.Common.setRefreshAlarm;
import static com.drnoob.datamonitor.core.Values.DAILY_DATA_HOME_ACTION;
import static com.drnoob.datamonitor.core.Values.DATA_LIMIT;
import static com.drnoob.datamonitor.core.Values.DATA_PLAN_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.DATA_QUOTA;
import static com.drnoob.datamonitor.core.Values.DATA_QUOTA_PERFORMED_RESET;
import static com.drnoob.datamonitor.core.Values.DATA_QUOTA_SCHEDULED_RESET;
import static com.drnoob.datamonitor.core.Values.DATA_RESET;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_END;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_END_HOUR;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_CUSTOM_DATE_END_MIN;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_DAILY;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_DATE;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_MONTHLY;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_SESSION;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_TODAY;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_TYPE;
import static com.drnoob.datamonitor.core.Values.GENERAL_FRAGMENT_ID;
import static com.drnoob.datamonitor.core.Values.SESSION_CUSTOM;
import static com.drnoob.datamonitor.core.Values.SESSION_MONTHLY;
import static com.drnoob.datamonitor.core.Values.SESSION_TODAY;
import static com.drnoob.datamonitor.core.Values.SHOW_ADD_PLAN_BANNER;
import static com.drnoob.datamonitor.core.Values.TYPE_MOBILE_DATA;
import static com.drnoob.datamonitor.core.Values.TYPE_WIFI;
import static com.drnoob.datamonitor.ui.activities.MainActivity.setRefreshAppDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.formatData;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceWifiDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.updateOverview;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.RemoteException;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.data.OverviewModel;
import com.drnoob.datamonitor.ui.activities.ContainerActivity;
import com.drnoob.datamonitor.ui.activities.SetupActivity;
import com.drnoob.datamonitor.utils.NotificationService;
import com.drnoob.datamonitor.utils.SmartDataAllocationService;
import com.drnoob.datamonitor.utils.VibrationUtils;
import com.google.android.material.button.MaterialButton;

import org.jetbrains.annotations.NotNull;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import dev.oneuiproject.oneui.widget.SemToast;
import android.widget.Toast;


public class HomeFragment extends Fragment implements View.OnLongClickListener {
    private static final String TAG = HomeFragment.class.getSimpleName();
    private static final int MODE_LOAD_OVERVIEW = 0;
    private static final int MODE_REFRESH_OVERVIEW = 1;

    private LinearLayout mSetupDataPlan;
    private ConstraintLayout mGraphView;
    private MaterialButton mDismissPlanBanner, mAddDataPlan;
    private TextView mMobileDataUsage,
            mMobileDataSent,
            mMobileDataReceived,
            mWifiDataUsage,
            mWifiDataSent,
            mWifiFataReceived;
    private Long[] mobile, wifi;
    private SemToast snackbar;
    private LinearLayout mMobileDataUsageToday, mWifiUsageToday;
    private static android.view.View mMobileMon, mMobileTue, mMobileWed, mMobileThurs, mMobileFri, mMobileSat, mMobileSun,
            mWifiMon, mWifiTue, mWifiWed, mWifiThurs, mWifiFri, mWifiSat, mWifiSun;
    private LinearLayout mMonView, mTueView, mWedView, mThursView, mFriView, mSatView, mSunView;
    private static ConstraintLayout mOverview;
    private static ConstraintLayout mOverviewLoading;
    private static ImageView mRefreshOverview;
    /** Shown in place of the chart when the overview load fails. */
    private static View mOverviewLoadError;
    private static Context mContext;
    private static List<OverviewModel> mList = new ArrayList<>();
    private boolean openQuickView = false;
    private TextView mDataRemaining;
    private Long planStartDateMillis, planEndDateMillis;
    private ActivityResultLauncher<Intent> dataPlanLauncher;
    private ConstraintLayout mPlanDetailsView;
    private TextView mPlanDetailsTitle, mPlanUsage, mPlanValidity, mDailyQuota;
    private TextView mHeroTotalUsage, mHeroCycleLabel, mHeroProgressMid, mHeroProgressEnd, mPlanShortcutSubtitle;
    private android.widget.ProgressBar mHeroPlanProgress;
    private View mHeroProgressLabels, mPlanShortcut;

    private SharedPreferences preferences;

    public HomeFragment() {
        // Required empty public constructor
    }

    public boolean isOpenQuickView() {
        return openQuickView;
    }

    public void setOpenQuickView(boolean openQuickView) {
        this.openQuickView = openQuickView;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dataPlanLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), new ActivityResultCallback<ActivityResult>() {
                    @Override
                    public void onActivityResult(ActivityResult result) {
                        if (result.getResultCode() == Activity.RESULT_OK) {
                            snackbar = SemToast.makeText(getActivity().findViewById(R.id.main_root).getContext(), getString(R.string.label_data_plan_saved), Toast.LENGTH_SHORT);
                            if (PreferenceManager.getDefaultSharedPreferences(requireContext())
                                    .getString(DATA_RESET, "null").equals(DATA_RESET_CUSTOM)) {
                                if (PreferenceManager.getDefaultSharedPreferences(requireContext())
                                        .getBoolean("auto_update_data_plan", false)) {
                                    setRefreshAlarm(requireContext());
                                } else {
                                    setDataPlanNotification(requireContext());
                                }
                            }
                            mSetupDataPlan.setVisibility(View.GONE);
                            updateDataBalance();
                            snackbar.show();
                            boolean updateNotification = PreferenceManager.getDefaultSharedPreferences(getContext()).getBoolean("setup_notification", false);
                            if (updateNotification) {
                                Intent notificationIntent = new Intent(getContext(), NotificationService.NotificationUpdater.class);
                                getContext().sendBroadcast(notificationIntent);
                            }

                            com.drnoob.datamonitor.Widget.OneUiWidgetHelper.updateAllOneUiWidgets(getContext());
                        }
                    }
                }
        );

        preferences = PreferenceManager.getDefaultSharedPreferences(requireContext());
    }

    @Override
    public void onAttach(@NonNull @NotNull Context context) {
        super.onAttach(context);
        mContext = context;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        // Inflate the layout for this fragment
        View view = inflater.inflate(R.layout.fragment_home, container, false);

        mSetupDataPlan = view.findViewById(R.id.setup_data_plan);
        mGraphView = view.findViewById(R.id.graph_view);
        mDismissPlanBanner = view.findViewById(R.id.dismiss_add_plan_banner);
        mAddDataPlan = view.findViewById(R.id.add_data_plan);
        mMobileDataUsage = view.findViewById(R.id.mobile_data_usage);
        mMobileDataSent = view.findViewById(R.id.mobile_data_sent);
        mMobileDataReceived = view.findViewById(R.id.mobile_data_received);
        mWifiDataUsage = view.findViewById(R.id.wifi_data_usage);
        mWifiDataSent = view.findViewById(R.id.wifi_data_sent);
        mWifiFataReceived = view.findViewById(R.id.wifi_data_received);
        mMobileDataUsageToday = view.findViewById(R.id.data_usage_mobile_today);
        mWifiUsageToday = view.findViewById(R.id.data_usage_wifi_today);
        mDataRemaining = view.findViewById(R.id.home_data_remaining);
        mPlanDetailsView = view.findViewById(R.id.plan_details_view);
        mPlanDetailsTitle = view.findViewById(R.id.plan_details_title);
        mPlanUsage = view.findViewById(R.id.plan_usage_details);
        mPlanValidity = view.findViewById(R.id.plan_validity_details);
        mDailyQuota = view.findViewById(R.id.daily_quota);
        mHeroTotalUsage = view.findViewById(R.id.hero_total_usage);
        mHeroCycleLabel = view.findViewById(R.id.hero_cycle_label);
        mHeroPlanProgress = view.findViewById(R.id.hero_plan_progress);
        mHeroProgressLabels = view.findViewById(R.id.hero_progress_labels);
        mHeroProgressMid = view.findViewById(R.id.hero_progress_mid);
        mHeroProgressEnd = view.findViewById(R.id.hero_progress_end);
        mPlanShortcut = view.findViewById(R.id.home_data_plan_shortcut);
        mPlanShortcutSubtitle = view.findViewById(R.id.home_plan_shortcut_subtitle);
        if (mPlanShortcut != null) {
            mPlanShortcut.setOnClickListener(v -> {
                Intent intent = new Intent(getActivity(), ContainerActivity.class);
                intent.putExtra(GENERAL_FRAGMENT_ID, DATA_PLAN_FRAGMENT);
                dataPlanLauncher.launch(intent);
            });
        }

        mOverview = view.findViewById(R.id.overview);
        debugChartSeed = com.drnoob.datamonitor.ui.widget.DebugPreview.chartSeed(mContext);
        if (com.drnoob.datamonitor.BuildConfig.DEBUG) {
            android.util.Log.d("ChartSeed", "seed=" + (debugChartSeed == null ? "null"
                    : debugChartSeed.length + " values"));
        }
        mOverviewLoading = view.findViewById(R.id.overview_loading);

        mMobileMon = mOverview.findViewById(R.id.progress_mobile_mon);
        mMobileTue = mOverview.findViewById(R.id.progress_mobile_tue);
        mMobileWed = mOverview.findViewById(R.id.progress_mobile_wed);
        mMobileThurs = mOverview.findViewById(R.id.progress_mobile_thurs);
        mMobileFri = mOverview.findViewById(R.id.progress_mobile_fri);
        mMobileSat = mOverview.findViewById(R.id.progress_mobile_sat);
        mMobileSun = mOverview.findViewById(R.id.progress_mobile_sun);

        mWifiMon = mOverview.findViewById(R.id.progress_wifi_mon);
        mWifiTue = mOverview.findViewById(R.id.progress_wifi_tue);
        mWifiWed = mOverview.findViewById(R.id.progress_wifi_wed);
        mWifiThurs = mOverview.findViewById(R.id.progress_wifi_thurs);
        mWifiFri = mOverview.findViewById(R.id.progress_wifi_fri);
        mWifiSat = mOverview.findViewById(R.id.progress_wifi_sat);
        mWifiSun = mOverview.findViewById(R.id.progress_wifi_sun);

        mMonView = view.findViewById(R.id.view_mon);
        mTueView = view.findViewById(R.id.view_tue);
        mWedView = view.findViewById(R.id.view_wed);
        mThursView = view.findViewById(R.id.view_thurs);
        mFriView = view.findViewById(R.id.view_fri);
        mSatView = view.findViewById(R.id.view_sat);
        mSunView = view.findViewById(R.id.view_sun);

        mMonView.setOnLongClickListener(this::onLongClick);
        mTueView.setOnLongClickListener(this::onLongClick);
        mWedView.setOnLongClickListener(this::onLongClick);
        mThursView.setOnLongClickListener(this::onLongClick);
        mFriView.setOnLongClickListener(this::onLongClick);
        mSatView.setOnLongClickListener(this::onLongClick);
        mSunView.setOnLongClickListener(this::onLongClick);

        int[] dayLabelIds = new int[] {
                R.id.label_mon, R.id.label_tue, R.id.label_wed,
                R.id.label_thurs, R.id.label_fri, R.id.label_sat, R.id.label_sun
        };
        int dow = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK);
        int todayIdx = (dow == java.util.Calendar.SUNDAY) ? 6 : (dow - java.util.Calendar.MONDAY);
        int badgeText = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.background);
        int normalText = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.text_secondary);
        for (int i = 0; i < dayLabelIds.length; i++) {
            TextView lbl = mOverview.findViewById(dayLabelIds[i]);
            if (lbl != null) {
                if (i == todayIdx) {
                    lbl.setBackgroundResource(R.drawable.oneui_chart_today_badge);
                    lbl.setTextColor(badgeText);
                    lbl.setTypeface(null, android.graphics.Typeface.BOLD);
                } else {
                    lbl.setBackground(null);
                    lbl.setTextColor(normalText);
                    lbl.setTypeface(null, android.graphics.Typeface.NORMAL);
                }
            }
        }

        mRefreshOverview = view.findViewById(R.id.overview_refresh);
        mOverviewLoadError = view.findViewById(R.id.overview_load_error);

        updateData();
        updateDataBalance();
        refreshOverview();
        checkDataQuota();

        mMobileDataUsage.setSelected(true);
        mWifiDataUsage.setSelected(true);

        boolean showPlanBanner = preferences.getBoolean(SHOW_ADD_PLAN_BANNER, true);

        if (preferences.getFloat(DATA_LIMIT, -1) > 0 || !showPlanBanner) {
            mSetupDataPlan.setVisibility(View.GONE);
        } else {
            mSetupDataPlan.setVisibility(View.VISIBLE);
        }

        mRefreshOverview.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mRefreshOverview.animate().rotation(720).setDuration(1000)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                super.onAnimationEnd(animation);
                                mRefreshOverview.setRotation(0);
                            }
                        });
//                refreshOverview();
                UpdateOverview updateOverview = new UpdateOverview(MODE_REFRESH_OVERVIEW);
                updateOverview.execute();
            }
        });


//        if (mobile != null && mobile.length > 0) {
//
//        }
//        else {
//            Log.d(TAG, "onCreateView: refreshing data");
//            updateData();
//        }

        mAddDataPlan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(getActivity(), ContainerActivity.class);
                intent.putExtra(GENERAL_FRAGMENT_ID, DATA_PLAN_FRAGMENT);
                dataPlanLauncher.launch(intent);
            }
        });

        mDismissPlanBanner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                mSetupDataPlan.animate()
                        .alpha(0f)
                        .setDuration(200)
                        .scaleY(0.8f)
                        .scaleX(0.8f)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationStart(Animator animation) {
                                super.onAnimationStart(animation);
                                float total = mSetupDataPlan.getHeight() + 28; // just to adjust a bit of distance issue
                                mGraphView.animate()
                                        .translationY((total * -1))
                                        .setDuration(300)
                                        .setStartDelay(80)
                                        .setListener(new AnimatorListenerAdapter() {
                                            @Override
                                            public void onAnimationEnd(Animator animation) {
                                                super.onAnimationEnd(animation);

                                                mGraphView.animate()
                                                        .translationY(0)
                                                        .setDuration(0)
                                                        .setListener(new AnimatorListenerAdapter() {
                                                            @Override
                                                            public void onAnimationStart(Animator animation) {
                                                                super.onAnimationStart(animation);
                                                                mSetupDataPlan.setVisibility(View.GONE);
                                                            }
                                                        })
                                                        .start();
                                            }
                                        })
                                        .start();
                            }
                        })
                        .start();

                preferences.edit()
                        .putBoolean(SHOW_ADD_PLAN_BANNER, false)
                        .apply();
            }
        });

        mMobileDataUsageToday.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(mContext, ContainerActivity.class);
                intent.putExtra(GENERAL_FRAGMENT_ID, DATA_USAGE_TODAY);
                intent.putExtra(DATA_USAGE_SESSION, SESSION_TODAY);
                intent.putExtra(DATA_USAGE_TYPE, TYPE_MOBILE_DATA);
                intent.putExtra(DAILY_DATA_HOME_ACTION, true);
                setRefreshAppDataUsage(true);
                startActivity(intent);
            }
        });

        mWifiUsageToday.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(mContext, ContainerActivity.class);
                intent.putExtra(GENERAL_FRAGMENT_ID, DATA_USAGE_TODAY);
                intent.putExtra(DATA_USAGE_SESSION, SESSION_TODAY);
                intent.putExtra(DATA_USAGE_TYPE, TYPE_WIFI);
                intent.putExtra(DAILY_DATA_HOME_ACTION, true);
                setRefreshAppDataUsage(true);
                startActivity(intent);
            }
        });


        return view;
    }

    private void updateDataBalance() {
        if (!hasUsageAccess()) {
            // The plan card keeps its last numbers for the same reason as the totals above: a read
            // with the permission gone throws, and mobileData would stay null and be dereferenced.
            // On a fresh view the layout's dash placeholders stay instead, which is the same rule.
            return;
        }
        Long[] mobileData = null;
        int date = preferences.getInt(DATA_RESET_DATE, 1);
        String planDetailsTitle = requireContext().getString(R.string.label_plan_details_title_unknown);
        boolean isSmartAllocationEnabled = preferences.getBoolean("smart_data_allocation", false);

        try {
            if (preferences.getString(DATA_RESET, "null")
                    .equals(DATA_RESET_MONTHLY)) {
                mobileData = getDeviceMobileDataUsage(getContext(), SESSION_MONTHLY, date);
                planDetailsTitle = requireContext().getString(R.string.label_plan_details_title_monthly);
            } else if (preferences.getString(DATA_RESET, "null")
                    .equals(DATA_RESET_DAILY)) {
                mobileData = getDeviceMobileDataUsage(getContext(), SESSION_TODAY, 1);
                planDetailsTitle = requireContext().getString(R.string.label_plan_details_title_daily);
            } else {
                mobileData = getDeviceMobileDataUsage(getContext(), SESSION_CUSTOM, -1);
                planDetailsTitle = requireContext().getString(R.string.label_plan_details_title_custom);
            }

        } catch (ParseException | RemoteException e) {
            e.printStackTrace();
        }

        Float dataLimit = preferences.getFloat(DATA_LIMIT, -1);
        if (dataLimit > 0) {
            if (preferences.getString(DATA_RESET, null)
                    .equals(DATA_RESET_DAILY)) {
//                Long total = (mobileData[2]);
//                Long limit = dataLimit.longValue() * 1048576;
//                Long remaining;
//                String remainingData;
//                if (limit > total) {
//                    remaining= limit - total;
//                    remainingData = formatData(remaining / 2, remaining / 2)[2];
//                    mDataRemaining.setText(getContext().getString(R.string.label_data_remaining, remainingData));
//                }
//                else {
//                    remaining= total - limit;
//                    remainingData = formatData(remaining / 2, remaining / 2)[2];
//                    mDataRemaining.setText(getContext().getString(R.string.label_data_remaining_used_excess, remainingData));
//                }

                Long total = (mobileData[2]);
                Long limit = dataLimit.longValue() * 1048576;
                Long remaining;
                String remainingData;
                mPlanValidity.setVisibility(View.GONE);

                if (isSmartAllocationEnabled) {
                    Float quota = preferences.getFloat(DATA_QUOTA, 0F);
                    String dailyQuota = formatData(0L, (quota.longValue() * 1024 * 1024))[2];
                    mDailyQuota.setText(getString(R.string.label_daily_quota, dailyQuota));
                    mDailyQuota.setVisibility(View.VISIBLE);
                } else {
                    mDailyQuota.setVisibility(View.GONE);
                }

                if (limit > total) {
                    remaining = limit - total;
                    remainingData = formatData(remaining / 2, remaining / 2)[2];
                    mPlanUsage.setText(getContext().getString(R.string.label_data_remaining, remainingData));
                } else {
                    remaining = total - limit;
                    remainingData = formatData(remaining / 2, remaining / 2)[2];
                    mPlanUsage.setText(getContext().getString(R.string.label_data_remaining_used_excess, remainingData));
                }


            } else if (preferences.getString(DATA_RESET, null)
                    .equals(DATA_RESET_MONTHLY)) {
                String validity = getPlanValidity(SESSION_MONTHLY);
                mPlanValidity.setText(validity);
                if (isSmartAllocationEnabled) {
                    Float quota = preferences.getFloat(DATA_QUOTA, 0F);
                    String dailyQuota = formatData(0L, (quota.longValue() * 1024 * 1024))[2];
                    mDailyQuota.setText(getString(R.string.label_daily_quota, dailyQuota));
                    mDailyQuota.setVisibility(View.VISIBLE);
                } else {
                    mDailyQuota.setVisibility(View.GONE);
                }
//                Long total = getDeviceMobileDataUsage(getContext(), SESSION_MONTHLY, date)[2];
                Long total = mobileData[2];
                Long limit = dataLimit.longValue() * 1048576;
                Long remaining;
                String remainingData;
                String used = formatData(0l, total)[2];
                if (limit > total) {
                    remaining = limit - total;
                    remainingData = requireContext().getString(R.string.label_data_remaining,
                            formatData(remaining / 2, remaining / 2)[2]);
//                    mDataRemaining.setText(getContext().getString(R.string.label_data_remaining, remainingData));
                } else {
                    remaining = total - limit;
                    remainingData = requireContext().getString(R.string.label_data_remaining_used_excess,
                            formatData(remaining / 2, remaining / 2)[2]);
//                    mDataRemaining.setText(getContext().getString(R.string.label_data_remaining_used_excess, remainingData));
                }

                String usageDetails = requireContext().getString(R.string.home_plan_usage_details, used, remainingData);
                mPlanUsage.setText(usageDetails);
            } else {
                String validity = getPlanValidity(SESSION_CUSTOM);
                mPlanValidity.setText(validity);
                if (isSmartAllocationEnabled) {
                    Float quota = preferences.getFloat(DATA_QUOTA, 0F);
                    String dailyQuota = formatData(0L, (quota.longValue() * 1024 * 1024))[2];
                    mDailyQuota.setText(getString(R.string.label_daily_quota, dailyQuota));
                    mDailyQuota.setVisibility(View.VISIBLE);
                } else {
                    mDailyQuota.setVisibility(View.GONE);
                }
                Long total = (mobileData[2]);
                Long limit = dataLimit.longValue() * 1048576;
                Long remaining;
                String remainingData;
                String used = formatData(0l, total)[2];
                if (limit > total) {
                    remaining = limit - total;
                    remainingData = requireContext().getString(R.string.label_data_remaining,
                            formatData(remaining / 2, remaining / 2)[2]);
//                    mDataRemaining.setText(getContext().getString(R.string.label_data_remaining, remainingData));
                } else {
                    remaining = total - limit;
                    remainingData = requireContext().getString(R.string.label_data_remaining_used_excess,
                            formatData(remaining / 2, remaining / 2)[2]);
//                    mDataRemaining.setText(getContext().getString(R.string.label_data_remaining_used_excess, remainingData));
                }
                String usageDetails = requireContext().getString(R.string.home_plan_usage_details, used, remainingData);
                mPlanUsage.setText(usageDetails);
            }

            mDataRemaining.setVisibility(View.GONE);
            mPlanDetailsView.setVisibility(View.VISIBLE);
            mPlanDetailsTitle.setText(planDetailsTitle);

            if (mHeroTotalUsage != null && mobileData != null) {
                long totalBytes = mobileData[2];
                long limitBytes = (long) (dataLimit * 1048576f);
                String usedText = formatData(mobileData[0], mobileData[1])[2];
                String limitText = formatData(limitBytes / 2, limitBytes / 2)[2];
                int pct = limitBytes > 0 ? (int) Math.min(100, Math.round((totalBytes * 100.0) / limitBytes)) : 0;

                mHeroTotalUsage.setText(usedText);
                mHeroCycleLabel.setText(planDetailsTitle);
                mHeroPlanProgress.setVisibility(View.VISIBLE);
                mHeroPlanProgress.setProgress(pct);
                mHeroProgressLabels.setVisibility(View.VISIBLE);
                mHeroProgressMid.setText(pct + "%");
                mHeroProgressEnd.setText(limitText);
                if (mPlanShortcutSubtitle != null) {
                    mPlanShortcutSubtitle.setText(planDetailsTitle + " · " + limitText);
                }
            }
        } else {
            // No data plan is set. Hide mDataRemaining view.
            mDataRemaining.setVisibility(View.GONE);
            mPlanDetailsView.setVisibility(View.GONE);

            if (mHeroTotalUsage != null) {
                String todayMobile = (mobile != null) ? formatData(mobile[0], mobile[1])[2] : getString(R.string.app_data_usage_placeholder);
                mHeroTotalUsage.setText(todayMobile);
                mHeroCycleLabel.setText(getString(R.string.label_today));
                mHeroPlanProgress.setVisibility(View.VISIBLE);
                mHeroPlanProgress.setProgress(0);
                mHeroProgressLabels.setVisibility(View.GONE);
                if (mPlanShortcutSubtitle != null) {
                    mPlanShortcutSubtitle.setText(getString(R.string.action_add_data_plan_home));
                }
            }
        }
    }

    /**
     * Calculates the plan validity for Monthly/Custom data plans.
     *
     * @param session The plan session. One of SESSION_MONTHLY or SESSION_CUSTOM.
     *
     * @return Plan reset date and the number of days remaining as a formatted string.
     */
    @SuppressLint("StringFormatMatches")
    private String getPlanValidity(int session) {
        String validity;
        Calendar calendar = Calendar.getInstance();
        String month, ordinal, end;
        int endDate;
        int daysRemaining;
        if (session == SESSION_MONTHLY) {
            int planReset = preferences.getInt(DATA_RESET_DATE, 1);
            int daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH);
            int currentReset = Math.min(planReset, daysInMonth);
            int today = calendar.get(Calendar.DAY_OF_MONTH);
            if (today >= currentReset) {
                calendar.set(Calendar.MONTH, calendar.get(Calendar.MONTH) + 1);
                daysRemaining = daysInMonth - today + planReset;
            }
            else {
                daysRemaining = planReset - today;
            }
            month = new SimpleDateFormat("MMMM", getCurrentLocale(requireContext())).format(calendar.getTime());
            endDate = planReset;
        }
        else {
            calendar.set(Calendar.HOUR_OF_DAY, 0);
            calendar.set(Calendar.MINUTE, 0);
            calendar.set(Calendar.SECOND, 0);

            long planEndDateMillis;
            try {
                planEndDateMillis = preferences.getLong(DATA_RESET_CUSTOM_DATE_END, -1);
            }
            catch (ClassCastException e) {
                int planEndIntValue = preferences.getInt(DATA_RESET_CUSTOM_DATE_END, -1);
                planEndDateMillis = ((Number) planEndIntValue).longValue();
            }

            int planEndHour = preferences.getInt(DATA_RESET_CUSTOM_DATE_END_HOUR, 0);
            int planEndMin = preferences.getInt(DATA_RESET_CUSTOM_DATE_END_MIN, 0);

            calendar.setTimeInMillis(planEndDateMillis);
            calendar.set(Calendar.HOUR, planEndHour);
            calendar.set(Calendar.MINUTE, planEndMin);

            month = new SimpleDateFormat("MMMM", getCurrentLocale(requireContext())).format(calendar.getTime());
            endDate = calendar.get(Calendar.DAY_OF_MONTH);

            long currentTimeMillis = System.currentTimeMillis();
            long endTimeMillis = calendar.getTimeInMillis();

            long remainingMillis = endTimeMillis - currentTimeMillis;
            daysRemaining = (int) Math.round((remainingMillis / (24 * 60 * 60 * 1000.0)));
        }
        ordinal = formatOrdinalNumber(endDate, requireContext());
        end = ordinal + " " + month;
        if (daysRemaining < 0) {
            daysRemaining = 0;
        }
        String remaining = requireContext().getString(R.string.label_days_remaining, Integer.toString(daysRemaining));
        validity = requireContext().getString(R.string.label_plan_validity, end, remaining);
        return validity;
    }

    @Override
    public void onStart() {
        super.onStart();
    }

    @Override
    public void onResume() {
        super.onResume();
        // The banner goes first. Everything below reads network stats, and with the permission
        // revoked that read throws, so telling the user before anything is read is the only order
        // where the notice is guaranteed to be on screen.
        refreshUsageAccessBanner();
        updateData();
        updateDataBalance();
    }

    /**
     * Shows the standing notice when usage access has stopped, hides it when access is back.
     *
     * <p>UsageStatsManager does not fail when the permission is revoked: it keeps returning the
     * last numbers, so a null or empty check never fires. The only honest signal is the permission
     * itself, checked through the same AppOps call the rest of the app uses. Called on resume and
     * after the view is created, so returning from system settings updates it without a restart.
     */
    private void refreshUsageAccessBanner() {
        if (getView() == null) {
            return;
        }
        View banner = getView().findViewById(R.id.usage_access_banner);
        if (banner == null) {
            return;
        }
        View grant = getView().findViewById(R.id.usage_access_grant);
        if (grant != null) {
            grant.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    // The same path the cold-start redirect takes: the wizard's usage access page,
                    // which sends the user to the system setting and comes back to a fresh Home.
                    startActivity(new Intent(requireContext(), SetupActivity.class)
                            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            .putExtra(com.drnoob.datamonitor.core.Values.SETUP_VALUE,
                                    com.drnoob.datamonitor.core.Values.USAGE_ACCESS_DISABLED));
                }
            });
        }
        banner.setVisibility(hasUsageAccess() ? View.GONE : View.VISIBLE);
    }

    /**
     * Whether usage access is still granted.
     *
     * <p>When the answer cannot be read, this says granted: the alternative is accusing the user of
     * losing a permission on a guess, and skipping the read would blank a screen that may be fine.
     */
    private boolean hasUsageAccess() {
        try {
            return com.drnoob.datamonitor.Common.isUsageAccessGranted(requireContext());
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    @Override
    public void onPause() {
        super.onPause();
    }

    private void updateData() {
        if (!hasUsageAccess()) {
            // Nothing is read with the permission gone: the read throws SecurityException and the
            // activity cannot resume. On a view that already showed numbers they are the last real
            // ones and the banner says so. On a fresh view - arriving by BACK, which recreates the
            // fragment - there are no last numbers to keep, and the layout's dash placeholders are
            // what stays on screen. That is why the layout defaults are dashes and never format
            // strings: a path that skips this method used to leave the raw "%1$s" visible.
            return;
        }
        try {
            mobile = getDeviceMobileDataUsage(getContext(), SESSION_TODAY, 1);
            wifi = getDeviceWifiDataUsage(getContext(), SESSION_TODAY);
        } catch (SecurityException e) {
            // Revoked between the check above and the read itself. Same handling as the check: the
            // numbers stay, the banner explains. This catch covers the two reads only, so no other
            // failure changes behaviour.
            refreshUsageAccessBanner();
            return;
        } catch (ParseException | RemoteException e) {
            e.printStackTrace();
            return;
        }
        String[] mobileData = formatData(mobile[0], mobile[1]);
        String[] wifiData = formatData(wifi[0], wifi[1]);
        mMobileDataUsage.setText(mobileData[2]);
        mWifiDataUsage.setText(wifiData[2]);

        String mobileDataSent = getResources().getString(R.string.home_mobile_data_sent,
                mobileData[0]);
        String mobileDataReceived = getResources().getString(R.string.home_mobile_data_received,
                mobileData[1]);
        String wifiDataSent = getResources().getString(R.string.home_wifi_data_sent,
                wifiData[0]);
        String wifiDataReceived = getResources().getString(R.string.home_wifi_data_received,
                wifiData[1]);

        mMobileDataSent.setText(mobileDataSent);
        mMobileDataReceived.setText(mobileDataReceived);
        mWifiDataSent.setText(wifiDataSent);
        mWifiFataReceived.setText(wifiDataReceived);
    }

    /** What a chart column shows: the fill percentage and the day's data volume. */
    private static class ChartColumn {
        final float progress;
        final String label;

        ChartColumn(float progress, String label) {
            this.progress = progress;
            this.label = label;
        }
    }

    private static float getBarProgress(android.view.View bar) {
        Object tag = bar.getTag();
        return tag instanceof ChartColumn ? ((ChartColumn) tag).progress : 0f;
    }

    private static String getBarLabel(android.view.View bar) {
        Object tag = bar.getTag();
        return tag instanceof ChartColumn ? ((ChartColumn) tag).label : null;
    }

    /** DEBUG preview: the seven day columns, fourteen values, mobile and wifi per day. */
    private static float[] debugChartSeed;

    private static int chartSeedIndex(android.view.View bar) {
        int id = bar.getId();
        if (id == R.id.progress_mobile_mon) return 0;
        if (id == R.id.progress_wifi_mon) return 1;
        if (id == R.id.progress_mobile_tue) return 2;
        if (id == R.id.progress_wifi_tue) return 3;
        if (id == R.id.progress_mobile_wed) return 4;
        if (id == R.id.progress_wifi_wed) return 5;
        if (id == R.id.progress_mobile_thurs) return 6;
        if (id == R.id.progress_wifi_thurs) return 7;
        if (id == R.id.progress_mobile_fri) return 8;
        if (id == R.id.progress_wifi_fri) return 9;
        if (id == R.id.progress_mobile_sat) return 10;
        if (id == R.id.progress_wifi_sat) return 11;
        if (id == R.id.progress_mobile_sun) return 12;
        if (id == R.id.progress_wifi_sun) return 13;
        return -1;
    }

    /** A chart column: the bar fills the bottom of its day slot by the given percentage. */
    private static void setChartBar(final android.view.View bar, float progress, String label) {
        if (debugChartSeed != null) {
            int index = chartSeedIndex(bar);
            if (index >= 0 && index < debugChartSeed.length) {
                // Same scale the live chart uses: 500 MB is 20 on the bar, plus 2 of headroom.
                float mb = debugChartSeed[index];
                progress = mb / 25f + 2f;
                label = String.format(java.util.Locale.US, "%.1f GB", mb / 1024f);
            }
        }
        bar.setTag(new ChartColumn(progress, label));
        final float pct = Math.max(0f, Math.min(100f, progress)) / 100f;
        // The slot's height is only known after layout, so apply it then, and once more on the
        // next frame if the first attempt lands before the chart has been measured.
        final Runnable apply = new Runnable() {
            @Override
            public void run() {
                android.view.View parent = (android.view.View) bar.getParent();
                if (parent == null || parent.getHeight() <= 0) {
                    return;
                }
                int available = Math.max(0,
                        parent.getHeight() - parent.getPaddingTop() - parent.getPaddingBottom());
                android.view.ViewGroup.LayoutParams lp = bar.getLayoutParams();
                if (pct <= 0f) {
                    lp.height = 0;
                } else {
                    int minDot = Math.max(2, lp.width > 0 ? lp.width : 2);
                    lp.height = Math.min(available, Math.max(minDot, Math.round(available * pct)));
                }
                bar.setLayoutParams(lp);
                if (com.drnoob.datamonitor.BuildConfig.DEBUG) {
                    android.util.Log.d("ChartSeed", "bar=" + bar.getId()
                            + " pct=" + pct + " parentH=" + parent.getHeight()
                            + " height=" + lp.height);
                }
            }
        };
        bar.post(new Runnable() {
            @Override
            public void run() {
                apply.run();
                android.view.View parent = (android.view.View) bar.getParent();
                if (parent != null && parent.getHeight() > 0) {
                    return;
                }
                // The slot can still be unmeasured here (the card is inside a scroll view and the
                // page is often laid out a frame or two later), and one animation frame is not
                // enough to bet on. Wait for the first draw after a layout instead, then size the
                // bar from the height the slot actually got.
                final android.view.ViewTreeObserver.OnPreDrawListener wait = new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        android.view.View parent2 = (android.view.View) bar.getParent();
                        if (parent2 == null || parent2.getHeight() <= 0) {
                            return true;
                        }
                        bar.getViewTreeObserver().removeOnPreDrawListener(this);
                        apply.run();
                        return true;
                    }
                };
                bar.getViewTreeObserver().addOnPreDrawListener(wait);
            }
        });
    }

    private static void resetOverview() {
        mOverviewLoading.setAlpha(0.0f);
        mOverview.setAlpha(1.0f);

        OverviewModel model = null;

        for (int i = 0; i < mList.size(); i++) {
            model = mList.get(i);
            long mobileSent = (model.getTotalMobile() / 2l) * 1048576;
            long mobileReceived = mobileSent;
            long wifiSent = (model.getTotalWifi() / 2l) * 1048576;
            long wifiReceived = wifiSent;
            String data = formatData(mobileSent, mobileReceived)[2];
            String wifi = formatData(wifiSent, wifiReceived)[2];
            switch (i) {
                case 0:
                    setChartBar(mMobileMon, (model.getTotalMobile() / 25) + 2, data);  // 500 MB is 20 in the progressBar, so divided by 25. Added 2 to fix margin issue
                    setChartBar(mWifiMon, (model.getTotalWifi() / 25) + 2, wifi);
                    break;

                case 1:
                    setChartBar(mMobileTue, (model.getTotalMobile() / 25) + 2, data);
                    setChartBar(mWifiTue, (model.getTotalWifi() / 25) + 2, wifi);
                    break;

                case 2:
                    setChartBar(mMobileWed, (model.getTotalMobile() / 25) + 2, data);
                    setChartBar(mWifiWed, (model.getTotalWifi() / 25) + 2, wifi);
                    break;

                case 3:
                    setChartBar(mMobileThurs, (model.getTotalMobile() / 25) + 2, data);
                    setChartBar(mWifiThurs, (model.getTotalWifi() / 25) + 2, wifi);
                    break;

                case 4:
                    setChartBar(mMobileFri, (model.getTotalMobile() / 25) + 2, data);
                    setChartBar(mWifiFri, (model.getTotalWifi() / 25) + 2, wifi);
                    break;

                case 5:
                    setChartBar(mMobileSat, (model.getTotalMobile() / 25) + 2, data);
                    setChartBar(mWifiSat, (model.getTotalWifi() / 25) + 2, wifi);
                    break;

                case 6:
                    setChartBar(mMobileSun, (model.getTotalMobile() / 25) + 2, data);
                    setChartBar(mWifiSun, (model.getTotalWifi() / 25) + 2, wifi);
                    break;
            }
        }
    }

    private static void refreshOverview() {
        if (isOverviewAvailable()) {
            mOverviewLoading.setAlpha(0.0f);
            mOverview.setAlpha(1.0f);

            OverviewModel model = null;

            for (int i = 0; i < mList.size(); i++) {
                model = mList.get(i);
                long mobileSent = (model.getTotalMobile() / 2l) * 1048576;
                long mobileReceived = mobileSent;
                long wifiSent = (model.getTotalWifi() / 2l) * 1048576;
                long wifiReceived = wifiSent;
                String data = formatData(mobileSent, mobileReceived)[2];
                String wifi = formatData(wifiSent, wifiReceived)[2];
                switch (i) {
                    case 0:
                        setChartBar(mMobileMon, (model.getTotalMobile() / 25) + 2, data);  // 500 MB is 20 in the progressBar, so divided by 25. Added 2 to fix margin issue
                        setChartBar(mWifiMon, (model.getTotalWifi() / 25) + 2, wifi);
                        break;

                    case 1:
                        setChartBar(mMobileTue, (model.getTotalMobile() / 25) + 2, data);
                        setChartBar(mWifiTue, (model.getTotalWifi() / 25) + 2, wifi);
                        break;

                    case 2:
                        setChartBar(mMobileWed, (model.getTotalMobile() / 25) + 2, data);
                        setChartBar(mWifiWed, (model.getTotalWifi() / 25) + 2, wifi);
                        break;

                    case 3:
                        setChartBar(mMobileThurs, (model.getTotalMobile() / 25) + 2, data);
                        setChartBar(mWifiThurs, (model.getTotalWifi() / 25) + 2, wifi);
                        break;

                    case 4:
                        setChartBar(mMobileFri, (model.getTotalMobile() / 25) + 2, data);
                        setChartBar(mWifiFri, (model.getTotalWifi() / 25) + 2, wifi);
                        break;

                    case 5:
                        setChartBar(mMobileSat, (model.getTotalMobile() / 25) + 2, data);
                        setChartBar(mWifiSat, (model.getTotalWifi() / 25) + 2, wifi);
                        break;

                    case 6:
                        setChartBar(mMobileSun, (model.getTotalMobile() / 25) + 2, data);
                        setChartBar(mWifiSun, (model.getTotalWifi() / 25) + 2, wifi);
                        break;
                }
            }
        } else {
            UpdateOverview updateOverview = new UpdateOverview(MODE_LOAD_OVERVIEW);
            updateOverview.execute();
        }
    }

    private static boolean isOverviewAvailable() {
        return mList.size() > 0;
    }

    @Override
    public boolean onLongClick(View view) {
        setOpenQuickView(true);
        float translation = getTranslation(view);
        float finalTranslation = translation;

        View popupView = LayoutInflater.from(getContext()).inflate(R.layout.layout_overview_quick_view, null);
        TextView overviewMobile = popupView.findViewById(R.id.overview_mobile_data);
        TextView overviewWifi = popupView.findViewById(R.id.overview_wifi);

        PopupWindow popupWindow = new PopupWindow(popupView,
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                true);
        popupWindow.setAnimationStyle(R.style.PopupAnimation);

        if (!preferences.getBoolean("disable_haptics", false)) {
            VibrationUtils.hapticMajor(getContext());
        }
        if (isOverviewAvailable()) {
            try {
                String[] dataUsage = getDataUsage(view);
                overviewMobile.setText(dataUsage[0]);
                overviewWifi.setText(dataUsage[1]);
                popupWindow.setElevation(100);
                view.setElevation(100);
                popupWindow.showAtLocation(getView(), Gravity.CENTER, 0, 0);
            } catch (NullPointerException e) {
                e.printStackTrace();
            }
        }
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent motionEvent) {
                if (isOpenQuickView()) {
                    if (motionEvent.getAction() == MotionEvent.ACTION_UP ||
                            motionEvent.getAction() == MotionEvent.ACTION_CANCEL) {
                        if (!preferences.getBoolean("disable_haptics", false)) {
                            VibrationUtils.hapticMinor(getContext());
                        }
                        popupWindow.dismiss();
                        setOpenQuickView(false);
                    }
                }
                return false;
            }
        });
        return false;
    }

    private String[] getDataUsage(View view) {
        String mobile, wifi;
        if (view.getId() == R.id.view_mon) {
            mobile = getBarLabel(mMobileMon);
                            wifi = getBarLabel(mWifiMon);
} else if (view.getId() == R.id.view_tue) {
            mobile = getBarLabel(mMobileTue);
                            wifi = getBarLabel(mWifiTue);
} else if (view.getId() == R.id.view_wed) {
            mobile = getBarLabel(mMobileWed);
                            wifi = getBarLabel(mWifiWed);
} else if (view.getId() == R.id.view_thurs) {
            mobile = getBarLabel(mMobileThurs);
                            wifi = getBarLabel(mWifiThurs);
} else if (view.getId() == R.id.view_fri) {
            mobile = getBarLabel(mMobileFri);
                            wifi = getBarLabel(mWifiFri);
} else if (view.getId() == R.id.view_sat) {
            mobile = getBarLabel(mMobileSat);
                            wifi = getBarLabel(mWifiSat);
} else if (view.getId() == R.id.view_sun) {
            mobile = getBarLabel(mMobileSun);
                            wifi = getBarLabel(mWifiSun);
} else {
            mobile = getString(R.string.app_data_usage_placeholder);
                            wifi = getString(R.string.app_data_usage_placeholder);
        }
        return new String[]{mobile, wifi};
    }

    private Float getTranslation(View view) {
        float translation;
        if (view.getId() == R.id.view_mon) {
            if (getBarProgress(mMobileMon) > 90 || getBarProgress(mWifiMon) > 90) {
                                translation = 230;
                            } else if (getBarProgress(mMobileMon) < 20 || getBarProgress(mWifiMon) > 20) {
                                translation = 230;
                            } else {
                                translation = 100;
                            }
} else if (view.getId() == R.id.view_tue) {
            if (getBarProgress(mMobileTue) > 90 || getBarProgress(mWifiTue) > 90) {
                                translation = 230;
                            } else {
                                translation = 100;
                            }
} else if (view.getId() == R.id.view_wed) {
            if (getBarProgress(mMobileWed) > 90 || getBarProgress(mWifiWed) > 90) {
                                translation = -230;
                            } else {
                                translation = 100;
                            }
} else if (view.getId() == R.id.view_thurs) {
            if (getBarProgress(mMobileThurs) > 90 || getBarProgress(mWifiThurs) > 90) {
                                translation = 230;
                            } else {
                                translation = 100;
                            }
} else if (view.getId() == R.id.view_fri) {
            if (getBarProgress(mMobileFri) > 90 || getBarProgress(mWifiFri) > 90) {
                                translation = 230;
                            } else {
                                translation = 100;
                            }
} else if (view.getId() == R.id.view_sat) {
            if (getBarProgress(mMobileSat) > 90 || getBarProgress(mWifiSat) > 90) {
                                translation = 230;
                            } else if (getBarProgress(mMobileSat) < 20 || getBarProgress(mWifiSat) > 20) {
                                translation = -230;
                            } else {
                                translation = 100;
                            }
} else if (view.getId() == R.id.view_sun) {
            if (getBarProgress(mMobileSun) > 90 || getBarProgress(mWifiSun) > 90) {
                                translation = 230;
                            } else {
                                translation = 100;
                            }
} else {
            translation = 100;
        }
        return translation;
    }

    private static class UpdateOverview extends AsyncTask<Object, Object, List<OverviewModel>> {
        private int mode;

        public UpdateOverview(int mode) {
            this.mode = mode;
        }

        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            Log.d(TAG, "onPreExecute: update overview");
            if (mode == MODE_LOAD_OVERVIEW) {
                mOverview.animate().alpha(0.0f);
                mOverviewLoading.setAlpha(1.0f);
            } else if (mode == MODE_REFRESH_OVERVIEW) {
                mOverviewLoading.setAlpha(0.0f);
                mOverview.setAlpha(1.0f);
            }
        }

        @Override
        protected List<OverviewModel> doInBackground(Object[] objects) {
            Calendar calendar = Calendar.getInstance();
            int day = calendar.get(Calendar.DAY_OF_WEEK);
            int[] days;
            List<OverviewModel> list = null;
            switch (day) {
                case Calendar.MONDAY:
                    days = new int[]{Calendar.MONDAY};
                    break;

                case Calendar.TUESDAY:
                    days = new int[]{Calendar.MONDAY, Calendar.TUESDAY};
                    break;

                case Calendar.WEDNESDAY:
                    days = new int[]{Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY};
                    break;

                case Calendar.THURSDAY:
                    days = new int[]{Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY};
                    break;

                case Calendar.FRIDAY:
                    days = new int[]{Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                            Calendar.THURSDAY, Calendar.FRIDAY};
                    break;

                case Calendar.SATURDAY:
                    days = new int[]{Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                            Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY};
                    break;

                case Calendar.SUNDAY:
                    days = new int[]{Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                            Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY};
                    break;

                default:
                    days = new int[]{0};
                    break;
            }

            try {
                list = updateOverview(mContext, days);
                mList = list;

                Log.d(TAG, "doInBackground: " + mList.size());

            } catch (ParseException e) {
                e.printStackTrace();
            } catch (RemoteException e) {
                e.printStackTrace();
            } catch (SecurityException e) {
                // Usage access revoked: the same read as the totals above, on a background thread.
                // list stays null, which is the error state onPostExecute already draws, so the
                // chart shows its own notice instead of the app dying in a worker thread.
                e.printStackTrace();
            }

            return list;
        }

        @Override
        protected void onPostExecute(List<OverviewModel> list) {
            super.onPostExecute(list);
            if (list == null) {
                // doInBackground leaves the list null when the load throws (ParseException or
                // RemoteException). Show the error state instead of an empty 260dp chart box.
                mOverviewLoading.animate().alpha(0.0f);
                mOverview.setVisibility(View.GONE);
                if (mOverviewLoadError != null) {
                    mOverviewLoadError.setVisibility(View.VISIBLE);
                }
                return;
            }
            mOverview.setVisibility(View.VISIBLE);
            if (mOverviewLoadError != null) {
                mOverviewLoadError.setVisibility(View.GONE);
            }
            mOverview.animate().alpha(1.0f);
            mOverviewLoading.animate().alpha(0.0f);
            refreshOverview();
        }
    }

    private void checkDataQuota() {
        if (preferences.getBoolean("smart_data_allocation", false)) {
            long scheduledTime = preferences.getLong(DATA_QUOTA_SCHEDULED_RESET, 0);
            long performedTime = preferences.getLong(DATA_QUOTA_PERFORMED_RESET, 0);

            if (scheduledTime > 0 &&
                    scheduledTime < System.currentTimeMillis() &&
                    performedTime < scheduledTime) {
                Log.d(TAG, "checkDataQuota: Performing a quota reset");

                WorkManager workManager = WorkManager.getInstance(requireContext());
                workManager.cancelUniqueWork("smart_data_allocation");
                workManager.cancelUniqueWork("data_rollover");
                OneTimeWorkRequest smartDataAllocationWorkRequest = new OneTimeWorkRequest
                        .Builder(SmartDataAllocationService.class)
                        .build();

                workManager.enqueueUniqueWork(
                        "smart_data_allocation",
                        ExistingWorkPolicy.KEEP,
                        smartDataAllocationWorkRequest
                );
            }
        }
    }
}