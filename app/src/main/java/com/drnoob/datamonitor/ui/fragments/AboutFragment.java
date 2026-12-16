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
            catch (java.util.NoSuchElementException e) {
                // An empty body is a failed check, not a dead background thread: scanner.next()
                // throws when there is nothing to read, and that is not an IOException.
                e.printStackTrace();
                return null;
            }

        }

        @Override
        protected void onPostExecute(String s) {
            super.onPostExecute(s);
            // The answer can arrive after the user has left About, and then there is no screen left
            // to show it on: drop it rather than throwing from requireView().
            if (!isAdded() || getView() == null) {
                if (updateCheckDialog != null) {
                    updateCheckDialog.dismiss();
                }
                return;
            }
            if (s != null) {
                if (!isCancelled()) {
                    if (isNewerVersion(s.trim(), BuildConfig.VERSION_NAME)) {
                        isUpdateAvailable = true;
                        updateCheckDialog.dismiss();
                        updateAvailable(BuildConfig.VERSION_NAME, s.trim());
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

    /**
     * The numeric components of a version string.
     *
     * <p>Tolerates a leading v, no v at all, one component or four, and a suffix such as -beta:
     * everything from the first digit up to the first character that is neither a digit nor a dot is
     * read and the rest is ignored. "2.0" gives {2,0}, "v1.1" gives {1,1}, "v1.1.0-beta" gives
     * {1,1,0}. A string with no digits at all gives an empty array.
     */
    private static int[] versionParts(String version) {
        if (version == null) {
            return new int[0];
        }
        int start = -1;
        for (int i = 0; i < version.length(); i++) {
            if (Character.isDigit(version.charAt(i))) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return new int[0];
        }
        int end = start;
        while (end < version.length()
                && (Character.isDigit(version.charAt(end)) || version.charAt(end) == '.')) {
            end++;
        }
        String[] pieces = version.substring(start, end).split("\\.");
        java.util.List<Integer> parts = new java.util.ArrayList<>();
        for (String piece : pieces) {
            if (piece.isEmpty()) {
                continue;
            }
            try {
                parts.add(Integer.parseInt(piece));
            }
            catch (NumberFormatException e) {
                break;
            }
        }
        int[] out = new int[parts.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = parts.get(i);
        }
        return out;
    }

    /**
     * Whether {@code candidate} is a newer version than {@code current}, compared component by
     * component with missing components counting as zero.
     *
     * <p>Concatenating the digits and comparing them as one number puts 1.10 below 1.9 and 2.10.0
     * below 2.9.0, which would tell the user they are up to date when they are not.
     */
    private static boolean isNewerVersion(String candidate, String current) {
        int[] newer = versionParts(candidate);
        int[] installed = versionParts(current);
        if (newer.length == 0) {
            return false;
        }
        for (int i = 0; i < Math.max(newer.length, installed.length); i++) {
            int left = i < newer.length ? newer[i] : 0;
            int right = i < installed.length ? installed[i] : 0;
            if (left != right) {
                return left > right;
            }
        }
        return false;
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