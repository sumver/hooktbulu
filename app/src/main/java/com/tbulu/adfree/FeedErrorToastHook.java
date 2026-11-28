package com.tbulu.adfree;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 屏蔽首页推荐流加载失败时的「未知错误」Toast。
 *
 * 触发链（9.3.0 实测）：
 *   GET /v9/home/feed 失败
 *     -> UserAPI$183.onAfterUIThread (OkHttpUtil$1.onError)
 *     -> RecommendFeedController$view$1$1$OooO00o.onAfterUIThread
 *     -> FeedListView$OooO0OO$OooO00o.onAfterUIThread
 *     -> o0O0OO0.OooO0O0.OooOO0("未知错误", false)   // ToastUtil
 *
 * 只拦截“调用栈包含 RecommendFeedController / FeedListView 且文案为未知错误”的 Toast，
 * 其他业务错误提示保持原样。
 */
final class FeedErrorToastHook {

    private static final String TOAST_UTIL = "o0O0OO0.OooO0O0";
    private static final String TEXT_UNKNOWN_ERROR = "未知错误";

    private static volatile boolean sLogged;

    private FeedErrorToastHook() {
    }

    static void install(ClassLoader cl) {
        try {
            Class<?> cls = XposedHelpers.findClass(TOAST_UTIL, cl);
            XposedBridge.hookAllMethods(cls, "OooOO0", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Prefs.isEnabled(Prefs.K_FEED_ERROR_TOAST)) {
                        return;
                    }
                    if (param.args.length == 0 || !TEXT_UNKNOWN_ERROR.equals(param.args[0])) {
                        return;
                    }
                    if (!calledFromRecommendFeed()) {
                        return;
                    }
                    param.setResult(null);
                    if (!sLogged) {
                        sLogged = true;
                        XposedInit.log("FeedErrorToastHook: suppressed home feed '未知错误' toast");
                    }
                }
            });
            XposedInit.log("FeedErrorToastHook installed");
        } catch (Throwable t) {
            XposedInit.log("FeedErrorToastHook install failed: " + t);
        }
    }

    private static boolean calledFromRecommendFeed() {
        for (StackTraceElement e : new Throwable().getStackTrace()) {
            String cn = e.getClassName();
            if (cn == null) {
                continue;
            }
            if (cn.contains("RecommendFeedController") || cn.contains("FeedListView")) {
                return true;
            }
        }
        return false;
    }
}
