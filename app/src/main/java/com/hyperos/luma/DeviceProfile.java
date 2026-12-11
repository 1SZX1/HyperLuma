package com.hyperos.luma;

import android.os.Parcel;
import java.util.Arrays;

/**
 * Real device brightness parameters captured at runtime from system_server.
 * Contains zero hardcoded fallback device curves; unavailable capabilities are marked explicitly.
 */
public final class DeviceProfile {
    public final boolean hookActive;
    public final boolean hasFirstFactor;
    public final float minNit;
    public final float maxNit;
    public final float firstNitNode;
    public final float secondNitNode;

    public final float[] factorLux;
    public final float[] factorValues;

    public final boolean hasSecondFactor;
    public final float[] secondFactorLux;
    public final float[] secondFactorValues;

    public final float[] logicalBrightnessSet;

    public final boolean hasDefaultCurve;
    public final float origDefNit0;
    public final float origDefLux0;
    public final float origDefNit1;
    public final float origDefLux1;
    public final float origDefNit2;
    public final float origDefLuxMax;

    public DeviceProfile(
            boolean hookActive,
            boolean hasFirstFactor,
            float minNit,
            float maxNit,
            float firstNitNode,
            float secondNitNode,
            float[] factorLux,
            float[] factorValues,
            boolean hasSecondFactor,
            float[] secondFactorLux,
            float[] secondFactorValues,
            float[] logicalBrightnessSet,
            boolean hasDefaultCurve,
            float origDefNit0,
            float origDefLux0,
            float origDefNit1,
            float origDefLux1,
            float origDefNit2,
            float origDefLuxMax) {
        this.hookActive = hookActive;
        this.minNit = sanitizePositiveOrNaN(minNit);
        this.maxNit = sanitizePositiveOrNaN(maxNit);
        this.firstNitNode = sanitizePositiveOrNaN(firstNitNode);
        this.secondNitNode = sanitizePositiveOrNaN(secondNitNode);

        if (hasFirstFactor && isValidCurve(factorLux, factorValues)) {
            this.hasFirstFactor = true;
            this.factorLux = factorLux.clone();
            this.factorValues = factorValues.clone();
        } else {
            this.hasFirstFactor = false;
            this.factorLux = new float[0];
            this.factorValues = new float[0];
        }

        if (hasSecondFactor && isValidCurve(secondFactorLux, secondFactorValues)) {
            this.hasSecondFactor = true;
            this.secondFactorLux = secondFactorLux.clone();
            this.secondFactorValues = secondFactorValues.clone();
        } else {
            this.hasSecondFactor = false;
            this.secondFactorLux = new float[0];
            this.secondFactorValues = new float[0];
        }

        if (logicalBrightnessSet != null && logicalBrightnessSet.length >= 2) {
            this.logicalBrightnessSet = logicalBrightnessSet.clone();
        } else {
            this.logicalBrightnessSet = new float[0];
        }

        boolean validDef = hasDefaultCurve
                && isFinitePositive(origDefLux0)
                && isFinitePositive(origDefLux1)
                && isFinitePositive(origDefLuxMax)
                && origDefLux0 < origDefLux1
                && origDefLux1 < origDefLuxMax
                && isFinitePositive(origDefNit0)
                && isFinitePositive(origDefNit1)
                && isFinitePositive(origDefNit2)
                && origDefNit0 <= origDefNit1
                && origDefNit1 <= origDefNit2;
        if (validDef) {
            this.hasDefaultCurve = true;
            this.origDefNit0 = origDefNit0;
            this.origDefLux0 = origDefLux0;
            this.origDefNit1 = origDefNit1;
            this.origDefLux1 = origDefLux1;
            this.origDefNit2 = origDefNit2;
            this.origDefLuxMax = origDefLuxMax;
        } else {
            this.hasDefaultCurve = false;
            this.origDefNit0 = Float.NaN;
            this.origDefLux0 = Float.NaN;
            this.origDefNit1 = Float.NaN;
            this.origDefLux1 = Float.NaN;
            this.origDefNit2 = Float.NaN;
            this.origDefLuxMax = Float.NaN;
        }
    }

    public static DeviceProfile createEmpty() {
        return new DeviceProfile(
                false,
                false, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                new float[0], new float[0],
                false, new float[0], new float[0],
                new float[0],
                false, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN);
    }

    public DeviceProfile withHookActive(boolean active) {
        return new DeviceProfile(
                active,
                hasFirstFactor, minNit, maxNit, firstNitNode, secondNitNode,
                factorLux, factorValues,
                hasSecondFactor, secondFactorLux, secondFactorValues,
                logicalBrightnessSet,
                hasDefaultCurve, origDefNit0, origDefLux0, origDefNit1, origDefLux1, origDefNit2, origDefLuxMax);
    }

    public DeviceProfile withNitDefaults(
            float defNit0, float defLux0, float defNit1, float defLux1, float defNit2, float defLuxMax) {
        return new DeviceProfile(
                hookActive,
                hasFirstFactor, minNit, maxNit, firstNitNode, secondNitNode,
                factorLux, factorValues,
                hasSecondFactor, secondFactorLux, secondFactorValues,
                logicalBrightnessSet,
                true, defNit0, defLux0, defNit1, defLux1, defNit2, defLuxMax);
    }

    public boolean hasHardwareMinNit() {
        return !Float.isNaN(minNit) && minNit > 0f;
    }

    public boolean hasLogicalRange() {
        return hasHardwareMinNit() && !Float.isNaN(maxNit) && maxNit > minNit;
    }

    public boolean hasSliderTable() {
        return logicalBrightnessSet != null && logicalBrightnessSet.length >= 2;
    }

    public boolean canEstimateActualNit() {
        return hasFirstFactor
                && hasSecondFactor
                && hasLogicalRange()
                && !Float.isNaN(firstNitNode)
                && !Float.isNaN(secondNitNode);
    }

    public double getOriginalFirstFactor(float lux) {
        if (!hasFirstFactor) {
            return Double.NaN;
        }
        return FactorConfig.interpolateCurve(lux, factorLux, factorValues);
    }

    public double evaluateFactoryDefaultLogicalNit(float lux) {
        if (!hasDefaultCurve || !hasLogicalRange()) {
            return Double.NaN;
        }
        return FactorConfig.evaluatePiecewise4(
                lux, origDefNit0, origDefLux0, origDefNit1, origDefLux1, origDefNit2, origDefLuxMax, maxNit);
    }

    public double estimateActualNit(FactorConfig cfg, float lux, double logicalNit) {
        if (!canEstimateActualNit() || Double.isNaN(logicalNit)) {
            return Double.NaN;
        }
        double origFirst = getOriginalFirstFactor(lux);
        double firstFactor = cfg != null ? cfg.evaluate(lux, origFirst) : origFirst;
        double secondFactor = FactorConfig.interpolateCurve(lux, secondFactorLux, secondFactorValues);
        double temp = logicalNit;
        if (logicalNit > firstNitNode && firstNitNode != maxNit) {
            double gamma1 = (firstNitNode - maxNit * secondFactor) / (firstNitNode - maxNit);
            temp = firstNitNode - (firstNitNode - logicalNit) * gamma1;
        }
        if (temp <= secondNitNode && secondNitNode != minNit) {
            double gamma2 = (secondNitNode - minNit * firstFactor) / (secondNitNode - minNit);
            temp = secondNitNode - (secondNitNode - temp) * gamma2;
        }
        return temp;
    }

    public double logicalNitToSliderPercent(double logicalNit) {
        if (!hasSliderTable() || Double.isNaN(logicalNit)) {
            return Double.NaN;
        }
        float[] set = logicalBrightnessSet;
        int last = set.length - 1;
        if (logicalNit <= set[0]) {
            return 0.0d;
        }
        if (logicalNit >= set[last]) {
            return 100.0d;
        }
        double scale = 100.0d / last;
        for (int i = 0; i < last; i++) {
            float lo = set[i];
            float hi = set[i + 1];
            if (logicalNit >= lo && logicalNit <= hi) {
                double frac = hi > lo ? (logicalNit - lo) / (hi - lo) : 0.0d;
                return (i + frac) * scale;
            }
        }
        return 100.0d;
    }

    public float[] unlockAllFactorPoints() {
        float[] out = new float[factorLux.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = 1f;
        }
        return out;
    }

    public float[] scaledFactorPoints(int percent) {
        float[] out = new float[factorValues.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.max(1f, Math.round(factorValues[i] * (percent / 100.0f)));
        }
        return out;
    }

    public float maxFactorValue() {
        float m = 1f;
        for (float v : factorValues) {
            if (v > m) {
                m = v;
            }
        }
        return m;
    }

    public float[] buildDefaultCurveSampleLux(FactorConfig cfg) {
        float lx0 = (cfg != null && isFinitePositive(cfg.defLuxSeg0)) ? cfg.defLuxSeg0 : origDefLux0;
        float lx1 = (cfg != null && isFinitePositive(cfg.defLuxSeg1)) ? cfg.defLuxSeg1 : origDefLux1;
        float lxm = (cfg != null && isFinitePositive(cfg.defLuxMax)) ? cfg.defLuxMax : origDefLuxMax;
        if (!isFinitePositive(lx0) || !isFinitePositive(lx1) || !isFinitePositive(lxm)) {
            return new float[0];
        }
        return new float[]{
                0f,
                Math.max(1f, Math.round(lx0 / 3f)),
                Math.round(lx0),
                Math.round((lx0 + lx1) * 0.25f),
                Math.round((lx0 + lx1) * 0.55f),
                Math.round(lx1),
                Math.round((lx1 + lxm) * 0.4f),
                Math.round(lxm)
        };
    }

    public void writeToParcel(Parcel out) {
        out.writeInt(hookActive ? 1 : 0);
        out.writeInt(hasFirstFactor ? 1 : 0);
        out.writeFloat(minNit);
        out.writeFloat(maxNit);
        out.writeFloat(firstNitNode);
        out.writeFloat(secondNitNode);
        out.writeFloatArray(factorLux);
        out.writeFloatArray(factorValues);
        out.writeInt(hasSecondFactor ? 1 : 0);
        out.writeFloatArray(secondFactorLux);
        out.writeFloatArray(secondFactorValues);
        out.writeFloatArray(logicalBrightnessSet);
        out.writeInt(hasDefaultCurve ? 1 : 0);
        out.writeFloat(origDefNit0);
        out.writeFloat(origDefLux0);
        out.writeFloat(origDefNit1);
        out.writeFloat(origDefLux1);
        out.writeFloat(origDefNit2);
        out.writeFloat(origDefLuxMax);
    }

    public static DeviceProfile readFromParcel(Parcel in) {
        boolean hookActive = in.readInt() != 0;
        boolean hasFirst = in.readInt() != 0;
        float minNit = in.readFloat();
        float maxNit = in.readFloat();
        float firstNode = in.readFloat();
        float secondNode = in.readFloat();
        float[] fLux = in.createFloatArray();
        float[] fVal = in.createFloatArray();
        boolean hasSecond = in.readInt() != 0;
        float[] sLux = in.createFloatArray();
        float[] sVal = in.createFloatArray();
        float[] logicalSet = in.createFloatArray();
        boolean hasDef = in.readInt() != 0;
        float defNit0 = in.readFloat();
        float defLux0 = in.readFloat();
        float defNit1 = in.readFloat();
        float defLux1 = in.readFloat();
        float defNit2 = in.readFloat();
        float defLuxMax = in.readFloat();
        return new DeviceProfile(
                hookActive, hasFirst, minNit, maxNit, firstNode, secondNode,
                fLux, fVal, hasSecond, sLux, sVal, logicalSet,
                hasDef, defNit0, defLux0, defNit1, defLux1, defNit2, defLuxMax);
    }

    public boolean sameAs(DeviceProfile o) {
        if (o == null) {
            return false;
        }
        return hookActive == o.hookActive
                && hasFirstFactor == o.hasFirstFactor
                && floatBitsEq(minNit, o.minNit)
                && floatBitsEq(maxNit, o.maxNit)
                && floatBitsEq(firstNitNode, o.firstNitNode)
                && floatBitsEq(secondNitNode, o.secondNitNode)
                && hasSecondFactor == o.hasSecondFactor
                && hasDefaultCurve == o.hasDefaultCurve
                && floatBitsEq(origDefNit0, o.origDefNit0)
                && floatBitsEq(origDefLux0, o.origDefLux0)
                && floatBitsEq(origDefNit1, o.origDefNit1)
                && floatBitsEq(origDefLux1, o.origDefLux1)
                && floatBitsEq(origDefNit2, o.origDefNit2)
                && floatBitsEq(origDefLuxMax, o.origDefLuxMax)
                && Arrays.equals(factorLux, o.factorLux)
                && Arrays.equals(factorValues, o.factorValues)
                && Arrays.equals(logicalBrightnessSet, o.logicalBrightnessSet);
    }

    private static boolean floatBitsEq(float a, float b) {
        return Float.floatToIntBits(a) == Float.floatToIntBits(b);
    }

    private static boolean isValidCurve(float[] xs, float[] ys) {
        if (xs == null || ys == null || xs.length < 2 || xs.length != ys.length) {
            return false;
        }
        for (int i = 0; i < xs.length; i++) {
            if (!isFinite(xs[i]) || !isFinitePositive(ys[i])) {
                return false;
            }
            if (i > 0 && xs[i] <= xs[i - 1]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isFinite(float v) {
        return !Float.isNaN(v) && !Float.isInfinite(v);
    }

    private static boolean isFinitePositive(float v) {
        return isFinite(v) && v > 0f;
    }

    private static float sanitizePositiveOrNaN(float v) {
        return isFinitePositive(v) ? v : Float.NaN;
    }
}
