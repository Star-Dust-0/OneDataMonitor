package com.drnoob.datamonitor.ui.activities;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.Common;
import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.Widget.OneUiWidgetHelper;
import com.drnoob.datamonitor.utils.AppExecutors;
import com.drnoob.datamonitor.utils.CrashReporter;
import com.drnoob.datamonitor.utils.LocaleHelper;
import com.google.android.material.button.MaterialButton;

import dev.oneuiproject.oneui.widget.RadioItemViewGroup;
import dev.oneuiproject.oneui.widget.SeekBarPlus;
import dev.oneuiproject.oneui.widget.SemToast;

public class WidgetCustomizationActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    private static final int[] BG_COLORS = new int[]{
            0,                  // System Auto
            0xFF010102,         // AMOLED Black
            0xFF1D1D21,         // One UI Dark
            0xFF28282E,         // Slate Dark
            0xFF121C33,         // Midnight Navy
            0xFF1E1633,         // Deep Amethyst
            0xFF12261C,         // Deep Forest
            0xFFFFFFFF,         // Pure White
            0xFFF4F4F7          // One UI Light
    };

    private static final int[] BAR_COLORS = new int[]{
            0xFFF5822A,         // One UI Orange (Default)
            0xFF3679FD,         // Samsung Blue
            0xFFF0544C,         // Coral Red
            0xFF4CB848,         // Emerald Green
            0xFF7B5CF5,         // Amethyst Purple
            0xFF22B0A8,         // Lagoon Teal
            0xFFEC4F86,         // Rosewood Pink
            0xFFF2A922          // Amber Gold
    };

    private static final int[] WIFI_COLORS = new int[]{
            0xFF4CD964,         // One UI Green (Default)
            0xFF22B0A8,         // Lagoon Teal
            0xFF3679FD,         // Samsung Blue
            0xFF7B5CF5,         // Amethyst Purple
            0xFFEC4F86,         // Rosewood Pink
            0xFFF5822A          // One UI Orange
    };

    private static final int[] INTERVAL_IDS = {
            R.id.widget_interval_1_min,
            R.id.widget_interval_2_min,
            R.id.widget_interval_5_min,
            R.id.widget_interval_10_min,
            R.id.widget_interval_15_min
    };

    private static final int DEFAULT_OPACITY = 80;

    private SharedPreferences prefs;
    private int appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private int widgetStyle = -1;
    private boolean isNumbersWidget = false;

    private int selectedBgColor;
    private int selectedOpacity;
    private int selectedBarColor;
    private int selectedWifiColor;
    private String selectedTapAction;
    private int selectedIntervalMs;

    private volatile OneUiWidgetHelper.WidgetSnapshot previewSnapshot =
            new OneUiWidgetHelper.WidgetSnapshot();

    private LinearLayout bgColorRow, barColorRow, wifiColorRow;
    private FrameLayout previewStage, previewContainer;
    private TextView opacityValueText;
    private SeekBarPlus opacitySeekBar;
    private RadioItemViewGroup tapGroup;
    private RadioItemViewGroup intervalGroup;

    private final Handler previewHandler = new Handler(Looper.getMainLooper());
    private final Runnable previewRunnable = this::renderPreview;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Thread.setDefaultUncaughtExceptionHandler(new CrashReporter(getApplicationContext()));
        MainActivity.setTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_widget_customization);

        // ToolbarLayout (app:handleInsets="true") handles system bar insets natively.
        int bgColor = getResources().getColor(R.color.background, getTheme());
        Common.applyOneUiBarBackground(findViewById(R.id.screen_root), bgColor);
        Common.applyOneUiBackButton(findViewById(R.id.screen_root), this);
        getWindow().setStatusBarColor(bgColor);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            getWindow().setNavigationBarColor(bgColor);
        }

        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        appWidgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED, new Intent()
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId));
        }

        widgetStyle = OneUiWidgetHelper.getStyleForWidgetId(this, appWidgetId);
        isNumbersWidget = (widgetStyle == OneUiWidgetHelper.STYLE_NUMBERS_2X1
                || widgetStyle == OneUiWidgetHelper.STYLE_NUMBERS_2X2
                || widgetStyle == OneUiWidgetHelper.STYLE_NUMBERS_4X1
                || widgetStyle == OneUiWidgetHelper.STYLE_NUMBERS_4X2);

        selectedBgColor = prefs.getInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BG_COLOR, appWidgetId),
                prefs.getInt(OneUiWidgetHelper.PREF_WIDGET_BG_COLOR, 0));
        selectedOpacity = Math.max(0, Math.min(100,
                prefs.getInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BG_ALPHA, appWidgetId),
                        prefs.getInt(OneUiWidgetHelper.PREF_WIDGET_BG_ALPHA, DEFAULT_OPACITY))));
        selectedBarColor = prefs.getInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BAR_COLOR, appWidgetId),
                prefs.getInt(OneUiWidgetHelper.PREF_WIDGET_BAR_COLOR,
                        ContextCompat.getColor(this, R.color.oneui_orange)));
        selectedWifiColor = prefs.getInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_WIFI_COLOR, appWidgetId),
                prefs.getInt(OneUiWidgetHelper.PREF_WIDGET_WIFI_COLOR,
                        ContextCompat.getColor(this, R.color.oneui_wifi_icon)));
        selectedTapAction = OneUiWidgetHelper.getTapAction(this, appWidgetId);
        selectedIntervalMs = OneUiWidgetHelper.getRefreshIntervalMs(this, appWidgetId);

        previewStage = findViewById(R.id.preview_stage);
        previewContainer = findViewById(R.id.preview_container);

        TextView barColorLabel = findViewById(R.id.bar_color_label);
        if (barColorLabel != null && isNumbersWidget) {
            barColorLabel.setText(R.string.widget_mobile_dot_color_label);
        }
        // Neither 2x1 nor 4x1 bar widget renders a Wi-Fi dot or Wi-Fi accent colour.
        if (widgetStyle == OneUiWidgetHelper.STYLE_BAR_2X1
                || widgetStyle == OneUiWidgetHelper.STYLE_BAR_4X1) {
            View wifiLabel = findViewById(R.id.wifi_color_label);
            View wifiCard = findViewById(R.id.wifi_color_card);
            if (wifiLabel != null) wifiLabel.setVisibility(View.GONE);
            if (wifiCard != null) wifiCard.setVisibility(View.GONE);
        }

        bgColorRow = findViewById(R.id.bg_color_row);
        barColorRow = findViewById(R.id.bar_color_row);
        wifiColorRow = findViewById(R.id.wifi_color_row);
        opacitySeekBar = findViewById(R.id.bg_opacity_seekbar);
        opacityValueText = findViewById(R.id.bg_opacity_value);

        opacitySeekBar.setProgress(selectedOpacity);
        opacityValueText.setText(selectedOpacity + "%");
        opacitySeekBar.setOnSeekBarChangeListener(
                new androidx.appcompat.widget.SeslSeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(androidx.appcompat.widget.SeslSeekBar seekBar,
                                                  int progress, boolean fromUser) {
                        selectedOpacity = Math.max(0, Math.min(100, progress));
                        opacityValueText.setText(selectedOpacity + "%");
                        updatePreview();
                    }

                    @Override
                    public void onStartTrackingTouch(androidx.appcompat.widget.SeslSeekBar seekBar) {
                    }

                    @Override
                    public void onStopTrackingTouch(androidx.appcompat.widget.SeslSeekBar seekBar) {
                        selectedOpacity = Math.max(0, Math.min(100, seekBar.getProgress()));
                        opacityValueText.setText(selectedOpacity + "%");
                        updatePreview();
                    }
                });

        tapGroup = findViewById(R.id.widget_tap_action_group);
        if (tapGroup != null) {
            syncTapGroupSelection();
            tapGroup.setOnCheckedChangeListener((group, checkedId) -> {
                selectedTapAction = (checkedId == R.id.widget_tap_refresh)
                        ? OneUiWidgetHelper.TAP_ACTION_REFRESH
                        : OneUiWidgetHelper.TAP_ACTION_OPEN;
            });
        }

        intervalGroup = findViewById(R.id.widget_refresh_interval_group);
        if (intervalGroup != null) {
            syncIntervalGroupSelection();
            intervalGroup.setOnCheckedChangeListener((group, checkedId) -> {
                for (int i = 0; i < INTERVAL_IDS.length; i++) {
                    if (INTERVAL_IDS[i] == checkedId) {
                        selectedIntervalMs = OneUiWidgetHelper.REFRESH_INTERVALS_MS[i];
                        break;
                    }
                }
            });
        }

        rebuildSwatchRows();
        updatePreview();
        loadRealSnapshotAsync();

        TextView resetBtn = findViewById(R.id.btn_reset_widget);
        MaterialButton applyBtn = findViewById(R.id.btn_apply_widget);

        resetBtn.setOnClickListener(v -> {
            selectedBgColor = 0;
            selectedOpacity = DEFAULT_OPACITY;
            selectedBarColor = ContextCompat.getColor(this, R.color.oneui_orange);
            selectedWifiColor = ContextCompat.getColor(this, R.color.oneui_wifi_icon);
            selectedTapAction = OneUiWidgetHelper.TAP_ACTION_OPEN;
            selectedIntervalMs = OneUiWidgetHelper.DEFAULT_REFRESH_INTERVAL_MS;
            opacitySeekBar.setProgress(DEFAULT_OPACITY);
            opacityValueText.setText(DEFAULT_OPACITY + "%");
            syncTapGroupSelection();
            syncIntervalGroupSelection();
            rebuildSwatchRows();
            updatePreview();
        });

        applyBtn.setOnClickListener(v -> {
            prefs.edit()
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BG_COLOR, appWidgetId), selectedBgColor)
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BG_ALPHA, appWidgetId), selectedOpacity)
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BAR_COLOR, appWidgetId), selectedBarColor)
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_WIFI_COLOR, appWidgetId), selectedWifiColor)
                    .putString(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_TAP_ACTION, appWidgetId), selectedTapAction)
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_REFRESH_INTERVAL, appWidgetId), selectedIntervalMs)
                    .apply();

            final Context appContext = LocaleHelper.wrap(getApplicationContext());
            final int targetWidgetId = appWidgetId;
            if (targetWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                setResult(RESULT_OK, new Intent()
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, targetWidgetId));
                AppExecutors.io().execute(() -> OneUiWidgetHelper.updateWidgetById(appContext, targetWidgetId));
            } else {
                AppExecutors.io().execute(() -> {
                    OneUiWidgetHelper.updateAllOneUiWidgets(appContext);
                    OneUiWidgetHelper.scheduleWidgetRefresh(appContext);
                });
            }
            SemToast.makeText(this, R.string.widget_customization_saved, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void syncTapGroupSelection() {
        if (tapGroup == null) return;
        tapGroup.check(OneUiWidgetHelper.TAP_ACTION_REFRESH.equals(selectedTapAction)
                ? R.id.widget_tap_refresh : R.id.widget_tap_open);
    }

    private void syncIntervalGroupSelection() {
        if (intervalGroup == null) return;
        for (int i = 0; i < OneUiWidgetHelper.REFRESH_INTERVALS_MS.length; i++) {
            if (OneUiWidgetHelper.REFRESH_INTERVALS_MS[i] == selectedIntervalMs) {
                intervalGroup.check(INTERVAL_IDS[i]);
                return;
            }
        }
        intervalGroup.check(R.id.widget_interval_5_min);
    }

    private void loadRealSnapshotAsync() {
        final int style = widgetStyle != -1 ? widgetStyle : OneUiWidgetHelper.STYLE_BAR_4X2;
        final boolean needsChart = (style == OneUiWidgetHelper.STYLE_BAR_4X2);
        final Context appContext = LocaleHelper.wrap(getApplicationContext());
        AppExecutors.io().execute(() -> {
            OneUiWidgetHelper.WidgetSnapshot loaded =
                    OneUiWidgetHelper.loadSnapshot(appContext, needsChart);
            previewSnapshot = loaded;
            AppExecutors.postMain(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    updatePreview();
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        previewHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void rebuildSwatchRows() {
        populateSwatchRow(bgColorRow, BG_COLORS, selectedBgColor, true, color -> {
            selectedBgColor = color;
            rebuildSwatchRows();
            updatePreview();
        });
        populateSwatchRow(barColorRow, BAR_COLORS, selectedBarColor, false, color -> {
            selectedBarColor = color;
            rebuildSwatchRows();
            updatePreview();
        });
        populateSwatchRow(wifiColorRow, WIFI_COLORS, selectedWifiColor, false, color -> {
            selectedWifiColor = color;
            rebuildSwatchRows();
            updatePreview();
        });
    }

    private interface OnColorSelected {
        void onSelect(int color);
    }

    private void populateSwatchRow(LinearLayout container, int[] colors, int selected,
                                   boolean isBgRow, OnColorSelected listener) {
        if (container == null) return;
        container.removeAllViews();
        int size = dp(42);
        int margin = dp(10);
        int primaryColor = getResources().getColor(R.color.primary, getTheme());

        for (int c : colors) {
            FrameLayout wrapper = new FrameLayout(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(margin);
            wrapper.setLayoutParams(lp);

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            if (isBgRow && c == 0) {
                circle.setColor(getResources().getColor(R.color.oneui_widget_bg, getTheme()));
            } else {
                circle.setColor(c);
            }

            boolean isSelected = (c == selected);
            if (isSelected) {
                circle.setStroke(dp(3), primaryColor);
            } else {
                circle.setStroke(dp(1), 0x33888888);
            }
            wrapper.setBackground(circle);

            if (isBgRow && c == 0) {
                TextView autoLabel = new TextView(this);
                autoLabel.setText("A");
                autoLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                autoLabel.setGravity(Gravity.CENTER);
                autoLabel.setTextColor(getResources().getColor(R.color.text_primary, getTheme()));
                wrapper.addView(autoLabel, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            } else if (isSelected) {
                TextView check = new TextView(this);
                check.setText("✓");
                check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                check.setGravity(Gravity.CENTER);
                check.setTextColor(OneUiWidgetHelper.isLightColor(c) ? 0xFF111114 : 0xFFFFFFFF);
                wrapper.addView(check, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }

            wrapper.setOnClickListener(v -> listener.onSelect(c));
            container.addView(wrapper);
        }
    }

    /** Debounced so dragging the opacity slider does not re-inflate the widget every tick. */
    private void updatePreview() {
        previewHandler.removeCallbacks(previewRunnable);
        previewHandler.postDelayed(previewRunnable, 32);
    }

    private void renderPreview() {
        if (previewContainer == null || previewStage == null || isFinishing() || isDestroyed()) {
            return;
        }
        int style = widgetStyle != -1 ? widgetStyle : OneUiWidgetHelper.STYLE_BAR_4X2;
        int[] sizeDp = OneUiWidgetHelper.nominalSizeDp(style);
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            Bundle options = AppWidgetManager.getInstance(this).getAppWidgetOptions(appWidgetId);
            int optionWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            int optionHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
            if (optionWidth > 0 && optionHeight > 0) {
                sizeDp = new int[]{optionWidth, optionHeight};
            }
        }
        int availableWidth = previewStage.getWidth()
                - previewStage.getPaddingStart() - previewStage.getPaddingEnd();
        if (availableWidth <= 0) {
            availableWidth = getResources().getDisplayMetrics().widthPixels - dp(56);
        }
        int widthPx = Math.min(dp(sizeDp[0]), availableWidth);
        int heightPx = Math.round(widthPx * (float) sizeDp[1] / (float) sizeDp[0]);

        FrameLayout.LayoutParams containerParams =
                new FrameLayout.LayoutParams(widthPx, heightPx, Gravity.CENTER);
        previewContainer.setLayoutParams(containerParams);
        previewContainer.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                        getResources().getDimension(R.dimen.widget_corner_radius));
            }
        });
        previewContainer.setClipToOutline(true);

        RemoteViews views = OneUiWidgetHelper.buildPreviewViews(
                this, appWidgetId, style,
                selectedBgColor, selectedOpacity, selectedBarColor, selectedWifiColor,
                previewSnapshot);
        View widgetView = views.apply(getApplicationContext(), previewContainer);
        widgetView.setClickable(false);
        widgetView.setOnClickListener(null);
        previewContainer.removeAllViews();
        previewContainer.addView(widgetView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
