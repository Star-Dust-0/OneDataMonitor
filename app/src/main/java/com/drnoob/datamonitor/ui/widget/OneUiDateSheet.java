/*
 * One UI date sheet: a month grid with two arrows, the weekday row and Today / Cancel / OK, for
 * picking one day or a range of days. Material's date picker is a Material dialog, so the two
 * screens that need a date had no One UI option at all.
 *
 * Days are UTC midnights, the same convention MaterialDatePicker used, so the callers keep their
 * existing UTCToLocal / localToUTC conversions.
 */
package com.drnoob.datamonitor.ui.widget;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.drnoob.datamonitor.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.text.DateFormatSymbols;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

public class OneUiDateSheet {

    public static final int MODE_SINGLE = 0;
    public static final int MODE_RANGE = 1;

    /** Both values are UTC midnights; in single mode they are the same day. */
    public interface OnDateSelected {
        void onDateSelected(long startUtcMillis, long endUtcMillis);
    }

    private final Context context;
    private final BottomSheetDialog dialog;
    private final GridLayout grid;
    private final TextView monthLabel;
    private final TextView okButton;

    private final Calendar shown = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.getDefault());
    private int mode = MODE_SINGLE;
    private long minUtc = 0L;
    private long maxUtc = 0L;
    private long selectedStart = 0L;
    private long selectedEnd = 0L;
    private OnDateSelected listener;

    public OneUiDateSheet(Context context) {
        this.context = context;
        this.dialog = new BottomSheetDialog(context, R.style.BottomSheet);
        View root = LayoutInflater.from(context).inflate(R.layout.layout_oneui_date_sheet, null);
        this.grid = root.findViewById(R.id.date_sheet_grid);
        this.monthLabel = root.findViewById(R.id.date_sheet_month);
        this.okButton = root.findViewById(R.id.date_sheet_ok);

        buildWeekdayRow(root.findViewById(R.id.date_sheet_weekdays));

        root.findViewById(R.id.date_sheet_prev).setOnClickListener(v -> {
            shown.add(Calendar.MONTH, -1);
            render();
        });
        root.findViewById(R.id.date_sheet_next).setOnClickListener(v -> {
            shown.add(Calendar.MONTH, 1);
            render();
        });
        root.findViewById(R.id.date_sheet_cancel).setOnClickListener(v -> dialog.dismiss());
        root.findViewById(R.id.date_sheet_today).setOnClickListener(v -> {
            long today = todayUtc();
            if (inBounds(today)) {
                selectedStart = today;
                selectedEnd = today;
                shown.setTimeInMillis(today);
                render();
            }
        });
        this.okButton.setOnClickListener(v -> {
            if (listener != null && selectedStart != 0L) {
                listener.onDateSelected(selectedStart, selectedEnd == 0L ? selectedStart : selectedEnd);
            }
            dialog.dismiss();
        });

        dialog.setContentView(root);
    }

    public OneUiDateSheet setTitle(String title) {
        TextView view = dialog.findViewById(R.id.date_sheet_title);
        if (view != null) {
            view.setText(title);
        }
        return this;
    }

    public OneUiDateSheet setMode(int mode) {
        this.mode = mode;
        return this;
    }

    /** 0 for either bound means no bound on that side. */
    public OneUiDateSheet setBounds(long minUtcMillis, long maxUtcMillis) {
        this.minUtc = minUtcMillis;
        this.maxUtc = maxUtcMillis;
        return this;
    }

    public OneUiDateSheet setSelection(long startUtcMillis, long endUtcMillis) {
        this.selectedStart = startUtcMillis;
        this.selectedEnd = endUtcMillis;
        if (startUtcMillis != 0L) {
            shown.setTimeInMillis(startUtcMillis);
        }
        return this;
    }

    public OneUiDateSheet setOnDateSelected(OnDateSelected listener) {
        this.listener = listener;
        return this;
    }

    public void show() {
        if (selectedStart == 0L) {
            shown.setTimeInMillis(todayUtc());
        }
        render();
        dialog.show();
    }

    private void buildWeekdayRow(LinearLayout row) {
        if (row == null) {
            return;
        }
        String[] names = DateFormatSymbols.getInstance().getShortWeekdays();
        for (int i = 0; i < 7; i++) {
            TextView day = new TextView(context);
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            day.setLayoutParams(params);
            day.setGravity(Gravity.CENTER);
            day.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            day.setTextSize(12f);
            // Calendar.SUNDAY is 1, so the row runs Sunday..Saturday.
            day.setText(names[Calendar.SUNDAY + i]);
            row.addView(day);
        }
    }

    private void render() {
        monthLabel.setText(android.text.format.DateFormat.format("MMMM yyyy", shown));
        grid.removeAllViews();

        Calendar cursor = (Calendar) shown.clone();
        cursor.set(Calendar.DAY_OF_MONTH, 1);
        int firstWeekday = cursor.get(Calendar.DAY_OF_WEEK); // Sunday = 1
        int daysInMonth = cursor.getActualMaximum(Calendar.DAY_OF_MONTH);

        // The grid has no width before it is laid out, so size the cells from the screen: the
        // sheet keeps 16dp on each side and the grid is seven columns wide.
        int cellWidth = (context.getResources().getDisplayMetrics().widthPixels
                - (int) (32 * context.getResources().getDisplayMetrics().density)) / 7;
        for (int i = 1; i < firstWeekday; i++) {
            addCell("", 0L, cellWidth, false);
        }
        for (int day = 1; day <= daysInMonth; day++) {
            cursor.set(Calendar.DAY_OF_MONTH, day);
            addCell(String.valueOf(day), cursor.getTimeInMillis(), cellWidth, true);
        }

        okButton.setText(android.R.string.ok);
        TextView cancel = dialog.findViewById(R.id.date_sheet_cancel);
        if (cancel != null) {
            cancel.setText(android.R.string.cancel);
        }
        TextView today = dialog.findViewById(R.id.date_sheet_today);
        if (today != null) {
            today.setText(R.string.action_today);
        }
        okButton.setEnabled(selectedStart != 0L);
        okButton.setAlpha(selectedStart != 0L ? 1f : 0.4f);
    }

    private void addCell(String label, long utcMillis, int cellWidth, boolean selectable) {
        TextView cell = new TextView(context);
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = cellWidth > 0 ? cellWidth : GridLayout.LayoutParams.WRAP_CONTENT;
        params.height = (int) (48 * context.getResources().getDisplayMetrics().density);
        cell.setLayoutParams(params);
        cell.setGravity(Gravity.CENTER);
        cell.setText(label);
        cell.setTextSize(15f);

        boolean enabled = selectable && inBounds(utcMillis);
        if (!enabled) {
            cell.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
            cell.setAlpha(0.4f);
            grid.addView(cell);
            return;
        }

        boolean isEdge = utcMillis == selectedStart || utcMillis == selectedEnd;
        boolean inRange = selectedStart != 0L && selectedEnd != 0L
                && utcMillis > Math.min(selectedStart, selectedEnd)
                && utcMillis < Math.max(selectedStart, selectedEnd);
        if (isEdge) {
            cell.setBackgroundResource(R.drawable.oneui_date_cell_selected);
            cell.setTextColor(ContextCompat.getColor(context, R.color.white));
            cell.setTypeface(Typeface.DEFAULT_BOLD);
        } else if (inRange) {
            cell.setBackgroundResource(R.drawable.oneui_date_cell_in_range);
            cell.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        } else {
            cell.setTextColor(ContextCompat.getColor(context, R.color.text_primary));
        }

        cell.setOnClickListener(v -> onDayClicked(utcMillis));
        grid.addView(cell);
    }

    private void onDayClicked(long utcMillis) {
        if (mode == MODE_SINGLE) {
            selectedStart = utcMillis;
            selectedEnd = utcMillis;
        } else if (selectedStart == 0L || selectedEnd != 0L) {
            // A fresh range: the first tap opens it.
            selectedStart = utcMillis;
            selectedEnd = 0L;
        } else if (utcMillis < selectedStart) {
            selectedEnd = selectedStart;
            selectedStart = utcMillis;
        } else {
            selectedEnd = utcMillis;
        }
        render();
    }

    private boolean inBounds(long utcMillis) {
        if (utcMillis == 0L) {
            return false;
        }
        if (minUtc != 0L && utcMillis < minUtc) {
            return false;
        }
        return maxUtc == 0L || utcMillis <= maxUtc;
    }

    private static long todayUtc() {
        Calendar today = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        return today.getTimeInMillis();
    }
}
