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
import static com.drnoob.datamonitor.core.Values.UPDATE_VERSION;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.net.Uri;
import android.os.AsyncTask;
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
import com.drnoob.datamonitor.utils.SharedPreferences;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.IOException;
import java.net.URL;
import java.util.Scanner;

import javax.net.ssl.HttpsURLConnection;
import dev.oneuiproject.oneui.widget.SemToast;
import android.widget.Toast;

public class AboutFragment extends Fragment {
    private static final String TAG = AboutFragment.class.getSimpleName();
    private TextView mAppVersion;
    private boolean isUpdateAvailable = false;
    private com.google.android.material.bottomsheet.BottomSheetDialog updateCheckDialog;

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
        try {
            String currentVersionName = BuildConfig.VERSION_NAME.replace("v", "").replace("V", "");
            if (currentVersionName.contains("-")) {
                currentVersionName = currentVersionName.split("-")[0];
            }
            String storedVersionName = SharedPreferences.getAppPrefs(getContext())
                    .getString(UPDATE_VERSION, currentVersionName)
                    .replace("v", "").replace("V", "");
            int currentVersion = Integer.parseInt(currentVersionName.replace(".", ""));
            int newVersion = Integer.parseInt(storedVersionName.replace(".", ""));
            if (newVersion > currentVersion) {
                isUpdateAvailable = true;
                mAppVersion.setText("Version " + BuildConfig.VERSION_NAME + " · "
                        + getString(R.string.label_update_available));
            }
        } catch (Exception ignored) {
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

    /**
     * The "Check for updates" row's action. Called by the preference fragment below the header.
     */
    public void onCheckForUpdates() {
        if (isUpdateAvailable) {
            downloadUpdate();
            return;
        }
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.layout_update_check_dialog, null);
        dialogView.findViewById(R.id.view_update_available).setVisibility(View.GONE);
        // While the check runs there is nothing to confirm, so the footer stays hidden.
        dialogView.findViewById(R.id.footer).setVisibility(View.GONE);

        updateCheckDialog = new com.google.android.material.bottomsheet.BottomSheetDialog(
                getContext(), R.style.BottomSheet);
        updateCheckDialog.setContentView(dialogView);
        updateCheckDialog.show();

        final CheckForUpdate checkForUpdate = new CheckForUpdate();
        checkForUpdate.execute();

        updateCheckDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialogInterface) {
                try {
                    checkForUpdate.cancel(true);
                }
                catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }

    private void downloadUpdate() {
        String md5 = KeyUtils.get(getContext(), "MD5");
        Intent updateIntent = new Intent(Intent.ACTION_VIEW);
        updateIntent.setData(Uri.parse(getString(R.string.github_release_latest)));
        startActivity(updateIntent);
    }

    private class CheckForUpdate extends AsyncTask<Void, String, String> {

        public CheckForUpdate() {

        }

        @Override
        protected String doInBackground(Void... voids) {
            String newVersion = null;
            try {
                URL url = new URL(getString(R.string.update_check));
                HttpsURLConnection urlConnection = (HttpsURLConnection) url.openConnection();
                Scanner scanner = new Scanner(urlConnection.getInputStream());

                newVersion = scanner.next();
                return newVersion;
            }
            catch (IOException e) {
                e.printStackTrace();
                return null;
            }

        }

        @Override
        protected void onPostExecute(String s) {
            super.onPostExecute(s);
            if (s != null) {
                String currentVersion = BuildConfig.VERSION_NAME;
                if (currentVersion.contains("-")) {
                    currentVersion = currentVersion.split("-")[0];
                }
                String currentVersionNumber = currentVersion.split("v")[1].replace(".", "");
                String newVersionNumber = s.split("v")[1].replace(".", "");
                if (!isCancelled()) {
                    if (Float.parseFloat(newVersionNumber) > Float.parseFloat(currentVersionNumber)) {
                        isUpdateAvailable = true;
                        updateCheckDialog.dismiss();
                        updateAvailable(BuildConfig.VERSION_NAME, s);
                    }
                    else {
                        updateCheckDialog.dismiss();
                        SemToast.makeText(requireView().getContext(), getString(R.string.no_update_available), Toast.LENGTH_SHORT).show();
                    }
                }
            }
            else {
                updateCheckDialog.dismiss();
                SemToast.makeText(requireView().getContext(), getString(R.string.update_fetch_error), Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void updateAvailable(String current, String update) {
        SharedPreferences.getAppPrefs(requireContext()).edit()
                .putString(UPDATE_VERSION, update)
                .apply();
        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.layout_update_check_dialog, null);

        TextView title = dialogView.findViewById(R.id.alert_dialog_title);
        LinearProgressIndicator progressIndicator = dialogView.findViewById(R.id.checking_for_update_progress);

        TextView currentVersion = dialogView.findViewById(R.id.current_version);
        TextView newVersion = dialogView.findViewById(R.id.new_version);
        TextView changelogs = dialogView.findViewById(R.id.changelogs);

        title.setText(requireContext().getString(R.string.label_update_available));
        currentVersion.setText(getString(R.string.current_version, current));
        newVersion.setText(getString(R.string.new_version, update));

        progressIndicator.setVisibility(View.GONE);

        updateCheckDialog = new com.google.android.material.bottomsheet.BottomSheetDialog(
                requireContext(), R.style.BottomSheet);
        updateCheckDialog.setContentView(dialogView);

        androidx.constraintlayout.widget.ConstraintLayout footer = dialogView.findViewById(R.id.footer);
        TextView cancelButton = footer.findViewById(R.id.cancel);
        TextView downloadButton = footer.findViewById(R.id.ok);
        downloadButton.setText(requireContext().getString(R.string.label_download_update));
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                updateCheckDialog.dismiss();
            }
        });
        downloadButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                downloadUpdate();
                updateCheckDialog.dismiss();
            }
        });

        changelogs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String changelogURL = getString(R.string.changelog) + "#" + update.replace(".", "");
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setData(Uri.parse(changelogURL));
                startActivity(intent);
                updateCheckDialog.dismiss();
            }
        });

        updateCheckDialog.show();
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
                    update.setVisible(false);
                }
                else {
                    update.setSummary("Version " + BuildConfig.VERSION_NAME);
                    update.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
                        @Override
                        public boolean onPreferenceClick(androidx.preference.Preference preference) {
                            if (getParentFragment() instanceof AboutFragment) {
                                ((AboutFragment) getParentFragment()).onCheckForUpdates();
                            }
                            return false;
                        }
                    });
                }
            }
        }
    }
}