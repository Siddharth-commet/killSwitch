package com.killswitch.android.data.model;

import android.graphics.drawable.Drawable;

/**
 * Installed Android application discovered via PackageManager.
 */
public record InstalledAndroidApp(
        String displayName,
        String packageName,
        Drawable icon,
        boolean systemApp
) {
}
