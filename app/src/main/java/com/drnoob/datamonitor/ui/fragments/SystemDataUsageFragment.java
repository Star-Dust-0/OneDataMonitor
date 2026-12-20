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

import static com.drnoob.datamonitor.core.Values.DAILY_DATA_HOME_ACTION;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_SESSION;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_TYPE;
import static com.drnoob.datamonitor.core.Values.SESSION_TODAY;
import static com.drnoob.datamonitor.core.Values.TYPE_MOBILE_DATA;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getAppMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getAppWifiDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceWifiDataUsage;

import android.app.Activity;
import android.content.Context;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.RemoteException;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.AppDataUsageAdapter;
import com.drnoob.datamonitor.adapters.data.AppDataUsageModel;
import com.drnoob.datamonitor.core.task.DatabaseHandler;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class SystemDataUsageFragment extends Fragment {
    private static final String TAG = SystemDataUsageFragment.class.getSimpleName();

    private RecyclerView mAppsView;
    private LinearLayout mLoading;
    private Context mContext;
    private Activity mActivity;
    private SwipeRefreshLayout mDataRefresh;
    private TextView mSession, mType;
    /** The empty state is the shared One UI empty-state layout, so its root is not a TextView. */
    private View mEmptyList;
    private LinearLayout mTopBar;
    private List<AppDataUsageModel> mList = new ArrayList<>();
    private AppDataUsageAdapter mAdapter;

    public SystemDataUsageFragment() {
        // Required empty public constructor
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        mContext = context;
        mActivity = getActivity();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mAppsView = null;
        mLoading = null;
        mDataRefresh = null;
        mEmptyList = null;
        mTopBar = null;
        mAdapter = null;
    }

    @Override
    public void onDetach() {
        super.onDetach();
        mContext = null;
        mActivity = null;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_system_data_usage, container, false);

        mAppsView = view.findViewById(R.id.app_data_usage_recycler);
        mLoading = view.findViewById(R.id.layout_list_loading);
        mDataRefresh = view.findViewById(R.id.refresh_data_usage);
        mTopBar = view.findViewById(R.id.top_bar);
        mEmptyList = view.findViewById(R.id.empty_list);
        mList = AppDataUsageFragment.mSystemList;
        mAdapter = new AppDataUsageAdapter(mList, mContext);
        mAdapter.setActivity(getActivity());
        mAppsView = view.findViewById(R.id.app_data_usage_recycler);

        int session = getActivity().getIntent().getIntExtra(DATA_USAGE_SESSION, SESSION_TODAY);
        int type = getActivity().getIntent().getIntExtra(DATA_USAGE_TYPE, TYPE_MOBILE_DATA);

        if (getActivity().getIntent() != null) {
            Boolean fromHome = getActivity().getIntent().getBooleanExtra(DAILY_DATA_HOME_ACTION, false);
            if (fromHome) {
                mTopBar.setVisibility(View.GONE);
                mAppsView.setPadding(0, 20, 0, 0);
            }
        }

        if (mList.size() > 0) {
            mLoading.setAlpha(0.0f);
            onDataLoaded();
        } else {
            loadSystemAppsData(session, type);
        }

        mDataRefresh.setOnRefreshListener(() -> loadSystemAppsData(session, type));

        return view;
    }

    private void onDataLoaded() {
        if (!isAdded() || mAppsView == null || mContext == null) {
            return;
        }
        Log.e(TAG, "onDataLoaded: " + mList.size() + " system");
        mAdapter = new AppDataUsageAdapter(mList, mContext);
        mAdapter.setActivity(mActivity);
        mAppsView.setAdapter(mAdapter);
        mAppsView.setLayoutManager(new LinearLayoutManager(mContext));
        mLoading.animate().alpha(0.0f);
        mAppsView.animate().alpha(1.0f);
        mDataRefresh.setRefreshing(false);
        if (mList.size() <= 0) {
            mEmptyList.setVisibility(View.VISIBLE);
        } else {
            mEmptyList.setVisibility(View.GONE);
        }
    }

    private void loadSystemAppsData(int session, int type) {
        if (mContext == null || mAppsView == null) {
            return;
        }
        final Context appContext = mContext.getApplicationContext();
        mLoading.animate().alpha(1.0f);
        mAppsView.animate().alpha(0.0f);
        mEmptyList.setVisibility(View.GONE);
        mDataRefresh.setRefreshing(true);

        com.drnoob.datamonitor.utils.AppExecutors.io().execute(() -> {
            List<AppDataUsageModel> loaded = new ArrayList<>();
            if (!com.drnoob.datamonitor.Common.hasUsageAccess(appContext)) {
                Log.e(TAG, "loadSystemAppsData: usage access missing, leaving the list empty");
            } else {
                DatabaseHandler handler = new DatabaseHandler(appContext);
                List<AppDataUsageModel> list = handler.getUsageList();
                long deviceTotal = 0L;
                try {
                    deviceTotal = (type == TYPE_MOBILE_DATA)
                            ? getDeviceMobileDataUsage(appContext, session, 1)[2]
                            : getDeviceWifiDataUsage(appContext, session)[2];
                } catch (ParseException | RemoteException e) {
                    e.printStackTrace();
                }

                for (int i = 0; i < list.size(); i++) {
                    AppDataUsageModel currentData = list.get(i);
                    if (!currentData.isSystemApp()) {
                        continue;
                    }
                    try {
                        Long[] usage = (type == TYPE_MOBILE_DATA)
                                ? getAppMobileDataUsage(appContext, currentData.getUid(), session)
                                : getAppWifiDataUsage(appContext, currentData.getUid(), session);
                        long sent = usage[0];
                        long received = usage[1];
                        if (sent > 0 || received > 0) {
                            AppDataUsageModel model = new AppDataUsageModel();
                            model.setAppName(currentData.getAppName());
                            model.setPackageName(currentData.getPackageName());
                            model.setUid(currentData.getUid());
                            model.setSentMobile(sent);
                            model.setReceivedMobile(received);
                            model.setSession(session);
                            model.setType(type);

                            long total = sent + received;
                            int progress = deviceTotal > 0
                                    ? (int) (((total / (double) deviceTotal) * 100.0) * 5.0)
                                    : 0;
                            model.setProgress(progress);
                            loaded.add(model);
                        }
                    } catch (ParseException | RemoteException e) {
                        e.printStackTrace();
                    }
                }

                Collections.sort(loaded, (o1, o2) -> {
                    o1.setMobileTotal((o1.getSentMobile() + o1.getReceivedMobile()) / 1024f);
                    o2.setMobileTotal((o2.getSentMobile() + o2.getReceivedMobile()) / 1024f);
                    return o2.getMobileTotal().compareTo(o1.getMobileTotal());
                });
            }

            com.drnoob.datamonitor.utils.AppExecutors.postMain(() -> {
                mList.clear();
                mList.addAll(loaded);
                onDataLoaded();
            });
        });
    }
}