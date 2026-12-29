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

package com.drnoob.datamonitor.adapters;

import static com.drnoob.datamonitor.core.Values.EXTRA_APP_NAME;
import static com.drnoob.datamonitor.core.Values.EXTRA_APP_PACKAGE;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.recyclerview.widget.RecyclerView;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.data.AppModel;
import com.drnoob.datamonitor.adapters.data.LiveData;
import com.drnoob.datamonitor.ui.activities.AppPickerActivity;
import com.drnoob.datamonitor.utils.AppExecutors;

import java.util.ArrayList;
import java.util.List;

public class AppsListAdapter extends RecyclerView.Adapter<AppsListAdapter.AppsListViewHolder> {

    private Activity mActivity;
    private List<AppModel> mAppsList;
    private final List<AppModel> mSelectedApps = new ArrayList<>();
    private boolean isSelectionView = false;
    private LiveData mLiveData;

    public AppsListAdapter(Activity activity, List<AppModel> appsList) {
        this.mActivity = activity;
        this.mAppsList = appsList != null ? appsList : new ArrayList<>();
        setHasStableIds(true);

        if (!(activity instanceof AppPickerActivity) && activity instanceof ViewModelStoreOwner) {
            mLiveData = new ViewModelProvider((ViewModelStoreOwner) activity).get(LiveData.class);
            Boolean sel = mLiveData.getIsAppSelectionView().getValue();
            if (sel != null) {
                isSelectionView = sel;
            }
            if (activity instanceof LifecycleOwner) {
                mLiveData.getSelectedAppsList().observe((LifecycleOwner) activity, appModels -> {
                    if (appModels != null && appModels.isEmpty() && (isSelectionView || !mSelectedApps.isEmpty())) {
                        isSelectionView = false;
                        Boolean currentMode = mLiveData.getIsAppSelectionView().getValue();
                        if (currentMode == null || currentMode) {
                            mLiveData.setIsAppSelectionView(false);
                        }
                        mSelectedApps.clear();
                        for (AppModel item : mAppsList) {
                            item.setIsSelected(false);
                        }
                        notifyDataSetChanged();
                    }
                });
            }
        }
    }

    @Override
    public long getItemId(int position) {
        if (position < 0 || position >= mAppsList.size()) {
            return RecyclerView.NO_ID;
        }
        String pkg = mAppsList.get(position).getPackageName();
        return pkg != null ? ((long) pkg.hashCode() & 0xFFFFFFFFL) : position;
    }

    @NonNull
    @Override
    public AppsListViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new AppsListViewHolder(
                LayoutInflater.from(parent.getContext()).inflate(R.layout.app_list_item, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull AppsListViewHolder holder, int position) {
        AppModel app = mAppsList.get(position);
        String pkg = app.getPackageName();
        holder.appName.setText(app.getAppName());
        holder.appPackageName.setText(pkg);
        holder.appIcon.setTag(pkg);

        bindRowState(holder, app, pkg);

        holder.itemView.setOnClickListener(view -> {
            if (mActivity instanceof AppPickerActivity) {
                Intent resultData = new Intent();
                resultData.putExtra(EXTRA_APP_NAME, app.getAppName());
                resultData.putExtra(EXTRA_APP_PACKAGE, app.getPackageName());
                ((AppPickerActivity) mActivity).returnResult(resultData);
            } else if (isSelectionView && mLiveData != null) {
                toggleSelection(holder, app, pkg);
            }
        });

        holder.itemView.setOnLongClickListener(view -> {
            if (mActivity instanceof AppPickerActivity || mLiveData == null) {
                return false;
            }
            if (!isSelectionView) {
                isSelectionView = true;
            }
            Boolean currentMode = mLiveData.getIsAppSelectionView().getValue();
            if (currentMode == null || !currentMode) {
                mLiveData.setIsAppSelectionView(true);
            }
            toggleSelection(holder, app, pkg);
            return true;
        });
    }

    private void toggleSelection(@NonNull AppsListViewHolder holder, @NonNull AppModel app, String pkg) {
        boolean nextSelected = !Boolean.TRUE.equals(app.getIsSelected());
        app.setIsSelected(nextSelected);
        if (nextSelected) {
            if (!mSelectedApps.contains(app)) {
                mSelectedApps.add(app);
            }
        } else {
            mSelectedApps.remove(app);
        }
        bindRowState(holder, app, pkg);
        mLiveData.setSelectedAppsList(new ArrayList<>(mSelectedApps));
    }

    private void bindRowState(@NonNull AppsListViewHolder holder, @NonNull AppModel app, String pkg) {
        if (Boolean.TRUE.equals(app.getIsSelected())) {
            holder.appIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            holder.appIcon.setImageDrawable(ContextCompat.getDrawable(mActivity, R.drawable.ic_check_circle));
            if (holder.itemView.getBackground() != null) {
                holder.itemView.getBackground().setTint(mActivity.getColor(R.color.search_bg));
            }
        } else {
            holder.appIcon.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (holder.itemView.getBackground() != null) {
                holder.itemView.getBackground().setTint(mActivity.getColor(R.color.surface));
            }
            bindAppIconAsync(holder.appIcon, pkg);
        }
    }

    private void bindAppIconAsync(@NonNull ImageView target, String pkg) {
        Drawable cached = AppDataUsageAdapter.getCachedIcon(pkg);
        if (cached != null) {
            target.setImageDrawable(cached);
            return;
        }
        target.setImageDrawable(ContextCompat.getDrawable(mActivity, R.mipmap.ic_launcher));
        if (pkg == null || pkg.isEmpty()) {
            return;
        }
        final Context appContext = mActivity.getApplicationContext();
        AppExecutors.io().execute(() -> {
            Drawable loaded = null;
            try {
                loaded = appContext.getPackageManager().getApplicationIcon(pkg);
                AppDataUsageAdapter.putCachedIcon(pkg, loaded);
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            final Drawable result = loaded;
            if (result != null) {
                AppExecutors.postMain(() -> {
                    if (pkg.equals(target.getTag())) {
                        target.setImageDrawable(result);
                    }
                });
            }
        });
    }

    @Override
    public int getItemCount() {
        return mAppsList != null ? mAppsList.size() : 0;
    }

    public static class AppsListViewHolder extends RecyclerView.ViewHolder {
        private final TextView appName, appPackageName;
        private final ImageView appIcon;

        public AppsListViewHolder(@NonNull View itemView) {
            super(itemView);
            appName = itemView.findViewById(R.id.app_name);
            appPackageName = itemView.findViewById(R.id.app_package);
            appIcon = itemView.findViewById(R.id.app_icon);
        }
    }
}
