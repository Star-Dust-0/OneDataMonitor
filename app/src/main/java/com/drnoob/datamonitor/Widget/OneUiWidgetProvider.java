package com.drnoob.datamonitor.Widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

import com.drnoob.datamonitor.utils.LocaleHelper;

/**
 * Shared behaviour of the eight One UI widgets: render through OneUiWidgetHelper, keep the
 * per-widget refresh alarm armed while any widget exists, and drop a removed widget's own
 * settings with it.
 */
abstract class OneUiWidgetProvider extends AppWidgetProvider {

    private final int style;

    OneUiWidgetProvider(int style) {
        this.style = style;
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        context = LocaleHelper.wrap(context);
        for (int id : appWidgetIds) {
            OneUiWidgetHelper.updateWidget(context, appWidgetManager, id, style);
        }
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
