package com.hyperos.luma;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;
import java.util.Locale;

/**
 * Interactive coordinate chart with perceptual/log Y-axis and evenly spaced lux nodes.
 * Supports vertical-only endpoint dragging, dashed factory reference overlay,
 * live ambient lux indicator, and floating info tooltip.
 */
public class CurveChartView extends View {
    public interface OnPointChangedListener {
        void onPointChanged(int index, float newValue);
    }

    public interface TooltipFormatter {
        String format(int index, float lux, float value);
    }

    private final Paint mGridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mAxisTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mOrigLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mOrigDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCurrLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCurrFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandleRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLuxLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTooltipBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTooltipTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path mLinePath = new Path();
    private final Path mFillPath = new Path();
    private final RectF mPlotRect = new RectF();
    private final RectF mTooltipRect = new RectF();

    private float mYMin = 1.0f;
    private float mYMax = 100.0f;
    private float[] mYTicks = new float[]{1f, 2f, 6f, 12f, 30f, 80f};

    private float[] mXLux = new float[0];
    private float[] mOrigY = new float[0];
    private float[] mCurrY = new float[0];
    private boolean[] mDraggable = new boolean[0];
    private boolean mMonotonic = true;
    private boolean mInteractive = true;
    private float mLiveLux = Float.NaN;
    private ValueAnimator mDataAnimator;
    private ValueAnimator mLuxAnimator;
    private static final PathInterpolator EASE_STANDARD = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private int mActiveIndex = -1;
    private int mLastSelectedIndex = -1;
    private boolean mDark = false;
    private int mPrimaryColor = 0xFF0D84FF;
    private int mPrimaryDisabledColor = 0xFF6B9FD4;
    private int mTertiaryColor = 0xFFFB8C00;
    private int mRingInnerColor = 0xFFFFFFFF;
    private boolean mShaderDirty = true;

    private OnPointChangedListener mListener;
    private TooltipFormatter mTooltipFormatter;

    public CurveChartView(Context context, boolean dark) {
        super(context);
        mDark = dark;
        mRingInnerColor = dark ? 0xFF1E1E1E : 0xFFFFFFFF;
        setHapticFeedbackEnabled(true);
        initPaints();
    }

    public void applyTheme(MonetTheme theme) {
        if (theme == null) {
            return;
        }
        mDark = theme.dark;
        mPrimaryColor = theme.primary;
        mPrimaryDisabledColor = MonetTheme.withAlpha(theme.primary, 0x88);
        mTertiaryColor = theme.tertiary;
        mRingInnerColor = theme.surfaceContainerLow;

        mGridPaint.setColor(MonetTheme.withAlpha(theme.outlineVariant, 0x90));
        mAxisTextPaint.setColor(theme.onSurfaceVariant);
        mOrigLinePaint.setColor(MonetTheme.withAlpha(theme.outline, 0xB8));
        mOrigDotPaint.setColor(MonetTheme.withAlpha(theme.outline, 0xB8));
        mCurrLinePaint.setColor(mPrimaryColor);
        mHandleRingPaint.setColor(mRingInnerColor);
        mLuxLinePaint.setColor(mTertiaryColor);
        mTooltipBgPaint.setColor(theme.primaryContainer);
        mTooltipTextPaint.setColor(theme.onPrimaryContainer);
        mShaderDirty = true;
        invalidate();
    }

    private void initPaints() {
        mGridPaint.setColor(mDark ? 0xFF2F3237 : 0xFFE3E7EE);
        mGridPaint.setStrokeWidth(dp(1));

        mAxisTextPaint.setColor(mDark ? 0xFF9AA0A6 : 0xFF5F6368);
        mAxisTextPaint.setTextSize(sp(10.5f));

        mOrigLinePaint.setColor(mDark ? 0xFF7B8189 : 0xFF9AA0A6);
        mOrigLinePaint.setStyle(Paint.Style.STROKE);
        mOrigLinePaint.setStrokeWidth(dp(1.6f));
        mOrigLinePaint.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(4)}, 0));

        mOrigDotPaint.setColor(mDark ? 0xFF7B8189 : 0xFF9AA0A6);
        mOrigDotPaint.setStyle(Paint.Style.STROKE);
        mOrigDotPaint.setStrokeWidth(dp(1.5f));

        mCurrLinePaint.setColor(mPrimaryColor);
        mCurrLinePaint.setStyle(Paint.Style.STROKE);
        mCurrLinePaint.setStrokeWidth(dp(2.6f));
        mCurrLinePaint.setStrokeCap(Paint.Cap.ROUND);
        mCurrLinePaint.setStrokeJoin(Paint.Join.ROUND);

        mCurrFillPaint.setColor(MonetTheme.withAlpha(mPrimaryColor, mDark ? 0x36 : 0x2A));
        mCurrFillPaint.setStyle(Paint.Style.FILL);

        mHandlePaint.setColor(mPrimaryColor);
        mHandlePaint.setStyle(Paint.Style.FILL);

        mHandleRingPaint.setColor(mRingInnerColor);
        mHandleRingPaint.setStyle(Paint.Style.FILL);

        mLuxLinePaint.setColor(mTertiaryColor);
        mLuxLinePaint.setStyle(Paint.Style.STROKE);
        mLuxLinePaint.setStrokeWidth(dp(1.6f));
        mLuxLinePaint.setPathEffect(new DashPathEffect(new float[]{dp(4), dp(3)}, 0));

        mTooltipBgPaint.setColor(mDark ? 0xEE2C313A : 0xEE1F242D);
        mTooltipBgPaint.setStyle(Paint.Style.FILL);

        mTooltipTextPaint.setColor(0xFFFFFFFF);
        mTooltipTextPaint.setTextSize(sp(11f));
    }

    public void configureAxes(float yMin, float yMax, float[] yTicks, boolean monotonic) {
        mYMin = Math.max(0.1f, yMin);
        mYMax = Math.max(mYMin + 1f, yMax);
        mYTicks = yTicks != null ? yTicks.clone() : new float[]{mYMin, mYMax};
        mMonotonic = monotonic;
        invalidate();
    }

    public void setData(float[] xLux, float[] origY, float[] currY, boolean[] draggable, boolean interactive) {
        setData(xLux, origY, currY, draggable, interactive, true);
    }

    public void setData(
            float[] xLux, float[] origY, float[] currY, boolean[] draggable, boolean interactive, boolean animate) {
        if (xLux == null || currY == null || xLux.length < 2 || xLux.length != currY.length) {
            return;
        }
        float[] targetOrig = (origY != null && origY.length == xLux.length) ? origY.clone() : currY.clone();
        float[] targetCurr = currY.clone();
        boolean[] nextDrag;
        if (draggable != null && draggable.length == xLux.length) {
            nextDrag = draggable.clone();
        } else {
            nextDrag = new boolean[xLux.length];
            for (int i = 0; i < nextDrag.length; i++) {
                nextDrag[i] = true;
            }
        }
        mInteractive = interactive;
        if (mLastSelectedIndex >= xLux.length) {
            mLastSelectedIndex = -1;
        }

        boolean canAnimate = animate
                && mActiveIndex < 0
                && mXLux.length == xLux.length
                && mCurrY.length == targetCurr.length
                && mOrigY.length == targetOrig.length
                && (arraysDiffer(mCurrY, targetCurr) || arraysDiffer(mOrigY, targetOrig));

        if (!canAnimate) {
            cancelDataAnimator();
            mXLux = xLux.clone();
            mCurrY = targetCurr;
            mOrigY = targetOrig;
            mDraggable = nextDrag;
            invalidate();
            return;
        }

        cancelDataAnimator();
        final float[] startCurr = mCurrY.clone();
        final float[] startOrig = mOrigY.clone();
        mXLux = xLux.clone();
        mDraggable = nextDrag;

        mDataAnimator = ValueAnimator.ofFloat(0f, 1f);
        mDataAnimator.setDuration(260L);
        mDataAnimator.setInterpolator(EASE_STANDARD);
        mDataAnimator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            if (t >= 1f) {
                System.arraycopy(targetCurr, 0, mCurrY, 0, targetCurr.length);
                System.arraycopy(targetOrig, 0, mOrigY, 0, targetOrig.length);
            } else {
                for (int i = 0; i < mCurrY.length; i++) {
                    mCurrY[i] = lerpLog(startCurr[i], targetCurr[i], t);
                    mOrigY[i] = lerpLog(startOrig[i], targetOrig[i], t);
                }
            }
            invalidate();
        });
        mDataAnimator.start();
    }

    public void setLiveLux(float lux) {
        if (Float.isNaN(lux) || Float.isNaN(mLiveLux) || Math.abs(lux - mLiveLux) < 1f) {
            cancelLuxAnimator();
            mLiveLux = lux;
            invalidate();
            return;
        }
        cancelLuxAnimator();
        final float start = mLiveLux;
        mLuxAnimator = ValueAnimator.ofFloat(0f, 1f);
        mLuxAnimator.setDuration(220L);
        mLuxAnimator.setInterpolator(EASE_STANDARD);
        mLuxAnimator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            mLiveLux = t >= 1f ? lux : start + (lux - start) * t;
            invalidate();
        });
        mLuxAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        cancelDataAnimator();
        cancelLuxAnimator();
    }

    private void cancelDataAnimator() {
        if (mDataAnimator != null) {
            mDataAnimator.cancel();
            mDataAnimator = null;
        }
    }

    private void cancelLuxAnimator() {
        if (mLuxAnimator != null) {
            mLuxAnimator.cancel();
            mLuxAnimator = null;
        }
    }

    private static float lerpLog(float a, float b, float t) {
        float safeA = Math.max(0.1f, a);
        float safeB = Math.max(0.1f, b);
        double la = Math.log(safeA);
        double lb = Math.log(safeB);
        return (float) Math.exp(la + (lb - la) * t);
    }

    private static boolean arraysDiffer(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) {
            return true;
        }
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) > 0.01f) {
                return true;
            }
        }
        return false;
    }

    public void setOnPointChangedListener(OnPointChangedListener listener) {
        mListener = listener;
    }

    public void setTooltipFormatter(TooltipFormatter formatter) {
        mTooltipFormatter = formatter;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = Math.round(dp(220));
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
    }

    private void updatePlotRect() {
        float left = dp(38);
        float top = dp(32);
        float right = getWidth() - dp(16);
        float bottom = getHeight() - dp(28);
        mPlotRect.set(left, top, Math.max(left + 10f, right), Math.max(top + 10f, bottom));
        mShaderDirty = true;
    }

    private float xForIndex(int idx) {
        int n = mXLux.length;
        if (n <= 1) {
            return mPlotRect.left;
        }
        return mPlotRect.left + (mPlotRect.width() * idx) / (n - 1);
    }

    private float xForLux(float lux) {
        int n = mXLux.length;
        if (n <= 1) {
            return Float.NaN;
        }
        if (lux <= mXLux[0]) {
            return xForIndex(0);
        }
        if (lux >= mXLux[n - 1]) {
            return xForIndex(n - 1);
        }
        for (int i = 0; i < n - 1; i++) {
            if (lux <= mXLux[i + 1]) {
                float dx = mXLux[i + 1] - mXLux[i];
                float t = dx > 0f ? (lux - mXLux[i]) / dx : 0f;
                return xForIndex(i) + t * (xForIndex(i + 1) - xForIndex(i));
            }
        }
        return xForIndex(n - 1);
    }

    private float normY(float val) {
        double clamped = Math.max(mYMin, Math.min(mYMax, val));
        double lo = Math.log(mYMin);
        double hi = Math.log(mYMax);
        return (float) ((Math.log(clamped) - lo) / (hi - lo));
    }

    private float yForVal(float val) {
        return mPlotRect.bottom - normY(val) * mPlotRect.height();
    }

    private float valForY(float py) {
        float t = (mPlotRect.bottom - py) / mPlotRect.height();
        t = Math.max(0f, Math.min(1f, t));
        double lo = Math.log(mYMin);
        double hi = Math.log(mYMax);
        float raw = (float) Math.exp(lo + t * (hi - lo));
        return roundStep(raw);
    }

    private static float roundStep(float v) {
        return Math.round(v);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        updatePlotRect();
        if (mXLux.length < 2) {
            return;
        }

        // Horizontal Y-grid & labels
        mAxisTextPaint.setTextAlign(Paint.Align.RIGHT);
        Paint.FontMetrics fm = mAxisTextPaint.getFontMetrics();
        float textOffset = -(fm.ascent + fm.descent) / 2f;
        for (float tick : mYTicks) {
            if (tick < mYMin || tick > mYMax) {
                continue;
            }
            float y = yForVal(tick);
            canvas.drawLine(mPlotRect.left, y, mPlotRect.right, y, mGridPaint);
            canvas.drawText(formatShort(tick), mPlotRect.left - dp(6), y + textOffset, mAxisTextPaint);
        }

        // Vertical X-grid & lux labels
        mAxisTextPaint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < mXLux.length; i++) {
            float x = xForIndex(i);
            canvas.drawLine(x, mPlotRect.top, x, mPlotRect.bottom, mGridPaint);
            canvas.drawText(formatLuxLabel(mXLux[i]), x, mPlotRect.bottom + dp(16), mAxisTextPaint);
        }

        // Live ambient lux vertical marker
        if (!Float.isNaN(mLiveLux) && mLiveLux >= 0f) {
            float lx = xForLux(mLiveLux);
            if (!Float.isNaN(lx)) {
                canvas.drawLine(lx, mPlotRect.top, lx, mPlotRect.bottom, mLuxLinePaint);
            }
        }

        // Original factory curve (dashed)
        mLinePath.reset();
        for (int i = 0; i < mOrigY.length; i++) {
            float x = xForIndex(i);
            float y = yForVal(mOrigY[i]);
            if (i == 0) {
                mLinePath.moveTo(x, y);
            } else {
                mLinePath.lineTo(x, y);
            }
        }
        canvas.drawPath(mLinePath, mOrigLinePaint);
        for (int i = 0; i < mOrigY.length; i++) {
            canvas.drawCircle(xForIndex(i), yForVal(mOrigY[i]), dp(2.8f), mOrigDotPaint);
        }

        // Active curve fill & line
        mLinePath.reset();
        mFillPath.reset();
        for (int i = 0; i < mCurrY.length; i++) {
            float x = xForIndex(i);
            float y = yForVal(mCurrY[i]);
            if (i == 0) {
                mLinePath.moveTo(x, y);
                mFillPath.moveTo(x, mPlotRect.bottom);
                mFillPath.lineTo(x, y);
            } else {
                mLinePath.lineTo(x, y);
                mFillPath.lineTo(x, y);
            }
        }
        mFillPath.lineTo(xForIndex(mCurrY.length - 1), mPlotRect.bottom);
        mFillPath.close();
        if (mShaderDirty && mPlotRect.height() > 0f) {
            mCurrFillPaint.setShader(new LinearGradient(
                    0f, mPlotRect.top, 0f, mPlotRect.bottom,
                    MonetTheme.withAlpha(mPrimaryColor, mDark ? 0x52 : 0x42),
                    MonetTheme.withAlpha(mPrimaryColor, 0x04),
                    Shader.TileMode.CLAMP));
            mShaderDirty = false;
        }
        canvas.drawPath(mFillPath, mCurrFillPaint);
        canvas.drawPath(mLinePath, mCurrLinePaint);

        // Active handles
        for (int i = 0; i < mCurrY.length; i++) {
            float x = xForIndex(i);
            float y = yForVal(mCurrY[i]);
            boolean active = (i == mActiveIndex);
            boolean canDrag = mInteractive && mDraggable[i];
            float outerR = active ? dp(8.8f) : (canDrag ? dp(6.2f) : dp(4.2f));
            if (active && canDrag) {
                mHandlePaint.setColor(MonetTheme.withAlpha(mPrimaryColor, 0x38));
                canvas.drawCircle(x, y, outerR + dp(5.5f), mHandlePaint);
            }
            mHandlePaint.setColor(canDrag ? mPrimaryColor : mPrimaryDisabledColor);
            canvas.drawCircle(x, y, outerR + dp(1.5f), mHandleRingPaint);
            canvas.drawCircle(x, y, outerR, mHandlePaint);
            if (canDrag) {
                canvas.drawCircle(x, y, dp(2.2f), mHandleRingPaint);
            }
        }

        // Legend or active tooltip at top
        int tipIdx = mActiveIndex >= 0 ? mActiveIndex : mLastSelectedIndex;
        if (tipIdx >= 0 && tipIdx < mXLux.length) {
            drawTooltip(canvas, tipIdx);
        } else {
            drawLegend(canvas);
        }
    }

    private void drawLegend(Canvas canvas) {
        mAxisTextPaint.setTextAlign(Paint.Align.RIGHT);
        String legend = Float.isNaN(mLiveLux)
                ? "实线: 当前   虚线: 原厂"
                : String.format(Locale.CHINA, "实线: 当前  虚线: 原厂  竖线: %d lux", Math.round(mLiveLux));
        canvas.drawText(legend, mPlotRect.right, dp(18), mAxisTextPaint);
    }

    private void drawTooltip(Canvas canvas, int idx) {
        String text = mTooltipFormatter != null
                ? mTooltipFormatter.format(idx, mXLux[idx], mCurrY[idx])
                : String.format(Locale.CHINA, "%s lux: %s", formatLuxLabel(mXLux[idx]), formatShort(mCurrY[idx]));

        float textW = mTooltipTextPaint.measureText(text);
        float padH = dp(10);
        float boxW = textW + padH * 2;
        float boxH = dp(22);

        float cx = xForIndex(idx);
        float left = Math.max(mPlotRect.left, Math.min(mPlotRect.right - boxW, cx - boxW / 2f));
        float top = dp(4);
        mTooltipRect.set(left, top, left + boxW, top + boxH);
        canvas.drawRoundRect(mTooltipRect, dp(6), dp(6), mTooltipBgPaint);

        Paint.FontMetrics fm = mTooltipTextPaint.getFontMetrics();
        float baseline = mTooltipRect.centerY() - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(text, mTooltipRect.left + padH, baseline, mTooltipTextPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mXLux.length < 2) {
            return false;
        }
        float tx = event.getX();
        float ty = event.getY();

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                int hit = findNearestPoint(tx, ty);
                if (hit < 0) {
                    mLastSelectedIndex = -1;
                    invalidate();
                    return false;
                }
                mLastSelectedIndex = hit;
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (mInteractive && mDraggable[hit]) {
                    cancelDataAnimator();
                    mActiveIndex = hit;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    updatePointAtY(hit, ty);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mActiveIndex >= 0 && mInteractive && mDraggable[mActiveIndex]) {
                    updatePointAtY(mActiveIndex, ty);
                    invalidate();
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (mActiveIndex >= 0) {
                    mActiveIndex = -1;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    invalidate();
                    return true;
                }
                break;
            }
        }
        return super.onTouchEvent(event);
    }

    private int findNearestPoint(float tx, float ty) {
        float maxDist = dp(32);
        int bestIdx = -1;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < mXLux.length; i++) {
            float px = xForIndex(i);
            float py = yForVal(mCurrY[i]);
            float dist = (float) Math.hypot(tx - px, ty - py);
            if (dist <= maxDist && dist < bestDist) {
                bestDist = dist;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private void updatePointAtY(int idx, float py) {
        float val = valForY(py);
        float lo = mYMin;
        float hi = mYMax;
        if (mMonotonic) {
            if (idx > 0) {
                lo = Math.max(lo, mCurrY[idx - 1]);
            }
            if (idx < mCurrY.length - 1) {
                hi = Math.min(hi, mCurrY[idx + 1]);
            }
        }
        val = Math.max(lo, Math.min(hi, val));
        if (val != mCurrY[idx]) {
            mCurrY[idx] = val;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (mListener != null) {
                mListener.onPointChanged(idx, val);
            }
        }
    }

    private static String formatLuxLabel(float lux) {
        if (lux >= 10000f) {
            return String.format(Locale.US, "%dk", Math.round(lux / 1000f));
        }
        return Long.toString(Math.round(lux));
    }

    private static String formatShort(float v) {
        return Long.toString(Math.round(v));
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }
}
