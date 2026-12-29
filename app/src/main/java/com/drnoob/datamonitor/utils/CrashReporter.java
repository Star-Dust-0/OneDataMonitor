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

package com.drnoob.datamonitor.utils;

import static com.drnoob.datamonitor.core.Values.CRASH_REPORT_KEY;

import android.content.Context;
import android.content.Intent;
import android.os.Process;
import android.util.Log;

import androidx.annotation.NonNull;

import com.drnoob.datamonitor.BuildConfig;
import com.drnoob.datamonitor.ui.activities.CrashReportActivity;

import org.jetbrains.annotations.NotNull;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;

public class CrashReporter implements Thread.UncaughtExceptionHandler {
    private static final String TAG = CrashReporter.class.getSimpleName();
    private static volatile boolean sHandlingCrash = false;

    private final Context mAppContext;
    private final Thread.UncaughtExceptionHandler mDefaultHandler;

    public CrashReporter(Context context) {
        this.mAppContext = context.getApplicationContext();
        Thread.UncaughtExceptionHandler existing = Thread.getDefaultUncaughtExceptionHandler();
        this.mDefaultHandler = (existing instanceof CrashReporter)
                ? ((CrashReporter) existing).mDefaultHandler
                : existing;
    }

    @Override
    public void uncaughtException(@NonNull @NotNull Thread thread, @NonNull @NotNull Throwable throwable) {
        if (sHandlingCrash) {
            delegateOrTerminate(thread, throwable);
            return;
        }
        sHandlingCrash = true;
        try {
            StringWriter logs = new StringWriter();
            throwable.printStackTrace(new PrintWriter(logs));
            String stackStr = logs.toString();

            // Never re-launch CrashReportActivity if the crash happened inside CrashReportActivity itself.
            if (stackStr.contains(CrashReportActivity.class.getName())) {
                delegateOrTerminate(thread, throwable);
                return;
            }

            StringBuilder builder = new StringBuilder(1024);
            builder.append("----------Start of crash----------\n")
                    .append("Package: ").append(BuildConfig.APPLICATION_ID).append('\n')
                    .append("Build type: ").append(BuildConfig.BUILD_TYPE).append('\n')
                    .append("Version code: ").append(BuildConfig.VERSION_CODE).append('\n')
                    .append("Version: ").append(BuildConfig.VERSION_NAME).append('\n')
                    .append("Thread name: ").append(thread.getName()).append('\n')
                    .append("Thread stacktrace: ")
                    .append(Arrays.toString(thread.getStackTrace()).replace(",", ",\n")).append('\n')
                    .append("Crash message: ").append(throwable.getMessage()).append("\n\n")
                    .append("----------Crash logs----------\n")
                    .append(stackStr.replace(",", ",\n"));

            Intent intent = new Intent(mAppContext, CrashReportActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra(CRASH_REPORT_KEY, builder.toString());

            mAppContext.startActivity(intent);
        } catch (Throwable secondary) {
            Log.e(TAG, "Failed to launch CrashReportActivity", secondary);
            delegateOrTerminate(thread, throwable);
            return;
        }
        Process.killProcess(Process.myPid());
        System.exit(1);
    }

    private void delegateOrTerminate(Thread thread, Throwable throwable) {
        if (mDefaultHandler != null) {
            mDefaultHandler.uncaughtException(thread, throwable);
        } else {
            Process.killProcess(Process.myPid());
            System.exit(1);
        }
    }
}
