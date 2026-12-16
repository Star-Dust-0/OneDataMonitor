/*
 * One UI date sheet: the library's SeslDatePicker, the widget the library's own date dialog hosts
 * (ktx/Context.kt, showDatePickerDialog -> SeslDatePickerDialog + SeslDatePicker), inside the app's
 * floating One UI card with the sheet footer's Cancel / OK.
 *
 * Every single-date pick in the app goes through this class, so the usage reset day and the two
 * plan date fields open the same picker. It replaces two earlier ones: the platform DatePicker
 * whose year and month wheels were hidden by their android:id (a calendar grid has no wheels), and
 * the hand-built month grid for the single-day case (OneUiDateSheet keeps the range mode that the
 * custom session needs).
 */
package com.drnoob.datamonitor.ui.widget;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.picker.widget.SeslDatePicker;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.utils.VibrationUtils;

import java.util.Calendar;

public class OneUiDatePickerSheet {

    /** The picked day, in the picker's own (local) calendar. */
    public interface OnDateSelected {
        void onDateSelected(int year, int month, int dayOfMonth);
    }

    private final Context context;
    private final OneUiSheet dialog;
    private final SeslDatePicker picker;
    private final TextView titleView;
    private final int[] picked;

    private long minMillis = 0L;
    private long maxMillis = 0L;
    private OnDateSelected listener;

    public OneUiDatePickerSheet(Context context) {
        this.context = context;
        this.dialog = new OneUiSheet(context);
        View root = LayoutInflater.from(context).inflate(R.layout.layout_date_picker, null);
        this.picker = root.findViewById(R.id.reset_date_picker);
        this.titleView = root.findViewById(R.id.title);

        Calendar today = Calendar.getInstance();
        this.picked = new int[]{today.get(Calendar.YEAR), today.get(Calendar.MONTH),
                today.get(Calendar.DAY_OF_MONTH)};

        View footer = root.findViewById(R.id.footer);
        TextView cancel = footer.findViewById(R.id.cancel);
        TextView ok = footer.findViewById(R.id.ok);
        cancel.setOnClickListener(v -> dialog.dismiss());
        ok.setOnClickListener(v -> {
            if (listener != null) {
                listener.onDateSelected(picked[0], picked[1], picked[2]);
            }
            dialog.dismiss();
        });

        dialog.setContentView(root);
    }

    public OneUiDatePickerSheet setTitle(CharSequence title) {
        titleView.setText(title);
        return this;
    }

    /** The day the calendar opens on. Month is Calendar.JANUARY = 0. */
    public OneUiDatePickerSheet setDate(int year, int month, int dayOfMonth) {
        picked[0] = year;
        picked[1] = month;
        picked[2] = dayOfMonth;
        return this;
    }

    /** 0 for either bound means no bound on that side; both are millis in this device's zone. */
    public OneUiDatePickerSheet setBounds(long minMillis, long maxMillis) {
        this.minMillis = minMillis;
        this.maxMillis = maxMillis;
        return this;
    }

    public OneUiDatePickerSheet setOnDateSelected(OnDateSelected listener) {
        this.listener = listener;
        return this;
    }

    public void show() {
        // init sets the opening day and hands back every change; the picker has no getters in the
        // library's own usage, so the picked day is carried from the callback.
        picker.init(picked[0], picked[1], picked[2], (view, year, month, dayOfMonth) -> {
            picked[0] = year;
            picked[1] = month;
            picked[2] = dayOfMonth;
            if (!PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean("disable_haptics", false)) {
                VibrationUtils.hapticMinor(context);
            }
        });
        if (minMillis != 0L) {
            picker.setMinDate(minMillis);
        }
        if (maxMillis != 0L) {
            picker.setMaxDate(maxMillis);
        }
        dialog.show();
    }
}
