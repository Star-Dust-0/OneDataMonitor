package com.drnoob.datamonitor.Widget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.drnoob.datamonitor.utils.LocaleHelper;

/**
 * Fired by the single refresh alarm OneUiWidgetHelper keeps armed for whichever widget
 * comes due next. Only the widgets whose own interval has elapsed re-render.
 */
public class WidgetRefreshReceiver extends BroadcastReceiver {

    public static final String ACTION_REFRESH_DUE_WIDGETS =
            "com.drnoob.datamonitor.action.REFRESH_DUE_WIDGETS";

    @Override
    public void onReceive(Context context, Intent intent) {
        OneUiWidgetHelper.updateDueWidgets(LocaleHelper.wrap(context));
    }
}
