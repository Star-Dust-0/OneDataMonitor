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

import static com.drnoob.datamonitor.core.Values.GENERAL_FRAGMENT_ID;
import static com.drnoob.datamonitor.core.Values.LICENSE_FRAGMENT;
import static com.drnoob.datamonitor.core.Values.MD5_F_DROID;

import android.content.Context;
import android.content.Intent;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.net.Uri;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import androidx.annotation.NonNull;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceFragmentCompat;

import com.drnoob.datamonitor.BuildConfig;
import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.core.base.OneUiPreferenceFragment;
import com.drnoob.datamonitor.core.base.Preference;
import com.drnoob.datamonitor.ui.activities.ContainerActivity;
import com.drnoob.datamonitor.utils.KeyUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;



public class AboutFragment extends Fragment {
    private static final String TAG = AboutFragment.class.getSimpleName();
    private TextView mAppVersion;

    public AboutFragment() {
        // Required empty public constructor
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        // Inflate the layout for this fragment
        View view = inflater.inflate(R.layout.fragment_about, container, false);

        mAppVersion = view.findViewById(R.id.app_version);
        bindCreditLine(view);

        mAppVersion.setText("Version " + BuildConfig.VERSION_NAME);
        android.widget.TextView appPackage = view.findViewById(R.id.app_package);
        if (appPackage != null && getContext() != null) {
            appPackage.setText(getContext().getPackageName());
        }
        return view;
    }

    /**
     * The one credit the original developer keeps on this page. His name is a link to the original
     * repository, styled as One UI styles a link in body text: the accent colour, no underline.
     */
    private void bindCreditLine(View view) {
        TextView credit = view.findViewById(R.id.app_credit);
        if (credit == null || getContext() == null) {
            return;
        }
        String text = getString(R.string.app_credit_line);
        String name = getString(R.string.app_credit_name);
        SpannableString spanned = new SpannableString(text);
        int start = text.indexOf(name);
        if (start < 0) {
            credit.setText(text);
            return;
        }
        final int colour = androidx.core.content.ContextCompat.getColor(getContext(), R.color.primary);
        ClickableSpan link = new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.github_original_repo))));
            }

            @Override
            public void updateDrawState(@NonNull TextPaint ds) {
                super.updateDrawState(ds);
                ds.setUnderlineText(false);
                ds.setColor(colour);
            }
        };
        spanned.setSpan(link, start, start + name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        credit.setText(spanned);
        credit.setMovementMethod(LinkMovementMethod.getInstance());
        credit.setHighlightColor(android.graphics.Color.TRANSPARENT);
    }

    public static class SupportAndDevelopment extends OneUiPreferenceFragment {
        Preference mLicense;

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            setPreferencesFromResource(R.xml.about_preference, rootKey);

            mLicense = (Preference) findPreference("license");

            mLicense.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
                @Override
                public boolean onPreferenceClick(androidx.preference.Preference preference) {
                    startActivity(new Intent(getContext(), ContainerActivity.class)
                            .putExtra(GENERAL_FRAGMENT_ID, LICENSE_FRAGMENT));
                    return false;
                }
            });

            // The update check is the header's action, so the row hands the click back to the
            // fragment that owns it. An F-Droid build has no update to check.
            Preference update = (Preference) findPreference("check_for_update");
            if (update != null) {
                String md5 = KeyUtils.get(getContext(), "MD5");
                if (md5 != null && md5.equalsIgnoreCase(MD5_F_DROID)) {
                    // An F-Droid build updates itself, so the row is not offered there.
                    update.setVisible(false);
                }
                else {
                    // A navigation row like its neighbours, not a check of its own: one updater in
                    // the app, and it is the one on the App updates screen.
                    update.setSummary("Version " + BuildConfig.VERSION_NAME);
                    update.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
                        @Override
                        public boolean onPreferenceClick(androidx.preference.Preference preference) {
                            startActivity(new Intent(getContext(),
                                    com.drnoob.datamonitor.ui.activities.UpdatesActivity.class));
                            return false;
                        }
                    });
                }
            }
        }
    }
}