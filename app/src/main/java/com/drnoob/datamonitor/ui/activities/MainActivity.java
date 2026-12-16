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

import static com.drnoob.datamonitor.Common.isAppInstalled;
import static com.drnoob.datamonitor.Common.isReadPhoneStateGranted;
import static com.drnoob.datamonitor.Common.isUsageAccessGranted;
import static com.drnoob.datamonitor.Common.refreshService;
import static com.drnoob.datamonitor.Common.setLanguage;
import static com.drnoob.datamonitor.core.Values.ALARM_PERMISSION_DENIED;
import static com.drnoob.datamonitor.core.Values.APP_COUNTRY_CODE;
import static com.drnoob.datamonitor.core.Values.APP_DATA_USAGE_WARNING_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.APP_DATA_USAGE_WARNING_CHANNEL_NAME;
import static com.drnoob.datamonitor.core.Values.APP_LANGUAGE_CODE;
import static com.drnoob.datamonitor.core.Values.ABOUT_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.APP_THEME;
import static com.drnoob.datamonitor.core.Values.BOTTOM_NAVBAR_ITEM_SETTINGS;
import static com.drnoob.datamonitor.core.Values.DATA_RESET_DATE;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_NOTIFICATION_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_NOTIFICATION_CHANNEL_NAME;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_SYSTEM;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_VALUE;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_WARNING_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.DATA_USAGE_WARNING_CHANNEL_NAME;
import static com.drnoob.datamonitor.core.Values.DISABLE_BATTERY_OPTIMISATION_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.DIAGNOSTICS_HISTORY_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.DIAGNOSTICS_SETTINGS_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.GENERAL_FRAGMENT_ID;
import static com.drnoob.datamonitor.core.Values.NETWORK_SIGNAL_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.NETWORK_SIGNAL_CHANNEL_NAME;
import static com.drnoob.datamonitor.core.Values.OTHER_NOTIFICATION_CHANNEL_ID;
import static com.drnoob.datamonitor.core.Values.OTHER_NOTIFICATION_CHANNEL_NAME;
import static com.drnoob.datamonitor.core.Values.READ_PHONE_STATE_DISABLED;
import static com.drnoob.datamonitor.core.Values.REQUEST_POST_NOTIFICATIONS;
import static com.drnoob.datamonitor.core.Values.SESSION_TODAY;
import static com.drnoob.datamonitor.core.Values.SETUP_COMPLETED;
import static com.drnoob.datamonitor.core.Values.SETUP_VALUE;
import static com.drnoob.datamonitor.core.Values.SHOULD_SHOW_BATTERY_OPTIMISATION_ERROR;
import static com.drnoob.datamonitor.core.Values.TYPE_MOBILE_DATA;
import static com.drnoob.datamonitor.core.Values.UPDATE_NOTIFICATION_CHANNEL;
import static com.drnoob.datamonitor.core.Values.UPDATE_VERSION;
import static com.drnoob.datamonitor.core.Values.USAGE_ACCESS_DISABLED;
import static com.drnoob.datamonitor.ui.fragments.AppDataUsageFragment.getAppContext;
import static com.drnoob.datamonitor.ui.fragments.AppDataUsageFragment.onDataLoaded;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getAppMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getAppWifiDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeletedAppsMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeletedAppsWifiDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceMobileDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getDeviceWifiDataUsage;
import static com.drnoob.datamonitor.utils.NetworkStatsHelper.getTetheringDataUsage;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.RemoteException;
import android.provider.Settings;
import android.text.Spannable;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavDestination;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.BuildConfig;
import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.adapters.data.AppDataUsageModel;
import com.drnoob.datamonitor.core.task.DatabaseHandler;
import com.drnoob.datamonitor.databinding.ActivityMainBinding;
import com.drnoob.datamonitor.utils.CrashReporter;
import com.drnoob.datamonitor.utils.SharedPreferences;
import com.drnoob.datamonitor.utils.LocaleHelper;
import com.google.android.material.appbar.CollapsingToolbarLayout;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.elevation.SurfaceColors;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }
    private static final String TAG = MainActivity.class.getSimpleName();
    ActivityMainBinding binding;

    public static List<AppDataUsageModel> mAppsList = new ArrayList<>();
    public static List<AppDataUsageModel> mUserAppsList = new ArrayList<>();
    public static List<AppDataUsageModel> mSystemAppsList = new ArrayList<>();
    public static int value;
    public static String themeSwitch;
    private static Boolean isDataLoading = false;
    private static Boolean refreshAppDataUsage = false;

    public static Boolean getRefreshAppDataUsage() {
        return refreshAppDataUsage;
    }

    public static void setRefreshAppDataUsage(Boolean refreshAppDataUsage) {
        MainActivity.refreshAppDataUsage = refreshAppDataUsage;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        MainActivity.setTheme(MainActivity.this);
        Thread.setDefaultUncaughtExceptionHandler(new CrashReporter(MainActivity.this));
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            if (!isReadPhoneStateGranted(MainActivity.this)) {
                startActivity(new Intent(this, SetupActivity.class)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        .putExtra(SETUP_VALUE, READ_PHONE_STATE_DISABLED));
                finish();
            }
        }
        super.onCreate(savedInstanceState);
        String languageCode = SharedPreferences.getUserPrefs(this).getString(APP_LANGUAGE_CODE, "null");
        String countryCode = SharedPreferences.getUserPrefs(this).getString(APP_COUNTRY_CODE, "");
        if (languageCode.equals("null")) {
            setLanguage(this, "en", countryCode);
        } else {
            setLanguage(this, languageCode, countryCode);
        }

        try {
            refreshService(this);
        } catch (Exception e) {
            e.printStackTrace();
        }
        try {
            if (isUsageAccessGranted(MainActivity.this)) {

                // The overview reads the debug chart seed while it inflates, so the seed has to be
                // in place before the content view is set.
                com.drnoob.datamonitor.ui.widget.DebugPreview.consumeChartSeedFromIntent(MainActivity.this);
                binding = ActivityMainBinding.inflate(getLayoutInflater());
                setTheme(R.style.Theme_DataMonitor);
                setContentView(binding.getRoot());
                // ToolbarLayout installs its toolbar as the support action bar itself, and it
                // applies the system bar insets to its own app bar, content and footer.
                setupTopBar();
                // Back goes to the Home tab first and only leaves the app from Home. This is the
                // dispatcher callback, not onBackPressed: with enableOnBackInvokedCallback the
                // predictive back gesture never reaches an overridden onBackPressed, so a
                // super.onBackPressed() there finished the activity from any tab.
                getOnBackPressedDispatcher().addCallback(this,
                        new androidx.activity.OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                if (binding.bottomNavigationView.getSelectedItemId()
                                        != R.id.bottom_menu_home) {
                                    binding.bottomNavigationView
                                            .setSelectedItemId(R.id.bottom_menu_home);
                                    return;
                                }
                                // Home: let the system do what it does, which is finish.
                                setEnabled(false);
                                getOnBackPressedDispatcher().onBackPressed();
                            }
                        });
                int bgColor = getResources().getColor(R.color.background, getTheme());
                binding.mainRoot.getAppBarLayout().setBackgroundColor(bgColor);
                getWindow().setStatusBarColor(bgColor);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    getWindow().setNavigationBarColor(bgColor);
                }
                binding.bottomNavigationView.setClipToOutline(true);
                // The bar floats over the page instead of being a footer, so the page has to know
                // how much of itself the bar covers. The navigation inset lifts the bar, and the
                // scrollable inside the current screen gets that space as bottom padding, so the
                // last card clears the bar instead of being sliced by the content edge.
                // 5dp, not 8dp: measured on the Home frame, the gap from the bar's bottom edge to
                // the gesture handle's top was 18.3dp where the One UI reference is 15.2dp, and the
                // handle's top sits 13.7dp above the screen bottom, so the bar belongs 28.9dp up:
                // the 24dp navigation inset plus 4.9dp. The inset is part of that gap already, so
                // the margin is what is left, not something added on top of the inset.
                ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
                    int navBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
                    ViewGroup.LayoutParams barParams = binding.bottomNavigationView.getLayoutParams();
                    if (barParams instanceof ViewGroup.MarginLayoutParams) {
                        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) barParams;
                        int target = Math.round(5 * getResources().getDisplayMetrics().density) + navBottom;
                        if (margins.bottomMargin != target) {
                            margins.bottomMargin = target;
                            binding.bottomNavigationView.setLayoutParams(margins);
                        }
                    }
                    return insets;
                });
                binding.bottomNavigationView.post(this::applyBarSpace);
                com.drnoob.datamonitor.utils.AppUpdater.init(this);
                com.drnoob.datamonitor.utils.AppUpdater.autoCheck(this);

                SharedPreferences.getUserPrefs(this).edit().putBoolean(SETUP_COMPLETED, true).apply();

                if (binding.bottomNavigationView.getSelectedItemId() == R.id.bottom_menu_home) {
                    setScreenTitle(getString(R.string.app_name));
                }

                NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.main_nav_host_fragment);
                NavController controller = navHostFragment.getNavController();
                controller.addOnDestinationChangedListener(new NavController.OnDestinationChangedListener() {
                    @Override
                    public void onDestinationChanged(@NotNull NavController navController, @NotNull NavDestination navDestination, @Nullable Bundle bundle) {
                        changeBanner(navDestination);
                        binding.mainNavHostFragment.post(MainActivity.this::applyBarSpace);
                        MenuItem barItem = binding.bottomNavigationView.getMenu()
                                .findItem(navDestination.getId());
                        if (barItem != null) {
                            barItem.setChecked(true);
                        }
                        if (com.drnoob.datamonitor.BuildConfig.DEBUG) {
                            StringBuilder fragments = new StringBuilder();
                            NavHostFragment host = (NavHostFragment) getSupportFragmentManager()
                                    .findFragmentById(R.id.main_nav_host_fragment);
                            if (host != null) {
                                for (androidx.fragment.app.Fragment f : host.getChildFragmentManager().getFragments()) {
                                    fragments.append(f.getClass().getSimpleName())
                                            .append(f.isVisible() ? "(visible) " : "(hidden) ");
                                }
                            }
                            Log.d("MainActivityNav", "destination id=" + navDestination.getId()
                                    + " label=" + navDestination.getLabel()
                                    + " host children=" + fragments);
                        }
                    }
                });   // working

                // One explicit navigate per tab tap. The library's own wiring asks for
                // restoreState, and navigation 2.x answers that silently: it restores a saved
                // back stack instead of adding the destination's fragment, which is how the
                // Setup list stayed on screen under the App usage title. The four tabs are
                // top-level screens with nothing to restore, so each tap is single top with a
                // pop back to the start destination and no state saved or restored.
                final int startDestinationId = controller.getGraph().getStartDestinationId();
                final NavHostFragment navHost = navHostFragment;
                binding.bottomNavigationView.setOnItemSelectedListener(item -> {
                    // A page fragment can come back from a restored state without a view: it sits at
                    // CREATED, the previous page's view stays in the container, and the destination
                    // shows the old screen under the new title. Clear such a shell first, then let
                    // the navigate below build the destination again.
                    boolean clearedShell = false;
                    for (Fragment fragment : navHost.getChildFragmentManager().getFragments()) {
                        if (fragment.getView() == null) {
                            navHost.getChildFragmentManager().beginTransaction()
                                    .remove(fragment).commitNowAllowingStateLoss();
                            clearedShell = true;
                        }
                    }
                    NavDestination current = controller.getCurrentDestination();
                    if (!clearedShell && current != null && current.getId() == item.getItemId()) {
                        return true;
                    }
                    NavOptions options = new NavOptions.Builder()
                            .setLaunchSingleTop(!clearedShell)
                            .setPopUpTo(startDestinationId, false)
                            .build();
                    try {
                        controller.navigate(item.getItemId(), null, options);
                    } catch (IllegalArgumentException e) {
                        Log.e("MainActivityNav", "no destination for bar item " + item.getItemId(), e);
                        return false;
                    }
                    if (com.drnoob.datamonitor.BuildConfig.DEBUG) {
                        logNavState(controller, "right after tap " + item.getItemId());
                        binding.mainNavHostFragment.postDelayed(
                                () -> logNavState(controller, "after tap " + item.getItemId()), 700);
                    }
                    return true;
                });

                DatabaseHandler databaseHandler = new DatabaseHandler(MainActivity.this);
                if (databaseHandler.getUsageList() != null && databaseHandler.getUsageList().size() > 0) {

                } else {
                    MainActivity.FetchApps fetchApps = new MainActivity.FetchApps(this);
                    fetchApps.execute();

                }


                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    createNotificationChannel();
                }

                value = getIntent().getIntExtra(DATA_USAGE_VALUE, 0);

                if (value == DATA_USAGE_SYSTEM) {
                    binding.bottomNavigationView.setVisibility(View.GONE);
                    binding.bottomNavigationView.setSelectedItemId(R.id.bottom_menu_app_data_usage);
                    setScreenTitle(getString(R.string.system_data_usage));
                    binding.mainRoot.setShowNavigationButtonAsBack(true);
                    controller.navigate(R.id.system_data_usage);  // >> working
                }
                if (value != DATA_USAGE_SYSTEM) {
                    if (!isDataLoading()) {
                        MainActivity.LoadData loadData = new MainActivity.LoadData(MainActivity.this, SESSION_TODAY, TYPE_MOBILE_DATA);
                        loadData.execute();
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    NotificationManager notificationManager = getSystemService(NotificationManager.class);
                    if (!notificationManager.areNotificationsEnabled()) {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_POST_NOTIFICATIONS);
                    }
                }
            } else {
                onResume();
            }
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        } catch (Exception e) {
            e.printStackTrace();
        }


        handleDebugPreview();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // A debug seed that arrives while the app is already open has to reach the overview too:
        // the overview reads the seed when it inflates, so rebuild the page once. One rebuild
        // only, because a re-created activity is not handed the same intent again.
        if (com.drnoob.datamonitor.ui.widget.DebugPreview.consumeChartSeedFromIntent(this)) {
            recreate();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_POST_NOTIFICATIONS) {
            if (grantResults.length > 0 && grantResults[0] != PackageManager.PERMISSION_GRANTED) {
                new com.drnoob.datamonitor.ui.widget.OneUiConfirmSheet(MainActivity.this)
                        .setTitle(getString(R.string.label_permission_denied))
                        .setBody(getString(R.string.notification_permission_denied_body))
                        .setNegative(getString(R.string.action_cancel), null)
                        .setPositive(getString(R.string.action_grant), new Runnable() {
                            @Override
                            public void run() {
                                Intent intent = new Intent();
                                intent.setAction("android.settings.APP_NOTIFICATION_SETTINGS");
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                intent.putExtra("app_package", getPackageName());
                                intent.putExtra("app_uid", getApplicationInfo().uid);
                                intent.putExtra("android.provider.extra.APP_PACKAGE", getPackageName());

                                startActivity(intent);
                            }
                        })
                        .show();
            }
        }
    }

    private void checkBatteryOptimisationState() {
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        if (powerManager.isIgnoringBatteryOptimizations(getPackageName())) {
            // Battery optimisation is disabled
            Log.d(TAG, "checkBatteryOptimisationState: Disabled");
        } else {
            // Battery optimisation is enabled
            Log.d(TAG, "checkBatteryOptimisationState: Enabled");
            if (SharedPreferences.getUserPrefs(this).getBoolean(SHOULD_SHOW_BATTERY_OPTIMISATION_ERROR, true)) {
                new com.drnoob.datamonitor.ui.widget.OneUiConfirmSheet(this)
                        .setTitle(getString(R.string.label_battery_optimisation))
                        .setBody(getString(R.string.battery_optimisation_enabled_info))
                        .addOption(getString(R.string.disable_battery_optimisation), true, new Runnable() {
                            @Override
                            public void run() {
                                startActivity(new Intent(MainActivity.this, ContainerActivity.class)
                                        .putExtra(GENERAL_FRAGMENT_ID, DISABLE_BATTERY_OPTIMISATION_FRAGMENT));
                            }
                        })
                        .addOption(getString(R.string.label_do_not_show_again), false, new Runnable() {
                            @Override
                            public void run() {
                                SharedPreferences.getUserPrefs(MainActivity.this).edit()
                                        .putBoolean(SHOULD_SHOW_BATTERY_OPTIMISATION_ERROR, false)
                                        .apply();
                            }
                        })
                        .addOption(getString(R.string.action_cancel), false, null)
                        .setCancelable(true)
                        // The prompt is a one-time nudge: once it has been seen and closed,
                        // it does not come back on the next launch.
                        .setOnDismiss(new Runnable() {
                            @Override
                            public void run() {
                                SharedPreferences.getUserPrefs(MainActivity.this).edit()
                                        .putBoolean(SHOULD_SHOW_BATTERY_OPTIMISATION_ERROR, false)
                                        .apply();
                            }
                        })
                        .show();
            }
        }
    }

    private void initializebottomNavigationViewBar() {
        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.main_nav_host_fragment);
        NavController controller = navHostFragment.getNavController();
        controller.addOnDestinationChangedListener(new NavController.OnDestinationChangedListener() {
            @Override
            public void onDestinationChanged(@NotNull NavController navController, @NotNull NavDestination navDestination, @Nullable Bundle bundle) {
                changeBanner(navDestination);
            }
        });   // working

//        NavigationUI.setupWithNavController(binding.bottomNavigationViewigationView, controller);  // working
    }


    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** The ⋮ button the app bar carries, and the One UI grid menu behind it. */
    private void setupTopBar() {
        if (binding.mainRoot == null) {
            return;
        }
        // The folded title is the toolbar's own title, so its type comes from the toolbar, not
        // from CollapsingToolbarLayout or from a titleTextAppearance item in the theme: the
        // library's SemToolbar inflates with defStyleAttr = ?attr/toolbarStyle, and that style
        // (Widget.Material3.Toolbar) already sets titleTextAppearance to ?attr/textAppearanceTitleMedium,
        // which wins over the theme. Set it on the toolbar itself, which is the view that draws
        // the folded title.
        binding.mainRoot.getToolbar().setTitleTextAppearance(this, R.style.OneUiSmallTitle);
        binding.mainRoot.getToolbar().setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.toolbar_more) {
                showOverflowMenu(binding.mainRoot.getToolbar());
                return true;
            }
            return false;
        });
        // The SESL app bar sizes an expandable bar from a proportion of the available height
        // (AppBarLayout.calculateInternalHeight). Measured on the emulator, the base is 2209px,
        // so 0.23 gave a 508px bar: 193dp below the status bar, which left a dead gap under the
        // large title. One UI's large-title bar is about 120dp there, which is 318px, so the
        // proportion is 318 / 2209. The collapse, the fade of the large title and the fade-in of
        // the toolbar title all stay SESL's own behaviour.
        binding.mainRoot.getAppBarLayout().seslSetCustomHeightProportion(true, 0.145f);

        // The collapsing bar paints its own scrim once the title folds away, and that scrim is
        // the library default rather than the page colour: on a light page it comes out black
        // with the dark collapsed title on top of it. Point both scrims at the page background
        // so the folded bar is the same surface as the expanded one.
        // The folded bar paints itself dark: the dump shows the folded bar's band as the app bar
        // wrapper, the collapsing bar and the toolbar, all three in the same rectangle, so the
        // colour is painted by one of them and not by a scrim. Paint the band itself.
        int background = getResources().getColor(R.color.background, getTheme());
        View collapsingBar = binding.mainRoot.findViewById(R.id.toolbarlayout_collapsing_toolbar);
        if (collapsingBar != null) {
            collapsingBar.setBackgroundColor(background);
            if (collapsingBar instanceof CollapsingToolbarLayout) {
                CollapsingToolbarLayout collapsing = (CollapsingToolbarLayout) collapsingBar;
                collapsing.setContentScrimColor(background);
                collapsing.setStatusBarScrimColor(background);
                // The library hands its large title to Material's CollapsingToolbarLayout, and
                // Material's defaults centre that title horizontally and pin it to the top of the
                // bar, which is what the light screenshot showed: a centred title with the page
                // action a row below it. One UI keeps the large title at the left edge, 24dp in,
                // sitting at the bottom of the bar, with the bar's actions on the row above it
                // (app:toolbarGravity="top" in activity_main.xml). The sizes are the One UI 9
                // large and collapsed title appearances.
                collapsing.setExpandedTitleGravity(Gravity.START | Gravity.BOTTOM);
                collapsing.setCollapsedTitleGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                collapsing.setExpandedTitleMarginStart(dp(24));
                collapsing.setExpandedTitleMarginBottom(dp(12));
                collapsing.setExpandedTitleTextAppearance(R.style.OneUiLargeTitle);
                // No collapsed appearance here on purpose: the library sets the folded title on
                // the toolbar itself (mainToolbar.title), so its weight and size come from the
                // theme's titleTextAppearance, not from CollapsingToolbarLayout.
            }
        }
        View appBarBand = binding.mainRoot.findViewById(R.id.toolbarlayout_app_bar);
        if (appBarBand != null) {
            appBarBand.setBackgroundColor(background);
        }
        View mainToolbar = binding.mainRoot.findViewById(R.id.toolbarlayout_main_toolbar);
        if (mainToolbar != null) {
            mainToolbar.setBackgroundColor(background);
        }
    }

    /**
     * Debug only: what the NavController and the nav host's own fragments say a moment after a
     * tap, once the committed transaction has had time to run.
     */
    private void logNavState(NavController controller, String when) {
        NavDestination destination = controller.getCurrentDestination();
        StringBuilder children = new StringBuilder();
        NavHostFragment host = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.main_nav_host_fragment);
        String containerViews = "";
        if (host != null) {
            for (Fragment fragment : host.getChildFragmentManager().getFragments()) {
                children.append(fragment.getClass().getSimpleName())
                        .append("[tag=").append(fragment.getTag()).append(']')
                        .append(fragment.isAdded() ? "(added)" : "(not added)")
                        .append(fragment.isHidden() ? "(isHidden)" : "")
                        .append(fragment.getView() == null ? "(noView)" : "(view)")
                        .append(fragment.isVisible() ? "(visible) " : "(invisible) ")
                        .append(fragment.getLifecycle().getCurrentState().name())
                        .append(' ');
            }
            // The container's own children, which is where an orphaned page view would show up.
            View hostView = host.getView();
            if (hostView instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) hostView;
                StringBuilder names = new StringBuilder();
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    // Which fragment owns the view that is actually in the container: null means
                    // the view is left behind by a fragment that is no longer there.
                    Fragment owner = host.getChildFragmentManager().findFragmentById(child.getId());
                    if (owner == null) {
                        owner = host.getChildFragmentManager().findFragment(child);
                    }
                    names.append(child.getClass().getSimpleName())
                            .append('#').append(child.getId())
                            .append('(').append(owner == null ? "no owner" : owner.getClass().getSimpleName())
                            .append(')').append(' ');
                }
                containerViews = " containerChildren=" + group.getChildCount() + "[" + names + "]";
            }
        }
        String entry = "null";
        if (controller.getCurrentBackStackEntry() != null) {
            String entryId = controller.getCurrentBackStackEntry().getId();
            // The fragment for the current entry is looked up by the entry id as its tag; a
            // fragment carrying another tag is not the one the entry drives.
            Fragment byTag = host == null ? null
                    : host.getChildFragmentManager().findFragmentByTag(entryId);
            entry = controller.getCurrentBackStackEntry().getDestination().getId()
                    + "/" + controller.getCurrentBackStackEntry().getLifecycle().getCurrentState()
                    + " max=" + controller.getCurrentBackStackEntry().getMaxLifecycle()
                    + " entryId=" + entryId
                    + " fragmentForEntry=" + (byTag == null ? "null" : byTag.getClass().getSimpleName());
        }
        Log.d("MainActivityNav", when + ": destination="
                + (destination == null ? "null" : destination.getId())
                + " entry=" + entry
                + " hostLifecycle=" + host.getLifecycle().getCurrentState()
                + " hostViewAttached=" + (host.getView() != null && host.getView().isAttachedToWindow())
                + " fmDestroyed=" + host.getChildFragmentManager().isDestroyed()
                + " stateSaved=" + host.getChildFragmentManager().isStateSaved()
                + " children=[" + children + "]" + containerViews);
    }

    private void setScreenTitle(CharSequence title) {
        if (com.drnoob.datamonitor.BuildConfig.DEBUG) {
            Log.d("MainActivityNav", "setScreenTitle(" + title + ")", new Throwable("caller"));
        }
        if (binding != null && binding.mainRoot != null) {
            binding.mainRoot.setTitle(title);
            // the app bar draws the title, the toolbar carries it for screen readers
            binding.mainRoot.getToolbar().setContentDescription(title);
        } else if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(title);
        }
    }

    /** One UI grid menu behind the ⋮ button: Settings and a real About screen. */
    private void showOverflowMenu(View anchor) {
        com.drnoob.datamonitor.ui.widget.OneUiPopupMenu menu =
                new com.drnoob.datamonitor.ui.widget.OneUiPopupMenu(this);
        menu.add(R.id.menu_settings, getString(R.string.settings));
        menu.add(R.id.menu_about, getString(R.string.about));
        menu.setOnItemClickListener(itemId -> {
            if (itemId == R.id.menu_settings) {
                startActivity(new Intent(MainActivity.this, ContainerActivity.class)
                        .putExtra(GENERAL_FRAGMENT_ID, BOTTOM_NAVBAR_ITEM_SETTINGS));
            } else if (itemId == R.id.menu_about) {
                startActivity(new Intent(MainActivity.this, ContainerActivity.class)
                        .putExtra(GENERAL_FRAGMENT_ID, ABOUT_FRAGMENT));
            }
        });
        menu.show(anchor);
    }

    private void changeBanner(NavDestination navDestination) {
        String destination = navDestination.getLabel().toString();
        Spannable banner;

        if (destination.equalsIgnoreCase(getString(R.string.home))) {
            // Home Fragment
            setScreenTitle(getString(R.string.app_name));
        } else if (destination.equalsIgnoreCase(getString(R.string.setup))) {
            // Setup Fragment
            setScreenTitle(getString(R.string.setup));
        } else if (destination.equalsIgnoreCase(getString(R.string.app_data_usage))) {
            // App data usage Fragment
            setScreenTitle(getString(R.string.app_data_usage));
        } else if (destination.equalsIgnoreCase(getString(R.string.network_diagnostics))) {
            // Network diagnostics Fragment
            setScreenTitle(getString(R.string.network_diagnostics));
        } else {
            // Unknown Fragment
        }

    }


    @Override
    protected void onStart() {
        super.onStart();
        verifyAppVersion();
//        initializebottomNavigationViewBar();

        if (!PreferenceManager.getDefaultSharedPreferences(MainActivity.this)
                .getBoolean(ALARM_PERMISSION_DENIED, false)) {
            AlarmManager alarmManager = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (!alarmManager.canScheduleExactAlarms()) {
                    new com.drnoob.datamonitor.ui.widget.OneUiConfirmSheet(this)
                            .setTitle(getString(R.string.error_alarm_permission_denied))
                            .setBody(getString(R.string.error_alarm_permission_denied_dialog_summary))
                            .setCancelable(false)
                            .setNegative(getString(R.string.action_cancel), null)
                            .setPositive(getString(R.string.action_grant), new Runnable() {
                                @Override
                                public void run() {
                                    Intent intent = new Intent();
                                    intent.setAction(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
                                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                    startActivity(intent);
                                }
                            })
                            .setOnDismiss(new Runnable() {
                                @Override
                                public void run() {
                                    PreferenceManager.getDefaultSharedPreferences(MainActivity.this).edit()
                                            .putBoolean(ALARM_PERMISSION_DENIED, true)
                                            .apply();
                                }
                            })
                            .show();
                }
            }
        }
    }

    /**
     * DEBUG only: `--es oneui_preview <name>` jumps straight to the screen that owns a sheet,
     * so the screenshots script does not have to walk the UI or run a real diagnostics test.
     */
    private void handleDebugPreview() {
        // Taken out of the intent here: the previews below start screens and sheets, and acting on
        // the same extra again after a re-created activity is what made the chart seed rebuild the
        // activity from onCreate for ever (a black screen and dozens of the same log line).
        String preview = com.drnoob.datamonitor.ui.widget.DebugPreview.consume(this);
        if (com.drnoob.datamonitor.BuildConfig.DEBUG) {
            // Says whether a debug preview extra reached this activity at all: the screenshots
            // depend on it, and a missing extra looks exactly like a preview that does nothing.
            Log.d("MainActivityNav", "preview extra=" + preview);
        }
        if (preview == null) {
            return;
        }
        if (com.drnoob.datamonitor.ui.widget.DebugPreview.DOWNLOAD_SERVER.equals(preview)
                || com.drnoob.datamonitor.ui.widget.DebugPreview.UPLOAD_SERVER.equals(preview)) {
            startActivity(new Intent(this, ContainerActivity.class)
                    .putExtra(GENERAL_FRAGMENT_ID, DIAGNOSTICS_SETTINGS_FRAGMENT)
                    .putExtra(com.drnoob.datamonitor.ui.widget.DebugPreview.EXTRA, preview));
        } else if (com.drnoob.datamonitor.ui.widget.DebugPreview.DATA_WARNING_TRIGGER.equals(preview)) {
            // The trigger sheet lives in the Setup tab; open it so the sheet follows on its own.
            binding.bottomNavigationView.setSelectedItemId(R.id.bottom_menu_setup);
        } else if (com.drnoob.datamonitor.ui.widget.DebugPreview.HISTORY_SEED.equals(preview)) {
            com.drnoob.datamonitor.ui.widget.DebugPreview.seedHistory(this);
            startActivity(new Intent(this, ContainerActivity.class)
                    .putExtra(GENERAL_FRAGMENT_ID, DIAGNOSTICS_HISTORY_FRAGMENT));
        }
    }


    /**
     * Whether the launch-time usage-access check has already run in this process.
     *
     * <p>Static on purpose. It has to survive a configuration change, so a rotation is not mistaken
     * for a fresh launch and does not send the user back to the wizard, and it has to reset with the
     * process, which is exactly what a cold start is. A saved-instance-state check would tie the
     * decision to the view lifecycle instead of to the launch.
     */
    private static boolean launchUsageCheckDone;

    @Override
    protected void onResume() {
        super.onResume();
        try {
            // The wizard takes over on a fresh launch with no usage access, which is the first-run
            // path. It must not fire on a later resume in the same session: revoking the permission
            // while the app is open should leave the user on Home with the banner and the last real
            // numbers, not throw them back into setup.
            if (!launchUsageCheckDone) {
                launchUsageCheckDone = true;
                if (!isUsageAccessGranted(MainActivity.this)) {
                    startActivity(new Intent(this, SetupActivity.class)
                            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            .putExtra(SETUP_VALUE, USAGE_ACCESS_DISABLED));
                }
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                if (!isReadPhoneStateGranted(MainActivity.this)) {
                    startActivity(new Intent(this, SetupActivity.class)
                            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            .putExtra(SETUP_VALUE, READ_PHONE_STATE_DISABLED));
                }
            }
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        }
        try {
            checkBatteryOptimisationState();
        } catch (Exception e) {
            e.printStackTrace();
        }

        // Action bar title resets while changing theme in settings, setting current title
//        NavController controller = Navigation.findNavController(this, R.id.main_nav_host_fragment);
//        if (controller.getCurrentDestination().getId() == R.id.bottom_menu_settings) {
//            getSupportActionBar().setTitle(getString(R.string.settings));
//        }

    }

    @Override
    protected void onDestroy() {
        // The eight One UI widgets read the numbers again when the app closes; the legacy 2x2
        // widget this used to refresh has been removed.
        com.drnoob.datamonitor.Widget.OneUiWidgetHelper.updateAllOneUiWidgets(this);
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // the app bar carries one action: the ⋮ that opens the grid menu. Inflating it here
        // rather than on the toolbar directly keeps it when the action bar re-creates the menu.
        getMenuInflater().inflate(R.menu.toolbar_more_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull @NotNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            if (value == DATA_USAGE_SYSTEM) {
                                value = 0;
                                finish();
                            }
} else if (item.getItemId() == R.id.toolbar_settings) {
            startActivity(new Intent(MainActivity.this, ContainerActivity.class)
                                    .putExtra(GENERAL_FRAGMENT_ID, BOTTOM_NAVBAR_ITEM_SETTINGS));
            //                startActivity(new Intent(MainActivity.this, MainActivity.class));
        }
        return super.onOptionsItemSelected(item);
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private void createNotificationChannel() {
        NotificationChannel usageChannel = new NotificationChannel(DATA_USAGE_NOTIFICATION_CHANNEL_ID,
                DATA_USAGE_NOTIFICATION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW);
        NotificationChannel warningChannel = new NotificationChannel(DATA_USAGE_WARNING_CHANNEL_ID, DATA_USAGE_WARNING_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH);
        NotificationChannel appWarningChannel = new NotificationChannel(APP_DATA_USAGE_WARNING_CHANNEL_ID, APP_DATA_USAGE_WARNING_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH);
        NotificationChannel networkSignalChannel = new NotificationChannel(NETWORK_SIGNAL_CHANNEL_ID, NETWORK_SIGNAL_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH);
        NotificationChannel otherChannel = new NotificationChannel(OTHER_NOTIFICATION_CHANNEL_ID, OTHER_NOTIFICATION_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH);
        warningChannel.enableVibration(true);
        warningChannel.enableLights(true);
        appWarningChannel.enableVibration(true);
        appWarningChannel.enableLights(true);
        Uri sound = Uri.parse(ContentResolver.SCHEME_ANDROID_RESOURCE + "://" + getPackageName() + "/" + R.raw.silent);
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .build();
//        networkSignalChannel.setSound(sound, attributes);
        networkSignalChannel.setSound(Uri.EMPTY, null);
        networkSignalChannel.setShowBadge(false);
        networkSignalChannel.enableVibration(false);
        networkSignalChannel.enableLights(false);
        networkSignalChannel.setBypassDnd(true);
        otherChannel.enableVibration(true);
        otherChannel.enableLights(true);

        List<NotificationChannel> channels = new ArrayList<>();
        channels.add(usageChannel);
        channels.add(warningChannel);
        channels.add(appWarningChannel);
        channels.add(networkSignalChannel);
        channels.add(otherChannel);


        NotificationManager notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (PreferenceManager.getDefaultSharedPreferences(MainActivity.this)
                .getBoolean(UPDATE_NOTIFICATION_CHANNEL, true)) {
            notificationManager.deleteNotificationChannel("NetworkSignal.Notification");
            PreferenceManager.getDefaultSharedPreferences(MainActivity.this).edit()
                    .putBoolean(UPDATE_NOTIFICATION_CHANNEL, false)
                    .apply();
        }
        notificationManager.createNotificationChannels(channels);
    }

    protected void disableSelectedItem(int selectedItemIndex) {
        for (int i = 0; i <= 3; i++) {
            if (i == selectedItemIndex) {
                binding.bottomNavigationView.getMenu().getItem(selectedItemIndex).setEnabled(false);
            } else {
                binding.bottomNavigationView.getMenu().getItem(i).setEnabled(true);
            }
        }
    }

    private static class FetchApps extends AsyncTask {
        private final Context mContext;

        public FetchApps(Context mContext) {
            this.mContext = mContext;
        }

        @Override
        protected Object doInBackground(Object[] objects) {
            Log.d(TAG, "doInBackground: checking applications");
            PackageManager packageManager = mContext.getPackageManager();
            List<ApplicationInfo> allApps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA);
            List<AppDataUsageModel> modelList = new ArrayList<>();
            AppDataUsageModel model = null;
            DatabaseHandler databaseHandler = new DatabaseHandler(mContext);

            for (ApplicationInfo applicationInfo : allApps) {
                if ((applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 1) {
                    // System app
                    modelList.add(new AppDataUsageModel(packageManager.getApplicationLabel(applicationInfo).toString(),
                            applicationInfo.packageName,
                            applicationInfo.uid,
                            true));
                } else {
                    // User app
                    modelList.add(new AppDataUsageModel(packageManager.getApplicationLabel(applicationInfo).toString(),
                            applicationInfo.packageName,
                            applicationInfo.uid,
                            false));
                }
            }

            for (int i = 0; i < modelList.size(); i++) {
                model = new AppDataUsageModel();
                model.setAppName(modelList.get(i).getAppName());
                model.setPackageName(modelList.get(i).getPackageName());
                model.setUid(modelList.get(i).getUid());
                model.setIsSystemApp(modelList.get(i).isSystemApp());

                databaseHandler.addData(model);
            }

            return null;
        }
    }

    public static List<AppDataUsageModel> getAppsList() {
        return mAppsList;
    }

    public static Boolean isDataLoading() {
        return isDataLoading;
    }

    public static void setIsDataLoading(Boolean isDataLoading) {
        MainActivity.isDataLoading = isDataLoading;
    }

    public static class LoadData extends AsyncTask {
        private final Context mContext;
        private final int session;
        private final int type;
        private int date;

        public LoadData(Context mContext, int session, int type) {
            this.mContext = mContext;
            this.session = session;
            this.type = type;
        }


        @Override
        protected void onPreExecute() {
            super.onPreExecute();
            isDataLoading = true;
            mUserAppsList.clear();
            mSystemAppsList.clear();
            Log.d(TAG, "onPreExecute: load data");
        }

        @Override
        protected Object doInBackground(Object[] objects) {
            if (!com.drnoob.datamonitor.Common.hasUsageAccess(mContext)) {
                // Nothing can be read, and onPreExecute already cleared the lists, so the page keeps
                // the empty state it already has for "no data yet" instead of dying in this thread.
                Log.d(TAG, "doInBackground: usage access missing, leaving the list empty");
                return null;
            }
            Long sent = 0L,
                    systemSent = 0L,
                    received = 0L,
                    systemReceived = 0L,
                    totalSystemSent = 0L,
                    totalSystemReceived = 0L,
                    totalTetheringSent = 0L,
                    totalTetheringReceived = 0L,
                    totalDeletedAppsSent = 0L,
                    totalDeletedAppsReceived = 0L,
                    tetheringTotal = 0L,
                    deletedAppsTotal = 0L;

            date = PreferenceManager.getDefaultSharedPreferences(mContext).getInt(DATA_RESET_DATE, 1);

            DatabaseHandler handler = new DatabaseHandler(mContext);
            List<AppDataUsageModel> list = handler.getUsageList();
            AppDataUsageModel model = null;

            for (int i = 0; i < list.size(); i++) {
                AppDataUsageModel currentData = list.get(i);
                if (currentData.isSystemApp()) {
                    if (type == TYPE_MOBILE_DATA) {
                        try {
                            sent = getAppMobileDataUsage(mContext, currentData.getUid(), session)[0];
                            received = getAppMobileDataUsage(mContext, currentData.getUid(), session)[1];
                            totalSystemSent = totalSystemSent + sent;
                            totalSystemReceived = totalSystemReceived + received;

                            if (sent > 0 || received > 0) {
                                model = new AppDataUsageModel();
                                model.setAppName(currentData.getAppName());
                                model.setPackageName(currentData.getPackageName());
                                model.setUid(currentData.getUid());
                                model.setSentMobile(sent);
                                model.setReceivedMobile(received);
                                model.setSession(session);
                                model.setType(type);

                                Long total = sent + received;
                                Long deviceTotal = getDeviceMobileDataUsage(mContext, session, date)[2];

                                // multiplied by 2 just to increase progress a bit.
                                Double progress = ((total.doubleValue() / deviceTotal.doubleValue()) * 100) * 2;
                                int progressInt;
                                if (progress != null) {
                                    progressInt = progress.intValue();
                                } else {
                                    progressInt = 0;
                                }
                                model.setProgress(progressInt);

                                mSystemAppsList.add(model);
                            }

                        } catch (ParseException e) {
                            e.printStackTrace();
                        } catch (RemoteException e) {
                            e.printStackTrace();
                        }
                    } else {
                        try {
                            sent = getAppWifiDataUsage(mContext, currentData.getUid(), session)[0];
                            received = getAppWifiDataUsage(mContext, currentData.getUid(), session)[1];
                            totalSystemSent = totalSystemSent + sent;
                            totalSystemReceived = totalSystemReceived + received;

                            if (sent > 0 || received > 0) {
                                model = new AppDataUsageModel();
                                model.setAppName(currentData.getAppName());
                                model.setPackageName(currentData.getPackageName());
                                model.setUid(currentData.getUid());
                                model.setSentMobile(sent);
                                model.setReceivedMobile(received);
                                model.setSession(session);
                                model.setType(type);

                                Long total = sent + received;
                                Long deviceTotal = getDeviceWifiDataUsage(mContext, session)[2];

                                Double progress = ((total.doubleValue() / deviceTotal.doubleValue()) * 100) * 2;
                                int progressInt;
                                if (progress != null) {
                                    progressInt = progress.intValue();
                                } else {
                                    progressInt = 0;
                                }
                                model.setProgress(progressInt);

                                mSystemAppsList.add(model);
                            }
                        } catch (ParseException e) {
                            e.printStackTrace();
                        } catch (RemoteException e) {
                            e.printStackTrace();
                        }
                    }
                } else {
                    if (isAppInstalled(mContext, currentData.getPackageName())) {
                        if (type == TYPE_MOBILE_DATA) {
                            try {
                                sent = getAppMobileDataUsage(mContext, currentData.getUid(), session)[0];
                                received = getAppMobileDataUsage(mContext, currentData.getUid(), session)[1];

                                if (sent > 0 || received > 0) {
                                    model = new AppDataUsageModel();
                                    model.setAppName(currentData.getAppName());
                                    model.setPackageName(currentData.getPackageName());
                                    model.setUid(currentData.getUid());
                                    model.setSentMobile(sent);
                                    model.setReceivedMobile(received);
                                    model.setSession(session);
                                    model.setType(type);

                                    Long total = sent + received;
                                    Long deviceTotal = getDeviceMobileDataUsage(mContext, session, date)[2];

                                    Double progress = ((total.doubleValue() / deviceTotal.doubleValue()) * 100) * 2;
                                    int progressInt;
                                    if (progress != null) {
                                        progressInt = progress.intValue();
                                    } else {
                                        progressInt = 0;
                                    }
                                    model.setProgress(progressInt);

                                    mUserAppsList.add(model);
                                }


                            } catch (ParseException e) {
                                e.printStackTrace();
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        } else {
                            try {
                                sent = getAppWifiDataUsage(mContext, currentData.getUid(), session)[0];
                                received = getAppWifiDataUsage(mContext, currentData.getUid(), session)[1];

                                if (sent > 0 || received > 0) {
                                    model = new AppDataUsageModel();
                                    model.setAppName(currentData.getAppName());
                                    model.setPackageName(currentData.getPackageName());
                                    model.setUid(currentData.getUid());
                                    model.setSentMobile(sent);
                                    model.setReceivedMobile(received);
                                    model.setSession(session);
                                    model.setType(type);

                                    Long total = sent + received;
                                    Long deviceTotal = getDeviceWifiDataUsage(mContext, session)[2];

                                    Double progress = ((total.doubleValue() / deviceTotal.doubleValue()) * 100) * 2;
                                    int progressInt;
                                    if (progress != null) {
                                        progressInt = progress.intValue();
                                    } else {
                                        progressInt = 0;
                                    }
                                    model.setProgress(progressInt);

                                    mUserAppsList.add(model);
                                }

                            } catch (ParseException e) {
                                e.printStackTrace();
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                }
            }

            model = new AppDataUsageModel();
            model.setAppName(mContext.getString(R.string.label_system_apps));
            model.setPackageName(mContext.getString(R.string.package_system));
            model.setSentMobile(totalSystemSent);
            model.setReceivedMobile(totalSystemReceived);
            model.setSession(session);
            model.setType(type);

            Long total = totalSystemSent + totalSystemReceived;

            Long deviceTotal = null;
            if (type == TYPE_MOBILE_DATA) {
                try {
                    deviceTotal = getDeviceMobileDataUsage(mContext, session, date)[2];
                    Double progress = ((total.doubleValue() / deviceTotal.doubleValue()) * 100) * 2;
                    int progressInt;
                    if (progress != null) {
                        progressInt = progress.intValue();
                    } else {
                        progressInt = 0;
                    }
                    model.setProgress(progressInt);

                } catch (ParseException e) {
                    e.printStackTrace();
                } catch (RemoteException e) {
                    e.printStackTrace();
                }
            } else {
                try {
                    deviceTotal = getDeviceWifiDataUsage(mContext, session)[2];
                    Double progress = ((total.doubleValue() / deviceTotal.doubleValue()) * 100) * 2;
                    int progressInt;
                    if (progress != null) {
                        progressInt = progress.intValue();
                    } else {
                        progressInt = 0;
                    }
                    model.setProgress(progressInt);

                } catch (ParseException e) {
                    e.printStackTrace();
                } catch (RemoteException e) {
                    e.printStackTrace();
                }
            }

            if (deviceTotal > 0) {
                mUserAppsList.add(model);
            }

            try {
                if (type == TYPE_MOBILE_DATA) {
                    totalTetheringSent = getTetheringDataUsage(mContext, session)[0];
                    totalTetheringReceived = getTetheringDataUsage(mContext, session)[1];
                    tetheringTotal = totalTetheringSent + totalTetheringReceived;

                    Double tetheringProgress = ((tetheringTotal.doubleValue() / deviceTotal.doubleValue()) * 100) * 2;
                    int tetheringProgressInt;
                    if (tetheringProgress != null) {
                        tetheringProgressInt = tetheringProgress.intValue();
                    } else {
                        tetheringProgressInt = 0;
                    }

                    model = new AppDataUsageModel();
                    model.setAppName(mContext.getString(R.string.label_tethering));
                    model.setPackageName(mContext.getString(R.string.package_tethering));
                    model.setSentMobile(totalTetheringSent);
                    model.setReceivedMobile(totalTetheringReceived);
                    model.setSession(session);
                    model.setType(type);
                    model.setProgress(tetheringProgressInt);

                    if (tetheringTotal > 0) {
                        mUserAppsList.add(model);
                    }


                    totalDeletedAppsSent = getDeletedAppsMobileDataUsage(mContext, session)[0];
                    totalDeletedAppsReceived = getDeletedAppsMobileDataUsage(mContext, session)[1];
                } else {
                    totalDeletedAppsSent = getDeletedAppsWifiDataUsage(mContext, session)[0];
                    totalDeletedAppsReceived = getDeletedAppsWifiDataUsage(mContext, session)[1];
                }
                deletedAppsTotal = totalDeletedAppsSent + totalDeletedAppsReceived;

                Double deletedProgress = ((deletedAppsTotal.doubleValue() / deviceTotal.doubleValue()) * 100) * 2;
                int deletedProgressInt;
                if (deletedProgress != null) {
                    deletedProgressInt = deletedProgress.intValue();
                } else {
                    deletedProgressInt = 0;
                }

                model = new AppDataUsageModel();
                model.setAppName(mContext.getString(R.string.label_removed));
                model.setPackageName(mContext.getString(R.string.package_removed));
                model.setSentMobile(totalDeletedAppsSent);
                model.setReceivedMobile(totalDeletedAppsReceived);
                model.setSession(session);
                model.setType(type);
                model.setProgress(deletedProgressInt);

                if (deletedAppsTotal > 0) {
                    mUserAppsList.add(model);
                }

                Collections.sort(mUserAppsList, new Comparator<AppDataUsageModel>() {
                    @Override
                    public int compare(AppDataUsageModel o1, AppDataUsageModel o2) {
                        o1.setMobileTotal((o1.getSentMobile() + o1.getReceivedMobile()) / 1024f);
                        o2.setMobileTotal((o2.getSentMobile() + o2.getReceivedMobile()) / 1024f);
                        return o1.getMobileTotal().compareTo(o2.getMobileTotal());
                    }
                });

                Collections.reverse(mUserAppsList);

                Collections.sort(mSystemAppsList, new Comparator<AppDataUsageModel>() {
                    @Override
                    public int compare(AppDataUsageModel o1, AppDataUsageModel o2) {
                        o1.setMobileTotal((o1.getSentMobile() + o1.getReceivedMobile()) / 1024f);
                        o2.setMobileTotal((o2.getSentMobile() + o2.getReceivedMobile()) / 1024f);
                        return o1.getMobileTotal().compareTo(o2.getMobileTotal());
                    }
                });

                Collections.reverse(mSystemAppsList);


            } catch (ParseException e) {
                e.printStackTrace();
            } catch (RemoteException e) {
                e.printStackTrace();
            }

            return null;
        }

        @Override
        protected void onPostExecute(Object o) {
            super.onPostExecute(o);
            isDataLoading = false;
            if (getAppContext() != null) {
                onDataLoaded(getAppContext());
            }
            MainActivity.FetchApps fetchApps = new MainActivity.FetchApps(mContext);
            fetchApps.execute();
        }

    }

    private void verifyAppVersion() {
        String updateVersion = SharedPreferences.getAppPrefs(MainActivity.this)
                .getString(UPDATE_VERSION, BuildConfig.VERSION_NAME);
        if (updateVersion.equalsIgnoreCase(BuildConfig.VERSION_NAME)) {
            SharedPreferences.getAppPrefs(MainActivity.this)
                    .edit().remove(UPDATE_VERSION).apply();
        }
    }

    public static void setTheme(Activity activity) {
        String theme = PreferenceManager.getDefaultSharedPreferences(activity).getString(APP_THEME, "system");
        switch (theme) {
            case "dark":
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                break;

            case "light":
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                break;

            case "system":
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                break;

            default:
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                break;
        }

    }

    private int barSpace;

    /** Bottom padding the page needs so the floating bar never covers the end of the content. */
    private void applyBarSpace() {
        int space = binding.bottomNavigationView.getHeight();
        ViewGroup.LayoutParams params = binding.bottomNavigationView.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            space += margins.topMargin + margins.bottomMargin;
        }
        space += Math.round(8 * getResources().getDisplayMetrics().density);
        if (space <= 0) {
            return;
        }
        barSpace = space;
        giveBarSpaceToScrollable(binding.mainNavHostFragment);
    }

    private boolean giveBarSpaceToScrollable(View view) {
        if (view instanceof androidx.core.widget.NestedScrollView
                || view instanceof android.widget.ScrollView
                || view instanceof androidx.recyclerview.widget.RecyclerView
                || view instanceof android.widget.ListView) {
            view.setPadding(view.getPaddingLeft(), view.getPaddingTop(),
                    view.getPaddingRight(), barSpace);
            if (view instanceof ViewGroup) {
                ((ViewGroup) view).setClipToPadding(false);
            }
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (giveBarSpaceToScrollable(group.getChildAt(i))) {
                    return true;
                }
            }
        }
        return false;
    }

}