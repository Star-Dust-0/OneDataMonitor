package com.drnoob.datamonitor.ui.activities;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.content.Context;

import dev.oneuiproject.oneui.widget.SemToast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.drnoob.datamonitor.R;
import com.drnoob.datamonitor.Widget.OneUiWidgetHelper;
import com.drnoob.datamonitor.utils.LocaleHelper;
import com.google.android.material.button.MaterialButton;

public class WidgetCustomizationActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    private static final int[] BG_COLORS = new int[]{
            0,                  // System Auto
            0xFF010102,         // AMOLED Black
            0xFF1D1D21,         // OneUI Dark
            0xFF28282E,         // Slate Dark
            0xFF121C33,         // Midnight Navy
            0xFF1E1633,         // Deep Amethyst
            0xFF12261C,         // Deep Forest
            0xFFFFFFFF,         // Pure White
            0xFFF4F4F7          // OneUI Light
    };

    private static final int[] BAR_COLORS = new int[]{
            0xFFF5822A,         // OneUI Orange (Default)
            0xFF3679FD,         // Samsung Blue
            0xFFF0544C,         // Coral Red
            0xFF4CB848,         // Emerald Green
            0xFF7B5CF5,         // Amethyst Purple
            0xFF22B0A8,         // Lagoon Teal
            0xFFEC4F86,         // Rosewood Pink
            0xFFF2A922          // Amber Gold
    };

    private static final int[] WIFI_COLORS = new int[]{
            0xFF4CD964,         // OneUI Green (Default)
            0xFF22B0A8,         // Lagoon Teal
            0xFF3679FD,         // Samsung Blue
            0xFF7B5CF5,         // Amethyst Purple
            0xFFEC4F86,         // Rosewood Pink
            0xFFF5822A          // OneUI Orange
    };

    private SharedPreferences prefs;
    private int appWidgetId = android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID;
    private int widgetStyle = -1;
    private boolean isNumbersWidget = false;
    private int selectedBgColor;
    private int selectedOpacity;
    private int selectedBarColor;
    private int selectedWifiColor;

    private LinearLayout bgColorRow, barColorRow, wifiColorRow, previewCard;
    private LinearLayout previewBarContainer, previewNumbersContainer;
    private TextView previewTitle, previewPercent, previewMobile, previewLimit,
            previewMobileLegend, previewWifiLegend, opacityValueText;
    private TextView previewNumbersTitle, previewNumbersMobileLabel, previewNumbersMobileValue,
            previewNumbersWifiLabel, previewNumbersWifiValue;
    private ImageView previewProgressImg;
    private View previewMobileDot, previewWifiDot;
    private View previewNumbersMobileDot, previewNumbersWifiDot, previewNumbersDivider;
    private dev.oneuiproject.oneui.widget.SeekBarPlus opacitySeekBar;

    /** The opacity slider runs on the One UI seek bar: 0..80 on the bar is 20..100 in percent. */
    private static final int OPACITY_MIN = 20;
    private static final int DEFAULT_OPACITY = 80;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        MainActivity.setTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_widget_customization);
        // The window itself goes edge to edge through the design library; the content then
        // pads itself by the insets below, which is the only way to sit behind the bars.
        dev.oneuiproject.oneui.utils.EdgeToEdge.apply(this,
                dev.oneuiproject.oneui.utils.EdgeToEdge.defaultSystemBarsDarkMode(this));
        com.drnoob.datamonitor.Common.applySystemBarInsets(this, findViewById(android.R.id.content));

        int bgColor = getResources().getColor(R.color.background, getTheme());
        com.drnoob.datamonitor.Common.applyOneUiBarBackground(findViewById(R.id.screen_root), bgColor);
        com.drnoob.datamonitor.Common.applyOneUiBackButton(findViewById(R.id.screen_root), this);
        getWindow().setStatusBarColor(bgColor);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            getWindow().setNavigationBarColor(bgColor);
        }


        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        appWidgetId = getIntent().getIntExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,
                android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID);
        widgetStyle = OneUiWidgetHelper.getStyleForWidgetId(this, appWidgetId);
        isNumbersWidget = (widgetStyle == OneUiWidgetHelper.STYLE_NUMBERS_2X1
                || widgetStyle == OneUiWidgetHelper.STYLE_NUMBERS_2X2
                || widgetStyle == OneUiWidgetHelper.STYLE_NUMBERS_4X1
                || widgetStyle == OneUiWidgetHelper.STYLE_NUMBERS_4X2);

        selectedBgColor = prefs.getInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BG_COLOR, appWidgetId),
                prefs.getInt(OneUiWidgetHelper.PREF_WIDGET_BG_COLOR, 0));
        selectedOpacity = prefs.getInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BG_ALPHA, appWidgetId),
                prefs.getInt(OneUiWidgetHelper.PREF_WIDGET_BG_ALPHA, DEFAULT_OPACITY));
        selectedBarColor = prefs.getInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BAR_COLOR, appWidgetId),
                prefs.getInt(OneUiWidgetHelper.PREF_WIDGET_BAR_COLOR,
                        androidx.core.content.ContextCompat.getColor(this, R.color.oneui_blue)));
        selectedWifiColor = prefs.getInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_WIFI_COLOR, appWidgetId),
                prefs.getInt(OneUiWidgetHelper.PREF_WIDGET_WIFI_COLOR,
                        androidx.core.content.ContextCompat.getColor(this, R.color.oneui_wifi_icon)));

        previewCard = findViewById(R.id.preview_widget_card);
        previewBarContainer = findViewById(R.id.preview_bar_container);
        previewNumbersContainer = findViewById(R.id.preview_numbers_container);

        previewTitle = findViewById(R.id.preview_title);
        previewPercent = findViewById(R.id.preview_percent);
        previewMobile = findViewById(R.id.preview_mobile);
        previewLimit = findViewById(R.id.preview_limit);
        previewMobileLegend = findViewById(R.id.preview_mobile_legend);
        previewWifiLegend = findViewById(R.id.preview_wifi_legend);
        previewProgressImg = findViewById(R.id.preview_progress_img);
        previewMobileDot = findViewById(R.id.preview_mobile_dot);
        previewWifiDot = findViewById(R.id.preview_wifi_dot);

        previewNumbersTitle = findViewById(R.id.preview_numbers_title);
        previewNumbersMobileLabel = findViewById(R.id.preview_numbers_mobile_label);
        previewNumbersMobileValue = findViewById(R.id.preview_numbers_mobile_value);
        previewNumbersWifiLabel = findViewById(R.id.preview_numbers_wifi_label);
        previewNumbersWifiValue = findViewById(R.id.preview_numbers_wifi_value);
        previewNumbersMobileDot = findViewById(R.id.preview_numbers_mobile_dot);
        previewNumbersWifiDot = findViewById(R.id.preview_numbers_wifi_dot);
        previewNumbersDivider = findViewById(R.id.preview_numbers_divider);

        previewBarContainer.setVisibility(isNumbersWidget ? View.GONE : View.VISIBLE);
        previewNumbersContainer.setVisibility(isNumbersWidget ? View.VISIBLE : View.GONE);

        TextView barColorLabel = findViewById(R.id.bar_color_label);
        if (barColorLabel != null && isNumbersWidget) {
            barColorLabel.setText(R.string.widget_mobile_dot_color_label);
        }
        if (widgetStyle == OneUiWidgetHelper.STYLE_BAR_2X1) {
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

        opacitySeekBar.setProgress(Math.max(0, selectedOpacity - OPACITY_MIN));
        opacityValueText.setText(selectedOpacity + "%");
        opacitySeekBar.setOnSeekBarChangeListener(
                new androidx.appcompat.widget.SeslSeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(androidx.appcompat.widget.SeslSeekBar seekBar,
                                          int progress, boolean fromUser) {
                selectedOpacity = OPACITY_MIN + progress;
                opacityValueText.setText(selectedOpacity + "%");
                updatePreview();
            }

            @Override
            public void onStartTrackingTouch(androidx.appcompat.widget.SeslSeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(androidx.appcompat.widget.SeslSeekBar seekBar) {
                selectedOpacity = OPACITY_MIN + seekBar.getProgress();
                opacityValueText.setText(selectedOpacity + "%");
                updatePreview();
            }
        });

        rebuildSwatchRows();
        updatePreview();

        TextView resetBtn = findViewById(R.id.btn_reset_widget);
        MaterialButton applyBtn = findViewById(R.id.btn_apply_widget);

        resetBtn.setOnClickListener(v -> {
            selectedBgColor = 0;
            selectedOpacity = DEFAULT_OPACITY;
            selectedBarColor = androidx.core.content.ContextCompat.getColor(this, R.color.oneui_blue);
            selectedWifiColor = androidx.core.content.ContextCompat.getColor(this, R.color.oneui_wifi_icon);
            opacitySeekBar.setProgress(DEFAULT_OPACITY - OPACITY_MIN);
            opacityValueText.setText(DEFAULT_OPACITY + "%");
            rebuildSwatchRows();
            updatePreview();
        });

        // The widget's tap action is a choice, not a pair of shortcuts: the two rows are radio
        // bullets in one card, chosen in place, and the widget reads the saved value when it
        // builds its click intent.
        dev.oneuiproject.oneui.widget.RadioItemViewGroup tapGroup =
                findViewById(R.id.widget_tap_action_group);
        if (tapGroup != null) {
            tapGroup.check(OneUiWidgetHelper.TAP_ACTION_REFRESH
                    .equals(OneUiWidgetHelper.getTapAction(this, appWidgetId))
                    ? R.id.widget_tap_refresh : R.id.widget_tap_open);
            tapGroup.setOnCheckedChangeListener((group, checkedId) -> {
                String action = checkedId == R.id.widget_tap_refresh
                        ? OneUiWidgetHelper.TAP_ACTION_REFRESH : OneUiWidgetHelper.TAP_ACTION_OPEN;
                OneUiWidgetHelper.setTapAction(this, appWidgetId, action);
                if (appWidgetId != android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) {
                    OneUiWidgetHelper.updateWidgetById(this, appWidgetId);
                } else {
                    OneUiWidgetHelper.updateAllOneUiWidgets(this);
                }
            });
        }

        applyBtn.setOnClickListener(v -> {
            prefs.edit()
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BG_COLOR, appWidgetId), selectedBgColor)
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BG_ALPHA, appWidgetId), selectedOpacity)
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_BAR_COLOR, appWidgetId), selectedBarColor)
                    .putInt(OneUiWidgetHelper.keyFor(OneUiWidgetHelper.PREF_WIDGET_WIFI_COLOR, appWidgetId), selectedWifiColor)
                    .apply();
            if (appWidgetId != android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID) {
                OneUiWidgetHelper.updateWidgetById(this, appWidgetId);
                setResult(RESULT_OK, new android.content.Intent()
                        .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId));
            } else {
                OneUiWidgetHelper.updateAllOneUiWidgets(this);
            }
            SemToast.makeText(this, R.string.widget_customization_saved, Toast.LENGTH_SHORT).show();
            finish();
        });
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

    private void populateSwatchRow(LinearLayout container, int[] colors, int selected, boolean isBgRow, OnColorSelected listener) {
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

    private void updatePreview() {
        int resolvedBg = OneUiWidgetHelper.resolveBackgroundColor(this, selectedBgColor, selectedOpacity);
        boolean lightBg = OneUiWidgetHelper.isLightColor(resolvedBg);
        int textPrimary = lightBg ? 0xFF111114 : 0xFFFAFAFC;
        int textSecondary = lightBg ? 0xFF6E6E73 : 0xFF9B9BA0;
        int trackColor = lightBg ? 0x26000000 : 0x2EFFFFFF;
        int strokeColor = lightBg ? 0x18000000 : 0x1FFFFFFF;

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setShape(GradientDrawable.RECTANGLE);
        cardBg.setCornerRadius(dp(26));
        cardBg.setColor(resolvedBg);
        cardBg.setStroke(dp(1), strokeColor);
        previewCard.setBackground(cardBg);

        previewTitle.setTextColor(textSecondary);
        previewPercent.setTextColor(textSecondary);
        previewMobile.setTextColor(textPrimary);
        previewLimit.setTextColor(textSecondary);
        previewMobileLegend.setTextColor(textSecondary);
        previewWifiLegend.setTextColor(textSecondary);

        previewProgressImg.setImageBitmap(
                OneUiWidgetHelper.renderProgressBarBitmap(72, selectedBarColor, trackColor));

        GradientDrawable mDot = new GradientDrawable();
        mDot.setShape(GradientDrawable.OVAL);
        mDot.setColor(selectedBarColor);
        previewMobileDot.setBackground(mDot);

        GradientDrawable wDot = new GradientDrawable();
        wDot.setShape(GradientDrawable.OVAL);
        wDot.setColor(selectedWifiColor);
        previewWifiDot.setBackground(wDot);

        previewNumbersTitle.setTextColor(textSecondary);
        previewNumbersMobileLabel.setTextColor(textSecondary);
        previewNumbersMobileValue.setTextColor(textPrimary);
        previewNumbersWifiLabel.setTextColor(textSecondary);
        previewNumbersWifiValue.setTextColor(textPrimary);
        previewNumbersDivider.setBackgroundColor(lightBg ? 0x14000000 : 0x1FFFFFFF);
        previewNumbersMobileDot.setBackground(mDot.getConstantState().newDrawable().mutate());
        previewNumbersWifiDot.setBackground(wDot.getConstantState().newDrawable().mutate());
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
