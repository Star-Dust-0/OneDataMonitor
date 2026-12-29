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

package com.drnoob.datamonitor.ui.activities;

import static com.drnoob.datamonitor.Common.setLanguage;
import static com.drnoob.datamonitor.core.Values.APP_COUNTRY_CODE;
import static com.drnoob.datamonitor.core.Values.APP_LANGUAGE_CODE;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.drnoob.datamonitor.Common;
import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.AppsListAdapter;
import com.drnoob.datamonitor.adapters.data.AppDataUsageModel;
import com.drnoob.datamonitor.adapters.data.AppModel;
import com.drnoob.datamonitor.core.task.DatabaseHandler;
import com.drnoob.datamonitor.databinding.ActivityAppPickerBinding;
import com.drnoob.datamonitor.utils.AppExecutors;
import com.drnoob.datamonitor.utils.CrashReporter;
import com.drnoob.datamonitor.utils.LocaleHelper;
import com.drnoob.datamonitor.utils.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class AppPickerActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    private ActivityAppPickerBinding binding;
    private final List<AppModel> mAppsList = new ArrayList<>();
    private final List<AppModel> mAllAppsList = new ArrayList<>();
    private LinearLayout mDataLoading;
    private AppsListAdapter mAdapter;
    private boolean showSystem = false;
    private boolean dividerAdded = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        MainActivity.setTheme(AppPickerActivity.this);
        Thread.setDefaultUncaughtExceptionHandler(new CrashReporter(getApplicationContext()));
        String languageCode = SharedPreferences.getUserPrefs(this).getString(APP_LANGUAGE_CODE, "null");
        String countryCode = SharedPreferences.getUserPrefs(this).getString(APP_COUNTRY_CODE, "");
        if ("null".equals(languageCode)) {
            setLanguage(this, "en", countryCode);
        } else {
            setLanguage(this, languageCode, countryCode);
        }
        super.onCreate(savedInstanceState);
        binding = ActivityAppPickerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        int bgColor = getResources().getColor(R.color.background, getTheme());
        Common.applyOneUiBarBackground(binding.screenRoot, bgColor);
        Common.applyOneUiBackButton(binding.screenRoot, this);
        Common.applyOneUiOverflowIcon(binding.screenRoot, this);
        getWindow().setStatusBarColor(bgColor);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            getWindow().setNavigationBarColor(bgColor);
        }

        mDataLoading = findViewById(R.id.layout_list_loading);
        binding.appsView.setLayoutManager(new LinearLayoutManager(this));
        binding.appsView.setHasFixedSize(false);

        refreshAppsListAsync();

        binding.searchEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence charSequence, int i, int i1, int i2) {
            }

            @Override
            public void onTextChanged(CharSequence charSequence, int i, int i1, int i2) {
                if (charSequence != null && charSequence.length() > 0) {
                    if (binding.clearSearch.getVisibility() != View.VISIBLE) {
                        showClearButton();
                    }
                } else {
                    if (binding.clearSearch.getVisibility() == View.VISIBLE) {
                        hideClearButton();
                    }
                }
                searchApp(charSequence != null ? charSequence.toString() : "");
            }

            @Override
            public void afterTextChanged(Editable editable) {
            }
        });

        binding.clearSearch.setOnClickListener(view -> {
            binding.searchEditText.setText("");
            hideClearButton();
        });
    }

    public void returnResult(Intent resultData) {
        setResult(RESULT_OK, resultData);
        finish();
    }

    private void showClearButton() {
        binding.clearSearch.setAlpha(0f);
        binding.clearSearch.animate()
                .alpha(1f)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animation) {
                        binding.clearSearch.setVisibility(View.VISIBLE);
                    }
                })
                .start();
    }

    private void hideClearButton() {
        binding.clearSearch.animate()
                .alpha(0f)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        binding.clearSearch.setVisibility(View.GONE);
                    }
                })
                .start();
    }

    private void refreshAppsListAsync() {
        final Context appContext = getApplicationContext();
        AppExecutors.io().execute(() -> {
            List<AppModel> userApps = new ArrayList<>();
            List<AppModel> allApps = new ArrayList<>();
            try {
                DatabaseHandler handler = DatabaseHandler.getInstance(appContext);
                List<AppDataUsageModel> cachedUsage = handler.getUsageList();
                if (cachedUsage != null && !cachedUsage.isEmpty()) {
                    for (AppDataUsageModel model : cachedUsage) {
                        AppModel app = new AppModel(model.getAppName(), model.getPackageName(), model.isSystemApp());
                        if (!model.isSystemApp()) {
                            userApps.add(app);
                        }
                        allApps.add(app);
                    }
                } else {
                    PackageManager manager = appContext.getPackageManager();
                    List<ApplicationInfo> installed = manager.getInstalledApplications(0);
                    for (ApplicationInfo info : installed) {
                        boolean isSys = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                        String label = manager.getApplicationLabel(info).toString();
                        AppModel app = new AppModel(label, info.packageName, isSys);
                        if (!isSys) {
                            userApps.add(app);
                        }
                        allApps.add(app);
                    }
                }
                Collections.sort(userApps, (o1, o2) -> o1.getAppName().compareToIgnoreCase(o2.getAppName()));
                Collections.sort(allApps, (o1, o2) -> o1.getAppName().compareToIgnoreCase(o2.getAppName()));
            } catch (Exception e) {
                e.printStackTrace();
            }

            AppExecutors.postMain(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                mAppsList.clear();
                mAppsList.addAll(userApps);
                mAllAppsList.clear();
                mAllAppsList.addAll(allApps);
                loadApps();
            });
        });
    }

    private void loadApps() {
        List<AppModel> source = showSystem ? mAllAppsList : mAppsList;
        mAdapter = new AppsListAdapter(this, source);
        if (!dividerAdded) {
            binding.appsView.addItemDecoration(oneUiDivider(this));
            dividerAdded = true;
        }
        binding.appsView.setAdapter(mAdapter);
        mDataLoading.animate()
                .alpha(0f)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        mDataLoading.setVisibility(View.GONE);
                        binding.appsView.animate().alpha(1f).start();
                    }
                })
                .start();
    }

    private void showAllApps() {
        String query = binding.searchEditText.getText() != null
                ? binding.searchEditText.getText().toString() : "";
        if (!query.isEmpty()) {
            searchApp(query);
            return;
        }
        mAdapter = new AppsListAdapter(this, mAllAppsList);
        binding.appsView.swapAdapter(mAdapter, true);
    }

    private void showUserApps() {
        String query = binding.searchEditText.getText() != null
                ? binding.searchEditText.getText().toString() : "";
        if (!query.isEmpty()) {
            searchApp(query);
            return;
        }
        mAdapter = new AppsListAdapter(this, mAppsList);
        binding.appsView.swapAdapter(mAdapter, true);
    }

    private void searchApp(String searchText) {
        String trimmed = searchText != null ? searchText.trim() : "";
        List<AppModel> base = showSystem ? mAllAppsList : mAppsList;
        if (!trimmed.isEmpty()) {
            String needle = trimmed.toLowerCase(Locale.ROOT);
            List<AppModel> searchList = new ArrayList<>();
            for (AppModel app : base) {
                if (app.getAppName() != null
                        && app.getAppName().toLowerCase(Locale.ROOT).contains(needle)) {
                    searchList.add(app);
                }
            }
            mAdapter = new AppsListAdapter(this, searchList);
        } else {
            mAdapter = new AppsListAdapter(this, base);
        }
        binding.appsView.swapAdapter(mAdapter, true);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.app_picker_menu, menu);
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem item = menu.findItem(R.id.menu_show_system);
        if (item != null) {
            item.setTitle(getString(showSystem
                    ? R.string.label_hide_system_apps
                    : R.string.label_show_system_apps));
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        if (item.getItemId() == R.id.menu_show_system) {
            showSystem = !showSystem;
            if (showSystem) {
                showAllApps();
            } else {
                showUserApps();
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private static DividerItemDecoration oneUiDivider(Context context) {
        DividerItemDecoration divider = new DividerItemDecoration(context, DividerItemDecoration.VERTICAL);
        Drawable line = ContextCompat.getDrawable(context, R.drawable.oneui_list_divider);
        if (line != null) {
            divider.setDrawable(line);
        }
        return divider;
    }
}