package com.drnoob.datamonitor.Widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;

import com.drnoob.datamonitor.utils.AppExecutors;
import com.drnoob.datamonitor.utils.LocaleHelper;

/**
 * Shared behaviour of the eight One UI widgets: render through OneUiWidgetHelper, re-render on
 * launcher resize, keep the per-widget refresh alarm armed while any widget exists, and drop a
 * removed widget's own settings with it.
 */
abstract class OneUiWidgetProvider extends AppWidgetProvider {

    private static final String TAG = "OneUiWidgetProvider";
    private final int style;

    OneUiWidgetProvider(int style) {
        this.style = style;
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (appWidgetIds == null || appWidgetIds.length == 0) {
            return;
        }
        final PendingResult pendingResult = goAsync();
        final Context wrapped = LocaleHelper.wrap(context.getApplicationContext());
        final int[] idsCopy = appWidgetIds.clone();
        AppExecutors.io().execute(() -> {
            try {
                for (int id : idsCopy) {
                    OneUiWidgetHelper.updateWidget(wrapped, appWidgetManager, id, style);
                }
            } catch (Throwable t) {
                Log.e(TAG, "Failed to update widget(s)", t);
            } finally {
                pendingResult.finish();
            }
        });
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return;
        }
        final PendingResult pendingResult = goAsync();
        final Context wrapped = LocaleHelper.wrap(context.getApplicationContext());
        AppExecutors.io().execute(() -> {
            try {
                OneUiWidgetHelper.updateWidget(wrapped, appWidgetManager, appWidgetId, style);
            } catch (Throwable t) {
                Log.e(TAG, "Failed to update resized widget", t);
            } finally {
                pendingResult.finish();
            }
        });
    }

    @Override
    public void onEnabled(Context context) {
        OneUiWidgetHelper.scheduleWidgetRefresh(LocaleHelper.wrap(context));
    }

    @Override
    public void onDisabled(Context context) {
        // Cancels the alarm when the last widget of any style is gone.
        OneUiWidgetHelper.scheduleWidgetRefresh(LocaleHelper.wrap(context));
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        context = LocaleHelper.wrap(context);
        for (int id : appWidgetIds) {
            OneUiWidgetHelper.clearWidgetSettings(context, id);
        }
        OneUiWidgetHelper.scheduleWidgetRefresh(context);
    }
}
