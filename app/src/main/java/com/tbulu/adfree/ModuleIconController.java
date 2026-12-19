package com.tbulu.adfree;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

/**
 * 模块 App 自身桌面图标的显示控制。
 *
 * 只作用于 com.sumver.tbulu 的 LAUNCHER Activity（SettingsActivity），
 * 不修改两步路 App 的任何 launcher 组件。
 */
final class ModuleIconController {

    private static final String LOG_TAG = "TbuluAdFree";
    private static final Object LOCK = new Object();

    private ModuleIconController() {
    }

    /**
     * 应用模块桌面图标的显示状态（幂等）。
     */
    static boolean apply(Context context, boolean show) {
        if (context == null) {
            return false;
        }
        Context app = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        if (!Prefs.MODULE_PKG.equals(app.getPackageName())) {
            Log.w(LOG_TAG, "module icon: skipped outside module process ("
                    + app.getPackageName() + ")");
            return false;
        }
        synchronized (LOCK) {
            try {
                PackageManager pm = app.getPackageManager();
                ComponentName launcher = new ComponentName(app.getPackageName(),
                        SettingsActivity.class.getName());
                int desired = show
                        ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
                int before = pm.getComponentEnabledSetting(launcher);
                if (before != desired) {
                    pm.setComponentEnabledSetting(launcher, desired,
                            PackageManager.DONT_KILL_APP);
                }
                int after = pm.getComponentEnabledSetting(launcher);
                Log.i(LOG_TAG, "module icon: " + (show ? "shown" : "hidden")
                        + " (" + launcher.flattenToShortString()
                        + ", state " + before + " -> " + after + ")");
                return after == desired;
            } catch (Throwable t) {
                Log.w(LOG_TAG, "module icon: apply failed (show=" + show + ")", t);
                return false;
            }
        }
    }

}
