package com.hyperos.luma;

import android.content.SharedPreferences;
import android.os.Parcel;
import java.util.Properties;

/**
 * Configuration model and evaluation logic for RefactorBrightnessUtil.getFirstFactor(lux)
 * and RefactorNitController default logical curve.
 * Contains no hardcoded device fallback constants.
 */
public final class FactorConfig {
    public static final String PREFS_NAME = "config";

    public static final int MODE_ORIGINAL = 0;
    public static final int MODE_FIXED = 1;
    public static final int MODE_SCALE = 2;
    public static final int MODE_CUSTOM_CURVE = 3;

    private static final String KEY_MODE = "mode";
    private static final String KEY_FIXED_FACTOR = "fixed_factor";
    private static final String KEY_SCALE_FACTOR = "scale_factor";
    private static final String KEY_CLAMP_MIN_ONE = "clamp_min_one";
    private static final String KEY_LUX_POINTS = "lux_points";
    private static final String KEY_FACTOR_POINTS = "factor_points";

    private static final String KEY_DEF_CURVE_ENABLED = "def_curve_enabled";
    private static final String KEY_DEF_NIT_0 = "def_nit_0";
    private static final String KEY_DEF_LUX_SEG0 = "def_lux_seg0";
    private static final String KEY_DEF_NIT_SEG0 = "def_nit_seg0";
    private static final String KEY_DEF_LUX_SEG1 = "def_lux_seg1";
    private static final String KEY_DEF_NIT_SEG1 = "def_nit_seg1";
    private static final String KEY_DEF_LUX_MAX = "def_lux_max";

    public final int mode;
    public final double fixedFactor;
    public final double scaleFactor;
    public final boolean clampMinOne;
    public final float[] luxPoints;
    public final float[] factorPoints;

    public final boolean customDefaultCurveEnabled;
    public final float defNit0;
    public final float defLuxSeg0;
    public final float defNitSeg0;
    public final float defLuxSeg1;
    public final float defNitSeg1;
    public final float defLuxMax;

    public FactorConfig(
            int mode,
            double fixedFactor,
            double scaleFactor,
            boolean clampMinOne,
            float[] luxPoints,
            float[] factorPoints,
            boolean customDefaultCurveEnabled,
            float defNit0,
            float defLuxSeg0,
            float defNitSeg0,
            float defLuxSeg1,
            float defNitSeg1,
            float defLuxMax) {
        this.mode = sanitizeMode(mode);
        this.fixedFactor = sanitizePositive(fixedFactor, 1.0d);
        this.scaleFactor = sanitizePositive(scaleFactor, 1.0d);
        this.clampMinOne = clampMinOne;
        if (isValidCurve(luxPoints, factorPoints)) {
            this.luxPoints = luxPoints.clone();
            this.factorPoints = factorPoints.clone();
        } else {
            this.luxPoints = new float[0];
            this.factorPoints = new float[0];
        }

        boolean validDef = isFinitePositive(defLuxSeg0)
                && isFinitePositive(defLuxSeg1)
                && isFinitePositive(defLuxMax)
                && defLuxSeg0 < defLuxSeg1
                && defLuxSeg1 < defLuxMax
                && isFinitePositive(defNit0)
                && isFinitePositive(defNitSeg0)
                && isFinitePositive(defNitSeg1)
                && defNit0 <= defNitSeg0
                && defNitSeg0 <= defNitSeg1;

        this.customDefaultCurveEnabled = customDefaultCurveEnabled && validDef;
        if (validDef) {
            this.defNit0 = defNit0;
            this.defLuxSeg0 = defLuxSeg0;
            this.defNitSeg0 = defNitSeg0;
            this.defLuxSeg1 = defLuxSeg1;
            this.defNitSeg1 = defNitSeg1;
            this.defLuxMax = defLuxMax;
        } else {
            this.defNit0 = Float.NaN;
            this.defLuxSeg0 = Float.NaN;
            this.defNitSeg0 = Float.NaN;
            this.defLuxSeg1 = Float.NaN;
            this.defNitSeg1 = Float.NaN;
            this.defLuxMax = Float.NaN;
        }
    }

    public static FactorConfig createDefault() {
        return new FactorConfig(
                MODE_ORIGINAL,
                1.0d,
                1.0d,
                true,
                new float[0],
                new float[0],
                false,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN);
    }

    public static FactorConfig createDefault(DeviceProfile profile) {
        if (profile == null) {
            return createDefault();
        }
        return new FactorConfig(
                MODE_ORIGINAL,
                1.0d,
                1.0d,
                true,
                profile.hasFirstFactor ? profile.factorLux : new float[0],
                profile.hasFirstFactor ? profile.factorValues : new float[0],
                false,
                profile.origDefNit0,
                profile.origDefLux0,
                profile.origDefNit1,
                profile.origDefLux1,
                profile.origDefNit2,
                profile.origDefLuxMax);
    }

    public boolean hasValidCurve() {
        return isValidCurve(luxPoints, factorPoints);
    }

    public boolean hasValidDefaultCurveEndpoints() {
        return isFinitePositive(defLuxSeg0)
                && isFinitePositive(defLuxSeg1)
                && isFinitePositive(defLuxMax)
                && defLuxSeg0 < defLuxSeg1
                && defLuxSeg1 < defLuxMax
                && isFinitePositive(defNit0)
                && isFinitePositive(defNitSeg0)
                && isFinitePositive(defNitSeg1)
                && defNit0 <= defNitSeg0
                && defNitSeg0 <= defNitSeg1;
    }

    public double evaluate(float lux, double originalFactor) {
        double safeOrig = sanitizePositive(originalFactor, 1.0d);
        double result;
        switch (mode) {
            case MODE_ORIGINAL:
                return safeOrig;
            case MODE_FIXED:
                result = fixedFactor;
                break;
            case MODE_SCALE:
                result = safeOrig * scaleFactor;
                break;
            case MODE_CUSTOM_CURVE:
                if (!hasValidCurve()) {
                    return safeOrig;
                }
                result = interpolateCurve(lux, luxPoints, factorPoints);
                break;
            default:
                return safeOrig;
        }
        if (Double.isNaN(result) || Double.isInfinite(result)) {
            return safeOrig;
        }
        double floor = clampMinOne ? 1.0d : 0.5d;
        return Math.max(floor, result);
    }

    public double evaluateDefaultLogicalNit(float lux, DeviceProfile profile) {
        if (!customDefaultCurveEnabled || !hasValidDefaultCurveEndpoints()) {
            return profile != null ? profile.evaluateFactoryDefaultLogicalNit(lux) : Double.NaN;
        }
        if (profile == null || !profile.hasLogicalRange()) {
            return Double.NaN;
        }
        return evaluatePiecewise4(lux, defNit0, defLuxSeg0, defNitSeg0, defLuxSeg1, defNitSeg1, defLuxMax, profile.maxNit);
    }

    public static double evaluatePiecewise4(
            float lux, float n0, float lx0, float n1, float lx1, float n2, float lxm, float maxNit) {
        if (Float.isNaN(n0) || Float.isNaN(lx0) || Float.isNaN(n1) || Float.isNaN(lx1)
                || Float.isNaN(n2) || Float.isNaN(lxm) || Float.isNaN(maxNit)) {
            return Double.NaN;
        }
        if (lux <= 0f) {
            return n0;
        }
        if (lux <= lx0) {
            return n0 + ((n1 - n0) * lux) / lx0;
        }
        if (lux <= lx1) {
            return n1 + ((n2 - n1) * (lux - lx0)) / (lx1 - lx0);
        }
        if (lux <= lxm) {
            return n2 + ((maxNit - n2) * (lux - lx1)) / (lxm - lx1);
        }
        return maxNit;
    }

    public static double interpolateCurve(float lux, float[] xs, float[] ys) {
        if (xs == null || ys == null || xs.length == 0 || xs.length != ys.length) {
            return Double.NaN;
        }
        int n = xs.length;
        int i = 0;
        while (i < n && lux > xs[i]) {
            i++;
        }
        if (i <= 0) {
            return ys[0];
        }
        if (i >= n) {
            return ys[n - 1];
        }
        float dx = xs[i] - xs[i - 1];
        if (dx <= 0f) {
            return ys[i];
        }
        float t = (lux - xs[i - 1]) / dx;
        return ys[i - 1] + t * (ys[i] - ys[i - 1]);
    }

    public void writeToParcel(Parcel out) {
        out.writeInt(mode);
        out.writeDouble(fixedFactor);
        out.writeDouble(scaleFactor);
        out.writeInt(clampMinOne ? 1 : 0);
        out.writeFloatArray(luxPoints);
        out.writeFloatArray(factorPoints);
        out.writeInt(customDefaultCurveEnabled ? 1 : 0);
        out.writeFloat(defNit0);
        out.writeFloat(defLuxSeg0);
        out.writeFloat(defNitSeg0);
        out.writeFloat(defLuxSeg1);
        out.writeFloat(defNitSeg1);
        out.writeFloat(defLuxMax);
    }

    public static FactorConfig readFromParcel(Parcel in) {
        int mode = in.readInt();
        double fixed = in.readDouble();
        double scale = in.readDouble();
        boolean clamp = in.readInt() != 0;
        float[] lux = in.createFloatArray();
        float[] factors = in.createFloatArray();
        boolean defEnabled = in.readInt() != 0;
        float defNit0 = in.readFloat();
        float defLuxSeg0 = in.readFloat();
        float defNitSeg0 = in.readFloat();
        float defLuxSeg1 = in.readFloat();
        float defNitSeg1 = in.readFloat();
        float defLuxMax = in.readFloat();
        return new FactorConfig(
                mode, fixed, scale, clamp, lux, factors,
                defEnabled, defNit0, defLuxSeg0, defNitSeg0, defLuxSeg1, defNitSeg1, defLuxMax);
    }

    public void writeToPreferences(SharedPreferences prefs) {
        prefs.edit()
                .putInt(KEY_MODE, mode)
                .putString(KEY_FIXED_FACTOR, Double.toString(fixedFactor))
                .putString(KEY_SCALE_FACTOR, Double.toString(scaleFactor))
                .putBoolean(KEY_CLAMP_MIN_ONE, clampMinOne)
                .putString(KEY_LUX_POINTS, joinFloats(luxPoints))
                .putString(KEY_FACTOR_POINTS, joinFloats(factorPoints))
                .putBoolean(KEY_DEF_CURVE_ENABLED, customDefaultCurveEnabled)
                .putString(KEY_DEF_NIT_0, Float.toString(defNit0))
                .putString(KEY_DEF_LUX_SEG0, Float.toString(defLuxSeg0))
                .putString(KEY_DEF_NIT_SEG0, Float.toString(defNitSeg0))
                .putString(KEY_DEF_LUX_SEG1, Float.toString(defLuxSeg1))
                .putString(KEY_DEF_NIT_SEG1, Float.toString(defNitSeg1))
                .putString(KEY_DEF_LUX_MAX, Float.toString(defLuxMax))
                .apply();
    }

    public static FactorConfig readFromPreferences(SharedPreferences prefs) {
        if (prefs == null) {
            return createDefault();
        }
        int mode = prefs.getInt(KEY_MODE, MODE_ORIGINAL);
        double fixed = parseDoubleOr(prefs.getString(KEY_FIXED_FACTOR, "1.0"), 1.0d);
        double scale = parseDoubleOr(prefs.getString(KEY_SCALE_FACTOR, "1.0"), 1.0d);
        boolean clamp = prefs.getBoolean(KEY_CLAMP_MIN_ONE, true);
        float[] lux = parseFloatsOrEmpty(prefs.getString(KEY_LUX_POINTS, null));
        float[] factors = parseFloatsOrEmpty(prefs.getString(KEY_FACTOR_POINTS, null));
        boolean defEnabled = prefs.getBoolean(KEY_DEF_CURVE_ENABLED, false);
        float dNit0 = parseFloatOrNaN(prefs.getString(KEY_DEF_NIT_0, null));
        float dLux0 = parseFloatOrNaN(prefs.getString(KEY_DEF_LUX_SEG0, null));
        float dNit1 = parseFloatOrNaN(prefs.getString(KEY_DEF_NIT_SEG0, null));
        float dLux1 = parseFloatOrNaN(prefs.getString(KEY_DEF_LUX_SEG1, null));
        float dNit2 = parseFloatOrNaN(prefs.getString(KEY_DEF_NIT_SEG1, null));
        float dLuxM = parseFloatOrNaN(prefs.getString(KEY_DEF_LUX_MAX, null));
        return new FactorConfig(
                mode, fixed, scale, clamp, lux, factors,
                defEnabled, dNit0, dLux0, dNit1, dLux1, dNit2, dLuxM);
    }

    public Properties toProperties() {
        Properties props = new Properties();
        props.setProperty(KEY_MODE, Integer.toString(mode));
        props.setProperty(KEY_FIXED_FACTOR, Double.toString(fixedFactor));
        props.setProperty(KEY_SCALE_FACTOR, Double.toString(scaleFactor));
        props.setProperty(KEY_CLAMP_MIN_ONE, Boolean.toString(clampMinOne));
        props.setProperty(KEY_LUX_POINTS, joinFloats(luxPoints));
        props.setProperty(KEY_FACTOR_POINTS, joinFloats(factorPoints));
        props.setProperty(KEY_DEF_CURVE_ENABLED, Boolean.toString(customDefaultCurveEnabled));
        props.setProperty(KEY_DEF_NIT_0, Float.toString(defNit0));
        props.setProperty(KEY_DEF_LUX_SEG0, Float.toString(defLuxSeg0));
        props.setProperty(KEY_DEF_NIT_SEG0, Float.toString(defNitSeg0));
        props.setProperty(KEY_DEF_LUX_SEG1, Float.toString(defLuxSeg1));
        props.setProperty(KEY_DEF_NIT_SEG1, Float.toString(defNitSeg1));
        props.setProperty(KEY_DEF_LUX_MAX, Float.toString(defLuxMax));
        return props;
    }

    public static FactorConfig readFromProperties(Properties props) {
        if (props == null) {
            return createDefault();
        }
        int mode = (int) parseDoubleOr(props.getProperty(KEY_MODE, "0"), MODE_ORIGINAL);
        double fixed = parseDoubleOr(props.getProperty(KEY_FIXED_FACTOR, "1.0"), 1.0d);
        double scale = parseDoubleOr(props.getProperty(KEY_SCALE_FACTOR, "1.0"), 1.0d);
        boolean clamp = Boolean.parseBoolean(props.getProperty(KEY_CLAMP_MIN_ONE, "true"));
        float[] lux = parseFloatsOrEmpty(props.getProperty(KEY_LUX_POINTS, null));
        float[] factors = parseFloatsOrEmpty(props.getProperty(KEY_FACTOR_POINTS, null));
        boolean defEnabled = Boolean.parseBoolean(props.getProperty(KEY_DEF_CURVE_ENABLED, "false"));
        float dNit0 = parseFloatOrNaN(props.getProperty(KEY_DEF_NIT_0, null));
        float dLux0 = parseFloatOrNaN(props.getProperty(KEY_DEF_LUX_SEG0, null));
        float dNit1 = parseFloatOrNaN(props.getProperty(KEY_DEF_NIT_SEG0, null));
        float dLux1 = parseFloatOrNaN(props.getProperty(KEY_DEF_LUX_SEG1, null));
        float dNit2 = parseFloatOrNaN(props.getProperty(KEY_DEF_NIT_SEG1, null));
        float dLuxM = parseFloatOrNaN(props.getProperty(KEY_DEF_LUX_MAX, null));
        return new FactorConfig(
                mode, fixed, scale, clamp, lux, factors,
                defEnabled, dNit0, dLux0, dNit1, dLux1, dNit2, dLuxM);
    }

    public static String joinFloats(float[] values) {
        if (values == null || values.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            float v = values[i];
            if (v == (long) v) {
                sb.append((long) v);
            } else {
                sb.append(v);
            }
        }
        return sb.toString();
    }

    public static float[] parseFloatListStrict(String text) throws IllegalArgumentException {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("输入不能为空");
        }
        String[] parts = text.replace('，', ',').split(",");
        if (parts.length < 2) {
            throw new IllegalArgumentException("至少需要 2 个节点");
        }
        float[] out = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.isEmpty()) {
                throw new IllegalArgumentException("存在空白项，请检查逗号");
            }
            float v = Float.parseFloat(p);
            if (Float.isNaN(v) || Float.isInfinite(v)) {
                throw new IllegalArgumentException("数值无效: " + p);
            }
            out[i] = v;
        }
        return out;
    }

    private static float[] parseFloatsOrEmpty(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new float[0];
        }
        try {
            return parseFloatListStrict(raw);
        } catch (Exception ignored) {
            return new float[0];
        }
    }

    private static double parseDoubleOr(String raw, double fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static float parseFloatOrNaN(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Float.NaN;
        }
        try {
            float v = Float.parseFloat(raw.trim());
            return (Float.isNaN(v) || Float.isInfinite(v)) ? Float.NaN : v;
        } catch (Exception ignored) {
            return Float.NaN;
        }
    }

    private static boolean isValidCurve(float[] xs, float[] ys) {
        if (xs == null || ys == null || xs.length < 2 || xs.length != ys.length) {
            return false;
        }
        for (int i = 0; i < xs.length; i++) {
            if (Float.isNaN(xs[i]) || Float.isInfinite(xs[i]) || !isFinitePositive(ys[i])) {
                return false;
            }
            if (i > 0 && xs[i] <= xs[i - 1]) {
                return false;
            }
        }
        return true;
    }

    public static boolean isFinitePositive(float v) {
        return !Float.isNaN(v) && !Float.isInfinite(v) && v > 0f;
    }

    private static int sanitizeMode(int mode) {
        if (mode < MODE_ORIGINAL || mode > MODE_CUSTOM_CURVE) {
            return MODE_ORIGINAL;
        }
        return mode;
    }

    private static double sanitizePositive(double value, double fallback) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value <= 0.0d) {
            return fallback;
        }
        return value;
    }
}
