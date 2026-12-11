package com.hyperos.luma;

import android.os.IBinder;
import android.os.Parcel;

/**
 * Lightweight Binder IPC helper piggybacking on DisplayManagerService's BinderService.
 */
public final class IpcProtocol {
    public static final int TX_CODE = 0x48424d01;
    public static final String INTERFACE_TOKEN = "com.hyperos.luma.IDisplayHook";
    public static final int PROTOCOL_VERSION = 6;

    public static final int CMD_GET_STATE = 1;
    public static final int CMD_SET_CONFIG = 2;

    public static final class RuntimeState {
        public final int protocolVersion;
        public final FactorConfig config;
        public final float lastLux;
        public final double lastOrigFactor;
        public final double lastEffectiveFactor;
        public final float liveLux;
        public final float screenBrightnessNit;
        public final float sliderPercent;
        public final boolean autoBrightnessEnabled;
        public final DeviceProfile deviceProfile;

        public RuntimeState(
                int protocolVersion,
                FactorConfig config,
                float lastLux,
                double lastOrigFactor,
                double lastEffectiveFactor,
                float liveLux,
                float screenBrightnessNit,
                float sliderPercent,
                boolean autoBrightnessEnabled,
                DeviceProfile deviceProfile) {
            this.protocolVersion = protocolVersion;
            this.config = config;
            this.lastLux = lastLux;
            this.lastOrigFactor = lastOrigFactor;
            this.lastEffectiveFactor = lastEffectiveFactor;
            this.liveLux = liveLux;
            this.screenBrightnessNit = screenBrightnessNit;
            this.sliderPercent = sliderPercent;
            this.autoBrightnessEnabled = autoBrightnessEnabled;
            this.deviceProfile = deviceProfile != null ? deviceProfile : DeviceProfile.createEmpty();
        }
    }

    private IpcProtocol() {
    }

    public static IBinder getDisplayService() {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            return (IBinder) sm.getMethod("getService", String.class).invoke(null, "display");
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static RuntimeState getRuntimeState() {
        IBinder binder = getDisplayService();
        if (binder == null) {
            return null;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(INTERFACE_TOKEN);
            data.writeInt(CMD_GET_STATE);
            if (!binder.transact(TX_CODE, data, reply, 0)) {
                return null;
            }
            reply.readException();
            int version = reply.readInt();
            if (version < 3 || version > PROTOCOL_VERSION) {
                return null;
            }
            FactorConfig cfg = FactorConfig.readFromParcel(reply);
            float lastLux = reply.readFloat();
            double lastOrig = reply.readDouble();
            double lastEff = reply.readDouble();
            float liveLux = Float.NaN;
            float screenNit = Float.NaN;
            float sliderPercent = Float.NaN;
            boolean autoEnabled = false;
            if (version >= 4) {
                liveLux = reply.readFloat();
                screenNit = reply.readFloat();
                sliderPercent = reply.readFloat();
                autoEnabled = reply.readInt() == 1;
            }
            DeviceProfile profile = version >= 6
                    ? DeviceProfile.readFromParcel(reply)
                    : DeviceProfile.createEmpty();
            return new RuntimeState(
                    version, cfg, lastLux, lastOrig, lastEff,
                    liveLux, screenNit, sliderPercent, autoEnabled, profile);
        } catch (Throwable ignored) {
            return null;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    public static boolean pushConfig(FactorConfig config) {
        IBinder binder = getDisplayService();
        if (binder == null || config == null) {
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(INTERFACE_TOKEN);
            data.writeInt(CMD_SET_CONFIG);
            config.writeToParcel(data);
            if (!binder.transact(TX_CODE, data, reply, 0)) {
                return false;
            }
            reply.readException();
            return reply.readInt() == 1;
        } catch (Throwable ignored) {
            return false;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }
}
