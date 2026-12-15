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

import static com.drnoob.datamonitor.core.Values.ABOUT_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.APP_LANGUAGE_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.APP_THEME;
import static com.drnoob.datamonitor.core.Values.APP_THEME_SUMMARY;
import static com.drnoob.datamonitor.core.Values.CONTRIBUTORS_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.DIAGNOSTICS_SETTINGS_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.DONATE_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.GENERAL_FRAGMENT_ID;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.core.base.OneUiPreferenceFragment;
import com.drnoob.datamonitor.core.base.Preference;
import com.drnoob.datamonitor.core.base.SwitchPreferenceCompat;
import com.drnoob.datamonitor.ui.activities.ContainerActivity;
import com.drnoob.datamonitor.ui.widget.OneUiSheet;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import dev.oneuiproject.oneui.widget.SemToast;
import android.widget.Toast;

public class SettingsFragment extends OneUiPreferenceFragment {
    private static final String TAG = SettingsFragment.class.getSimpleName();
    private Preference mAppThemePicker, mLanguagePicker, mDiagnosticsSettings,
            mAppUpdates, mAbout;
    private SwitchPreferenceCompat mDisableHaptics;
    private SemToast snackbar;

    public SettingsFragment() {
        // Required empty public constructor
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.app_settings, rootKey);

        mAppThemePicker = (Preference) findPreference("app_theme");
        mLanguagePicker = (Preference) findPreference("language_picker");
        mDiagnosticsSettings = (Preference) findPreference("network_diagnostics");
        mDisableHaptics = (SwitchPreferenceCompat) findPreference("disable_haptics");
        mAppUpdates = (Preference) findPreference("app_updates");
        mAbout = (Preference) findPreference("about");

        String themeSummary = PreferenceManager.getDefaultSharedPreferences(getContext())
                .getString(APP_THEME_SUMMARY, getString(R.string.system_theme_summary));
        mAppThemePicker.setSummary(themeSummary);

        mAppThemePicker.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(androidx.preference.Preference preference) {
                BottomSheetDialog dialog = new OneUiSheet(getContext());
                View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.layout_app_theme, null);

                dev.oneuiproject.oneui.widget.RadioItemViewGroup themeGroup =
                        dialogView.findViewById(R.id.themes_group);
                ConstraintLayout footer = dialogView.findViewById(R.id.footer);
                TextView cancel = footer.findViewById(R.id.cancel);
                TextView ok = footer.findViewById(R.id.ok);

                String theme = PreferenceManager.getDefaultSharedPreferences(getContext())
                        .getString(APP_THEME, "system");
                switch (theme) {
                    case "dark":
                        themeGroup.check(R.id.theme_dark);
                        break;

                    case "light":
                        themeGroup.check(R.id.theme_light);
                        break;

                    case "system":
                        themeGroup.check(R.id.theme_system);
                        break;

                    default:
                        themeGroup.check(R.id.theme_system);
                        break;
                }

                cancel.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dialog.dismiss();
                    }
                });

                ok.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        String theme;
                        String summary;
                        if (themeGroup.getCheckedRadioButtonId() == R.id.theme_light) {
                            // Light theme
                                                            theme = "light";
                                                            summary = getString(R.string.light_theme_summary);
} else if (themeGroup.getCheckedRadioButtonId() == R.id.theme_dark) {
                            // Dark theme
                                                            theme = "dark";
                                                            summary = getString(R.string.dark_theme_summary);
} else if (themeGroup.getCheckedRadioButtonId() == R.id.theme_system) {
                            // System theme
                                                            theme = "system";
                                                            summary = getString(R.string.system_theme_summary);
} else {
                            // Set system theme as default
                                                            theme = "system";
                                                            summary = getString(R.string.system_theme_summary);
                        }
                        PreferenceManager.getDefaultSharedPreferences(getContext())
                                .edit()
                                .putString(APP_THEME, theme)
                                .putString(APP_THEME_SUMMARY, summary)
                                .apply();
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
                        mAppThemePicker.setSummary(summary);
                        dialog.dismiss();
                    }
                });

                dialog.setContentView(dialogView);
                dialog.show();
                return false;
            }
        });

        mLanguagePicker.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(androidx.preference.Preference preference) {
                startActivity(new Intent(getContext(), ContainerActivity.class)
                        .putExtra(GENERAL_FRAGMENT_ID, APP_LANGUAGE_FRAGMENT));
                return false;
            }
        });

        mDiagnosticsSettings.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(androidx.preference.Preference preference) {
                startActivity(new Intent(getContext(), ContainerActivity.class)
                        .putExtra(GENERAL_FRAGMENT_ID, DIAGNOSTICS_SETTINGS_FRAGMENT));
                return false;
            }
        });

        mDisableHaptics.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(@NonNull androidx.preference.Preference preference) {
                boolean isChecked = PreferenceManager.getDefaultSharedPreferences(getContext()).getBoolean("disable_haptics", false);
                if (isChecked) {
                    snackbar = SemToast.makeText(getView().getContext(), "Haptic feedback disabled", Toast.LENGTH_SHORT);
                }
                else {
                    snackbar = SemToast.makeText(getView().getContext(), "Haptic feedback enabled", Toast.LENGTH_SHORT);
                }
                PreferenceManager.getDefaultSharedPreferences(getContext()).edit()
                                .putBoolean("disable_haptics", isChecked).apply();
                snackbar.show();
                return false;
            }
        });

        if (mAppUpdates != null) {
            String curVer = com.drnoob.datamonitor.utils.AppUpdater.currentVersion(requireContext());
            mAppUpdates.setSummary(getString(R.string.updates_current_version, curVer));
            mAppUpdates.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
                @Override
                public boolean onPreferenceClick(androidx.preference.Preference preference) {
                    startActivity(new Intent(getContext(), com.drnoob.datamonitor.ui.activities.UpdatesActivity.class));
                    return true;
                }
            });
        }

        mAbout.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(androidx.preference.Preference preference) {
                startActivity(new Intent(getContext(), ContainerActivity.class)
                        .putExtra(GENERAL_FRAGMENT_ID, ABOUT_FRAGMENT));
                return false;
            }
        });
    }


    @Override
    public void onPause() {
        super.onPause();
    }
}