package com.drnoob.datamonitor.Widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;

public class OneUiNumbers2x2Widget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            OneUiWidgetHelper.updateWidget(context, appWidgetManager, id, OneUiWidgetHelper.STYLE_NUMBERS_2X2);
        }
    }
}
