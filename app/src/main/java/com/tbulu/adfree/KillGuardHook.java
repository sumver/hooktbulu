package com.tbulu.adfree;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 启动期「签名校验自杀」拦截器（用于 NPatch 单 APK 模式）。
 *
 * 背景：
 *  - 9.2.8 的签名校验在明文 classes12.dex，可通过 smali 把 kill 调用改 nop；
 *  - 9.2.9 起业务 dex 被百度加固加密，无法直接改 APK 内的 dex；
 *  - 加固解密后，`com.lolaage.tbulu.tools.utils.VS$v$1` 会调用
 *    `o0O0O0O.OooOo.OooO0oO()` → `Process.killProcess(Process.myPid())` 主动杀进程
 *    （9.2.8 为 `o0O0o0.OooOo.OooO0oO()`）。
 *
 * 处理：在 handleLoadPackage 阶段（早于 Application.onCreate / 加固解密）hook
 * `Process.killProcess(int)` 与 `Runtime.exit(int)`，仅当调用栈里出现
 * `com.lolaage.tbulu.tools.utils.VS`、`o0O0O0O.OooOo#OooO0oO`、`o0O0o0.OooOo#OooO0oO`
 * 或 `crashsdk` 时拦截；正常退出不受影响。
 *
 * 该 Hook 在 LSPosed 环境下同样安装，但因官方签名校验通过、不会触发，等价于无操作。
 */
final class KillGuardHook {

    private static final boolean ENABLED = true;
    private static volatile boolean sBlockedLogged;

    private KillGuardHook() {
    }

    static void install() {
        if (!ENABLED) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(android.os.Process.class, "killProcess", int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            maybeBlock(param, "killProcess");
                        }
                    });
            XposedInit.log("KillGuardHook: Process.killProcess hooked");
        } catch (Throwable t) {
            XposedInit.log("KillGuardHook: Process.killProcess hook failed: " + t);
        }
        try {
            XposedHelpers.findAndHookMethod(java.lang.Runtime.class, "exit", int.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            maybeBlock(param, "Runtime.exit");
                        }
                    });
            XposedInit.log("KillGuardHook: Runtime.exit hooked");
        } catch (Throwable t) {
            XposedInit.log("KillGuardHook: Runtime.exit hook failed: " + t);
        }
    }

    private static void maybeBlock(XC_MethodHook.MethodHookParam param, String what) {
        try {
            if (!calledFromSignatureCheck()) {
                return;
            }
            param.setResult(null);
            if (!sBlockedLogged) {
                sBlockedLogged = true;
                XposedInit.log("KillGuard: blocked signature-check self-kill via " + what);
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean calledFromSignatureCheck() {
        for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
            String cn = e.getClassName();
            if (cn == null) {
                continue;
            }
            String mn = e.getMethodName();
            if (cn.startsWith("com.lolaage.tbulu.tools.utils.VS")) {
                return true;
            }
            if (("o0O0O0O.OooOo".equals(cn) || "o0O0o0.OooOo".equals(cn))
                    && "OooO0oO".equals(mn)) {
                return true;
            }
            String lower = cn.toLowerCase();
            if (lower.contains("crashsdk")) {
                return true;
            }
        }
        return false;
    }
}
