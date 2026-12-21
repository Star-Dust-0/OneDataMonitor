package com.drnoob.datamonitor.utils;

import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared native thread pools and main-thread Handler for background I/O and scheduled tasks.
 */
public final class AppExecutors {
    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger(1);

    private static final ThreadFactory BACKGROUND_FACTORY = runnable -> {
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            runnable.run();
        }, "odm-bg-" + THREAD_COUNTER.getAndIncrement());
        thread.setDaemon(true);
        return thread;
    };

    private static final ExecutorService IO_EXECUTOR = createIoExecutor();
    private static final ScheduledExecutorService SCHEDULED_EXECUTOR =
            Executors.newSingleThreadScheduledExecutor(BACKGROUND_FACTORY);
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static ExecutorService createIoExecutor() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                3,
                3,
                30L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                BACKGROUND_FACTORY
        );
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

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
