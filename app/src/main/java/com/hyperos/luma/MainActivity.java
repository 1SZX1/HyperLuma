package com.hyperos.luma;

import android.animation.LayoutTransition;
import android.app.Activity;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.Locale;

/**
 * Material You dynamic-color settings UI for HyperOS auto-brightness minimum floor
 * and default curve customization.
 */
@SuppressWarnings("deprecation")
public class MainActivity extends Activity {
    private static final int[] SCALE_PERCENTS = new int[]{10, 20, 30, 40, 50, 60, 70, 80, 90};

    private static final String KEY_PENDING_SYNC = "_pending_sync";
    private static final String KEY_PRESET_FACTOR_SAVED = "user_preset_factor_saved";
    private static final String KEY_PRESET_FACTOR_LUX = "user_preset_factor_lux";
    private static final String KEY_PRESET_FACTOR_PTS = "user_preset_factor_pts";
    private static final String KEY_PRESET_DEF_SAVED = "user_preset_def_saved";
    private static final String KEY_PRESET_DEF_NIT0 = "user_preset_def_nit0";
    private static final String KEY_PRESET_DEF_LUX0 = "user_preset_def_lux0";
    private static final String KEY_PRESET_DEF_NIT1 = "user_preset_def_nit1";
    private static final String KEY_PRESET_DEF_LUX1 = "user_preset_def_lux1";
    private static final String KEY_PRESET_DEF_NIT2 = "user_preset_def_nit2";
    private static final String KEY_PRESET_DEF_LUXM = "user_preset_def_luxm";
    private static final long EVENT_COALESCE_MS = 80L;

    private SharedPreferences mPrefs;
    private MonetTheme mTheme;
    private boolean mSuppressTextWatch = false;
    private DeviceProfile mProfile = DeviceProfile.createEmpty();
    private IpcProtocol.RuntimeState mLastState = null;
    private FactorConfig mCachedConfig = FactorConfig.createDefault();
    private FactorConfig mAppliedConfig = null;

    private SensorManager mSensorManager;
    private Sensor mLightSensor;
    private DisplayManager mDisplayManager;
    private volatile float mSensorLux = Float.NaN;
    private float mLastDispatchedSensorLux = Float.NaN;
    private boolean mDisplayListenerRegistered = false;
    private boolean mObserverRegistered = false;

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final Runnable mEventRefreshRunnable = this::refreshLiveStatus;

    private final SensorEventListener mLightListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event != null && event.values != null && event.values.length > 0) {
                float next = Math.max(0f, event.values[0]);
                mSensorLux = next;
                if (Float.isNaN(mLastDispatchedSensorLux) || Math.abs(next - mLastDispatchedSensorLux) >= 0.5f) {
                    mLastDispatchedSensorLux = next;
                    scheduleEventRefresh();
                }
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
        }
    };

    private final DisplayManager.DisplayListener mDisplayListener = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int displayId) {
        }

        @Override
        public void onDisplayRemoved(int displayId) {
        }

        @Override
        public void onDisplayChanged(int displayId) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                scheduleEventRefresh();
            }
        }
    };

    private final ContentObserver mBrightnessObserver = new ContentObserver(mMainHandler) {
        @Override
        public void onChange(boolean selfChange) {
            onChange(selfChange, null);
        }

        @Override
        public void onChange(boolean selfChange, Uri uri) {
            scheduleEventRefresh();
        }
    };

    private TextView mStatusBadge;
    private View mStatusDot;
    private LinearLayout mStatusPill;
    private TextView mLiveLuxNum;
    private TextView mLiveBrightnessNum;
    private TextView mStatusDetail;

    private LinearLayout mNoticeCard;
    private TextView mNoticeTitle;
    private TextView mNoticeBody;
    private LinearLayout mModeCard;
    private LinearLayout mDefCurveCard;
    private LinearLayout mBottomBar;

    private Button[] mFactorPresetBtns;
    private Button[] mDefPresetBtns;

    private LinearLayout mFactorTableBox;
    private LinearLayout mCurveTableBox;
    private TextView mFactorChartHint;
    private TextView mDefCurveChartHint;

    private CurveChartView mFactorChart;
    private CurveChartView mDefCurveChart;

    private float[] mCurrLuxPoints = new float[0];
    private float[] mCurrFactorPoints = new float[0];

    private boolean mHasFactorPreset = false;
    private float[] mPresetLuxPoints = new float[0];
    private float[] mPresetFactorPoints = new float[0];
    private boolean mFactorSlotIsSaveMode = true;

    private boolean mHasDefPreset = false;
    private float mPresetDefNit0 = Float.NaN;
    private float mPresetDefLux0 = Float.NaN;
    private float mPresetDefNit1 = Float.NaN;
    private float mPresetDefLux1 = Float.NaN;
    private float mPresetDefNit2 = Float.NaN;
    private float mPresetDefLuxMax = Float.NaN;
    private boolean mDefSlotIsSaveMode = true;

    private Switch mSwitchDefCurve;
    private LinearLayout mDefCurveBox;
    private TextView mDefNit0Label;
    private TextView mDefMaxLabel;
    private EditText mEditDefNit0;
    private EditText mEditDefLuxSeg0;
    private EditText mEditDefNitSeg0;
    private EditText mEditDefLuxSeg1;
    private EditText mEditDefNitSeg1;
    private EditText mEditDefLuxMax;

    private Button mSaveBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mTheme = MonetTheme.of(this);
        Window w = getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);

        mPrefs = getSharedPreferences(FactorConfig.PREFS_NAME, MODE_PRIVATE);
        mSensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (mSensorManager != null) {
            mLightSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        }
        mDisplayManager = (DisplayManager) getSystemService(DISPLAY_SERVICE);

        buildUi();
        applySystemBarAppearance();
        loadInitialData();
        refreshLiveStatus();
    }

    private void scheduleEventRefresh() {
        mMainHandler.removeCallbacks(mEventRefreshRunnable);
        mMainHandler.postDelayed(mEventRefreshRunnable, EVENT_COALESCE_MS);
    }

    private void applySystemBarAppearance() {
        Window w = getWindow();
        if (w == null || w.peekDecorView() == null) {
            return;
        }
        WindowInsetsController ctrl = w.getInsetsController();
        if (ctrl != null) {
            int lightFlags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ctrl.setSystemBarsAppearance(mTheme.dark ? 0 : lightFlags, lightFlags);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mSensorManager != null && mLightSensor != null) {
            mSensorManager.registerListener(mLightListener, mLightSensor, SensorManager.SENSOR_DELAY_UI, mMainHandler);
        }
        if (mDisplayManager != null && !mDisplayListenerRegistered) {
            mDisplayManager.registerDisplayListener(mDisplayListener, mMainHandler);
            mDisplayListenerRegistered = true;
        }
        if (!mObserverRegistered) {
            ContentResolver cr = getContentResolver();
            cr.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE), false, mBrightnessObserver);
            cr.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, mBrightnessObserver);
            cr.registerContentObserver(
                    Settings.System.getUriFor("screen_auto_brightness_adj"), false, mBrightnessObserver);
            mObserverRegistered = true;
        }
        refreshLiveStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mMainHandler.removeCallbacks(mEventRefreshRunnable);
        if (mSensorManager != null) {
            mSensorManager.unregisterListener(mLightListener);
        }
        if (mDisplayManager != null && mDisplayListenerRegistered) {
            mDisplayManager.unregisterDisplayListener(mDisplayListener);
            mDisplayListenerRegistered = false;
        }
        if (mObserverRegistered) {
            getContentResolver().unregisterContentObserver(mBrightnessObserver);
            mObserverRegistered = false;
        }
    }

    private void buildUi() {
        FrameLayout rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(mTheme.surface);

        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(10), dp(16), dp(18));
        content.setLayoutTransition(new LayoutTransition());
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 1. Expressive Top Header: Large Title + Status Pill
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(dp(4), dp(4), dp(4), dp(14));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText("HyperLuma");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(mTheme.onSurface);
        titleCol.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("HyperOS 自动亮度与下限调校");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setTextColor(mTheme.onSurfaceVariant);
        subtitle.setPadding(0, dp(2), 0, 0);
        titleCol.addView(subtitle);
        headerRow.addView(titleCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mStatusPill = new LinearLayout(this);
        mStatusPill.setOrientation(LinearLayout.HORIZONTAL);
        mStatusPill.setGravity(Gravity.CENTER_VERTICAL);
        mStatusPill.setPadding(dp(12), dp(7), dp(12), dp(7));
        mStatusPill.setBackground(mTheme.rippleSurface(mTheme.secondaryContainer, dp(20)));
        mStatusPill.setClickable(true);
        mStatusPill.setFocusable(true);
        mStatusPill.setOnClickListener(v -> {
            refreshLiveStatus();
            Toast.makeText(this, "已刷新实时状态", Toast.LENGTH_SHORT).show();
        });

        mStatusDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotLp.rightMargin = dp(6);
        mStatusPill.addView(mStatusDot, dotLp);

        mStatusBadge = new TextView(this);
        mStatusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        mStatusBadge.setTypeface(Typeface.DEFAULT_BOLD);
        mStatusBadge.setSingleLine(true);
        mStatusPill.addView(mStatusBadge);

        headerRow.addView(mStatusPill);
        content.addView(headerRow);

        // 2. Bento Live Telemetry Dashboard Card (tap anywhere to refresh immediately)
        LinearLayout dashCard = createCard();
        dashCard.setBackground(mTheme.rippleStrokeSurface(
                mTheme.surfaceContainerLow,
                MonetTheme.withAlpha(mTheme.outlineVariant, 0x60),
                dp(1),
                dp(22)));
        dashCard.setClickable(true);
        dashCard.setFocusable(true);
        dashCard.setOnClickListener(v -> refreshLiveStatus());

        LinearLayout metricsRow = new LinearLayout(this);
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        mLiveLuxNum = createBentoTile(
                metricsRow,
                "实时环境光",
                mTheme.primaryContainer,
                mTheme.onPrimaryContainer,
                true);
        mLiveBrightnessNum = createBentoTile(
                metricsRow,
                "当前屏幕亮度",
                mTheme.secondaryContainer,
                mTheme.onSecondaryContainer,
                false);
        dashCard.addView(metricsRow);

        mStatusDetail = new TextView(this);
        mStatusDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        mStatusDetail.setTextColor(mTheme.onSurfaceVariant);
        mStatusDetail.setPadding(dp(2), dp(10), dp(2), 0);
        dashCard.addView(mStatusDetail);
        content.addView(dashCard);

        // 2.5 Unactivated / Unsupported Honest Guidance Card
        mNoticeCard = createCard();
        mNoticeCard.setBackground(mTheme.roundedStrokeSurface(
                mTheme.errorContainer,
                MonetTheme.withAlpha(mTheme.onErrorContainer, 0x33),
                dp(1),
                dp(22)));
        mNoticeTitle = createSectionTitle("");
        mNoticeTitle.setTextColor(mTheme.onErrorContainer);
        mNoticeCard.addView(mNoticeTitle);
        mNoticeBody = createLabel("");
        mNoticeBody.setTextColor(MonetTheme.withAlpha(mTheme.onErrorContainer, 0xDD));
        mNoticeCard.addView(mNoticeBody);
        mNoticeCard.setVisibility(View.GONE);
        content.addView(mNoticeCard);

        // 3. Card 1: Lower Limit Curve (firstFactor)
        mModeCard = createCard();
        mModeCard.setLayoutTransition(new LayoutTransition());
        mModeCard.addView(createSectionTitle("最低亮度下限曲线"));
        mModeCard.addView(createLabel("点选预设快速填入，或直接上下拖动坐标圆点微调"));

        LinearLayout factorPresets = new LinearLayout(this);
        factorPresets.setOrientation(LinearLayout.HORIZONTAL);
        factorPresets.setPadding(0, dp(6), 0, dp(4));
        mFactorPresetBtns = new Button[4];
        mFactorPresetBtns[0] = createSegmentedPill("直达最暗", v -> {
            if (mProfile.hasFirstFactor) {
                applyFactorPreset(mProfile.factorLux, mProfile.unlockAllFactorPoints());
            }
        });
        mFactorPresetBtns[1] = createSegmentedPill("存为预设", v -> onFactorUserPresetClick());
        mFactorPresetBtns[1].setOnLongClickListener(v -> {
            showFactorUserPresetMenu(v);
            return true;
        });
        mFactorPresetBtns[2] = createSegmentedPill("按比例 ▾", this::showScalePercentMenu);
        mFactorPresetBtns[3] = createSegmentedPill("原厂默认", v -> {
            if (mProfile.hasFirstFactor) {
                applyFactorPreset(mProfile.factorLux, mProfile.factorValues);
            }
        });
        for (int i = 0; i < mFactorPresetBtns.length; i++) {
            factorPresets.addView(mFactorPresetBtns[i], presetBtnLp(i < mFactorPresetBtns.length - 1));
        }
        mModeCard.addView(factorPresets);

        mFactorChart = new CurveChartView(this, mTheme.dark);
        mFactorChart.applyTheme(mTheme);
        mFactorChart.configureAxes(1.0f, 80.0f, new float[]{1f, 2f, 6f, 12f, 30f, 80f}, false);
        mFactorChart.setTooltipFormatter((idx, lux, value) -> {
            double orig = mProfile.getOriginalFirstFactor(lux);
            String origStr = Double.isNaN(orig) ? "--" : Long.toString(Math.round(orig));
            String nitStr = mProfile.hasHardwareMinNit()
                    ? Math.round(mProfile.minNit * value) + " nit"
                    : "--";
            return String.format(
                    Locale.CHINA,
                    "%d lux｜原厂 %s → 当前 %d｜最低 %s",
                    Math.round(lux),
                    origStr,
                    Math.round(value),
                    nitStr);
        });
        mFactorChart.setOnPointChangedListener(this::onFactorChartDragged);
        LinearLayout.LayoutParams chartLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chartLp.topMargin = dp(8);
        mModeCard.addView(mFactorChart, chartLp);

        mFactorChartHint = createLabel("");
        mFactorChartHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        mModeCard.addView(mFactorChartHint);

        mFactorTableBox = new LinearLayout(this);
        mFactorTableBox.setOrientation(LinearLayout.VERTICAL);
        mFactorTableBox.setPadding(0, dp(6), 0, 0);
        mModeCard.addView(mFactorTableBox);

        content.addView(mModeCard);

        // 4. Card 2: Custom Default Brightness Curve
        mDefCurveCard = createCard();
        mDefCurveCard.setLayoutTransition(new LayoutTransition());

        LinearLayout defHeader = new LinearLayout(this);
        defHeader.setOrientation(LinearLayout.HORIZONTAL);
        defHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView defTitle = createSectionTitle("自定义默认自动亮度曲线");
        defTitle.setPadding(0, 0, 0, 0);
        defHeader.addView(defTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mSwitchDefCurve = new Switch(this);
        tintSwitch(mSwitchDefCurve);
        defHeader.addView(mSwitchDefCurve);
        mDefCurveCard.addView(defHeader);

        TextView defSub = createLabel("替代原厂 4 端点默认逻辑亮度曲线，支持拖动端点 0 / 1 / 2");
        mDefCurveCard.addView(defSub);

        mDefCurveChart = new CurveChartView(this, mTheme.dark);
        mDefCurveChart.applyTheme(mTheme);
        mDefCurveChart.setTooltipFormatter((idx, lux, value) -> {
            double actual = mProfile.estimateActualNit(mCachedConfig, lux, value);
            double pct = mProfile.logicalNitToSliderPercent(value);
            String actualStr = Double.isNaN(actual) ? "--" : (Math.round(actual) + " nit");
            String pctStr = Double.isNaN(pct) ? "--" : (Math.round(pct) + "%");
            return String.format(
                    Locale.CHINA,
                    "%d lux｜逻辑 %d｜实际约 %s｜滑块 %s",
                    Math.round(lux),
                    Math.round(value),
                    actualStr,
                    pctStr);
        });
        mDefCurveChart.setOnPointChangedListener(this::onDefCurveChartDragged);
        LinearLayout.LayoutParams defChartLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        defChartLp.topMargin = dp(8);
        mDefCurveCard.addView(mDefCurveChart, defChartLp);

        mDefCurveChartHint = createLabel("");
        mDefCurveChartHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        mDefCurveCard.addView(mDefCurveChartHint);

        mDefCurveBox = new LinearLayout(this);
        mDefCurveBox.setOrientation(LinearLayout.VERTICAL);

        LinearLayout defPresets = new LinearLayout(this);
        defPresets.setOrientation(LinearLayout.HORIZONTAL);
        defPresets.setPadding(0, dp(8), 0, dp(4));
        mDefPresetBtns = new Button[2];
        mDefPresetBtns[0] = createSegmentedPill("存为预设", v -> onDefUserPresetClick());
        mDefPresetBtns[0].setOnLongClickListener(v -> {
            showDefUserPresetMenu(v);
            return true;
        });
        mDefPresetBtns[1] = createSegmentedPill("原厂默认", v -> {
            if (mProfile.hasDefaultCurve) {
                applyDefCurvePreset(
                        mProfile.origDefNit0, mProfile.origDefLux0,
                        mProfile.origDefNit1, mProfile.origDefLux1,
                        mProfile.origDefNit2, mProfile.origDefLuxMax);
            }
        });
        for (int i = 0; i < mDefPresetBtns.length; i++) {
            defPresets.addView(mDefPresetBtns[i], presetBtnLp(i < mDefPresetBtns.length - 1));
        }
        mDefCurveBox.addView(defPresets);

        mEditDefNit0 = createIntegerInput("");
        mEditDefLuxSeg0 = createIntegerInput("");
        mEditDefNitSeg0 = createIntegerInput("");
        mEditDefLuxSeg1 = createIntegerInput("");
        mEditDefNitSeg1 = createIntegerInput("");
        mEditDefLuxMax = createIntegerInput("");

        mDefNit0Label = createLabel("端点 0（0 lux 固定）逻辑亮度");
        mDefCurveBox.addView(mDefNit0Label);
        mDefCurveBox.addView(mEditDefNit0);

        mDefCurveBox.addView(createPairRow("端点 1 光照 (lux)", mEditDefLuxSeg0, "逻辑亮度 (nit)", mEditDefNitSeg0));
        mDefCurveBox.addView(createPairRow("端点 2 光照 (lux)", mEditDefLuxSeg1, "逻辑亮度 (nit)", mEditDefNitSeg1));

        mDefMaxLabel = createLabel("端点 3（满载逻辑亮度）光照 (lux)");
        mDefCurveBox.addView(mDefMaxLabel);
        mDefCurveBox.addView(mEditDefLuxMax);

        mDefCurveBox.addView(createLabel("默认曲线各光照效果预览"));
        mCurveTableBox = new LinearLayout(this);
        mCurveTableBox.setOrientation(LinearLayout.VERTICAL);
        mCurveTableBox.setPadding(0, dp(4), 0, 0);
        mDefCurveBox.addView(mCurveTableBox);

        mDefCurveCard.addView(mDefCurveBox);
        content.addView(mDefCurveCard);

        rootFrame.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 5. Floating Bottom Pill Action Bar with translucent surface fade
        mBottomBar = new LinearLayout(this);
        mBottomBar.setOrientation(LinearLayout.VERTICAL);
        mBottomBar.setPadding(dp(20), dp(18), dp(20), dp(16));
        GradientDrawable scrim = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{
                        MonetTheme.withAlpha(mTheme.surface, 0x00),
                        MonetTheme.withAlpha(mTheme.surface, 0xEE),
                        mTheme.surface
                });
        mBottomBar.setBackground(scrim);

        mSaveBtn = new Button(this);
        mSaveBtn.setText("保存并立即应用");
        mSaveBtn.setAllCaps(false);
        mSaveBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        mSaveBtn.setTypeface(Typeface.DEFAULT_BOLD);
        mSaveBtn.setTextColor(mTheme.onPrimary);
        mSaveBtn.setStateListAnimator(null);
        mSaveBtn.setElevation(dp(4));
        mSaveBtn.setBackground(mTheme.rippleSurface(mTheme.primary, dp(28)));
        mSaveBtn.setOnClickListener(v -> saveAndApply());
        mBottomBar.addView(mSaveBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        rootFrame.addView(mBottomBar, barLp);

        // Edge-to-Edge WindowInsets handling
        rootFrame.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
            scroll.setPadding(0, sys.top + dp(10), 0, sys.bottom + dp(88));
            mBottomBar.setPadding(dp(20), dp(18), dp(20), sys.bottom + dp(14));
            return insets;
        });

        mSwitchDefCurve.setOnCheckedChangeListener((b, checked) -> {
            mDefCurveBox.setVisibility(checked ? View.VISIBLE : View.GONE);
            updateAllViews();
        });

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (!mSuppressTextWatch) {
                    updateAllViews();
                }
            }
        };
        mEditDefNit0.addTextChangedListener(watcher);
        mEditDefLuxSeg0.addTextChangedListener(watcher);
        mEditDefNitSeg0.addTextChangedListener(watcher);
        mEditDefLuxSeg1.addTextChangedListener(watcher);
        mEditDefNitSeg1.addTextChangedListener(watcher);
        mEditDefLuxMax.addTextChangedListener(watcher);

        setContentView(rootFrame);
    }

    private void tintSwitch(Switch sw) {
        ColorStateList thumbTint = new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{mTheme.primary, mTheme.outline});
        ColorStateList trackTint = new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{MonetTheme.withAlpha(mTheme.primary, 0x66), mTheme.surfaceContainerHighest});
        sw.setThumbTintList(thumbTint);
        sw.setTrackTintList(trackTint);
    }

    private void onFactorChartDragged(int index, float newValue) {
        if (mCurrFactorPoints != null && index >= 0 && index < mCurrFactorPoints.length) {
            mCurrFactorPoints[index] = Math.max(1f, Math.round(newValue));
            updatePreviewsOnly();
        }
    }

    private void showScalePercentMenu(View anchor) {
        if (!mProfile.hasFirstFactor || mProfile.factorLux.length == 0) {
            Toast.makeText(this, "未读取到原厂最低亮度系数表", Toast.LENGTH_SHORT).show();
            return;
        }
        String subtitle = mProfile.hasHardwareMinNit()
                ? String.format(Locale.CHINA, "点击任意档位一键等比缩放原厂 %d 段下限系数（最低保留 %d nit 硬件底限）",
                        mProfile.factorLux.length, Math.round(mProfile.minNit))
                : String.format(Locale.CHINA, "点击任意档位一键等比缩放原厂 %d 段下限系数",
                        mProfile.factorLux.length);
        final SheetHolder holder = createBottomSheet("按原厂比例缩放", subtitle);
        final Dialog sheet = holder.dialog;
        LinearLayout body = holder.body;

        int currentMatched = findMatchedScalePercent(mCachedConfig);
        float maxLux = mProfile.factorLux[mProfile.factorLux.length - 1];
        String maxLuxLabel = maxLux >= 10000f
                ? String.format(Locale.US, "%dk lux", Math.round(maxLux / 1000f))
                : String.format(Locale.US, "%d lux", Math.round(maxLux));
        boolean hasMinNit = mProfile.hasHardwareMinNit();

        for (int row = 0; row < 3; row++) {
            LinearLayout gridRow = new LinearLayout(this);
            gridRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = row < 2 ? dp(10) : 0;
            for (int col = 0; col < 3; col++) {
                final int p = SCALE_PERCENTS[row * 3 + col];
                final float[] scaled = mProfile.scaledFactorPoints(p);
                boolean selected = (p == currentMatched);

                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER_HORIZONTAL);
                tile.setPadding(dp(8), dp(12), dp(8), dp(12));
                tile.setClickable(true);
                tile.setFocusable(true);
                tile.setBackground(selected
                        ? mTheme.rippleSurface(mTheme.primaryContainer, dp(16))
                        : mTheme.rippleSurface(mTheme.surfaceContainerHigh, dp(16)));

                TextView pctTv = new TextView(this);
                pctTv.setText(p + "%");
                pctTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
                pctTv.setTypeface(Typeface.DEFAULT_BOLD);
                pctTv.setTextColor(selected ? mTheme.onPrimaryContainer : mTheme.onSurface);
                tile.addView(pctTv);

                TextView nitTv = new TextView(this);
                if (hasMinNit) {
                    int maxNit = Math.round(mProfile.minNit * scaled[scaled.length - 1]);
                    nitTv.setText(String.format(Locale.CHINA, "%s %dnit", maxLuxLabel, maxNit));
                } else {
                    int maxF = Math.round(scaled[scaled.length - 1]);
                    nitTv.setText(String.format(Locale.CHINA, "%s ×%d", maxLuxLabel, maxF));
                }
                nitTv.setSingleLine(true);
                nitTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                nitTv.setTextColor(selected
                        ? MonetTheme.withAlpha(mTheme.onPrimaryContainer, 0xCC)
                        : mTheme.onSurfaceVariant);
                nitTv.setPadding(0, dp(2), 0, 0);
                tile.addView(nitTv);

                tile.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    sheet.dismiss();
                    applyFactorPreset(mProfile.factorLux, scaled);
                });

                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col < 2) {
                    cLp.rightMargin = dp(10);
                }
                gridRow.addView(tile, cLp);
            }
            body.addView(gridRow, rLp);
        }
        sheet.show();
    }

    private int findMatchedScalePercent(FactorConfig cfg) {
        if (cfg == null || !intArrayEquals(cfg.luxPoints, mProfile.factorLux)) {
            return -1;
        }
        for (int p : SCALE_PERCENTS) {
            if (intArrayEquals(cfg.factorPoints, mProfile.scaledFactorPoints(p))) {
                return p;
            }
        }
        return -1;
    }

    private void onDefCurveChartDragged(int index, float newValue) {
        mSuppressTextWatch = true;
        if (index == 0) {
            mEditDefNit0.setText(formatInt(newValue));
        } else if (index == 1) {
            mEditDefNitSeg0.setText(formatInt(newValue));
        } else if (index == 2) {
            mEditDefNitSeg1.setText(formatInt(newValue));
        }
        mSuppressTextWatch = false;
        updatePreviewsOnly();
    }

    private void applyFactorPreset(float[] luxPts, float[] factorPts) {
        mCurrLuxPoints = luxPts.clone();
        mCurrFactorPoints = factorPts.clone();
        updateAllViews();
    }

    private void applyDefCurvePreset(float n0, float lx0, float n1, float lx1, float n2, float lxm) {
        mSuppressTextWatch = true;
        mEditDefNit0.setText(formatInt(n0));
        mEditDefLuxSeg0.setText(formatInt(lx0));
        mEditDefNitSeg0.setText(formatInt(n1));
        mEditDefLuxSeg1.setText(formatInt(lx1));
        mEditDefNitSeg1.setText(formatInt(n2));
        mEditDefLuxMax.setText(formatInt(lxm));
        mSuppressTextWatch = false;
        updateAllViews();
    }

    private void loadUserPresetsFromPrefs() {
        mHasFactorPreset = mPrefs.getBoolean(KEY_PRESET_FACTOR_SAVED, false);
        if (mHasFactorPreset) {
            try {
                float[] lx = FactorConfig.parseFloatListStrict(mPrefs.getString(KEY_PRESET_FACTOR_LUX, ""));
                float[] pts = FactorConfig.parseFloatListStrict(mPrefs.getString(KEY_PRESET_FACTOR_PTS, ""));
                if (lx.length >= 2 && lx.length == pts.length) {
                    mPresetLuxPoints = lx;
                    mPresetFactorPoints = pts;
                } else {
                    mHasFactorPreset = false;
                }
            } catch (IllegalArgumentException ignored) {
                mHasFactorPreset = false;
            }
        }
        mHasDefPreset = mPrefs.getBoolean(KEY_PRESET_DEF_SAVED, false);
        if (mHasDefPreset) {
            mPresetDefNit0 = mPrefs.getFloat(KEY_PRESET_DEF_NIT0, Float.NaN);
            mPresetDefLux0 = mPrefs.getFloat(KEY_PRESET_DEF_LUX0, Float.NaN);
            mPresetDefNit1 = mPrefs.getFloat(KEY_PRESET_DEF_NIT1, Float.NaN);
            mPresetDefLux1 = mPrefs.getFloat(KEY_PRESET_DEF_LUX1, Float.NaN);
            mPresetDefNit2 = mPrefs.getFloat(KEY_PRESET_DEF_NIT2, Float.NaN);
            mPresetDefLuxMax = mPrefs.getFloat(KEY_PRESET_DEF_LUXM, Float.NaN);
            if (!FactorConfig.isFinitePositive(mPresetDefLux0)
                    || !FactorConfig.isFinitePositive(mPresetDefLux1)
                    || !FactorConfig.isFinitePositive(mPresetDefLuxMax)
                    || !(mPresetDefLux0 < mPresetDefLux1 && mPresetDefLux1 < mPresetDefLuxMax)
                    || !FactorConfig.isFinitePositive(mPresetDefNit0)
                    || !FactorConfig.isFinitePositive(mPresetDefNit1)
                    || !FactorConfig.isFinitePositive(mPresetDefNit2)
                    || !(mPresetDefNit0 <= mPresetDefNit1 && mPresetDefNit1 <= mPresetDefNit2)) {
                mHasDefPreset = false;
            }
        }
    }

    private void onFactorUserPresetClick() {
        if (mFactorSlotIsSaveMode) {
            saveCurrentAsFactorPreset();
        } else if (mHasFactorPreset) {
            applyFactorPreset(mPresetLuxPoints, mPresetFactorPoints);
        }
    }

    private void saveCurrentAsFactorPreset() {
        FactorConfig cfg = buildConfigFromInputs(false);
        if (!cfg.hasValidCurve()) {
            Toast.makeText(this, "当前下限曲线尚未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        mPresetLuxPoints = cfg.luxPoints.clone();
        mPresetFactorPoints = cfg.factorPoints.clone();
        mHasFactorPreset = true;
        mPrefs.edit()
                .putBoolean(KEY_PRESET_FACTOR_SAVED, true)
                .putString(KEY_PRESET_FACTOR_LUX, formatIntList(mPresetLuxPoints))
                .putString(KEY_PRESET_FACTOR_PTS, formatIntList(mPresetFactorPoints))
                .apply();
        updatePresetHighlights(mCachedConfig);
        Toast.makeText(this, "已将当前下限曲线存为「我的预设」", Toast.LENGTH_SHORT).show();
    }

    private void showFactorUserPresetMenu(View anchor) {
        if (!mHasFactorPreset) {
            anchor.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            saveCurrentAsFactorPreset();
            return;
        }
        showUserPresetActionSheet(
                "下限曲线「我的预设」",
                "选择应用已保存的下限曲线，或使用当前配置覆盖/清除",
                () -> applyFactorPreset(mPresetLuxPoints, mPresetFactorPoints),
                this::saveCurrentAsFactorPreset,
                () -> {
                    mHasFactorPreset = false;
                    mPrefs.edit().putBoolean(KEY_PRESET_FACTOR_SAVED, false).apply();
                    updatePresetHighlights(mCachedConfig);
                    Toast.makeText(this, "已清除下限预设", Toast.LENGTH_SHORT).show();
                });
    }

    private void onDefUserPresetClick() {
        if (mDefSlotIsSaveMode) {
            saveCurrentAsDefPreset();
        } else if (mHasDefPreset) {
            applyDefCurvePreset(
                    mPresetDefNit0, mPresetDefLux0, mPresetDefNit1,
                    mPresetDefLux1, mPresetDefNit2, mPresetDefLuxMax);
        }
    }

    private void saveCurrentAsDefPreset() {
        FactorConfig cfg;
        try {
            cfg = buildConfigFromInputs(true);
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, "当前默认曲线参数有误：" + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        mPresetDefNit0 = Math.round(cfg.defNit0);
        mPresetDefLux0 = Math.round(cfg.defLuxSeg0);
        mPresetDefNit1 = Math.round(cfg.defNitSeg0);
        mPresetDefLux1 = Math.round(cfg.defLuxSeg1);
        mPresetDefNit2 = Math.round(cfg.defNitSeg1);
        mPresetDefLuxMax = Math.round(cfg.defLuxMax);
        mHasDefPreset = true;
        mPrefs.edit()
                .putBoolean(KEY_PRESET_DEF_SAVED, true)
                .putFloat(KEY_PRESET_DEF_NIT0, mPresetDefNit0)
                .putFloat(KEY_PRESET_DEF_LUX0, mPresetDefLux0)
                .putFloat(KEY_PRESET_DEF_NIT1, mPresetDefNit1)
                .putFloat(KEY_PRESET_DEF_LUX1, mPresetDefLux1)
                .putFloat(KEY_PRESET_DEF_NIT2, mPresetDefNit2)
                .putFloat(KEY_PRESET_DEF_LUXM, mPresetDefLuxMax)
                .apply();
        updatePresetHighlights(mCachedConfig);
        Toast.makeText(this, "已将当前默认曲线存为「我的预设」", Toast.LENGTH_SHORT).show();
    }

    private void showDefUserPresetMenu(View anchor) {
        if (!mHasDefPreset) {
            anchor.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            saveCurrentAsDefPreset();
            return;
        }
        showUserPresetActionSheet(
                "默认曲线「我的预设」",
                "选择应用已保存的默认亮度曲线，或使用当前配置覆盖/清除",
                () -> applyDefCurvePreset(
                        mPresetDefNit0, mPresetDefLux0, mPresetDefNit1,
                        mPresetDefLux1, mPresetDefNit2, mPresetDefLuxMax),
                this::saveCurrentAsDefPreset,
                () -> {
                    mHasDefPreset = false;
                    mPrefs.edit().putBoolean(KEY_PRESET_DEF_SAVED, false).apply();
                    updatePresetHighlights(mCachedConfig);
                    Toast.makeText(this, "已清除默认曲线预设", Toast.LENGTH_SHORT).show();
                });
    }

    private void showUserPresetActionSheet(
            String title, String subtitle, Runnable onApply, Runnable onOverwrite, Runnable onClear) {
        final SheetHolder holder = createBottomSheet(title, subtitle);
        final Dialog sheet = holder.dialog;
        LinearLayout body = holder.body;
        addSheetActionItem(body, "应用已保存的「我的预设」", false, true, () -> {
            sheet.dismiss();
            onApply.run();
        });
        addSheetActionItem(body, "用当前曲线覆盖「我的预设」", false, true, () -> {
            sheet.dismiss();
            onOverwrite.run();
        });
        addSheetActionItem(body, "清除「我的预设」", true, false, () -> {
            sheet.dismiss();
            onClear.run();
        });
        sheet.show();
    }

    private void addSheetActionItem(
            LinearLayout body, String text, boolean destructive, boolean bottomGap, Runnable action) {
        TextView item = new TextView(this);
        item.setText(text);
        item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        item.setTypeface(Typeface.DEFAULT_BOLD);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(18), dp(15), dp(18), dp(15));
        item.setClickable(true);
        item.setFocusable(true);
        int bg = destructive ? mTheme.errorContainer : mTheme.surfaceContainerHigh;
        int fg = destructive ? mTheme.onErrorContainer : mTheme.onSurface;
        item.setTextColor(fg);
        item.setBackground(mTheme.rippleSurface(bg, dp(16)));
        item.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            action.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (bottomGap) {
            lp.bottomMargin = dp(10);
        }
        body.addView(item, lp);
    }

    private static final class SheetHolder {
        final Dialog dialog;
        final LinearLayout body;

        SheetHolder(Dialog dialog, LinearLayout body) {
            this.dialog = dialog;
            this.body = body;
        }
    }

    private SheetHolder createBottomSheet(String title, String subtitle) {
        Dialog dialog = new Dialog(this, R.style.BottomSheetDialogTheme);
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(22), dp(20), dp(20));

        GradientDrawable topRound = new GradientDrawable();
        topRound.setColor(mTheme.surfaceContainerLow);
        float r = dp(28);
        topRound.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
        sheet.setBackground(topRound);

        TextView titleTv = new TextView(this);
        titleTv.setText(title);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(mTheme.onSurface);
        sheet.addView(titleTv);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(this);
            subTv.setText(subtitle);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setTextColor(mTheme.onSurfaceVariant);
            subTv.setPadding(0, dp(4), 0, dp(16));
            sheet.addView(subTv);
        }

        sheet.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.navigationBars());
            v.setPadding(dp(20), dp(22), dp(20), sys.bottom + dp(20));
            return insets;
        });

        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDecorFitsSystemWindows(false);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            WindowInsetsController ctrl = w.getInsetsController();
            if (ctrl != null) {
                int lightNav = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctrl.setSystemBarsAppearance(mTheme.dark ? 0 : lightNav, lightNav);
            }
        }
        dialog.setCanceledOnTouchOutside(true);
        return new SheetHolder(dialog, sheet);
    }

    private LinearLayout createPairRow(String leftLabel, EditText leftEdit, String rightLabel, EditText rightEdit) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, 0);

        LinearLayout col1 = new LinearLayout(this);
        col1.setOrientation(LinearLayout.VERTICAL);
        col1.addView(createLabel(leftLabel));
        col1.addView(leftEdit);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(8);
        row.addView(col1, lp1);

        LinearLayout col2 = new LinearLayout(this);
        col2.setOrientation(LinearLayout.VERTICAL);
        col2.addView(createLabel(rightLabel));
        col2.addView(rightEdit);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(col2, lp2);

        return row;
    }

    private void loadInitialData() {
        loadUserPresetsFromPrefs();
        IpcProtocol.RuntimeState state = IpcProtocol.getRuntimeState();
        mLastState = state;
        if (state != null && state.deviceProfile != null) {
            mProfile = state.deviceProfile;
        }
        applyProfileToLabels();

        boolean syncedProto = state != null
                && state.protocolVersion >= IpcProtocol.PROTOCOL_VERSION
                && mProfile.hookActive;

        FactorConfig cfg;
        if (syncedProto && state.config != null) {
            if (mPrefs.getBoolean(KEY_PENDING_SYNC, false)) {
                cfg = FactorConfig.readFromPreferences(mPrefs);
                if (IpcProtocol.pushConfig(cfg)) {
                    mPrefs.edit().putBoolean(KEY_PENDING_SYNC, false).apply();
                }
            } else {
                cfg = state.config;
                cfg.writeToPreferences(mPrefs);
            }
        } else {
            cfg = FactorConfig.readFromPreferences(mPrefs);
        }

        populateEditorFromConfig(cfg);
        mAppliedConfig = buildConfigFromInputs(false);
        mDefCurveBox.setVisibility(cfg.customDefaultCurveEnabled ? View.VISIBLE : View.GONE);
        syncCapabilityViews();
        updateAllViews(false);
    }

    private void populateEditorFromConfig(FactorConfig cfg) {
        float[] initLux = cfg.hasValidCurve()
                ? cfg.luxPoints
                : (mProfile.hasFirstFactor ? mProfile.factorLux : new float[0]);
        float[] initFactors;
        if (initLux.length == 0) {
            initFactors = new float[0];
        } else if (cfg.mode == FactorConfig.MODE_CUSTOM_CURVE && cfg.hasValidCurve()) {
            initFactors = cfg.factorPoints;
        } else {
            initFactors = new float[initLux.length];
            for (int i = 0; i < initLux.length; i++) {
                double orig = mProfile.getOriginalFirstFactor(initLux[i]);
                initFactors[i] = Math.round(cfg.evaluate(initLux[i], orig));
            }
        }
        mCurrLuxPoints = initLux.clone();
        mCurrFactorPoints = initFactors.clone();

        float dNit0 = FactorConfig.isFinitePositive(cfg.defNit0) ? cfg.defNit0 : mProfile.origDefNit0;
        float dLux0 = FactorConfig.isFinitePositive(cfg.defLuxSeg0) ? cfg.defLuxSeg0 : mProfile.origDefLux0;
        float dNit1 = FactorConfig.isFinitePositive(cfg.defNitSeg0) ? cfg.defNitSeg0 : mProfile.origDefNit1;
        float dLux1 = FactorConfig.isFinitePositive(cfg.defLuxSeg1) ? cfg.defLuxSeg1 : mProfile.origDefLux1;
        float dNit2 = FactorConfig.isFinitePositive(cfg.defNitSeg1) ? cfg.defNitSeg1 : mProfile.origDefNit2;
        float dLuxM = FactorConfig.isFinitePositive(cfg.defLuxMax) ? cfg.defLuxMax : mProfile.origDefLuxMax;

        mSuppressTextWatch = true;
        mSwitchDefCurve.setChecked(cfg.customDefaultCurveEnabled);
        mEditDefNit0.setText(Float.isNaN(dNit0) ? "" : formatInt(dNit0));
        mEditDefLuxSeg0.setText(Float.isNaN(dLux0) ? "" : formatInt(dLux0));
        mEditDefNitSeg0.setText(Float.isNaN(dNit1) ? "" : formatInt(dNit1));
        mEditDefLuxSeg1.setText(Float.isNaN(dLux1) ? "" : formatInt(dLux1));
        mEditDefNitSeg1.setText(Float.isNaN(dNit2) ? "" : formatInt(dNit2));
        mEditDefLuxMax.setText(Float.isNaN(dLuxM) ? "" : formatInt(dLuxM));
        mSuppressTextWatch = false;
    }

    private void syncCapabilityViews() {
        IpcProtocol.RuntimeState state = mLastState;
        if (state == null) {
            mNoticeCard.setVisibility(View.VISIBLE);
            mNoticeTitle.setText("模块未激活或尚未生效");
            mNoticeBody.setText("请在 LSPosed 管理器中启用 HyperLuma（作用域：系统框架 android）并重启手机；本页不展示写死的机型兜底参数。");
            mModeCard.setVisibility(View.GONE);
            mDefCurveCard.setVisibility(View.GONE);
            mBottomBar.setVisibility(View.GONE);
            return;
        }
        if (state.protocolVersion < IpcProtocol.PROTOCOL_VERSION || !mProfile.hookActive) {
            mNoticeCard.setVisibility(View.VISIBLE);
            mNoticeTitle.setText("模块已更新，需重启完成同步");
            mNoticeBody.setText(String.format(
                    Locale.CHINA,
                    "系统框架中运行的仍是旧版本模块（IPC v%d），请重启手机以加载新版 Hook 并读取本机真实亮度配置。",
                    state.protocolVersion));
            mModeCard.setVisibility(View.GONE);
            mDefCurveCard.setVisibility(View.GONE);
            mBottomBar.setVisibility(View.GONE);
            return;
        }

        boolean canMode = mProfile.hasFirstFactor;
        boolean canDef = mProfile.hasDefaultCurve && mProfile.hasLogicalRange();
        mModeCard.setVisibility(canMode ? View.VISIBLE : View.GONE);
        mDefCurveCard.setVisibility(canDef ? View.VISIBLE : View.GONE);
        mBottomBar.setVisibility((canMode || canDef) ? View.VISIBLE : View.GONE);

        if (!canMode && !canDef) {
            mNoticeCard.setVisibility(View.VISIBLE);
            mNoticeTitle.setText("当前系统暂不支持调校");
            mNoticeBody.setText("未在系统亮度控制器中读取到 HyperOS 第一档最低亮度系数表及默认亮度曲线；为避免误导，不伪造默认曲线或亮度假数据。");
        } else if (!canMode) {
            mNoticeCard.setVisibility(View.VISIBLE);
            mNoticeTitle.setText("部分能力未在当前系统读取到");
            mNoticeBody.setText("未读取到原厂最低亮度系数表，已隐藏「最低亮度下限曲线」卡片，仅展示系统实际支持的调校项。");
        } else if (!canDef) {
            mNoticeCard.setVisibility(View.VISIBLE);
            mNoticeTitle.setText("部分能力未在当前系统读取到");
            mNoticeBody.setText("未读取到原厂默认亮度曲线参数，已隐藏「默认自动亮度曲线」卡片，仅展示系统实际支持的调校项。");
        } else {
            mNoticeCard.setVisibility(View.GONE);
        }
    }

    private void refreshLiveStatus() {
        IpcProtocol.RuntimeState state = IpcProtocol.getRuntimeState();
        mLastState = state;
        float sensorLux = mSensorLux;

        if (state == null) {
            if (mProfile.hookActive) {
                mProfile = DeviceProfile.createEmpty();
            }
            syncCapabilityViews();
            setStatusPill(false, false, "未激活");
            mLiveLuxNum.setText(Float.isNaN(sensorLux) ? "-- lux" : Math.round(sensorLux) + " lux");
            mLiveBrightnessNum.setText("-- nit");
            mStatusDetail.setText("未检测到系统注入状态；若刚启用模块，请重启手机。");
            mFactorChart.setLiveLux(sensorLux);
            mDefCurveChart.setLiveLux(sensorLux);
            return;
        }

        boolean syncedProto = state.protocolVersion >= IpcProtocol.PROTOCOL_VERSION
                && state.deviceProfile != null
                && state.deviceProfile.hookActive;

        if (syncedProto && mPrefs.getBoolean(KEY_PENDING_SYNC, false)) {
            FactorConfig pending = FactorConfig.readFromPreferences(mPrefs);
            if (IpcProtocol.pushConfig(pending)) {
                mPrefs.edit().putBoolean(KEY_PENDING_SYNC, false).apply();
                state = IpcProtocol.getRuntimeState();
                mLastState = state;
                if (state == null) {
                    return;
                }
            }
        }

        if (state.deviceProfile != null && !mProfile.sameAs(state.deviceProfile)) {
            mProfile = state.deviceProfile;
            if ((mCurrLuxPoints == null || mCurrLuxPoints.length < 2) && mProfile.hasFirstFactor) {
                populateEditorFromConfig(state.config != null ? state.config : FactorConfig.createDefault(mProfile));
                mAppliedConfig = buildConfigFromInputs(false);
            }
            applyProfileToLabels();
            updateAllViews();
        }
        syncCapabilityViews();

        if (!syncedProto) {
            setStatusPill(true, false, "待重启同步");
            float lux = !Float.isNaN(sensorLux) ? sensorLux : state.lastLux;
            mLiveLuxNum.setText(Float.isNaN(lux) ? "-- lux" : Math.round(lux) + " lux");
            mLiveBrightnessNum.setText("-- nit");
            mStatusDetail.setText("系统运行着旧版 Hook，请重启手机以同步真实设备档案。");
            mFactorChart.setLiveLux(lux);
            mDefCurveChart.setLiveLux(lux);
            return;
        }

        boolean autoEnabled = state.autoBrightnessEnabled;
        float displayLux = Float.NaN;
        if (!Float.isNaN(state.liveLux) && state.liveLux >= 0f) {
            displayLux = state.liveLux;
        } else if (!Float.isNaN(sensorLux)) {
            displayLux = sensorLux;
        } else if (!Float.isNaN(state.lastLux)) {
            displayLux = state.lastLux;
        }

        float displayNit = state.screenBrightnessNit;
        float sliderPct = state.sliderPercent;

        mFactorChart.setLiveLux(displayLux);
        mDefCurveChart.setLiveLux(displayLux);

        setStatusPill(true, true, "已激活");

        mLiveLuxNum.setText(Float.isNaN(displayLux) ? "-- lux" : Math.round(displayLux) + " lux");
        if (Float.isNaN(displayNit)) {
            mLiveBrightnessNum.setText(Float.isNaN(sliderPct)
                    ? "-- nit"
                    : String.format(Locale.CHINA, "%d%%", Math.round(sliderPct)));
        } else if (Float.isNaN(sliderPct)) {
            mLiveBrightnessNum.setText(String.format(Locale.CHINA, "%d nit", Math.round(displayNit)));
        } else {
            mLiveBrightnessNum.setText(String.format(
                    Locale.CHINA, "%d nit · %d%%", Math.round(displayNit), Math.round(sliderPct)));
        }

        String curveTag = mProfile.hasDefaultCurve
                ? (state.config.customDefaultCurveEnabled ? "自定义" : "原厂")
                : "不支持";
        String autoTag = autoEnabled ? "开启" : "关闭";
        if (Float.isNaN(displayLux) || !mProfile.hasFirstFactor) {
            mStatusDetail.setText(String.format(
                    Locale.CHINA,
                    "自动亮度：%s｜默认曲线：%s｜点击卡片可刷新",
                    autoTag,
                    curveTag));
        } else {
            double orig = !Float.isNaN(state.lastLux) && Math.abs(state.lastLux - displayLux) < 1f
                    ? state.lastOrigFactor
                    : mProfile.getOriginalFirstFactor(displayLux);
            if (Double.isNaN(orig)) {
                mStatusDetail.setText(String.format(
                        Locale.CHINA,
                        "自动亮度：%s｜默认曲线：%s｜点击卡片可刷新",
                        autoTag,
                        curveTag));
            } else {
                double eff = state.config.evaluate(displayLux, orig);
                if (mProfile.hasHardwareMinNit()) {
                    double minNit = mProfile.minNit * eff;
                    mStatusDetail.setText(String.format(
                            Locale.CHINA,
                            "自动亮度：%s｜默认曲线：%s｜下限原厂 %d → 生效 %d（最低 %d nit）",
                            autoTag,
                            curveTag,
                            Math.round(orig),
                            Math.round(eff),
                            Math.round(minNit)));
                } else {
                    mStatusDetail.setText(String.format(
                            Locale.CHINA,
                            "自动亮度：%s｜默认曲线：%s｜下限原厂 %d → 生效 %d",
                            autoTag,
                            curveTag,
                            Math.round(orig),
                            Math.round(eff)));
                }
            }
        }
    }

    private void setStatusPill(boolean active, boolean fullSync, String text) {
        int bg;
        int fg;
        int dot;
        if (!active) {
            bg = mTheme.errorContainer;
            fg = mTheme.onErrorContainer;
            dot = mTheme.onErrorContainer;
        } else if (fullSync) {
            bg = mTheme.tertiaryContainer;
            fg = mTheme.onTertiaryContainer;
            dot = mTheme.tertiary;
        } else {
            bg = mTheme.secondaryContainer;
            fg = mTheme.onSecondaryContainer;
            dot = mTheme.primary;
        }
        mStatusPill.setBackground(mTheme.rippleSurface(bg, dp(20)));
        mStatusBadge.setTextColor(fg);
        mStatusBadge.setText(text);
        GradientDrawable dotGd = new GradientDrawable();
        dotGd.setShape(GradientDrawable.OVAL);
        dotGd.setColor(dot);
        mStatusDot.setBackground(dotGd);
    }

    private void saveAndApply() {
        FactorConfig cfg;
        try {
            cfg = buildConfigFromInputs(true);
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, "参数错误：" + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }

        if (mSaveBtn != null) {
            mSaveBtn.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        }
        cfg.writeToPreferences(mPrefs);
        boolean pushed = IpcProtocol.pushConfig(cfg);
        mPrefs.edit().putBoolean(KEY_PENDING_SYNC, !pushed).apply();
        mAppliedConfig = cfg;
        updateSaveButtonState();
        refreshLiveStatus();
        if (pushed) {
            Toast.makeText(this, "已保存并实时推送到系统服务", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "已暂存本地，重启手机后打开本页即可自动同步", Toast.LENGTH_LONG).show();
        }
    }

    private FactorConfig buildConfigFromInputs(boolean strict) {
        boolean clamp = true;

        float[] lux = (mCurrLuxPoints != null && mCurrLuxPoints.length >= 2)
                ? mCurrLuxPoints.clone()
                : (mProfile.hasFirstFactor ? mProfile.factorLux.clone() : new float[0]);
        float[] factors = (lux.length >= 2 && mCurrFactorPoints != null && mCurrFactorPoints.length == lux.length)
                ? mCurrFactorPoints.clone()
                : (mProfile.hasFirstFactor && mProfile.factorValues.length == lux.length
                        ? mProfile.factorValues.clone()
                        : new float[0]);
        int mode = (lux.length >= 2 && factors.length == lux.length)
                ? FactorConfig.MODE_CUSTOM_CURVE
                : FactorConfig.MODE_ORIGINAL;

        boolean defEnabled = mProfile.hasDefaultCurve && mProfile.hasLogicalRange() && mSwitchDefCurve.isChecked();
        float dNit0 = mProfile.origDefNit0;
        float dLux0 = mProfile.origDefLux0;
        float dNit1 = mProfile.origDefNit1;
        float dLux1 = mProfile.origDefLux1;
        float dNit2 = mProfile.origDefNit2;
        float dLuxM = mProfile.origDefLuxMax;

        if (mProfile.hasDefaultCurve && mProfile.hasLogicalRange()) {
            try {
                dNit0 = parseFloatStrict(mEditDefNit0.getText().toString(), "端点 0 逻辑亮度");
                dLux0 = parseFloatStrict(mEditDefLuxSeg0.getText().toString(), "端点 1 光照");
                dNit1 = parseFloatStrict(mEditDefNitSeg0.getText().toString(), "端点 1 逻辑亮度");
                dLux1 = parseFloatStrict(mEditDefLuxSeg1.getText().toString(), "端点 2 光照");
                dNit2 = parseFloatStrict(mEditDefNitSeg1.getText().toString(), "端点 2 逻辑亮度");
                dLuxM = parseFloatStrict(mEditDefLuxMax.getText().toString(), "端点 3 光照");

                if (!(0f < dLux0 && dLux0 < dLux1 && dLux1 < dLuxM && dLuxM <= 100000f)) {
                    throw new IllegalArgumentException("默认曲线光照节点需满足 0 < 端点1 < 端点2 < 端点3 ≤ 100000");
                }
                if (!(mProfile.minNit <= dNit0 && dNit0 <= dNit1 && dNit1 <= dNit2 && dNit2 <= mProfile.maxNit)) {
                    throw new IllegalArgumentException(String.format(
                            Locale.CHINA,
                            "默认曲线逻辑亮度需单调递增且位于 %d ~ %d 之间",
                            Math.round(mProfile.minNit),
                            Math.round(mProfile.maxNit)));
                }
            } catch (IllegalArgumentException e) {
                if (strict && defEnabled) {
                    throw e;
                }
                dNit0 = mProfile.origDefNit0;
                dLux0 = mProfile.origDefLux0;
                dNit1 = mProfile.origDefNit1;
                dLux1 = mProfile.origDefLux1;
                dNit2 = mProfile.origDefNit2;
                dLuxM = mProfile.origDefLuxMax;
            }
        }

        return new FactorConfig(
                mode, 1.0d, 0.3d, clamp, lux, factors,
                defEnabled, dNit0, dLux0, dNit1, dLux1, dNit2, dLuxM);
    }

    private static float parseFloatStrict(String text, String label) {
        try {
            float v = Float.parseFloat(text.trim());
            if (Float.isNaN(v) || Float.isInfinite(v)) {
                throw new IllegalArgumentException(label + "无效");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + "格式无效");
        }
    }

    private void updateAllViews() {
        updateAllViews(true);
    }

    private void updateAllViews(boolean animate) {
        FactorConfig cfg = buildConfigFromInputs(false);
        mCachedConfig = cfg;
        updateCharts(cfg, animate);
        updateTextPreviews(cfg);
        updatePresetHighlights(cfg);
        updateSaveButtonState();
    }

    private void updatePreviewsOnly() {
        FactorConfig cfg = buildConfigFromInputs(false);
        mCachedConfig = cfg;
        updateTextPreviews(cfg);
        updatePresetHighlights(cfg);
        updateSaveButtonState();
    }

    private void updatePresetHighlights(FactorConfig cfg) {
        if (mFactorPresetBtns != null && mProfile.hasFirstFactor) {
            boolean luxDefault = intArrayEquals(cfg.luxPoints, mProfile.factorLux);
            boolean isUnlock = luxDefault && intArrayEquals(cfg.factorPoints, mProfile.unlockAllFactorPoints());
            boolean isDefault = luxDefault && intArrayEquals(cfg.factorPoints, mProfile.factorValues);

            int matchedPercent = -1;
            if (luxDefault) {
                for (int p : SCALE_PERCENTS) {
                    if (intArrayEquals(cfg.factorPoints, mProfile.scaledFactorPoints(p))) {
                        matchedPercent = p;
                        break;
                    }
                }
            }
            boolean isBuiltin = isUnlock || isDefault || matchedPercent > 0;
            boolean matchesUser = mHasFactorPreset
                    && intArrayEquals(cfg.luxPoints, mPresetLuxPoints)
                    && intArrayEquals(cfg.factorPoints, mPresetFactorPoints);

            styleSegmentedPill(mFactorPresetBtns[0], isUnlock);

            mFactorSlotIsSaveMode = !mHasFactorPreset || (!matchesUser && !isBuiltin);
            if (mFactorSlotIsSaveMode) {
                mFactorPresetBtns[1].setText("存为预设");
                styleActionPill(mFactorPresetBtns[1]);
            } else {
                mFactorPresetBtns[1].setText("我的预设");
                styleSegmentedPill(mFactorPresetBtns[1], matchesUser);
            }

            if (matchedPercent > 0) {
                mFactorPresetBtns[2].setText(String.format(Locale.CHINA, "原厂%d%% ▾", matchedPercent));
                styleSegmentedPill(mFactorPresetBtns[2], true);
            } else {
                mFactorPresetBtns[2].setText("按比例 ▾");
                styleSegmentedPill(mFactorPresetBtns[2], false);
            }

            styleSegmentedPill(mFactorPresetBtns[3], isDefault);
        }
        if (mDefPresetBtns != null && mProfile.hasDefaultCurve) {
            boolean isBuiltinDef = defCurveEquals(
                    cfg, mProfile.origDefNit0, mProfile.origDefLux0, mProfile.origDefNit1,
                    mProfile.origDefLux1, mProfile.origDefNit2, mProfile.origDefLuxMax);
            boolean matchesUserDef = mHasDefPreset && defCurveEquals(
                    cfg, mPresetDefNit0, mPresetDefLux0, mPresetDefNit1,
                    mPresetDefLux1, mPresetDefNit2, mPresetDefLuxMax);

            mDefSlotIsSaveMode = !mHasDefPreset || (!matchesUserDef && !isBuiltinDef);
            if (mDefSlotIsSaveMode) {
                mDefPresetBtns[0].setText("存为预设");
                styleActionPill(mDefPresetBtns[0]);
            } else {
                mDefPresetBtns[0].setText("我的预设");
                styleSegmentedPill(mDefPresetBtns[0], matchesUserDef);
            }
            styleSegmentedPill(mDefPresetBtns[1], isBuiltinDef);
        }
    }

    private void styleActionPill(Button btn) {
        btn.setBackground(mTheme.rippleSurface(mTheme.secondaryContainer, dp(18)));
        btn.setTextColor(mTheme.onSecondaryContainer);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
    }

    private void updateSaveButtonState() {
        if (mSaveBtn == null) {
            return;
        }
        boolean dirty = mAppliedConfig != null && !configsEquivalent(mAppliedConfig, mCachedConfig);
        mSaveBtn.setText(dirty ? "应用当前修改 ●" : "保存并立即应用");
    }

    private static boolean intArrayEquals(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (Math.round(a[i]) != Math.round(b[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean defCurveEquals(
            FactorConfig c, float n0, float lx0, float n1, float lx1, float n2, float lxm) {
        if (c == null
                || Float.isNaN(c.defNit0) || Float.isNaN(n0)
                || Float.isNaN(c.defLuxSeg0) || Float.isNaN(lx0)
                || Float.isNaN(c.defNitSeg0) || Float.isNaN(n1)
                || Float.isNaN(c.defLuxSeg1) || Float.isNaN(lx1)
                || Float.isNaN(c.defNitSeg1) || Float.isNaN(n2)
                || Float.isNaN(c.defLuxMax) || Float.isNaN(lxm)) {
            return false;
        }
        return Math.round(c.defNit0) == Math.round(n0)
                && Math.round(c.defLuxSeg0) == Math.round(lx0)
                && Math.round(c.defNitSeg0) == Math.round(n1)
                && Math.round(c.defLuxSeg1) == Math.round(lx1)
                && Math.round(c.defNitSeg1) == Math.round(n2)
                && Math.round(c.defLuxMax) == Math.round(lxm);
    }

    private static boolean configsEquivalent(FactorConfig a, FactorConfig b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.clampMinOne != b.clampMinOne
                || a.customDefaultCurveEnabled != b.customDefaultCurveEnabled
                || !intArrayEquals(a.luxPoints, b.luxPoints)
                || !intArrayEquals(a.factorPoints, b.factorPoints)) {
            return false;
        }
        if (!b.customDefaultCurveEnabled) {
            return true;
        }
        return defCurveEquals(a, b.defNit0, b.defLuxSeg0, b.defNitSeg0, b.defLuxSeg1, b.defNitSeg1, b.defLuxMax);
    }

    private void applyProfileToLabels() {
        if (mProfile.hasLogicalRange()) {
            int minN = Math.round(mProfile.minNit);
            int maxN = Math.round(mProfile.maxNit);
            if (mDefNit0Label != null) {
                mDefNit0Label.setText(String.format(Locale.CHINA, "端点 0（0 lux 固定）逻辑亮度 (%d ~ %d)", minN, maxN));
            }
            if (mDefMaxLabel != null) {
                mDefMaxLabel.setText(String.format(Locale.CHINA, "端点 3（满载 %d 逻辑亮度）光照 (lux)", maxN));
            }
        } else {
            if (mDefNit0Label != null) {
                mDefNit0Label.setText("端点 0（0 lux 固定）逻辑亮度");
            }
            if (mDefMaxLabel != null) {
                mDefMaxLabel.setText("端点 3（满载逻辑亮度）光照 (lux)");
            }
        }
    }

    private static float[] buildFactorYTicks(float maxVal) {
        if (maxVal <= 80f) {
            return new float[]{1f, 2f, 6f, 12f, 30f, 80f};
        }
        return new float[]{1f, 2f, 6f, 12f, 30f, 80f, Math.round(maxVal)};
    }

    private static float[] buildDefCurveYTicks(float minNit, float maxNit) {
        float[] candidates = new float[]{minNit, 5f, 15f, 50f, 150f, 400f, maxNit};
        float[] buf = new float[candidates.length];
        int count = 0;
        for (float c : candidates) {
            if (c < minNit || c > maxNit) {
                continue;
            }
            if (count > 0 && Math.abs(Math.log(c) - Math.log(buf[count - 1])) < 0.35d && c < maxNit) {
                continue;
            }
            buf[count++] = Math.round(c);
        }
        float[] out = new float[count];
        System.arraycopy(buf, 0, out, 0, count);
        return out;
    }

    private void updateCharts(FactorConfig cfg, boolean animate) {
        if (mProfile.hasFirstFactor && cfg.hasValidCurve()) {
            float[] fx = cfg.luxPoints;
            float[] fOrig = new float[fx.length];
            float[] fCurr = new float[fx.length];
            boolean[] fDrag = new boolean[fx.length];
            float maxFactor = Math.max(80f, mProfile.maxFactorValue());
            for (int i = 0; i < fx.length; i++) {
                double orig = mProfile.getOriginalFirstFactor(fx[i]);
                fOrig[i] = (float) orig;
                fCurr[i] = (float) cfg.evaluate(fx[i], orig);
                if (fCurr[i] > maxFactor) {
                    maxFactor = fCurr[i];
                }
                fDrag[i] = true;
            }
            float fYMax = maxFactor <= 80f ? 80f : (float) Math.ceil(maxFactor / 10f) * 10f;
            mFactorChart.configureAxes(cfg.clampMinOne ? 1.0f : 0.5f, fYMax, buildFactorYTicks(fYMax), false);
            mFactorChart.setData(fx, fOrig, fCurr, fDrag, true, animate);
            mFactorChartHint.setText("操作提示：可点选上方预设一键填入，或上下拖动任意圆点微调");
        } else {
            mFactorChartHint.setText("未读取到原厂最低亮度系数表");
        }

        if (mProfile.hasDefaultCurve && mProfile.hasLogicalRange() && cfg.hasValidDefaultCurveEndpoints()) {
            float[] dx = new float[]{0f, cfg.defLuxSeg0, cfg.defLuxSeg1, cfg.defLuxMax};
            float[] dOrig = new float[4];
            for (int i = 0; i < 4; i++) {
                dOrig[i] = (float) mProfile.evaluateFactoryDefaultLogicalNit(dx[i]);
            }
            float[] dCurr = cfg.customDefaultCurveEnabled
                    ? new float[]{cfg.defNit0, cfg.defNitSeg0, cfg.defNitSeg1, mProfile.maxNit}
                    : dOrig.clone();
            boolean[] dDrag = new boolean[]{true, true, true, false};
            mDefCurveChart.configureAxes(
                    mProfile.minNit, mProfile.maxNit, buildDefCurveYTicks(mProfile.minNit, mProfile.maxNit), true);
            mDefCurveChart.setData(dx, dOrig, dCurr, dDrag, cfg.customDefaultCurveEnabled, animate);
            int maxN = Math.round(mProfile.maxNit);
            mDefCurveChartHint.setText(cfg.customDefaultCurveEnabled
                    ? String.format(Locale.CHINA, "操作提示：可上下拖动端点 0 / 1 / 2（端点 3 固定为 %d 满载）", maxN)
                    : "操作提示：打开右上角开关后即可直接在坐标轴上拖动端点 0 / 1 / 2");
        } else {
            mDefCurveChartHint.setText("未读取到原厂默认亮度曲线");
        }
    }

    private void updateTextPreviews(FactorConfig cfg) {
        mFactorTableBox.removeAllViews();
        if (mProfile.hasFirstFactor) {
            boolean hasMinNit = mProfile.hasHardwareMinNit();
            float[] factorWeights = new float[]{1.25f, 0.85f, 0.85f, 1.15f};
            addCompactTableRow(
                    mFactorTableBox,
                    new String[]{"光照", "原厂系数", "当前系数", "最低亮度"},
                    factorWeights,
                    true,
                    false);
            float[] previewLux = mProfile.factorLux;
            for (int i = 0; i < previewLux.length; i++) {
                float lux = previewLux[i];
                double orig = mProfile.getOriginalFirstFactor(lux);
                double eff = cfg.evaluate(lux, orig);
                String minNitStr = hasMinNit ? (Math.round(mProfile.minNit * eff) + " nit") : "--";
                addCompactTableRow(
                        mFactorTableBox,
                        new String[]{
                                Math.round(lux) + " lux",
                                Double.isNaN(orig) ? "--" : Long.toString(Math.round(orig)),
                                Long.toString(Math.round(eff)),
                                minNitStr
                        },
                        factorWeights,
                        false,
                        i % 2 == 1);
            }
        }

        mCurveTableBox.removeAllViews();
        if (mProfile.hasDefaultCurve && mProfile.hasLogicalRange()) {
            float[] curveWeights = new float[]{1.1f, 0.85f, 1.15f, 0.85f};
            addCompactTableRow(
                    mCurveTableBox,
                    new String[]{"光照", "逻辑亮度", "实际约", "滑块"},
                    curveWeights,
                    true,
                    false);
            float[] curveLux = mProfile.buildDefaultCurveSampleLux(cfg);
            for (int i = 0; i < curveLux.length; i++) {
                float lux = curveLux[i];
                double logical = cfg.evaluateDefaultLogicalNit(lux, mProfile);
                double actual = mProfile.estimateActualNit(cfg, lux, logical);
                double pct = mProfile.logicalNitToSliderPercent(logical);
                addCompactTableRow(
                        mCurveTableBox,
                        new String[]{
                                Math.round(lux) + " lux",
                                Double.isNaN(logical) ? "--" : Long.toString(Math.round(logical)),
                                Double.isNaN(actual) ? "--" : (Math.round(actual) + " nit"),
                                Double.isNaN(pct) ? "--" : (Math.round(pct) + "%")
                        },
                        curveWeights,
                        false,
                        i % 2 == 1);
            }
        }
    }

    private void addCompactTableRow(
            LinearLayout parent,
            String[] cols,
            float[] weights,
            boolean isHeader,
            boolean shaded) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(isHeader ? 5 : 4), dp(8), dp(isHeader ? 5 : 4));
        if (isHeader) {
            row.setBackground(mTheme.roundedSurface(mTheme.surfaceContainerHigh, dp(8)));
        } else if (shaded) {
            row.setBackground(mTheme.roundedSurface(
                    MonetTheme.withAlpha(mTheme.surfaceContainerHighest, 0x80), dp(6)));
        }
        for (int i = 0; i < cols.length; i++) {
            TextView tv = new TextView(this);
            tv.setText(cols[i]);
            tv.setSingleLine(true);
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, isHeader ? 11.5f : 12f);
            if (isHeader) {
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setTextColor(mTheme.onSurface);
            } else {
                tv.setTypeface(i == 2 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                tv.setTextColor(i == 2 ? mTheme.primary : mTheme.onSurfaceVariant);
            }
            tv.setGravity(i == 0 ? Gravity.START : Gravity.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, weights[i]);
            row.addView(tv, lp);
        }
        parent.addView(row);
    }

    private TextView createBentoTile(
            LinearLayout parent, String label, int bgColor, int fgColor, boolean rightMargin) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(14), dp(12), dp(14), dp(12));
        tile.setBackground(mTheme.roundedSurface(bgColor, dp(16)));

        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        labelTv.setTextColor(MonetTheme.withAlpha(fgColor, 0xCC));
        tile.addView(labelTv);

        TextView valTv = new TextView(this);
        valTv.setText("--");
        valTv.setSingleLine(true);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        valTv.setTypeface(Typeface.DEFAULT_BOLD);
        valTv.setTextColor(fgColor);
        valTv.setPadding(0, dp(4), 0, 0);
        tile.addView(valTv);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rightMargin) {
            lp.rightMargin = dp(10);
        }
        parent.addView(tile, lp);
        return valTv;
    }

    private static String formatInt(double v) {
        return Long.toString(Math.round(v));
    }

    private static String formatIntList(float[] values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(Math.round(values[i]));
        }
        return sb.toString();
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        card.setPadding(p, p, p, p);
        card.setBackground(mTheme.roundedStrokeSurface(
                mTheme.surfaceContainerLow,
                MonetTheme.withAlpha(mTheme.outlineVariant, 0x60),
                dp(1),
                dp(22)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private TextView createSectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(mTheme.onSurface);
        tv.setPadding(0, 0, 0, dp(4));
        return tv;
    }

    private TextView createLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTextColor(mTheme.onSurfaceVariant);
        tv.setPadding(0, dp(4), 0, dp(4));
        return tv;
    }

    private EditText createIntegerInput(String initial) {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setText(initial);
        styleInput(et);
        return et;
    }

    private EditText createTextInput(String initial) {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setText(initial);
        styleInput(et);
        return et;
    }

    private void styleInput(EditText et) {
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setTextColor(mTheme.onSurface);
        int p = dp(11);
        et.setPadding(dp(12), p, dp(12), p);
        et.setBackground(mTheme.roundedStrokeSurface(
                mTheme.surfaceContainerHigh,
                MonetTheme.withAlpha(mTheme.outlineVariant, 0x99),
                dp(1),
                dp(12)));
    }

    private Button createSegmentedPill(String text, View.OnClickListener listener) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setSingleLine(true);
        btn.setStateListAnimator(null);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setPadding(dp(4), dp(8), dp(4), dp(8));
        btn.setHapticFeedbackEnabled(true);
        btn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            listener.onClick(v);
        });
        styleSegmentedPill(btn, false);
        return btn;
    }

    private void styleSegmentedPill(Button btn, boolean selected) {
        if (selected) {
            btn.setBackground(mTheme.rippleSurface(mTheme.primaryContainer, dp(18)));
            btn.setTextColor(mTheme.onPrimaryContainer);
            btn.setTypeface(Typeface.DEFAULT_BOLD);
        } else {
            btn.setBackground(mTheme.rippleSurface(mTheme.surfaceContainerHigh, dp(18)));
            btn.setTextColor(mTheme.onSurfaceVariant);
            btn.setTypeface(Typeface.DEFAULT);
        }
    }

    private LinearLayout.LayoutParams presetBtnLp(boolean rightMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rightMargin) {
            lp.rightMargin = dp(6);
        }
        return lp;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
