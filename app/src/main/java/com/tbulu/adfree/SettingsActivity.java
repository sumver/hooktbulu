package com.tbulu.adfree;

import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.TextViewCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模块设置界面（Material Design 3）。
 *
 * 与 Hook 进程的通信：写入本模块自己的 SharedPreferences（{@code settings}），
 * Hook 进程通过本模块的只读 ContentProvider（{@link PrefsProvider}）读取同一文件（见 {@link Prefs}）。
 * 开关保存后需重启（强制停止）两步路才生效。
 */
public class SettingsActivity extends AppCompatActivity {

    /** 分组标题字号（sp）：比卡片内标题（Material3 BodyLarge = 16sp）更大。 */
    private static final float GROUP_HEADER_SP = 18f;

    /** 单个开关项。 */
    private static final class SwitchItem {
        final String key;
        final String title;
        final String summary;

        SwitchItem(String key, String title, String summary) {
            this.key = key;
            this.title = title;
            this.summary = summary;
        }
    }

    private SharedPreferences prefs;
    private LinearLayout container;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        DynamicColors.applyToActivityIfAvailable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(R.string.app_name);
        toolbar.setSubtitle("当前适配版本：" + TargetProfile.supportedVersions());

        prefs = Prefs.ui(this);
        seedDefaults();

        container = findViewById(R.id.container);
        buildContent();
    }

    /** 首次打开时写入全部默认值（普通开关 true；「隐藏坚持运动天数」等默认关闭项 false）。 */
    private void seedDefaults() {
        SharedPreferences.Editor editor = prefs.edit();
        boolean changed = false;
        for (String key : Prefs.allKeys()) {
            if (!prefs.contains(key)) {
                editor.putBoolean(key, Prefs.defaultOf(key));
                changed = true;
            }
        }
        if (changed) {
            editor.apply();
        }
    }

    private void buildContent() {
        container.removeAllViews();

        Map<String, List<SwitchItem>> groups = new LinkedHashMap<>();
        groups.put(getString(R.string.group_purify), Arrays.asList(
                new SwitchItem(Prefs.K_ADS,
                        getString(R.string.switch_ads),
                        getString(R.string.switch_ads_summary)),
                new SwitchItem(Prefs.K_FEED_ERROR_TOAST,
                        getString(R.string.switch_feed_error_toast),
                        getString(R.string.switch_feed_error_toast_summary))));
        groups.put(getString(R.string.group_mine), Arrays.asList(
                new SwitchItem(Prefs.K_VIP_BANNER,
                        getString(R.string.switch_vip_banner),
                        getString(R.string.switch_vip_banner_summary)),
                new SwitchItem(Prefs.K_VIP_SERVICE,
                        getString(R.string.switch_vip_service),
                        getString(R.string.switch_vip_service_summary)),
                new SwitchItem(Prefs.K_DOCK_BADGE,
                        getString(R.string.switch_dock_badge),
                        getString(R.string.switch_dock_badge_summary)),
                new SwitchItem(Prefs.K_MY_MESSAGE_BADGE,
                        getString(R.string.switch_message_badge),
                        getString(R.string.switch_message_badge_summary))));
        groups.put(getString(R.string.group_share), Arrays.asList(
                new SwitchItem(Prefs.K_SHARE_CLEAN,
                        getString(R.string.switch_share_clean),
                        getString(R.string.switch_share_clean_summary)),
                new SwitchItem(Prefs.K_SHARE_CUSTOM,
                        getString(R.string.switch_share_custom),
                        getString(R.string.switch_share_custom_summary)),
                new SwitchItem(Prefs.K_SHARE_HIDE_DAYS,
                        getString(R.string.switch_share_hide_days),
                        getString(R.string.switch_share_hide_days_summary)),
                new SwitchItem(Prefs.K_SHARE_LOGO,
                        getString(R.string.switch_share_logo),
                        getString(R.string.switch_share_logo_summary)),
                new SwitchItem(Prefs.K_SPORT_WATERMARK_BANNER,
                        getString(R.string.switch_sport_watermark_banner),
                        getString(R.string.switch_sport_watermark_banner_summary)),
                new SwitchItem(Prefs.K_SPORT_WATERMARK_LOGO,
                        getString(R.string.switch_sport_watermark_logo),
                        getString(R.string.switch_sport_watermark_logo_summary))));
        groups.put(getString(R.string.group_interact), Arrays.asList(
                new SwitchItem(Prefs.K_EQUIPMENT,
                        getString(R.string.switch_equipment),
                        getString(R.string.switch_equipment_summary)),
                new SwitchItem(Prefs.K_UPGRADE,
                        getString(R.string.switch_upgrade),
                        "")));
        groups.put(getString(R.string.group_vip), Arrays.asList(
                new SwitchItem(Prefs.K_VIP_WATERMARK,
                        getString(R.string.switch_watermark),
                        getString(R.string.switch_watermark_summary)),
                new SwitchItem(Prefs.K_VIP_DIY_HOME,
                        getString(R.string.switch_diy_home),
                        getString(R.string.switch_diy_home_summary)),
                new SwitchItem(Prefs.K_VIP_PENDANT,
                        getString(R.string.switch_pendant),
                        getString(R.string.switch_pendant_summary)),
                new SwitchItem(Prefs.K_VIP_STYLE,
                        getString(R.string.switch_style),
                        getString(R.string.switch_style_summary)),
                new SwitchItem(Prefs.K_VIP_SHARE,
                        getString(R.string.switch_share),
                        getString(R.string.switch_share_summary)),
                new SwitchItem(Prefs.K_VIP_SPORT_WATERMARK,
                        getString(R.string.switch_sport_watermark),
                        getString(R.string.switch_sport_watermark_summary)),
                new SwitchItem(Prefs.K_VIP_OVERLAY_TRACKS,
                        getString(R.string.switch_overlay_tracks),
                        getString(R.string.switch_overlay_tracks_summary)),
                new SwitchItem(Prefs.K_VIP_BULK_EXPORT_SHARE,
                        getString(R.string.switch_bulk_export_share),
                        getString(R.string.switch_bulk_export_share_summary))));

        // 独立 App 仅作引导页：所有设置项隐藏（addGroup 代码保留，后续可恢复）
        // for (Map.Entry<String, List<SwitchItem>> entry : groups.entrySet()) {
        //     addGroup(entry.getKey(), entry.getValue());
        // }
        addHintCard();
    }

    /** 分组标题：比卡片内文字（BodyLarge 16sp）更大且加粗（18sp Bold）。 */
    private TextView createGroupHeader(CharSequence text) {
        TextView header = new TextView(this);
        TextViewCompat.setTextAppearance(header,
                com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        header.setTypeface(header.getTypeface(), Typeface.BOLD);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, GROUP_HEADER_SP);
        header.setText(text);
        header.setTextColor(MaterialColors.getColor(header,
                com.google.android.material.R.attr.colorPrimary));
        return header;
    }

    /** 一组开关 = 分组标题 + 一张 MD3 卡片（行之间带分割线）。 */
    private void addGroup(String title, List<SwitchItem> items) {
        TextView header = createGroupHeader(title);
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerParams.topMargin = dp(16);
        headerParams.bottomMargin = dp(8);
        headerParams.leftMargin = dp(4);
        container.addView(header, headerParams);

        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(cardParams);
        card.setCardElevation(0f);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(ColorStateList.valueOf(MaterialColors.getColor(card,
                com.google.android.material.R.attr.colorOutlineVariant)));
        card.setRadius(dp(12));

        LinearLayout cardInner = new LinearLayout(this);
        cardInner.setOrientation(LinearLayout.VERTICAL);
        card.addView(cardInner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        for (int i = 0; i < items.size(); i++) {
            SwitchItem item = items.get(i);
            View row = LayoutInflater.from(this).inflate(R.layout.item_switch, cardInner, false);
            TextView tvTitle = row.findViewById(R.id.tv_title);
            TextView tvSummary = row.findViewById(R.id.tv_summary);
            MaterialSwitch switchWidget = row.findViewById(R.id.switch_widget);

            tvTitle.setText(item.title);
            if (item.summary == null || item.summary.isEmpty()) {
                tvSummary.setVisibility(View.GONE);
            } else {
                tvSummary.setText(item.summary);
            }
            switchWidget.setChecked(prefs.getBoolean(item.key, Prefs.defaultOf(item.key)));
            switchWidget.setOnCheckedChangeListener((buttonView, isChecked) -> {
                prefs.edit().putBoolean(item.key, isChecked).apply();
                // 注意：这里不能用 XposedInit.log —— 模块 App 进程里没有 Xposed API 类
                // （de.robv.android.xposed.* 为 compileOnly），引用会导致 NoClassDefFoundError。
                Log.i("TbuluAdFree", "settings: " + item.key + " -> " + isChecked);
            });
            row.setOnClickListener(v -> switchWidget.toggle());
            cardInner.addView(row);

            if (i != items.size() - 1) {
                MaterialDivider divider = new MaterialDivider(this);
                cardInner.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
        container.addView(card);
    }

    private void addHintCard() {
        TextView header = createGroupHeader(getString(R.string.settings_hint_title));
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerParams.topMargin = dp(16);
        headerParams.bottomMargin = dp(8);
        headerParams.leftMargin = dp(4);
        container.addView(header, headerParams);

        MaterialCardView card = new MaterialCardView(this);
        card.setCardElevation(0f);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(ColorStateList.valueOf(MaterialColors.getColor(card,
                com.google.android.material.R.attr.colorOutlineVariant)));
        card.setRadius(dp(12));

        TextView hint = new TextView(this);
        TextViewCompat.setTextAppearance(hint,
                com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        hint.setText(R.string.settings_hint);
        hint.setTextColor(MaterialColors.getColor(hint,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        hint.setLineSpacing(dp(2), 1f);
        hint.setPadding(dp(16), dp(14), dp(16), dp(14));
        // 开源地址转成可点击链接（点击用浏览器打开）
        hint.setMovementMethod(LinkMovementMethod.getInstance());
        hint.setLinkTextColor(MaterialColors.getColor(hint,
                com.google.android.material.R.attr.colorPrimary));
        Linkify.addLinks(hint, Linkify.WEB_URLS);
        card.addView(hint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        container.addView(card);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
