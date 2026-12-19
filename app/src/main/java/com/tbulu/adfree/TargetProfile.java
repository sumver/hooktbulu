package com.tbulu.adfree;

/**
 * 两步路「版本档案」：把每个 App 版本里**易变的锚点**（类名/方法名）集中成数据，
 * 由入口 {@link XposedInit} 读取 versionCode 后一次性分派，各功能内部不再判断版本。
 *
 * 设计原则（见 README-技术文档「多版本兼容」）：
 *  - 新增版本 = 新增一份档案 + 注册区间，而不是改所有 Hook；
 *  - 每个版本的候选名只包含该版本真实存在的名字，避免“新名误命中旧版”；
 *  - 区间覆盖热修复版本；未知版本复用最新档案并标记 known=false，锚点解析失败即降级；
 *  - 与版本无关的逻辑（Prefs/日志/弹窗/通用工具）保持共享，不复制。
 */
final class TargetProfile {

    // 已知版本区间（versionCode）
    static final int V928_MIN = 1650;
    static final int V928_MAX = 1655; // 9.2.8（1652）及其热修复
    static final int V929_MIN = 1656;
    static final int V929_MAX = 1664; // 9.2.9（1656）及其热修复
    static final int V930_MIN = 1665;
    static final int V930_MAX = 1674; // 9.3.0（1665）及其热修复
    static final int V931_MIN = 1683;
    static final int V931_MAX = 1699; // 9.3.1（1683）及其热修复

    /** 档案是否对应一个明确支持的版本（false = 未知版本，走最新档案 + 降级）。 */
    final boolean known;
    final int minVersionCode;
    final int maxVersionCode;
    /** 展示用版本号，例如 9.2.8 / 9.2.9 / 9.3.0。 */
    final String displayVersion;

    /** 会员判断单例（Kotlin object）。 */
    final String[] authSingletonNames;
    /** 会员判断方法（作用域内翻转为 true）：9.2.x=OooOooO/OooOoo0；9.3.0=OooOooo/OooOoo/OooOoo0。 */
    final String[] authVipMethods;
    /** 轨迹叠加配额外层类。 */
    final String[] overlayQuotaNames;
    /** 叠加确认链路 continuation：$Oooo000 / $o000oOoO。 */
    final String[] overlayBranch1Names;
    final String[] overlayBranch2Names;
    /** 桌面图标点击监听（匿名内部类）。 */
    final String[] appLogoListenerNames;
    /** 挂件选择权限方法（(int)->boolean）。 */
    final String[] pendantPermissionMethods;
    /** “我的”页 Fragment 类（可多个，逐个安装）。 */
    final String[] fragmentNames;
    /** 消息红点 continuation 类。 */
    final String[] msgBadgeContinuationNames;
    /** 批量导出/分享回调方法（参数为 1 个 Integer）。 */
    final String[] bulkExportMethods;
    /** 开屏广告展示入口（无参 void）：9.2.x=Oooo0/Oooo0O0，9.3.0=Oooo0OO/Oooo0o0。 */
    final String[] splashShowMethods;
    /** 开屏跳过入口（无参 void）：9.2.x=OooOoo，9.3.0=OooOooo。 */
    final String[] splashSkipMethods;
    /** 分享卡底部文案写入入口：9.2.x=OooOo0O(String)，9.3.0=OooOoO0(String,boolean)。 */
    final String[] shareDescMethods;
    /** 相机/视频水印门控入口：9.2.x~9.3.0=o0000O，9.3.1=o0000o0。 */
    final String[] watermarkGateMethods;
    /** 选择轨迹页标题判断入口：9.2.x~9.3.0=Ooooooo，9.3.1=oo000o。 */
    final String[] trackSelectTitleMethods;
    /** 桌面图标权限判断（返回 boolean）：9.3.1 起集中到 ChangeAppLogoActivity.Oooo0OO，旧版为空。 */
    final String[] appLogoPermissionMethods;

    private TargetProfile(boolean known, int minVersionCode, int maxVersionCode,
                          String displayVersion,
                          String[] authSingletonNames,
                          String[] authVipMethods,
                          String[] overlayQuotaNames,
                          String[] overlayBranch1Names,
                          String[] overlayBranch2Names,
                          String[] appLogoListenerNames,
                          String[] pendantPermissionMethods,
                          String[] fragmentNames,
                          String[] msgBadgeContinuationNames,
                          String[] bulkExportMethods,
                          String[] splashShowMethods,
                          String[] splashSkipMethods,
                          String[] shareDescMethods,
                          String[] watermarkGateMethods,
                          String[] trackSelectTitleMethods,
                          String[] appLogoPermissionMethods) {
        this.known = known;
        this.minVersionCode = minVersionCode;
        this.maxVersionCode = maxVersionCode;
        this.displayVersion = displayVersion;
        this.authSingletonNames = authSingletonNames;
        this.authVipMethods = authVipMethods;
        this.overlayQuotaNames = overlayQuotaNames;
        this.overlayBranch1Names = overlayBranch1Names;
        this.overlayBranch2Names = overlayBranch2Names;
        this.appLogoListenerNames = appLogoListenerNames;
        this.pendantPermissionMethods = pendantPermissionMethods;
        this.fragmentNames = fragmentNames;
        this.msgBadgeContinuationNames = msgBadgeContinuationNames;
        this.bulkExportMethods = bulkExportMethods;
        this.splashShowMethods = splashShowMethods;
        this.splashSkipMethods = splashSkipMethods;
        this.shareDescMethods = shareDescMethods;
        this.watermarkGateMethods = watermarkGateMethods;
        this.trackSelectTitleMethods = trackSelectTitleMethods;
        this.appLogoPermissionMethods = appLogoPermissionMethods;
    }

    private TargetProfile asUnknown() {
        return new TargetProfile(false, -1, -1, displayVersion,
                authSingletonNames, authVipMethods, overlayQuotaNames, overlayBranch1Names,
                overlayBranch2Names,
                appLogoListenerNames, pendantPermissionMethods, fragmentNames,
                msgBadgeContinuationNames, bulkExportMethods,
                splashShowMethods, splashSkipMethods, shareDescMethods,
                watermarkGateMethods, trackSelectTitleMethods, appLogoPermissionMethods);
    }

    /** 已知支持版本的展示串，例如 “9.2.8、9.2.9、9.3.0”。 */
    static String supportedVersions() {
        StringBuilder sb = new StringBuilder();
        TargetProfile[] all = {V928, V929, V930, V931};
        for (TargetProfile p : all) {
            if (!p.known || p.displayVersion == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("、");
            }
            sb.append(p.displayVersion);
        }
        return sb.toString();
    }

    String describe() {
        return known
                ? ("v" + minVersionCode + "-v" + maxVersionCode)
                : "unknown(newest-profile)";
    }

    static TargetProfile forVersion(int versionCode) {
        if (versionCode >= V928_MIN && versionCode <= V928_MAX) {
            return V928;
        }
        if (versionCode >= V929_MIN && versionCode <= V929_MAX) {
            return V929;
        }
        if (versionCode >= V930_MIN && versionCode <= V930_MAX) {
            return V930;
        }
        if (versionCode >= V931_MIN && versionCode <= V931_MAX) {
            return V931;
        }
        // 未知版本：复用最新档案，但标记 unknown，锚点解析失败会优雅降级
        return V931.asUnknown();
    }

    // ------------------------------------------------------------------
    // 9.2.8（1652）
    // 注意：这里只放 9.2.8 真实存在的名字，不能混入 9.2.9 的新名，
    // 否则会像 o00000oo 那样“新名误命中旧版”。
    // ------------------------------------------------------------------
    private static final TargetProfile V928 = new TargetProfile(
            true, V928_MIN, V928_MAX, "9.2.8",
            new String[]{"o00OOOOo.OooO0O0"},
            new String[]{"OooOooO", "OooOoo0"},
            new String[]{"o00O.OooO0O0"},
            new String[]{"o00O.OooO0O0$Oooo000"},
            new String[]{"o00O.OooO0O0$o000oOoO"},
            new String[]{"com.lolaage.tbulu.tools.ChangeAppLogoActivity$mAdapter$2$OooO00o"},
            new String[]{"Oooo0O0"},
            new String[]{"com.lolaage.tbulu.tools.ui.fragment.main.o0000"},
            new String[]{"com.lolaage.tbulu.tools.ui.fragment.main.o0000$OooOo"},
            new String[]{"o00000oO"},
            new String[]{"Oooo0", "Oooo0O0"},
            new String[]{"OooOoo"},
            new String[]{"OooOo0O"},
            new String[]{"o0000O"},
            new String[]{"Ooooooo"},
            new String[]{}
    );

    // ------------------------------------------------------------------
    // 9.2.9（1656）
    // ------------------------------------------------------------------
    private static final TargetProfile V929 = new TargetProfile(
            true, V929_MIN, V929_MAX, "9.2.9",
            new String[]{"o00O0oOO.o0OoOo0", "o00OOOOo.OooO0O0"},
            new String[]{"OooOooO", "OooOoo0"},
            new String[]{"o00O0O0O.OooO0O0", "o00O.OooO0O0"},
            new String[]{"o00O0O0O.OooO0O0$Oooo000", "o00O.OooO0O0$Oooo000"},
            new String[]{"o00O0O0O.OooO0O0$o000oOoO", "o00O.OooO0O0$o000oOoO"},
            new String[]{"com.lolaage.tbulu.tools.ChangeAppLogoActivity$mAdapter$2$1",
                    "com.lolaage.tbulu.tools.ChangeAppLogoActivity$mAdapter$2$OooO00o"},
            new String[]{"Oooo0", "Oooo0O0"},
            new String[]{"com.lolaage.tbulu.tools.ui.fragment.main.o0000",
                    "com.lolaage.tbulu.tools.ui.fragment.main.SetUpFragment"},
            new String[]{"com.lolaage.tbulu.tools.ui.fragment.main.SetUpFragment$OooOo",
                    "com.lolaage.tbulu.tools.ui.fragment.main.o0000$OooOo"},
            new String[]{"o00000oo", "o00000oO"},
            new String[]{"Oooo0", "Oooo0O0"},
            new String[]{"OooOoo"},
            new String[]{"OooOo0O"},
            new String[]{"o0000O"},
            new String[]{"Ooooooo"},
            new String[]{}
    );

    // ------------------------------------------------------------------
    // 9.3.0（1665）
    // 9.3.0 仍是百度加固 + R8 混淆。以下短名已由 9.3.0 内存脱壳产物核对：
    //   会员单例 o00O0ooo.Oooo0；叠加配额 o00O0OO.OooO0OO（含 $Oooo000/$o000oOoO）；
    //   开屏展示 Oooo0OO/Oooo0o0、跳过 OooOooo；分享卡文案 OooOoO0。
    // 其余沿用 9.2.9 候选并保留 9.2.8 回退。所有 Hook 都已做“解析失败即跳过、
    // 绝不阻断原流程”处理，即便某个短名再次漂移也只会导致对应功能失效，不会再卡开屏。
    // ------------------------------------------------------------------
    private static final TargetProfile V930 = new TargetProfile(
            true, V930_MIN, V930_MAX, "9.3.0",
            new String[]{"o00O0ooo.Oooo0", "o00O0oOO.o0OoOo0", "o00OOOOo.OooO0O0"},
            new String[]{"OooOooo", "OooOoo", "OooOoo0"},
            new String[]{"o00O0OO.OooO0OO", "o00O0O0O.OooO0O0", "o00O.OooO0O0"},
            new String[]{"o00O0OO.OooO0OO$Oooo000", "o00O0O0O.OooO0O0$Oooo000",
                    "o00O.OooO0O0$Oooo000"},
            new String[]{"o00O0OO.OooO0OO$o000oOoO", "o00O0O0O.OooO0O0$o000oOoO",
                    "o00O.OooO0O0$o000oOoO"},
            new String[]{"com.lolaage.tbulu.tools.ChangeAppLogoActivity$mAdapter$2$1",
                    "com.lolaage.tbulu.tools.ChangeAppLogoActivity$mAdapter$2$OooO00o"},
            new String[]{"Oooo0", "Oooo0O0"},
            new String[]{"com.lolaage.tbulu.tools.ui.fragment.main.o0000",
                    "com.lolaage.tbulu.tools.ui.fragment.main.SetUpFragment"},
            new String[]{"com.lolaage.tbulu.tools.ui.fragment.main.SetUpFragment$OooOo",
                    "com.lolaage.tbulu.tools.ui.fragment.main.o0000$OooOo"},
            new String[]{"o00000oo", "o00000oO"},
            // 9.3.0 已由内存脱壳核实：展示入口 Oooo0OO/Oooo0o0，跳过入口 OooOooo。
            // 注意：Oooo0 是 EventUtil.post，Oooo0O0 是“设置 mWelcomeSkipListener”的 setter，
            // 绝不能像旧版那样 hook 它们并 setResult(null)，否则监听器永远注册不上 → 卡开屏。
            new String[]{"Oooo0OO", "Oooo0o0"},
            new String[]{"OooOooo"},
            new String[]{"OooOoO0"},
            new String[]{"o0000O"},
            new String[]{"Ooooooo"},
            new String[]{}
    );

    // ------------------------------------------------------------------
    // 9.3.1（1683）
    // 以下锚点均已由 9.3.1 内存脱壳产物（14 个 dex）核对：
    //   会员单例 o00OO0o.OooO（OooOooo=任一会员 / OooOoo=SVIP / OooOoo0=VIP）；
    //   轨迹叠加配额 o00O0o0.OooO（OooOOO + 内部类 $Oooo000/$o000oOoO）；
    //   挂件权限 OoooO00(int)；批量导出/分享回调 o0000O00(Integer)；
    //   相机水印门控 o0000o0()；选择轨迹页标题 oo000o()；
    //   桌面图标权限 ChangeAppLogoActivity.Oooo0OO(info)（不再有独立监听类）；
    //   开屏展示 Oooo0OO/Oooo0o0、跳过 OooOooo；分享卡文案 OooOoO0。
    // ------------------------------------------------------------------
    private static final TargetProfile V931 = new TargetProfile(
            true, V931_MIN, V931_MAX, "9.3.1",
            new String[]{"o00OO0o.OooO"},
            new String[]{"OooOooo", "OooOoo", "OooOoo0"},
            new String[]{"o00O0o0.OooO"},
            new String[]{"o00O0o0.OooO$Oooo000"},
            new String[]{"o00O0o0.OooO$o000oOoO"},
            new String[]{},
            new String[]{"OoooO00"},
            new String[]{"com.lolaage.tbulu.tools.ui.fragment.main.SetUpFragment"},
            new String[]{"com.lolaage.tbulu.tools.ui.fragment.main.SetUpFragment$OooOo"},
            new String[]{"o0000O00"},
            new String[]{"Oooo0OO", "Oooo0o0"},
            new String[]{"OooOooo"},
            new String[]{"OooOoO0"},
            new String[]{"o0000o0"},
            new String[]{"oo000o"},
            new String[]{"Oooo0OO"}
    );

    private TargetProfile() {
        throw new AssertionError();
    }
}
