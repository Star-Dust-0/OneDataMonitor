package com.drnoob.datamonitor.utils;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Shared native thread pools and main-thread Handler replacing deprecated AsyncTask and Timer.
 */
public final class AppExecutors {
    private static final ExecutorService IO_EXECUTOR = Executors.newFixedThreadPool(3);
    private static final ScheduledExecutorService SCHEDULED_EXECUTOR = Executors.newSingleThreadScheduledExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private AppExecutors() {
    }

    public static ExecutorService io() {
        return IO_EXECUTOR;
    }

    public static ScheduledExecutorService scheduled() {
        return SCHEDULED_EXECUTOR;
    }

    public static Handler main() {
        return MAIN_HANDLER;
    }

    public static void postMain(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            MAIN_HANDLER.post(runnable);
        }
    }
}
