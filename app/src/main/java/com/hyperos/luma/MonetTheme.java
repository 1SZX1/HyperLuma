package com.hyperos.luma;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;

/**
 * Resolves built-in Android Material You (Monet) wallpaper-extracted dynamic color tokens
 * without any third-party Material/AppCompat library dependency.
 */
public final class MonetTheme {
    public final boolean dark;

    public final int surface;
    public final int surfaceContainerLow;
    public final int surfaceContainer;
    public final int surfaceContainerHigh;
    public final int surfaceContainerHighest;

    public final int primary;
    public final int onPrimary;
    public final int primaryContainer;
    public final int onPrimaryContainer;

    public final int secondaryContainer;
    public final int onSecondaryContainer;

    public final int tertiary;
    public final int tertiaryContainer;
    public final int onTertiaryContainer;

    public final int onSurface;
    public final int onSurfaceVariant;
    public final int outline;
    public final int outlineVariant;
    public final int rippleControl;

    public final int errorContainer;
    public final int onErrorContainer;

    private MonetTheme(Context ctx) {
        this.dark = (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;

        if (Build.VERSION.SDK_INT >= 34) {
            this.surface = sysColor(ctx, dark ? android.R.color.system_surface_dark : android.R.color.system_surface_light,
                    dark ? 0xFF121316 : 0xFFFBF8FD);
            this.surfaceContainerLow = sysColor(ctx, dark ? android.R.color.system_surface_container_low_dark : android.R.color.system_surface_container_low_light,
                    dark ? 0xFF1A1B20 : 0xFFF5F2F8);
            this.surfaceContainer = sysColor(ctx, dark ? android.R.color.system_surface_container_dark : android.R.color.system_surface_container_light,
                    dark ? 0xFF1E2025 : 0xFFEFECE6);
            this.surfaceContainerHigh = sysColor(ctx, dark ? android.R.color.system_surface_container_high_dark : android.R.color.system_surface_container_high_light,
                    dark ? 0xFF282A30 : 0xFFE9E7EE);
            this.surfaceContainerHighest = sysColor(ctx, dark ? android.R.color.system_surface_container_highest_dark : android.R.color.system_surface_container_highest_light,
                    dark ? 0xFF33353C : 0xFFE3E1E8);

            this.primary = sysColor(ctx, dark ? android.R.color.system_primary_dark : android.R.color.system_primary_light,
                    dark ? 0xFFA8C7FA : 0xFF0B57D0);
            this.onPrimary = sysColor(ctx, dark ? android.R.color.system_on_primary_dark : android.R.color.system_on_primary_light,
                    dark ? 0xFF062E6F : 0xFFFFFFFF);
            this.primaryContainer = sysColor(ctx, dark ? android.R.color.system_primary_container_dark : android.R.color.system_primary_container_light,
                    dark ? 0xFF0842A0 : 0xFFD3E3FD);
            this.onPrimaryContainer = sysColor(ctx, dark ? android.R.color.system_on_primary_container_dark : android.R.color.system_on_primary_container_light,
                    dark ? 0xFFD3E3FD : 0xFF041E49);

            this.secondaryContainer = sysColor(ctx, dark ? android.R.color.system_secondary_container_dark : android.R.color.system_secondary_container_light,
                    dark ? 0xFF3A4857 : 0xFFC2E7FF);
            this.onSecondaryContainer = sysColor(ctx, dark ? android.R.color.system_on_secondary_container_dark : android.R.color.system_on_secondary_container_light,
                    dark ? 0xFFDCE6F5 : 0xFF001D35);

            this.tertiary = sysColor(ctx, dark ? android.R.color.system_tertiary_dark : android.R.color.system_tertiary_light,
                    dark ? 0xFF6DD58C : 0xFF146C2E);
            this.tertiaryContainer = sysColor(ctx, dark ? android.R.color.system_tertiary_container_dark : android.R.color.system_tertiary_container_light,
                    dark ? 0xFF0F5223 : 0xFFC4EED0);
            this.onTertiaryContainer = sysColor(ctx, dark ? android.R.color.system_on_tertiary_container_dark : android.R.color.system_on_tertiary_container_light,
                    dark ? 0xFFC4EED0 : 0xFF072711);

            this.onSurface = sysColor(ctx, dark ? android.R.color.system_on_surface_dark : android.R.color.system_on_surface_light,
                    dark ? 0xFFE3E2E6 : 0xFF1B1B1F);
            this.onSurfaceVariant = sysColor(ctx, dark ? android.R.color.system_on_surface_variant_dark : android.R.color.system_on_surface_variant_light,
                    dark ? 0xFFC4C6D0 : 0xFF44474F);
            this.outline = sysColor(ctx, dark ? android.R.color.system_outline_dark : android.R.color.system_outline_light,
                    dark ? 0xFF8E9099 : 0xFF74777F);
            this.outlineVariant = sysColor(ctx, dark ? android.R.color.system_outline_variant_dark : android.R.color.system_outline_variant_light,
                    dark ? 0xFF44474F : 0xFFC4C6D0);
            this.rippleControl = sysColor(ctx, dark ? android.R.color.system_control_highlight_dark : android.R.color.system_control_highlight_light,
                    dark ? 0x33FFFFFF : 0x1F000000);

            this.errorContainer = sysColor(ctx, dark ? android.R.color.system_error_container_dark : android.R.color.system_error_container_light,
                    dark ? 0xFF8C1D18 : 0xFFF9DEDC);
            this.onErrorContainer = sysColor(ctx, dark ? android.R.color.system_on_error_container_dark : android.R.color.system_on_error_container_light,
                    dark ? 0xFFF9DEDC : 0xFF410E0B);
        } else {
            this.surface = sysColor(ctx, dark ? android.R.color.system_neutral1_900 : android.R.color.system_neutral1_10,
                    dark ? 0xFF121316 : 0xFFFBF8FD);
            this.surfaceContainerLow = sysColor(ctx, dark ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_0,
                    dark ? 0xFF1E2025 : 0xFFFFFFFF);
            this.surfaceContainer = sysColor(ctx, dark ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_50,
                    dark ? 0xFF23252A : 0xFFF3F4F8);
            this.surfaceContainerHigh = sysColor(ctx, dark ? android.R.color.system_neutral2_800 : android.R.color.system_neutral2_100,
                    dark ? 0xFF2C2F36 : 0xFFE8ECF2);
            this.surfaceContainerHighest = sysColor(ctx, dark ? android.R.color.system_neutral2_700 : android.R.color.system_neutral2_200,
                    dark ? 0xFF363A42 : 0xFFDCE1EA);

            this.primary = sysColor(ctx, dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600,
                    dark ? 0xFFA8C7FA : 0xFF0B57D0);
            this.onPrimary = sysColor(ctx, dark ? android.R.color.system_accent1_800 : android.R.color.system_accent1_0,
                    dark ? 0xFF062E6F : 0xFFFFFFFF);
            this.primaryContainer = sysColor(ctx, dark ? android.R.color.system_accent1_700 : android.R.color.system_accent1_100,
                    dark ? 0xFF0842A0 : 0xFFD3E3FD);
            this.onPrimaryContainer = sysColor(ctx, dark ? android.R.color.system_accent1_100 : android.R.color.system_accent1_900,
                    dark ? 0xFFD3E3FD : 0xFF041E49);

            this.secondaryContainer = sysColor(ctx, dark ? android.R.color.system_accent2_700 : android.R.color.system_accent2_100,
                    dark ? 0xFF3A4857 : 0xFFC2E7FF);
            this.onSecondaryContainer = sysColor(ctx, dark ? android.R.color.system_accent2_100 : android.R.color.system_accent2_900,
                    dark ? 0xFFDCE6F5 : 0xFF001D35);

            this.tertiary = sysColor(ctx, dark ? android.R.color.system_accent3_200 : android.R.color.system_accent3_600,
                    dark ? 0xFF6DD58C : 0xFF146C2E);
            this.tertiaryContainer = sysColor(ctx, dark ? android.R.color.system_accent3_700 : android.R.color.system_accent3_100,
                    dark ? 0xFF0F5223 : 0xFFC4EED0);
            this.onTertiaryContainer = sysColor(ctx, dark ? android.R.color.system_accent3_100 : android.R.color.system_accent3_900,
                    dark ? 0xFFC4EED0 : 0xFF072711);

            this.onSurface = sysColor(ctx, dark ? android.R.color.system_neutral1_100 : android.R.color.system_neutral1_900,
                    dark ? 0xFFE3E2E6 : 0xFF1B1B1F);
            this.onSurfaceVariant = sysColor(ctx, dark ? android.R.color.system_neutral2_200 : android.R.color.system_neutral2_700,
                    dark ? 0xFFC4C6D0 : 0xFF44474F);
            this.outline = sysColor(ctx, dark ? android.R.color.system_neutral2_400 : android.R.color.system_neutral2_500,
                    dark ? 0xFF8E9099 : 0xFF74777F);
            this.outlineVariant = sysColor(ctx, dark ? android.R.color.system_neutral2_700 : android.R.color.system_neutral2_200,
                    dark ? 0xFF44474F : 0xFFC4C6D0);
            this.rippleControl = dark ? 0x33FFFFFF : 0x1F000000;

            this.errorContainer = dark ? 0xFF8C1D18 : 0xFFF9DEDC;
            this.onErrorContainer = dark ? 0xFFF9DEDC : 0xFF410E0B;
        }
    }

    public static MonetTheme of(Context ctx) {
        return new MonetTheme(ctx);
    }

    private static int sysColor(Context ctx, int resId, int fallback) {
        try {
            return ctx.getColor(resId);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    public Drawable roundedSurface(int bgColor, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    public Drawable roundedStrokeSurface(int bgColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        gd.setStroke(strokePx, strokeColor);
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    public Drawable rippleSurface(int bgColor, float radiusPx) {
        GradientDrawable content = new GradientDrawable();
        content.setColor(bgColor);
        content.setCornerRadius(radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColorFor(bgColor)), content, null);
    }

    public Drawable rippleStrokeSurface(int bgColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable content = new GradientDrawable();
        content.setColor(bgColor);
        content.setStroke(strokePx, strokeColor);
        content.setCornerRadius(radiusPx);
        return new RippleDrawable(ColorStateList.valueOf(rippleColorFor(bgColor)), content, null);
    }

    private int rippleColorFor(int bgColor) {
        double lum = Color.luminance(bgColor);
        return lum < 0.45d ? 0x33FFFFFF : 0x22000000;
    }
}
