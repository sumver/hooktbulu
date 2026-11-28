package com.tbulu.adfree;

import android.app.AndroidAppHelper;
import android.view.View;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 9.3.0 运动水印页净化（分享-运动水印）。
 *
 * 两个独立开关：
 *  1) 隐藏会员横幅：SportWatermarkShareView.Oooo0OO() 负责构建
 *     “开通会员，解锁轨迹水印功能”的 vipBar，直接跳过构建即可。
 *  2) 隐藏右上角「两步路」LOGO：SportWatermarkPreview.onDraw 通过
 *     OooOo00(Canvas, int res, ...) 绘制 sw_logo；拦截该 drawable 即可同时
 *     影响预览和导出的图片。
 *
 * 类/方法名来自 9.3.0 内存脱壳产物；失败只记录日志，不影响分享流程。
 */
final class SportWatermarkPurifyHook {

    private static final String SHARE_VIEW =
            "com.lolaage.tbulu.tools.ui.views.sportwatermark.SportWatermarkShareView";
    private static final String PREVIEW_VIEW =
            "com.lolaage.tbulu.tools.ui.views.sportwatermark.SportWatermarkPreview";
    private static final String BANNER_METHOD = "Oooo0OO";
    private static final String DRAW_METHOD = "OooOo00";
    private static final String LOGO_RES_NAME = "sw_logo";
    /** vipBar 的实际字段名（9.3.0：OooO0o）。 */
    private static final String[] BANNER_FIELDS = {"OooO0o", "vipBar"};

    private static volatile int sLogoResId = -1;

    private SportWatermarkPurifyHook() {
    }

    static void install(ClassLoader cl) {
        installBannerHook(cl);
        installLogoHook(cl);
    }

    private static void installBannerHook(ClassLoader cl) {
        Class<?> cls = findClass(cl, SHARE_VIEW);
        if (cls == null) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(cls, BANNER_METHOD, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (Prefs.isEnabled(Prefs.K_SPORT_WATERMARK_BANNER)) {
                        param.setResult(null);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!Prefs.isEnabled(Prefs.K_SPORT_WATERMARK_BANNER)) {
                        return;
                    }
                    // 兜底：如果横幅已经被构建（例如开关是运行中才打开），直接隐藏。
                    Object bar = getFieldAny(param.thisObject, BANNER_FIELDS);
                    if (bar instanceof View) {
                        ((View) bar).setVisibility(View.GONE);
                    }
                }
            });
            XposedInit.log("SportWatermarkPurifyHook: banner hidden hook installed ("
                    + cls.getSimpleName() + "." + BANNER_METHOD + ")");
        } catch (Throwable t) {
            XposedInit.log("SportWatermarkPurifyHook: banner hook failed: " + t);
        }
    }

    private static void installLogoHook(ClassLoader cl) {
        Class<?> cls = findClass(cl, PREVIEW_VIEW);
        if (cls == null) {
            return;
        }
        try {
            XposedBridge.hookAllMethods(cls, DRAW_METHOD, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Prefs.isEnabled(Prefs.K_SPORT_WATERMARK_LOGO)) {
                        return;
                    }
                    // OooOo00(Canvas, int resource, float x, float y, float width, float height)
                    if (param.args.length != 6 || !(param.args[0] instanceof android.graphics.Canvas)
                            || !(param.args[1] instanceof Integer)) {
                        return;
                    }
                    int logoId = resolveLogoResId();
                    if (logoId != 0 && logoId == (Integer) param.args[1]) {
                        param.setResult(null);
                    }
                }
            });
            XposedInit.log("SportWatermarkPurifyHook: logo hidden hook installed ("
                    + cls.getSimpleName() + "." + DRAW_METHOD + ")");
        } catch (Throwable t) {
            XposedInit.log("SportWatermarkPurifyHook: logo hook failed: " + t);
        }
    }

    private static int resolveLogoResId() {
        int id = sLogoResId;
        if (id >= 0) {
            return id;
        }
        try {
            android.app.Application app = AndroidAppHelper.currentApplication();
            if (app != null) {
                id = app.getResources().getIdentifier(LOGO_RES_NAME, "drawable",
                        XposedInit.TARGET_PKG);
                if (id != 0) {
                    sLogoResId = id;
                    XposedInit.log("SportWatermarkPurifyHook: resolved " + LOGO_RES_NAME
                            + " id = 0x" + Integer.toHexString(id));
                }
            }
        } catch (Throwable ignored) {
        }
        return id;
    }

    private static Object getFieldAny(Object obj, String[] names) {
        for (String name : names) {
            try {
                return XposedHelpers.getObjectField(obj, name);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Class<?> findClass(ClassLoader cl, String name) {
        try {
            return XposedHelpers.findClass(name, cl);
        } catch (Throwable t) {
            XposedInit.log("SportWatermarkPurifyHook: class not found (skip): " + name);
            return null;
        }
    }
}
