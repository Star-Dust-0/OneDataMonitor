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
import static com.drnoob.datamonitor.core.Values.DIAGNOSTICS_DOWNLOAD_URL_INDEX;
import static com.drnoob.datamonitor.core.Values.DIAGNOSTICS_DOWNLOAD_URL_SUMMARY;
import static com.drnoob.datamonitor.core.Values.DIAGNOSTICS_UPLOAD_URL_INDEX;
import static com.drnoob.datamonitor.core.Values.DIAGNOSTICS_UPLOAD_URL_SUMMARY;

import android.content.Context;
import android.content.DialogInterface;
import com.drnoob.datamonitor.utils.AppExecutors;

import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import android.os.Bundle;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.View;
import android.webkit.URLUtil;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.core.Values;
import com.drnoob.datamonitor.core.base.OneUiPreferenceFragment;
import com.drnoob.datamonitor.core.base.Preference;
import com.drnoob.datamonitor.core.base.ProcessDialog;
import com.drnoob.datamonitor.ui.widget.OneUiSheet;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import fr.bmartel.speedtest.SpeedTestReport;
import fr.bmartel.speedtest.SpeedTestSocket;
import fr.bmartel.speedtest.inter.ISpeedTestListener;
import fr.bmartel.speedtest.model.SpeedTestError;
import fr.bmartel.speedtest.utils.SpeedTestUtils;
import dev.oneuiproject.oneui.widget.SemToast;
import android.widget.Toast;

public class DiagnosticsSettingsFragment extends OneUiPreferenceFragment {
    public static final int TYPE_DOWNLOAD_URL = 1;
    public static final int TYPE_UPLOAD_URL = 2;

    private static final String TAG = DiagnosticsSettingsFragment.class.getSimpleName();

    Preference downloadServer, uploadServer;

    @Override
    public void onViewCreated(android.view.View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        String preview = com.drnoob.datamonitor.ui.widget.DebugPreview
                .requested(getActivity());
        if (preview != null) {
            Preference preference = findPreference(preview);
            if (preference != null) {
                view.post(new Runnable() {
                    @Override
                    public void run() {
                        preference.performClick();
                    }
                });
            }
        }
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.diagnostics_settings, rootKey);

        downloadServer = (Preference) findPreference("download_server");
        uploadServer = (Preference) findPreference("upload_server");

        refreshSummary();

        downloadServer.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(androidx.preference.Preference preference) {
                OneUiSheet dialog = new OneUiSheet(getContext());
                View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.layout_download_server, null);
                dev.oneuiproject.oneui.widget.RadioItemViewGroup downloadServerGroup =
                        dialogView.findViewById(R.id.download_server_group);
                EditText customServer = dialogView.findViewById(R.id.custom_server);
                ConstraintLayout footer = dialogView.findViewById(R.id.footer);
                TextView cancel = footer.findViewById(R.id.cancel);
                TextView ok = footer.findViewById(R.id.ok);

                int index = PreferenceManager
                        .getDefaultSharedPreferences(getContext())
                        .getInt(DIAGNOSTICS_DOWNLOAD_URL_INDEX, 0);
                if (index < 0) {
                    downloadServerGroup.clearCheck();
                    customServer.setText(PreferenceManager.getDefaultSharedPreferences(getContext())
                            .getString(DIAGNOSTICS_DOWNLOAD_URL_SUMMARY, getString(R.string.download_url_1_summary)));
                }
                else {
                    downloadServerGroup.check(downloadServerGroup.getChildAt(index).getId());
                }

                cancel.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dialog.dismiss();
                    }
                });

                ok.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        String url = "";
                        String summary = "";
                        int index = 0;
                        if (customServer.getText().toString() != null && customServer.getText().toString().length() > 0) {
                            url = customServer.getText().toString();
                            ValidateURL validateURL = new ValidateURL(getContext(),
                                    TYPE_DOWNLOAD_URL,
                                    url,
                                    dialogView,
                                    dialog);

                            validateURL.execute();
                        }
                        else {
                            if (downloadServerGroup.getCheckedRadioButtonId() == R.id.server_1) {
                                url = getString(R.string.download_server_1_url);
                                summary = getString(R.string.download_url_1_summary);
                                index = 0;
                            }
                            else if (downloadServerGroup.getCheckedRadioButtonId() == R.id.server_2) {
                                url = getString(R.string.download_server_2_url);
                                summary = getString(R.string.download_url_2_summary);
                                index = 1;
                            }
                            else if (downloadServerGroup.getCheckedRadioButtonId() == R.id.server_3) {
                                url = getString(R.string.download_server_3_url);
                                summary = getString(R.string.download_url_3_summary);
                                index = 2;
                            }
                            else {
                                url = getString(R.string.download_server_1_url);
                                summary = getString(R.string.download_url_1_summary);
                                index = 0;
                            }
                            PreferenceManager.getDefaultSharedPreferences(getContext()).edit()
                                    .putString(Values.DIAGNOSTICS_DOWNLOAD_URL, url)
                                    .putString(DIAGNOSTICS_DOWNLOAD_URL_SUMMARY, summary)
                                    .putInt(DIAGNOSTICS_DOWNLOAD_URL_INDEX, index)
                                    .apply();

                            refreshSummary();
                            dialog.dismiss();
                        }
                    }
                });

                downloadServerGroup.setOnCheckedChangeListener(new dev.oneuiproject.oneui.widget.RadioItemViewGroup.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(dev.oneuiproject.oneui.widget.RadioItemViewGroup radioGroup, int i) {
                        if (radioGroup.getCheckedRadioButtonId() != -1) {
                            customServer.setText("");
                            customServer.clearFocus();
                        }
                    }
                });

                customServer.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override
                    public void onFocusChange(View view, boolean b) {
                        if (b) {
                            downloadServerGroup.clearCheck();
                            view.requestFocus();
                        }
                    }
                });

                dialog.setContentView(dialogView);
                dialog.show();
                return false;
            }
        });

        uploadServer.setOnPreferenceClickListener(new androidx.preference.Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(androidx.preference.Preference preference) {
                OneUiSheet dialog = new OneUiSheet(getContext());
                View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.layout_upload_server, null);
                dev.oneuiproject.oneui.widget.RadioItemViewGroup uploadServerGroup =
                        dialogView.findViewById(R.id.upload_server_group);
                EditText customServer = dialogView.findViewById(R.id.custom_server);
                ConstraintLayout footer = dialogView.findViewById(R.id.footer);
                TextView cancel = footer.findViewById(R.id.cancel);
                TextView ok = footer.findViewById(R.id.ok);

                int index = PreferenceManager
                        .getDefaultSharedPreferences(getContext())
                        .getInt(DIAGNOSTICS_UPLOAD_URL_INDEX, 0);
                if (index < 0) {
                    uploadServerGroup.clearCheck();
                    customServer.setText(PreferenceManager.getDefaultSharedPreferences(getContext())
                            .getString(DIAGNOSTICS_UPLOAD_URL_SUMMARY, getString(R.string.upload_url_1_summary)));
                }
                else {
                    uploadServerGroup.check(uploadServerGroup.getChildAt(index).getId());
                }

                cancel.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dialog.dismiss();
                    }
                });

                ok.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        String url = "";
                        String summary = "";
                        int index = 0;
                        if (customServer.getText().toString() != null && customServer.getText().toString().length() > 10) {
                            url = customServer.getText().toString();
                            ValidateURL validateURL = new ValidateURL(getContext(),
                                    TYPE_UPLOAD_URL,
                                    url,
                                    dialogView,
                                    dialog);

                            validateURL.execute();
                        }
                        else {
                            if (uploadServerGroup.getCheckedRadioButtonId() == R.id.server_1) {
                                url = getString(R.string.upload_server_1_url);
                                summary = getString(R.string.upload_url_1_summary);
                                index = 0;
                            }
                            else if (uploadServerGroup.getCheckedRadioButtonId() == R.id.server_2) {
                                url = getString(R.string.upload_server_2_url);
                                summary = getString(R.string.upload_url_2_summary);
                                index = 1;
                            }
                            else if (uploadServerGroup.getCheckedRadioButtonId() == R.id.server_3) {
                                url = getString(R.string.upload_server_3_url);
                                summary = getString(R.string.upload_url_3_summary);
                                index = 2;
                            }
                            else {
                                url = getString(R.string.upload_server_1_url);
                                summary = getString(R.string.upload_url_1_summary);
                                index = 0;
                            }
                            PreferenceManager.getDefaultSharedPreferences(getContext()).edit()
                                    .putString(Values.DIAGNOSTICS_UPLOAD_URL, url)
                                    .putString(DIAGNOSTICS_UPLOAD_URL_SUMMARY, summary)
                                    .putInt(DIAGNOSTICS_UPLOAD_URL_INDEX, index)
                                    .apply();

                            refreshSummary();
                            dialog.dismiss();
                        }
                    }
                });

                uploadServerGroup.setOnCheckedChangeListener(new dev.oneuiproject.oneui.widget.RadioItemViewGroup.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(dev.oneuiproject.oneui.widget.RadioItemViewGroup radioGroup, int i) {
                        if (radioGroup.getCheckedRadioButtonId() != -1) {
                            customServer.setText("");
                            customServer.clearFocus();
                        }
                    }
                });

                customServer.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override
                    public void onFocusChange(View view, boolean b) {
                        if (b) {
                            uploadServerGroup.clearCheck();
                            view.requestFocus();
                        }
                    }
                });

                dialog.setContentView(dialogView);
                dialog.show();
                return false;
            }
        });
    }

    private void refreshSummary() {
        String downloadSummary = PreferenceManager.getDefaultSharedPreferences(getContext())
                .getString(DIAGNOSTICS_DOWNLOAD_URL_SUMMARY, getString(R.string.download_url_1_summary));
        String uploadSummary = PreferenceManager.getDefaultSharedPreferences(getContext())
                .getString(DIAGNOSTICS_UPLOAD_URL_SUMMARY, getString(R.string.upload_url_1_summary));

        downloadServer.setSummary(downloadSummary);
        uploadServer.setSummary(uploadSummary);
    }

    private ValidateURL activeValidation;

    @Override
    public void onDestroyView() {
        if (activeValidation != null) {
            activeValidation.cancel(true);
            activeValidation = null;
        }
        super.onDestroyView();
    }

    private class ValidateURL {
        private final Context context;
        private final int type;
        private final String url;
        private final View dialogView;
        private final OneUiSheet dialog;
        private ProcessDialog processDialog;
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final AtomicBoolean delivered = new AtomicBoolean(false);
        private volatile Future<?> taskFuture;
        private volatile SpeedTestSocket speedTestSocket;

        public View getDialogView() {
            return dialogView;
        }

        public ValidateURL(Context context, int type, String url, View dialogView, OneUiSheet dialog) {
            this.context = context;
            this.type = type;
            this.url = url;
            this.dialogView = dialogView;
            this.dialog = dialog;
        }

        public void cancel(boolean mayInterruptIfRunning) {
            cancelled.set(true);
            SpeedTestSocket socket = speedTestSocket;
            if (socket != null) {
                try {
                    socket.forceStopTask();
                } catch (Exception ignored) {
                }
            }
            Future<?> future = taskFuture;
            if (future != null) {
                future.cancel(mayInterruptIfRunning);
            }
            AppExecutors.postMain(() -> {
                if (processDialog != null && processDialog.isShowing()) {
                    try {
                        processDialog.dismiss();
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        public void execute() {
            if (activeValidation != null && activeValidation != this) {
                activeValidation.cancel(true);
            }
            activeValidation = this;

            if (processDialog == null) {
                processDialog = new ProcessDialog(context, true, dialogInterface -> cancel(true));
            }
            processDialog.show();

            taskFuture = AppExecutors.io().submit(() -> {
                if (cancelled.get()) {
                    return;
                }
                if (!URLUtil.isValidUrl(url)) {
                    deliverResult("invalid");
                    return;
                }
                SpeedTestSocket socket = new SpeedTestSocket();
                speedTestSocket = socket;
                socket.addSpeedTestListener(new ISpeedTestListener() {
                    @Override
                    public void onCompletion(SpeedTestReport report) {
                        deliverResult("valid");
                    }

                    @Override
                    public void onProgress(float percent, SpeedTestReport report) {
                    }

                    @Override
                    public void onError(SpeedTestError speedTestError, String errorMessage) {
                        deliverResult("invalid");
                    }
                });
                if (type == TYPE_DOWNLOAD_URL) {
                    socket.startFixedDownload(url, 1500);
                } else if (type == TYPE_UPLOAD_URL) {
                    String fileName = SpeedTestUtils.generateFileName() + ".txt";
                    socket.startFixedUpload(url + fileName, 10000000, 1500, 200);
                }
            });
        }

        private void deliverResult(String result) {
            if (cancelled.get() || !delivered.compareAndSet(false, true)) {
                return;
            }
            AppExecutors.postMain(() -> onResult(result));
        }

        private void onResult(String s) {
            if (processDialog != null) {
                try {
                    processDialog.dismiss();
                    processDialog.cancel();
                } catch (Exception ignored) {
                }
            }
            if (cancelled.get() || !isAdded() || getContext() == null || s == null) {
                return;
            }
            SemToast snackbar;
            if (s.equalsIgnoreCase("valid")) {
                if (type == TYPE_DOWNLOAD_URL) {
                    PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                            .putString(Values.DIAGNOSTICS_DOWNLOAD_URL, url)
                            .putString(DIAGNOSTICS_DOWNLOAD_URL_SUMMARY, url)
                            .putInt(DIAGNOSTICS_DOWNLOAD_URL_INDEX, -1)
                            .apply();
                } else if (type == TYPE_UPLOAD_URL) {
                    PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                            .putString(Values.DIAGNOSTICS_UPLOAD_URL, url)
                            .putString(DIAGNOSTICS_UPLOAD_URL_SUMMARY, url)
                            .putInt(DIAGNOSTICS_UPLOAD_URL_INDEX, -1)
                            .apply();
                }
                refreshSummary();
                if (dialog != null && dialog.isShowing()) {
                    dialog.dismiss();
                }
                View rootView = getView();
                Context toastCtx = rootView != null ? rootView.getContext() : requireContext();
                snackbar = SemToast.makeText(toastCtx, context.getString(R.string.label_custom_server_save_success), Toast.LENGTH_SHORT);
            } else if (s.equalsIgnoreCase("invalid")) {
                snackbar = SemToast.makeText(getDialogView().getRootView().getContext(), context.getString(R.string.error_invaliid_url), Toast.LENGTH_SHORT);
            } else {
                snackbar = SemToast.makeText(getDialogView().getRootView().getContext(), context.getString(R.string.error_url_verification_failed), Toast.LENGTH_SHORT);
            }
            snackbar.show();
        }
    }
}
