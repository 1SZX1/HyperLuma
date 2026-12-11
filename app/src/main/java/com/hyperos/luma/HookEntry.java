package com.hyperos.luma;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Parcel;
import android.os.Process;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * LSPosed hook entry for customizing RefactorBrightnessUtil.getFirstFactor(lux)
 * and RefactorNitController default logical curve dynamically.
 */
public class HookEntry implements IXposedHookLoadPackage {
    private static final String TAG = "[HyperLuma] ";
    private static final String SYSTEM_PACKAGE = "android";
    private static final String MODULE_PACKAGE = "com.hyperos.luma";
    private static final File CONFIG_FILE = new File("/data/system/hyperluma.properties");

    private static volatile FactorConfig sConfig = FactorConfig.createDefault();
    private static volatile DeviceProfile sProfile = DeviceProfile.createEmpty();
    private static volatile boolean sHasPersistedConfig = false;
    private static volatile float sLastLux = Float.NaN;
    private static volatile double sLastOrigFactor = Double.NaN;
    private static volatile double sLastEffectiveFactor = Double.NaN;

    private static final CopyOnWriteArrayList<WeakReference<Object>> sNitControllers = new CopyOnWriteArrayList<>();
    private static volatile WeakReference<Object> sMainDpcImplRef;
    private static volatile boolean sOrigCaptured = false;
    private static volatile float sOrigDefNit0 = Float.NaN;
    private static volatile float sOrigLuxSeg0 = Float.NaN;
    private static volatile float sOrigDefNit30 = Float.NaN;
    private static volatile float sOrigLuxSeg1 = Float.NaN;
    private static volatile float sOrigDefNitMidHigh = Float.NaN;
    private static volatile float sOrigLuxMax = Float.NaN;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!SYSTEM_PACKAGE.equals(lpparam.packageName)) {
            return;
        }
        loadInitialConfig();
        hookRefactorBrightnessUtil(lpparam.classLoader);
        hookRefactorAutoBrightnessAnimator(lpparam.classLoader);
        hookRefactorNitController(lpparam.classLoader);
        hookDisplayPowerControllerImpl(lpparam.classLoader);
        hookDisplayManagerBinder(lpparam.classLoader);
    }

    private void loadInitialConfig() {
        if (!CONFIG_FILE.exists()) {
            sHasPersistedConfig = false;
            sConfig = FactorConfig.createDefault(sProfile);
            XposedBridge.log(TAG + "No persisted config yet, using default");
            return;
        }
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream(CONFIG_FILE)) {
            props.load(fis);
            sConfig = FactorConfig.readFromProperties(props);
            sHasPersistedConfig = true;
            XposedBridge.log(TAG + "Loaded config from " + CONFIG_FILE + ", mode=" + sConfig.mode
                    + ", customDefaultCurve=" + sConfig.customDefaultCurveEnabled);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to read config file, using default: " + t);
            sHasPersistedConfig = false;
            sConfig = FactorConfig.createDefault(sProfile);
        }
    }

    private static void saveConfigToDisk(FactorConfig cfg) {
        Properties props = cfg.toProperties();
        File tmp = new File(CONFIG_FILE.getParentFile(), CONFIG_FILE.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            props.store(fos, "HyperOS Auto Brightness Min Config");
            fos.getFD().sync();
            if (!tmp.renameTo(CONFIG_FILE)) {
                XposedBridge.log(TAG + "Failed to rename temp config file");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to save config file: " + t);
        }
    }

    private void hookRefactorBrightnessUtil(ClassLoader classLoader) {
        Class<?> utilClass = XposedHelpers.findClassIfExists(
                "com.android.server.display.RefactorBrightnessUtil", classLoader);
        if (utilClass == null) {
            XposedBridge.log(TAG + "RefactorBrightnessUtil not found, skipping");
            return;
        }
        captureUtilProfile(utilClass);
        try {
            XposedHelpers.findAndHookMethod(
                    utilClass,
                    "getFirstFactor",
                    float.class,
                    new XC_MethodReplacement() {
                        @Override
                        protected Object replaceHookedMethod(MethodHookParam param) {
                            float lux = ((Number) param.args[0]).floatValue();
                            double origFactor = 1.0d;
                            try {
                                Object origRes = XposedBridge.invokeOriginalMethod(param.method, null, param.args);
                                if (origRes instanceof Number) {
                                    origFactor = ((Number) origRes).doubleValue();
                                }
                            } catch (Throwable t) {
                                XposedBridge.log(TAG + "invokeOriginal getFirstFactor failed: " + t);
                            }
                            double effective = sConfig.evaluate(lux, origFactor);
                            sLastLux = lux;
                            sLastOrigFactor = origFactor;
                            sLastEffectiveFactor = effective;
                            return effective;
                        }
                    });
            XposedBridge.log(TAG + "Hooked RefactorBrightnessUtil.getFirstFactor(float)");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook RefactorBrightnessUtil.getFirstFactor: " + t);
        }
    }

    private void hookRefactorAutoBrightnessAnimator(ClassLoader classLoader) {
        Class<?> animClass = XposedHelpers.findClassIfExists(
                "com.android.server.display.RefactorAutoBrightnessAnimator", classLoader);
        if (animClass == null) {
            return;
        }
        try {
            XposedBridge.hookAllConstructors(animClass, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    FactorConfig cfg = sConfig;
                    if (cfg.mode == FactorConfig.MODE_ORIGINAL) {
                        return;
                    }
                    double initFactor = cfg.evaluate(0f, 1.0d);
                    XposedHelpers.setDoubleField(param.thisObject, "mFactorFirst", initFactor);
                    XposedHelpers.setDoubleField(param.thisObject, "mFactorFirstTarget", initFactor);
                    XposedHelpers.setDoubleField(param.thisObject, "mFactorFirstCurrent", initFactor);
                }
            });
            XposedBridge.log(TAG + "Hooked RefactorAutoBrightnessAnimator constructors");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook RefactorAutoBrightnessAnimator: " + t);
        }
    }

    private void hookRefactorNitController(ClassLoader classLoader) {
        Class<?> nitCtrlClass = XposedHelpers.findClassIfExists(
                "com.android.server.display.RefactorNitController", classLoader);
        if (nitCtrlClass == null) {
            XposedBridge.log(TAG + "RefactorNitController not found");
            return;
        }
        try {
            XposedBridge.hookAllConstructors(nitCtrlClass, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object ctrl = param.thisObject;
                    int displayId = XposedHelpers.getIntField(ctrl, "mDisplayId");
                    if (displayId != 0) {
                        return;
                    }
                    if (!sOrigCaptured) {
                        sOrigDefNit0 = XposedHelpers.getFloatField(ctrl, "mDefNit0");
                        sOrigLuxSeg0 = XposedHelpers.getFloatField(ctrl, "mLuxSeg0");
                        sOrigDefNit30 = XposedHelpers.getFloatField(ctrl, "mDefNit30");
                        sOrigLuxSeg1 = XposedHelpers.getFloatField(ctrl, "mLuxSeg1");
                        sOrigDefNitMidHigh = XposedHelpers.getFloatField(ctrl, "mDefNitMidHigh");
                        sOrigLuxMax = XposedHelpers.getFloatField(ctrl, "mLuxMax");
                        sOrigCaptured = true;
                        sProfile = sProfile.withNitDefaults(
                                sOrigDefNit0, sOrigLuxSeg0, sOrigDefNit30,
                                sOrigLuxSeg1, sOrigDefNitMidHigh, sOrigLuxMax);
                        if (!sHasPersistedConfig) {
                            sConfig = FactorConfig.createDefault(sProfile);
                        }
                    }
                    sNitControllers.add(new WeakReference<>(ctrl));
                    FactorConfig cfg = sConfig;
                    if (cfg.customDefaultCurveEnabled) {
                        applyDefaultCurveToController(ctrl, cfg);
                    }
                }
            });
            XposedBridge.log(TAG + "Hooked RefactorNitController constructors");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook RefactorNitController: " + t);
        }
    }

    private static void applyDefaultCurveToController(Object ctrl, FactorConfig cfg) {
        if (ctrl == null) {
            return;
        }
        if (cfg.customDefaultCurveEnabled) {
            XposedHelpers.setFloatField(ctrl, "mDefNit0", cfg.defNit0);
            XposedHelpers.setFloatField(ctrl, "mLuxSeg0", cfg.defLuxSeg0);
            XposedHelpers.setFloatField(ctrl, "mDefNit30", cfg.defNitSeg0);
            XposedHelpers.setFloatField(ctrl, "mLuxSeg1", cfg.defLuxSeg1);
            XposedHelpers.setFloatField(ctrl, "mDefNitMidHigh", cfg.defNitSeg1);
            XposedHelpers.setFloatField(ctrl, "mLuxMax", cfg.defLuxMax);
        } else if (sOrigCaptured) {
            XposedHelpers.setFloatField(ctrl, "mDefNit0", sOrigDefNit0);
            XposedHelpers.setFloatField(ctrl, "mLuxSeg0", sOrigLuxSeg0);
            XposedHelpers.setFloatField(ctrl, "mDefNit30", sOrigDefNit30);
            XposedHelpers.setFloatField(ctrl, "mLuxSeg1", sOrigLuxSeg1);
            XposedHelpers.setFloatField(ctrl, "mDefNitMidHigh", sOrigDefNitMidHigh);
            XposedHelpers.setFloatField(ctrl, "mLuxMax", sOrigLuxMax);
        }
        XposedHelpers.callMethod(ctrl, "resetDefaultSpline");
        XposedBridge.log(TAG + "Applied default curve to RefactorNitController: custom=" + cfg.customDefaultCurveEnabled);
    }

    private static void applyDefaultCurveToAllControllers(FactorConfig cfg) {
        Iterator<WeakReference<Object>> it = sNitControllers.iterator();
        while (it.hasNext()) {
            WeakReference<Object> ref = it.next();
            Object ctrl = ref.get();
            if (ctrl == null) {
                sNitControllers.remove(ref);
            } else {
                applyDefaultCurveToController(ctrl, cfg);
            }
        }
    }

    private static boolean defaultCurveChanged(FactorConfig a, FactorConfig b) {
        if (a.customDefaultCurveEnabled != b.customDefaultCurveEnabled) {
            return true;
        }
        if (!b.customDefaultCurveEnabled) {
            return false;
        }
        return a.defNit0 != b.defNit0
                || a.defLuxSeg0 != b.defLuxSeg0
                || a.defNitSeg0 != b.defNitSeg0
                || a.defLuxSeg1 != b.defLuxSeg1
                || a.defNitSeg1 != b.defNitSeg1
                || a.defLuxMax != b.defLuxMax;
    }

    private void hookDisplayManagerBinder(ClassLoader classLoader) {
        Class<?> binderClass = XposedHelpers.findClassIfExists(
                "com.android.server.display.DisplayManagerService$BinderService", classLoader);
        if (binderClass == null) {
            XposedBridge.log(TAG + "DisplayManagerService$BinderService not found");
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(
                    binderClass,
                    "onTransact",
                    int.class,
                    Parcel.class,
                    Parcel.class,
                    int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            int code = (int) param.args[0];
                            if (code != IpcProtocol.TX_CODE) {
                                return;
                            }
                            if (!isCallerAuthorized(Binder.getCallingUid())) {
                                return;
                            }
                            Parcel data = (Parcel) param.args[1];
                            Parcel reply = (Parcel) param.args[2];
                            data.enforceInterface(IpcProtocol.INTERFACE_TOKEN);
                            int cmd = data.readInt();
                            if (cmd == IpcProtocol.CMD_GET_STATE) {
                                if (reply != null) {
                                    LiveTelemetry t = readLiveTelemetry();
                                    reply.writeNoException();
                                    reply.writeInt(IpcProtocol.PROTOCOL_VERSION);
                                    sConfig.writeToParcel(reply);
                                    reply.writeFloat(sLastLux);
                                    reply.writeDouble(sLastOrigFactor);
                                    reply.writeDouble(sLastEffectiveFactor);
                                    reply.writeFloat(t.liveLux);
                                    reply.writeFloat(t.screenNit);
                                    reply.writeFloat(t.sliderPercent);
                                    reply.writeInt(t.autoEnabled ? 1 : 0);
                                    sProfile.withHookActive(true).writeToParcel(reply);
                                }
                                param.setResult(true);
                            } else if (cmd == IpcProtocol.CMD_SET_CONFIG) {
                                FactorConfig oldCfg = sConfig;
                                FactorConfig newCfg = FactorConfig.readFromParcel(data);
                                sConfig = newCfg;
                                sHasPersistedConfig = true;
                                saveConfigToDisk(newCfg);
                                if (defaultCurveChanged(oldCfg, newCfg)) {
                                    applyDefaultCurveToAllControllers(newCfg);
                                }
                                XposedBridge.log(TAG + "Updated & persisted config: mode=" + newCfg.mode
                                        + ", customDefaultCurve=" + newCfg.customDefaultCurveEnabled);
                                if (reply != null) {
                                    reply.writeNoException();
                                    reply.writeInt(1);
                                }
                                param.setResult(true);
                            }
                        }
                    });
            XposedBridge.log(TAG + "Hooked DisplayManagerService$BinderService.onTransact for live IPC");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook DisplayManagerService$BinderService.onTransact: " + t);
        }
    }

    private static void captureUtilProfile(Class<?> utilClass) {
        try {
            float minNit = readStaticFloatOrNaN(utilClass, "MIN_NIT");
            float maxNit = readStaticFloatOrNaN(utilClass, "MAX_NIT");
            float firstNode = readStaticFloatOrNaN(utilClass, "FIRST_NIT_NODE");
            float secondNode = readStaticFloatOrNaN(utilClass, "SECOND_NIT_NODE");

            boolean hasFirst = false;
            float[] fLux = new float[0];
            float[] fVal = new float[0];
            float[] firstRaw = readStaticFloatArray(utilClass, "mFactorFirstConfig");
            if (firstRaw != null && firstRaw.length >= 4 && firstRaw.length % 2 == 0) {
                int half = firstRaw.length / 2;
                fLux = new float[half];
                fVal = new float[half];
                System.arraycopy(firstRaw, 0, fLux, 0, half);
                System.arraycopy(firstRaw, half, fVal, 0, half);
                hasFirst = true;
            } else if (XposedHelpers.findMethodExactIfExists(utilClass, "getFirstFactor", float.class) != null) {
                float[] probeLux = new float[]{5f, 30f, 100f, 500f, 1000f, 10000f, 50000f};
                float[] sampled = new float[probeLux.length];
                boolean ok = true;
                for (int i = 0; i < probeLux.length; i++) {
                    try {
                        Object res = XposedHelpers.callStaticMethod(utilClass, "getFirstFactor", probeLux[i]);
                        if (res instanceof Number) {
                            float v = ((Number) res).floatValue();
                            if (!Float.isNaN(v) && !Float.isInfinite(v) && v > 0f) {
                                sampled[i] = v;
                                continue;
                            }
                        }
                        ok = false;
                        break;
                    } catch (Throwable t) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    fLux = probeLux;
                    fVal = sampled;
                    hasFirst = true;
                }
            }

            boolean hasSecond = false;
            float[] sLux = new float[0];
            float[] sVal = new float[0];
            float[] secondRaw = readStaticFloatArray(utilClass, "mFactorSecondConfig");
            if (secondRaw != null && secondRaw.length >= 4 && secondRaw.length % 2 == 0) {
                int half = secondRaw.length / 2;
                sLux = new float[half];
                sVal = new float[half];
                System.arraycopy(secondRaw, 0, sLux, 0, half);
                System.arraycopy(secondRaw, half, sVal, 0, half);
                hasSecond = true;
            } else if (XposedHelpers.findMethodExactIfExists(utilClass, "getSecondFactor", float.class) != null) {
                float[] probeSecLux = new float[]{1f, 30f, 1000f, 3000f, 5000f, 8000f};
                float[] sampled = new float[probeSecLux.length];
                boolean ok = true;
                for (int i = 0; i < probeSecLux.length; i++) {
                    try {
                        Object res = XposedHelpers.callStaticMethod(utilClass, "getSecondFactor", probeSecLux[i]);
                        if (res instanceof Number) {
                            float v = ((Number) res).floatValue();
                            if (!Float.isNaN(v) && !Float.isInfinite(v) && v > 0f) {
                                sampled[i] = v;
                                continue;
                            }
                        }
                        ok = false;
                        break;
                    } catch (Throwable t) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    sLux = probeSecLux;
                    sVal = sampled;
                    hasSecond = true;
                }
            }

            float[] logicalSet = readStaticFloatArray(utilClass, "mLogicalBrightnessSet");
            if (logicalSet == null || logicalSet.length < 2) {
                logicalSet = new float[0];
            }

            sProfile = new DeviceProfile(
                    true,
                    hasFirst, minNit, maxNit, firstNode, secondNode,
                    fLux, fVal, hasSecond, sLux, sVal, logicalSet,
                    sOrigCaptured, sOrigDefNit0, sOrigLuxSeg0, sOrigDefNit30,
                    sOrigLuxSeg1, sOrigDefNitMidHigh, sOrigLuxMax);
            if (!sHasPersistedConfig) {
                sConfig = FactorConfig.createDefault(sProfile);
            }
            XposedBridge.log(TAG + "Captured DeviceProfile: hasFirst=" + sProfile.hasFirstFactor
                    + ", hasDef=" + sProfile.hasDefaultCurve
                    + ", minNit=" + sProfile.minNit
                    + ", maxNit=" + sProfile.maxNit);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to capture DeviceProfile: " + t);
        }
    }

    private static float readStaticFloatOrNaN(Class<?> cls, String name) {
        try {
            float v = XposedHelpers.getStaticFloatField(cls, name);
            if (!Float.isNaN(v) && !Float.isInfinite(v) && v > 0f) {
                return v;
            }
        } catch (Throwable ignored) {
        }
        return Float.NaN;
    }

    private static float[] readStaticFloatArray(Class<?> cls, String name) {
        try {
            Object obj = XposedHelpers.getStaticObjectField(cls, name);
            if (obj instanceof float[]) {
                return (float[]) obj;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void hookDisplayPowerControllerImpl(ClassLoader classLoader) {
        Class<?> dpcImplClass = XposedHelpers.findClassIfExists(
                "com.android.server.display.DisplayPowerControllerImpl", classLoader);
        if (dpcImplClass == null) {
            XposedBridge.log(TAG + "DisplayPowerControllerImpl not found");
            return;
        }
        try {
            XposedBridge.hookAllMethods(dpcImplClass, "init", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object impl = param.thisObject;
                    int displayId = XposedHelpers.getIntField(impl, "mDisplayId");
                    if (displayId == 0) {
                        sMainDpcImplRef = new WeakReference<>(impl);
                        XposedBridge.log(TAG + "Captured main DisplayPowerControllerImpl");
                    }
                }
            });
            XposedBridge.log(TAG + "Hooked DisplayPowerControllerImpl.init");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook DisplayPowerControllerImpl.init: " + t);
        }
    }

    private static final class LiveTelemetry {
        float liveLux = Float.NaN;
        float screenNit = Float.NaN;
        float sliderPercent = Float.NaN;
        boolean autoEnabled = false;
    }

    private static LiveTelemetry readLiveTelemetry() {
        LiveTelemetry t = new LiveTelemetry();
        WeakReference<Object> ref = sMainDpcImplRef;
        Object dpcImpl = ref != null ? ref.get() : null;
        if (dpcImpl != null) {
            try {
                t.autoEnabled = XposedHelpers.getBooleanField(dpcImpl, "mAutoBrightnessEnable");
            } catch (Throwable ignored) {
            }
            try {
                Object luxObj = XposedHelpers.callMethod(dpcImpl, "getCurrentAmbientLux");
                if (luxObj instanceof Number) {
                    float lux = ((Number) luxObj).floatValue();
                    if (!Float.isNaN(lux) && lux >= 0f) {
                        t.liveLux = lux;
                    }
                }
            } catch (Throwable ignored) {
            }
            try {
                Object dpc = XposedHelpers.getObjectField(dpcImpl, "mDisplayPowerController");
                Object ddc = XposedHelpers.getObjectField(dpcImpl, "mDisplayDeviceConfig");
                float backlight = Float.NaN;
                if (dpc != null) {
                    Object powerState = XposedHelpers.callMethod(dpc, "getDisplayPowerState");
                    if (powerState != null) {
                        Object b = XposedHelpers.callMethod(powerState, "getScreenBrightness");
                        if (b instanceof Number) {
                            backlight = ((Number) b).floatValue();
                        }
                    }
                    if (Float.isNaN(backlight) || backlight <= 0f) {
                        Object b = XposedHelpers.callMethod(dpc, "getScreenBrightnessSetting");
                        if (b instanceof Number) {
                            backlight = ((Number) b).floatValue();
                        }
                    }
                }
                if (ddc != null && !Float.isNaN(backlight) && backlight > 0f) {
                    Object nitObj = XposedHelpers.callMethod(ddc, "getNitsFromBacklight", backlight);
                    if (nitObj instanceof Number) {
                        float nit = ((Number) nitObj).floatValue();
                        if (!Float.isNaN(nit) && nit >= 0f) {
                            t.screenNit = nit;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            try {
                Object nitCtrl = XposedHelpers.getObjectField(dpcImpl, "mRefactorNitController");
                if (nitCtrl != null) {
                    Object sv = XposedHelpers.callMethod(nitCtrl, "getCurrentSliderValue");
                    if (sv instanceof Number) {
                        float v = ((Number) sv).floatValue();
                        if (!Float.isNaN(v) && v >= 0f) {
                            t.sliderPercent = Math.max(0f, Math.min(100f, v * 100f));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (Float.isNaN(t.sliderPercent)) {
            for (WeakReference<Object> nRef : sNitControllers) {
                Object ctrl = nRef.get();
                if (ctrl != null) {
                    try {
                        Object sv = XposedHelpers.callMethod(ctrl, "getCurrentSliderValue");
                        if (sv instanceof Number) {
                            float v = ((Number) sv).floatValue();
                            if (!Float.isNaN(v) && v >= 0f) {
                                t.sliderPercent = Math.max(0f, Math.min(100f, v * 100f));
                                break;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return t;
    }

    private static boolean isCallerAuthorized(int callingUid) {
        if (callingUid == Process.SYSTEM_UID || callingUid == 0) {
            return true;
        }
        try {
            Object at = XposedHelpers.callStaticMethod(
                    XposedHelpers.findClass("android.app.ActivityThread", null),
                    "currentActivityThread");
            Context ctx = (Context) XposedHelpers.callMethod(at, "getSystemContext");
            if (ctx == null) {
                return false;
            }
            PackageManager pm = ctx.getPackageManager();
            String[] pkgs = pm.getPackagesForUid(callingUid);
            if (pkgs == null) {
                return false;
            }
            for (String pkg : pkgs) {
                if (MODULE_PACKAGE.equals(pkg)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
