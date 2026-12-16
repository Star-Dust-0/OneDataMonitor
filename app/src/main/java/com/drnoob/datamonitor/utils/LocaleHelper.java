/*
 * The app's chosen language, applied to every context that draws text.
 *
 * LanguageFragment writes APP_LANGUAGE_CODE and APP_COUNTRY_CODE and restarts the task, and before
 * this class the choice only reached the screen it was made on: Common.setLanguage pushed the
 * locale onto that Activity's own Resources. Screens, the widget, the notification and the
 * receivers each build their strings from a context the system hands them, so the locale is
 * applied to a wrapped context where each of them is created or entered instead.
 */
package com.drnoob.datamonitor.utils;

import android.content.Context;
import android.content.res.Configuration;

import com.drnoob.datamonitor.core.Values;

import java.util.Locale;

public final class LocaleHelper {

    private LocaleHelper() {
    }

    /** The chosen locale, or null when the app follows the system language. */
    public static Locale currentLocale(Context context) {
        android.content.SharedPreferences preferences = SharedPreferences.getUserPrefs(context);
        String languageCode = preferences.getString(Values.APP_LANGUAGE_CODE, null);
        if (languageCode == null || languageCode.isEmpty()
                || languageCode.equalsIgnoreCase(Values.LANGUAGE_SYSTEM_DEFAULT)) {
            return null;
        }
        String countryCode = preferences.getString(Values.APP_COUNTRY_CODE, "");
        if (countryCode == null) {
            countryCode = "";
        }
        // The language list stores Taiwan and mainland China as "rTW" and "rCN".
        if (countryCode.equals("rTW")) {
            return Locale.TAIWAN;
        }
        if (countryCode.equals("rCN")) {
            return Locale.CHINESE;
        }
        return new Locale(languageCode, countryCode);
    }

    /** The context to build strings from: the same one when the app follows the system. */
    public static Context wrap(Context base) {
        Locale locale = currentLocale(base);
        if (locale == null) {
            return base;
        }
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(locale);
        configuration.setLayoutDirection(locale);
        return base.createConfigurationContext(configuration);
    }
}
