package com.tbulu.adfree;

import android.app.Activity;
import android.app.AndroidAppHelper;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * 广告位 Hook 集合（两步路 9.2.8 / versionCode 1652）。
 *
 * 设计：
 *  - 通用守卫：按 View 类名 / 广告容器资源 id，拦截 addView 与 setVisibility，
 *    任何广告视图一旦挂到界面上或试图显示，一律 GONE + 高度 0；
 *  - 精确拦截：在各广告位的"加载/绑定"入口直接跳过（避免无谓的网络请求与渲染）。
 *
 * 开关：受设置界面「隐藏各类广告」({@link Prefs#K_ADS}) 控制，默认开启；
 * 关闭后所有拦截点直接放行，行为与未装模块一致。
 *
 * 全部 Hook 均做了容错：类/方法不存在时只记录日志，不影响 App 运行。
 */
final class AdsHook {

    /** 广告视图类的完整类名（含子类）。 */
    private static final Set<String> AD_VIEW_CLASSES = new HashSet<>(Arrays.asList(
            // 首页信息流广告条目
            "com.lolaage.tbulu.tools.ui.views.homepage.HomePageAdvertItemView",
            // 资讯列表广告
            "com.lolaage.tbulu.tools.ui.views.horizontal.NewsListADView",
            // 通用列表广告（TopOn 原生）
            "com.lolaage.tbulu.tools.ui.views.adv.list.AListAdView",
            "com.lolaage.tbulu.tools.ui.views.adv.list.TakuListAdView",
            // 多页面轮播横幅广告
            "com.lolaage.tbulu.tools.ui.views.adv.AdvScrollView",
            // 出游详情顶部广告
            "com.lolaage.tbulu.tools.ui.views.adv.OutingTopImageAdView",
            // 开屏 / 插屏
            "com.lolaage.tbulu.tools.ui.views.adv.splash.ASplashAdView",
            "com.lolaage.tbulu.tools.ui.views.adv.splash.TakuAdView",
            "com.lolaage.tbulu.tools.ui.views.adv.splash.TakuInterstitialAdView",
            "com.lolaage.tbulu.tools.ui.views.TbuluAdView",
            // 运动记录页广告
            "com.lolaage.tbulu.tools.ui.views.SportRecordAdDataView",
            "com.lolaage.tbulu.tools.ui.activity.sport.SportRecordAdView"
    ));

    /** 广告容器资源 id（运行时动态解析，避免硬编码资源编号）。 */
    private static final String[] AD_CONTAINER_ID_NAMES = {
            "flAdContainer", // 开屏广告容器
            "rlTbuluAd",     // 运动记录页广告容器
            "vBannerAD",     // 运动记录页 banner 容器
            "vAdvSroll",     // 运动记录页轮播广告
            "vNativeAD"      // 信息流原生广告容器
    };

    private static volatile Set<Integer> sAdContainerIds;
    private static final Set<String> sLoggedClasses = new HashSet<>();

    private AdsHook() {
    }

    /** 设置开关：隐藏各类广告（默认开启）。 */
    private static boolean enabled() {
        return Prefs.isEnabled(Prefs.K_ADS);
    }

    static void install(ClassLoader cl, TargetProfile profile) {
        installViewGuards();
        installSplash(cl, profile);
        installFeedAd(cl);
        installListAds(cl);
        installAdvScroll(cl);
        installNewsAd(cl);
        installSportPage(cl);
        installOutingAd(cl);
        installAdvDialog(cl);
        installInterstitial(cl);
        XposedInit.log("AdsHook installed.");
    }

    /* ============================ 通用守卫 ============================ */

    private static void installViewGuards() {
        // 1) 广告视图一旦被加到任何容器：GONE + 高度 0
        XposedHelpers.findAndHookMethod(ViewGroup.class, "addView",
                View.class, int.class, ViewGroup.LayoutParams.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!enabled()) {
                            return;
                        }
                        try {
                            if (param.args[0] instanceof View && isAdView((View) param.args[0])) {
                                hideAdView((View) param.args[0]);
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                });

        // 2) 任何试图把广告视图设为可见的调用：改写为 GONE
        XposedHelpers.findAndHookMethod(View.class, "setVisibility", int.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!enabled()) {
                    return;
                }
                try {
                    if (!(param.thisObject instanceof View)) {
                        return;
                    }
                    View v = (View) param.thisObject;
                    int want = (Integer) param.args[0];
                    if (want == View.GONE) {
                        return;
                    }
                    if (isAdView(v) || isAdContainerId(v.getId())) {
                        param.args[0] = View.GONE;
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static boolean isAdView(View v) {
        Class<?> c = v.getClass();
        String cn = c.getName();
        if (!cn.startsWith("com.lolaage")) {
            return false;
        }
        while (c != null) {
            if (AD_VIEW_CLASSES.contains(c.getName())) {
                if (sLoggedClasses.add(c.getName())) {
                    XposedInit.log("ad view detected: " + c.getName());
                }
                return true;
            }
            c = c.getSuperclass();
        }
        return false;
    }

    private static boolean isAdContainerId(int id) {
        if (id == 0 || sAdContainerIds == null) {
            resolveAdContainerIds();
        }
        return sAdContainerIds != null && sAdContainerIds.contains(id);
    }

    private static void resolveAdContainerIds() {
        if (sAdContainerIds != null) {
            return;
        }
        try {
            Resources res = AndroidAppHelper.currentApplication().getResources();
            Set<Integer> ids = new HashSet<>();
            for (String name : AD_CONTAINER_ID_NAMES) {
                int id = res.getIdentifier(name, "id", XposedInit.TARGET_PKG);
                if (id != 0) {
                    ids.add(id);
                }
            }
            sAdContainerIds = ids;
            XposedInit.log("ad container ids resolved: " + ids.size());
        } catch (Throwable t) {
            // Application 尚未就绪时保持 null，下次再解析
        }
    }

    /** 隐藏广告视图：GONE + 高度 0（移除 RecyclerView/Flex 布局中占位）。 */
    static void hideAdView(View v) {
        try {
            if (v.getVisibility() != View.GONE) {
                v.setVisibility(View.GONE);
            }
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && lp.height != 0) {
                lp.height = 0;
                v.setLayoutParams(lp);
            }
        } catch (Throwable ignored) {
        }
    }

    /* ============================ 开屏广告 ============================ */

    private static final String WELCOME_FRAGMENT =
            "com.lolaage.tbulu.tools.ui.fragment.WelcomeNormalFragment";
    private static final String WELCOME_ACTIVITY =
            "com.lolaage.tbulu.tools.ui.activity.WelcomeActivity";
    /** 开屏广告容器 id（WelcomeNormalFragment / fragment_welcome_normal.xml）。 */
    private static final String SPLASH_CONTAINER_ID_NAME = "flAdContainer";

    /**
     * 9.3.0 起开屏链路修复（核心）：
     *
     * 旧实现直接 hook Oooo0()/Oooo0O0() 并调用 OooOoo() 后 setResult(null)。
     * OooOoo() 是 9.2.x 的“跳过/回调进入主界面”方法名；9.3.0 若该短名漂移，
     * callMethod 会抛异常，但旧代码仍然 setResult(null) 阻断了原展示方法，
     * 导致 mWelcomeSkipListener 永远不会被回调 → 开屏页一直卡住。
     *
     * 新实现的原则：**任何阻断原方法的操作，必须确认“进入主界面”回调已经触发**。
     *  1) 首选 AdConfigManager.isNeedShowSplashAdThisTime()=false，让 App 自己走
     *     “本次无广告”分支（该分支内部调用它自己的跳过方法，不依赖我们的混淆名）；
     *  2) 展示方法改为 before/after 两次尝试，只有 skipSplash() 确认已通知
     *     mWelcomeSkipListener 时才 setResult(null)，否则放行原流程（最坏情况是
     *     广告继续显示，但绝不会卡死）；
     *  3) skipSplash() 不再依赖 OooOoo()：通过反射找到 Fragment 里唯一的
     *     “(boolean)->void” 监听器接口字段（mWelcomeSkipListener）并直接回调，
     *     等价于用户点“跳过”；OooOoo() 仅作为旧版兜底候选；
     *  4) 额外的 WelcomeActivity 看门狗：即使 Hook 安装晚于开屏、或上述名字全部
     *     漂移，也会在 3.5s 后直接回调监听器，保证能离开开屏页。
     */
    /** 版本档案给出的开屏跳过候选；看门狗在 install 之前也会用到（默认 9.3.0 优先）。 */
    private static volatile String[] sSplashSkipMethods = {"OooOooo", "OooOoo"};

    private static void installSplash(ClassLoader cl, TargetProfile profile) {
        if (profile != null && profile.splashSkipMethods != null) {
            sSplashSkipMethods = profile.splashSkipMethods;
        }
        Class<?> fragment = findClassSafe(cl, WELCOME_FRAGMENT);
        if (fragment != null) {
            boolean hookedAny = false;
            if (profile != null && profile.splashShowMethods != null) {
                for (String method : profile.splashShowMethods) {
                    // 只挂“无参 void”的展示入口。9.3.0 的 Oooo0O0 是监听器 setter（1 参），
                    // Oooo0 是 EventUtil.post；旧版把这两个当展示入口阻断，是卡开屏的直接原因。
                    if (hookNoArgVoid(fragment, method, method)) {
                        hookedAny = true;
                    }
                }
            }
            if (!hookedAny) {
                XposedInit.log("AdsHook: no splash show method matched; "
                        + "config gate + watchdog will handle it");
            }
        } else {
            XposedInit.log("AdsHook: WelcomeNormalFragment not found; splash hooks skipped "
                    + "(watchdog still active)");
        }

        // 兜底：广告配置层直接判定"本次不展示开屏广告"
        Class<?> cfg = findClassSafe(cl, "com.lolaage.tbulu.tools.business.managers.AdConfigManager");
        if (cfg != null) {
            hookAllSafe(cfg, "isNeedShowSplashAdThisTime", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled()) {
                        return;
                    }
                    // 只对 boolean 返回值生效，避免新版本同名重载被误改
                    if (param.method instanceof java.lang.reflect.Method
                            && ((java.lang.reflect.Method) param.method).getReturnType() != boolean.class) {
                        return;
                    }
                    param.setResult(false);
                }
            });
        } else {
            XposedInit.log("AdsHook: AdConfigManager not found; splash config gate skipped "
                    + "(listener skip + watchdog still active)");
        }
    }

    /**
     * 精确 hook 一个“无参 void”方法。before 阶段先尝试安全跳过；
     * 只有确认已触发 App 自己的“进入主界面”回调，才阻断原广告展示方法。
     */
    private static boolean hookNoArgVoid(Class<?> cls, String methodName, String label) {
        java.lang.reflect.Method target = null;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(methodName) && m.getParameterTypes().length == 0
                    && m.getReturnType() == void.class) {
                target = m;
                break;
            }
        }
        if (target == null) {
            XposedInit.log("AdsHook: splash method not found (skip): " + methodName);
            return false;
        }
        try {
            XposedBridge.hookMethod(target, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (enabled() && skipSplash(param.thisObject)) {
                        param.setResult(null);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    // before 未成功时再试一次（监听器在展示方法执行后才就绪的版本）；
                    // 这里绝不 setResult，原方法已经执行完，最坏也只是广告继续显示。
                    if (enabled()) {
                        skipSplash(param.thisObject);
                    }
                }
            });
            XposedInit.log("hooked " + cls.getSimpleName() + "." + methodName
                    + " (" + label + ")");
            return true;
        } catch (Throwable t) {
            XposedInit.log("AdsHook: hook " + methodName + " failed: " + t);
            return false;
        }
    }

    /**
     * 开屏早期兜底：不依赖任何业务类/混淆名，在 handleLoadPackage 阶段即可安装。
     * 挂在框架 Activity.onResume 上，只对 WelcomeActivity 生效。
     */
    static void installEarlyGuard() {
        try {
            XposedBridge.hookAllMethods(Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Activity)) {
                        return;
                    }
                    String cn = param.thisObject.getClass().getName();
                    if (cn.equals(WELCOME_ACTIVITY) || cn.endsWith(".WelcomeActivity")) {
                        scheduleSplashWatchdog((Activity) param.thisObject);
                    }
                }
            });
            XposedInit.log("splash watchdog installed (early, framework Activity.onResume)");
        } catch (Throwable t) {
            XposedInit.log("splash watchdog install failed: " + t);
        }
    }

    private static final Map<Activity, Boolean> sWatchdogPosted =
            Collections.synchronizedMap(new WeakHashMap<Activity, Boolean>());
    private static final long SPLASH_WATCHDOG_DELAY_MS = 3500L;

    /**
     * 开屏看门狗：WelcomeActivity 出现 3.5s 后，如果开屏 Fragment 仍在，
     * 直接回调它的 mWelcomeSkipListener，强制离开开屏页。幂等、可安全重复调用。
     */
    private static void scheduleSplashWatchdog(final Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (sWatchdogPosted.put(activity, Boolean.TRUE) != null) {
            return; // 同一个 Activity 只排一次
        }
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    if (!enabled()) {
                        return;
                    }
                    Object fm = XposedHelpers.callMethod(activity, "getSupportFragmentManager");
                    Object listObj = XposedHelpers.callMethod(fm, "getFragments");
                    if (!(listObj instanceof List)) {
                        return;
                    }
                    boolean sawSplash = false;
                    for (Object f : (List<?>) listObj) {
                        if (f == null || !isSplashFragment(f)) {
                            continue;
                        }
                        sawSplash = true;
                        if (skipSplash(f)) {
                            XposedInit.log("splash watchdog: skipped after "
                                    + SPLASH_WATCHDOG_DELAY_MS + "ms");
                            return;
                        }
                    }
                    if (sawSplash) {
                        // 连监听器都找不到时的最后保险：直接触发 WelcomeActivity
                        // 自带的“离开开屏页”流程（正常进入登录/主界面）。
                        forceLeaveSplash(activity);
                    }
                } catch (Throwable t) {
                    XposedInit.log("splash watchdog failed: " + t);
                }
            }
        }, SPLASH_WATCHDOG_DELAY_MS);
    }

    /** 判断 Fragment 是否是开屏广告页（类名含 Welcome，或视图内存在 flAdContainer）。 */
    private static boolean isSplashFragment(Object fragment) {
        try {
            String cn = fragment.getClass().getName();
            if (cn.contains("Welcome")) {
                return true;
            }
            Object viewObj = XposedHelpers.callMethod(fragment, "getView");
            if (viewObj instanceof View) {
                int id = resolveSplashContainerId();
                return id != 0 && ((View) viewObj).findViewById(id) != null;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static volatile int sSplashContainerId = -1;

    private static int resolveSplashContainerId() {
        if (sSplashContainerId >= 0) {
            return sSplashContainerId;
        }
        try {
            android.app.Application app = AndroidAppHelper.currentApplication();
            if (app != null) {
                sSplashContainerId = app.getResources().getIdentifier(
                        SPLASH_CONTAINER_ID_NAME, "id", XposedInit.TARGET_PKG);
            }
        } catch (Throwable ignored) {
        }
        return sSplashContainerId == -1 ? 0 : sSplashContainerId;
    }

    /** 已成功跳过的 Fragment（WeakHashMap：Fragment 销毁后自动释放）。 */
    private static final Map<Object, Boolean> sSkippedSplash =
            Collections.synchronizedMap(new WeakHashMap<Object, Boolean>());

    /**
     * 安全跳过开屏：返回 true 表示已确认触发 App 自己的“进入主界面”回调。
     * 返回 false 时调用方必须放行原流程，绝不能阻断。
     */
    private static boolean skipSplash(Object fragment) {
        if (!enabled() || fragment == null) {
            return false;
        }
        if (sSkippedSplash.containsKey(fragment)) {
            return true;
        }
        boolean notified = invokeSplashSkipListener(fragment);
        if (notified) {
            sSkippedSplash.put(fragment, Boolean.TRUE);
            XposedInit.log("splash ad skipped");
        }
        return notified;
    }

    /**
     * 不依赖 OooOoo() 的跳过实现：直接回调 Fragment 的 (boolean)->void 监听器字段。
     * 这是 9.3.0 卡开屏的根因修复点。
     */
    private static boolean invokeSplashSkipListener(Object fragment) {
        boolean notified = false;
        Class<?> cls = fragment.getClass();
        // 第一优先：接口是当前 Fragment 自己的内部接口（如 WelcomeNormalFragment$OooO0O0），
        // 最可能是 mWelcomeSkipListener；找不到再退回任意 (boolean)->void 接口字段。
        Field fallbackField = null;
        Method fallbackCb = null;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                Class<?> ft = f.getType();
                // 跳过监听器是 Kotlin 接口，只认 interface，
                // 避免误命中 View 的 setSkippable(boolean) 等普通类方法。
                if (!ft.isInterface()) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object listener = f.get(fragment);
                    if (listener == null) {
                        continue;
                    }
                    Method cb = findBooleanCallback(ft);
                    if (cb == null) {
                        continue;
                    }
                    if (ft.getEnclosingClass() == c) {
                        cb.setAccessible(true);
                        cb.invoke(listener, Boolean.TRUE);
                        notified = true;
                        XposedInit.log("splash skip listener invoked: " + f.getName()
                                + " (" + ft.getName() + ")");
                        break;
                    }
                    if (fallbackField == null) {
                        fallbackField = f;
                        fallbackCb = cb;
                    }
                } catch (Throwable t) {
                    XposedInit.log("splash listener invoke failed (" + f.getName() + "): " + t);
                }
            }
            if (notified) {
                break;
            }
        }
        if (!notified && fallbackField != null) {
            try {
                fallbackField.setAccessible(true);
                Object listener = fallbackField.get(fragment);
                if (listener != null) {
                    fallbackCb.setAccessible(true);
                    fallbackCb.invoke(listener, Boolean.TRUE);
                    notified = true;
                    XposedInit.log("splash skip listener invoked (fallback): "
                            + fallbackField.getName() + " (" + fallbackField.getType().getName() + ")");
                }
            } catch (Throwable t) {
                XposedInit.log("splash listener invoke failed (fallback): " + t);
            }
        }

        // 兜底：按版本档案调用真正的跳过方法（9.2.x=OooOoo，9.3.0=OooOooo）。
        // 注意不能盲调 OooOoo：9.3.0 中它是“广告类型判断”，调用它不会跳过。
        if (!notified) {
            for (String name : sSplashSkipMethods) {
                try {
                    Method m = findNoArgMethod(cls, name);
                    if (m == null || m.getReturnType() != void.class) {
                        continue;
                    }
                    m.setAccessible(true);
                    m.invoke(fragment);
                    // 验证确实进入“广告流程已关闭”状态，避免 9.3.0 的 OooOoo（决策方法）
                    // 或 9.2.9 的 OooOooo（展示自家广告）被误当成跳过。
                    if (isSplashFlowClosed(fragment)) {
                        notified = true;
                        XposedInit.log("splash skip via " + name + "() (profile path)");
                        break;
                    }
                } catch (Throwable t) {
                    XposedInit.log("splash skip " + name + "() failed: " + t);
                }
            }
        }

        if (notified) {
            // 标记广告流程已关闭（adFlowClosed/isHaveShowOurAd），避免后续广告回调再次进入。
            markSplashFlowClosed(cls, fragment);
            hideSplashAdContainer(fragment);
        }
        return notified;
    }

    private static Method findBooleanCallback(Class<?> iface) {
        for (Method m : iface.getMethods()) {
            Class<?>[] ps = m.getParameterTypes();
            if (ps.length == 1 && ps[0] == boolean.class && m.getReturnType() == void.class) {
                return m;
            }
        }
        return null;
    }

    private static Method findNoArgMethod(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(name) && m.getParameterTypes().length == 0) {
                    return m;
                }
            }
        }
        return null;
    }

    /** 读取 Fragment 的 adFlowClosed 状态（9.2.x/9.3.0 运行时字段名均为 OooOOOO）。 */
    private static boolean isSplashFlowClosed(Object fragment) {
        for (Class<?> c = fragment.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType() != boolean.class) {
                    continue;
                }
                String n = f.getName();
                if ("OooOOOO".equals(n) || "adFlowClosed".equals(n)) {
                    try {
                        f.setAccessible(true);
                        return f.getBoolean(fragment);
                    } catch (Throwable ignored) {
                        return true; // 字段不可读时不做二次猜测，按成功处理
                    }
                }
            }
        }
        return true; // 找不到字段的未知版本：按成功处理，避免重复调用
    }

    /** 最后保险：调用 WelcomeActivity 自身的离开开屏流程（9.2.x 名为 OoooO / Oooo000）。 */
    private static void forceLeaveSplash(Activity activity) {
        for (String name : new String[]{"OoooO", "Oooo000", "OoooOO0"}) {
            try {
                Method m = findNoArgMethod(activity.getClass(), name);
                if (m == null || m.getReturnType() != void.class) {
                    continue;
                }
                m.setAccessible(true);
                m.invoke(activity);
                XposedInit.log("splash watchdog: forced leave via " + name + "()");
                return;
            } catch (Throwable t) {
                XposedInit.log("splash watchdog: " + name + "() failed: " + t);
            }
        }
        XposedInit.log("splash watchdog: no compatible leave method found");
    }

    private static void markSplashFlowClosed(Class<?> cls, Object fragment) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                int mod = f.getModifiers();
                if (Modifier.isStatic(mod) || Modifier.isFinal(mod) || f.getType() != boolean.class) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    f.setBoolean(fragment, true);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void hideSplashAdContainer(Object fragment) {
        try {
            Object viewObj = XposedHelpers.callMethod(fragment, "getView");
            if (!(viewObj instanceof View)) {
                return;
            }
            int id = resolveSplashContainerId();
            if (id == 0) {
                return;
            }
            View container = ((View) viewObj).findViewById(id);
            if (container != null) {
                hideAdView(container);
            }
        } catch (Throwable ignored) {
        }
    }

    /* ============================ 首页信息流广告 ============================ */

    private static void installFeedAd(ClassLoader cl) {
        // multitype 适配器条目：convert 时直接跳过并隐藏条目视图
        Class<?> general = findClassSafe(cl, "com.lolaage.tbulu.tools.list.multitype.HomePageAdvertGeneral");
        if (general != null) {
            hookAllSafe(general, "OooO0Oo", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled()) {
                        return;
                    }
                    try {
                        Object holder = param.args[0];
                        Object viewObj = XposedHelpers.callMethod(holder, "OooO0OO");
                        if (viewObj instanceof View) {
                            hideAdView((View) viewObj);
                        }
                    } catch (Throwable ignored) {
                    }
                    if (isVoidReturn(param)) {
                        param.setResult(null);
                    }
                }
            });
        }

        // 条目视图本体：兜底拦截数据绑定
        Class<?> itemView = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.views.homepage.HomePageAdvertItemView");
        if (itemView != null) {
            hookAllSafe(itemView, "setData", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled()) {
                        return;
                    }
                    if (param.thisObject instanceof View) {
                        hideAdView((View) param.thisObject);
                    }
                    if (isVoidReturn(param)) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    /* ============================ 列表广告 ============================ */

    private static void installListAds(ClassLoader cl) {
        // TakuListAdView.OooO0O0() = 检查并加载/展示 TopOn 原生列表广告
        Class<?> takuList = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.views.adv.list.TakuListAdView");
        if (takuList != null) {
            hookAllSafe(takuList, "OooO0O0", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled()) {
                        return;
                    }
                    if (param.thisObject instanceof View) {
                        hideAdView((View) param.thisObject);
                    }
                    if (isVoidReturn(param)) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    /* ============================ 轮播横幅广告（多页面） ============================ */

    private static void installAdvScroll(ClassLoader cl) {
        Class<?> adv = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.views.adv.AdvScrollView");
        if (adv == null) {
            return;
        }
        // 数据入口：跳过 + 自身隐藏
        hookAllSafe(adv, "setDatas", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!enabled()) {
                    return;
                }
                if (param.thisObject instanceof View) {
                    hideAdView((View) param.thisObject);
                }
                if (isVoidReturn(param)) {
                    param.setResult(null);
                }
            }
        });
        // 该类重写了 setVisibility，单独守卫
        hookAllSafe(adv, "setVisibility", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (enabled()) {
                    param.args[0] = View.GONE;
                }
            }
        });
    }

    /* ============================ 资讯列表广告 ============================ */

    private static void installNewsAd(ClassLoader cl) {
        Class<?> news = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.views.horizontal.NewsListADView");
        if (news == null) {
            return;
        }
        hookAllSafe(news, "setDatas", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!enabled()) {
                    return;
                }
                if (param.thisObject instanceof View) {
                    hideAdView((View) param.thisObject);
                }
                if (isVoidReturn(param)) {
                    param.setResult(null);
                }
            }
        });
        hookAllSafe(news, "setVisibility", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (enabled()) {
                    param.args[0] = View.GONE;
                }
            }
        });
    }

    /* ============================ 运动记录页广告 ============================ */

    private static void installSportPage(ClassLoader cl) {
        Class<?> sportData = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.views.SportRecordAdDataView");
        if (sportData != null) {
            hookAllSafe(sportData, "OooO0O0", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled()) {
                        return;
                    }
                    if (param.thisObject instanceof View) {
                        hideAdView((View) param.thisObject);
                    }
                    if (isVoidReturn(param)) {
                        param.setResult(null);
                    }
                }
            });
        }

        Class<?> sportAd = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.activity.sport.SportRecordAdView");
        if (sportAd != null) {
            hookAllSafe(sportAd, "setData", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled()) {
                        return;
                    }
                    if (param.thisObject instanceof View) {
                        hideAdView((View) param.thisObject);
                    }
                    if (isVoidReturn(param)) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    /* ============================ 出游详情顶部广告 ============================ */

    private static void installOutingAd(ClassLoader cl) {
        Class<?> outing = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.views.adv.OutingTopImageAdView");
        if (outing != null) {
            hookAllSafe(outing, "setData", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled()) {
                        return;
                    }
                    if (param.thisObject instanceof View) {
                        hideAdView((View) param.thisObject);
                    }
                    if (isVoidReturn(param)) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    /* ============================ 弹窗广告 ============================ */

    private static void installAdvDialog(ClassLoader cl) {
        Class<?> dialog = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.dialog.AdvDialog");
        if (dialog != null) {
            hookAllSafe(dialog, "show", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (enabled() && isVoidReturn(param)) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    /* ============================ 主界面插屏广告 ============================ */

    private static void installInterstitial(ClassLoader cl) {
        Class<?> ita = findClassSafe(cl, "com.lolaage.tbulu.tools.ui.views.adv.splash.TakuInterstitialAdView");
        if (ita != null) {
            // Oooo000(Activity): boolean —— 展示插屏广告
            hookAllSafe(ita, "Oooo000", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled()) {
                        return;
                    }
                    if (param.method instanceof java.lang.reflect.Method
                            && ((java.lang.reflect.Method) param.method).getReturnType() != boolean.class) {
                        return;
                    }
                    param.setResult(Boolean.FALSE);
                }
            });
        }
    }

    /* ============================ 工具 ============================ */

    /** 仅当被 Hook 的方法返回 void 时才允许 setResult(null)，避免误改有返回值的方法。 */
    private static boolean isVoidReturn(XC_MethodHook.MethodHookParam param) {
        return !(param.method instanceof java.lang.reflect.Method)
                || ((java.lang.reflect.Method) param.method).getReturnType() == void.class;
    }

    private static Class<?> findClassSafe(ClassLoader cl, String name) {
        try {
            return XposedHelpers.findClass(name, cl);
        } catch (Throwable t) {
            XposedInit.log("class not found (skip): " + name);
            return null;
        }
    }

    private static void hookAllSafe(Class<?> cls, String method, XC_MethodHook cb) {
        try {
            XposedBridge.hookAllMethods(cls, method, cb);
            XposedInit.log("hooked " + cls.getSimpleName() + "." + method);
        } catch (Throwable t) {
            XposedInit.log("hook failed: " + cls.getSimpleName() + "." + method + " " + t);
        }
    }
}
