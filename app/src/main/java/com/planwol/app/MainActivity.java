package com.planwol.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.NumberPicker;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Shell with devices/plans/settings pages and a configurable navigation bar. */
public final class MainActivity extends Activity {
    private static final int REQUEST_LANGUAGE = 41;
    private static final int REQUEST_BACKGROUND = 42;
    private static final int REQUEST_DEVICE_BACKGROUND = 43;

    private int colorBg;
    private int colorCard;
    private int colorText;
    private int colorMuted;
    private int colorPrimary;
    private int colorDanger;
    private int colorOnAccent;
    private int colorAccentText;

    private Store store;
    private SharedPreferences.OnSharedPreferenceChangeListener storeListener;
    private String page = "devices";
    private String lastPage;

    private FrameLayout contentHost;
    private LinearLayout navContainer;
    private LinearLayout navPill;
    private View devicesPage;
    private View plansPage;
    private ScrollView settingsPage;
    private ScrollView settingsScroll;
    private int pendingSettingsScroll = -1;
    private String pendingBackgroundTargetId;
    private View subpageView;
    private GestureDetector gestureDetector;
    private static final String[] PAGE_ORDER = {"devices", "plans", "settings"};
    private boolean batchMode;
    private boolean batchPlans;
    private final java.util.Set<String> batchIds = new java.util.HashSet<>();
    private LinearLayout batchBarDevices;
    private LinearLayout batchBarPlans;
    private TextView batchLabelDevices;
    private TextView batchLabelPlans;
    private boolean suppressDetailAnimation;
    private boolean skipSubpageAnimation;
    private LinearLayout devicesList;
    private LinearLayout plansList;
    private TextView emptyDevices;
    private TextView emptyPlans;
    private TextView heroTitle;
    private TextView heroSub;
    private String deviceQuery = "";
    private String planQuery = "";

    private LinearLayout settingsContainer;
    private String settingsDetail;
    private LinearLayout pushList;
    private TextView emptyPush;
    private Toggle serviceToggle;
    private Toggle rootToggle;
    private TextView rootStatusView;
    private boolean syncingServiceToggle;
    private boolean syncingRootToggle;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        store = new Store(this);
        if (savedInstanceState != null) {
            page = savedInstanceState.getString("page", "devices");
            settingsDetail = savedInstanceState.getString("settings_detail");
            pendingSettingsScroll = savedInstanceState.getInt("settings_scroll", -1);
        }
        setTheme(isDark() ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(savedInstanceState);
        applyThemeColors();
        setContentView(buildShell());
        applyBackground();
        getWindow().setStatusBarColor(colorBg);
        getWindow().setNavigationBarColor(colorBg);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            boolean lightBackground = isLightColor(colorBg);
            if (lightBackground) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (lightBackground) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                } else {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
        if (store.serviceEnabled()) {
            try {
                WolService.start(this);
            } catch (RuntimeException ignored) {
                // Background-start restrictions must not break the UI.
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString("page", page);
        outState.putString("settings_detail", settingsDetail);
        if (settingsScroll != null) {
            outState.putInt("settings_scroll", settingsScroll.getScrollY());
        }
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (storeListener == null) {
            storeListener = (preferences, key) -> runOnUiThread(this::render);
            store.watch(storeListener);
        }
        syncServiceToggle();
        if ("background".equals(settingsDetail)) updateRootStatus();
        render();
    }

    @Override
    protected void onPause() {
        if (storeListener != null) {
            store.unwatch(storeListener);
            storeListener = null;
        }
        super.onPause();
    }

    private String t(String key) {
        return Lang.get(this, key);
    }

    // ------------------------------------------------------------------ shell

    private View buildShell() {
        int widthDp = getResources().getConfiguration().screenWidthDp;
        String mode = store.navMode();
        if ("auto".equals(mode)) mode = widthDp >= 600 ? "side" : "bottom";
        boolean side = "side".equals(mode);

        devicesPage = buildDevicesPage();
        plansPage = buildPlansPage();
        settingsPage = buildSettingsPage();

        contentHost = new FrameLayout(this);
        contentHost.addView(devicesPage, matchFrame());
        contentHost.addView(plansPage, matchFrame());
        contentHost.addView(settingsPage, matchFrame());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(side ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.TRANSPARENT);
        navContainer = buildNav(!side);

        if (side) {
            navContainer.setBackgroundColor(navBackground());
            root.addView(navContainer, new LinearLayout.LayoutParams(dp(110),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            root.addView(contentHost, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } else if ("top".equals(mode)) {
            navContainer.setPadding(dp(12), dp(10), dp(12), dp(6));
            FrameLayout frame = new FrameLayout(this);
            frame.addView(contentHost, matchFrame());
            FrameLayout.LayoutParams navParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            navParams.gravity = Gravity.TOP;
            frame.addView(navContainer, navParams);
            root.addView(frame, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (store.floatingNav()) {
            FrameLayout frame = new FrameLayout(this);
            frame.addView(contentHost, matchFrame());
            FrameLayout.LayoutParams navParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            navParams.gravity = Gravity.BOTTOM;
            frame.addView(navContainer, navParams);
            root.addView(frame, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            root.addView(contentHost, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            root.addView(navContainer, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        selectPage(page);
        updateDockVisibility();
        return root;
    }

    private LinearLayout buildNav(boolean horizontal) {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        boolean floating = horizontal && store.floatingNav();
        nav.setBackgroundColor(floating ? Color.TRANSPARENT
                : (horizontal ? colorBg : Color.TRANSPARENT));
        LinearLayout pill;
        if (floating) {
            nav.setGravity(Gravity.CENTER);
            nav.setPadding(dp(12), dp(6), dp(12), dp(14));
            pill = new LinearLayout(this);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER);
            GradientDrawable background = new GradientDrawable();
            background.setColor(colorCard);
            background.setCornerRadius(dp(30));
            if (store.glassEnabled()) {
                background.setStroke(dp(1), isDark() ? 0x33FFFFFF : 0x66FFFFFF);
            }
            pill.setBackground(background);
            pill.setElevation(0);
            pill.setPadding(dp(8), dp(6), dp(8), dp(6));
            nav.addView(pill, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            pill = nav;
            nav.setBackgroundColor(horizontal ? colorBg : Color.TRANSPARENT);
        }
        navPill = pill;
        String[][] tabs = {
                {"devices", t("tab_devices"), String.valueOf(Icon.MONITOR)},
                {"plans", t("tab_plans"), String.valueOf(Icon.PLAN)},
                {"settings", t("tab_settings"), String.valueOf(Icon.SETTINGS)},
        };
        for (String[] tab : tabs) {
            final String key = tab[0];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(horizontal ? 22 : 16), dp(horizontal ? 9 : 14),
                    dp(horizontal ? 22 : 16), dp(horizontal ? 7 : 14));
            item.setOnClickListener(view -> selectPage(key));
            item.setTag(key);

            Icon icon = new Icon(this);
            icon.setType(Integer.parseInt(tab[2]));
            icon.setIconColor(colorMuted);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(22), dp(22));
            iconParams.gravity = Gravity.CENTER_HORIZONTAL;
            item.addView(icon, iconParams);

            TextView label = new TextView(this);
            label.setText(tab[1]);
            label.setTextSize(11);
            label.setTextColor(colorMuted);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(3), 0, 0);
            item.setContentDescription(tab[1]);
            item.addView(label);

            pill.addView(item, floating
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(horizontal ? 0 : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, horizontal ? 1f : 0f));
        }
        return nav;
    }

    private void selectPage(String key) {
        page = key;
        devicesPage.setVisibility("devices".equals(key) ? View.VISIBLE : View.GONE);
        plansPage.setVisibility("plans".equals(key) ? View.VISIBLE : View.GONE);
        settingsPage.setVisibility("settings".equals(key) ? View.VISIBLE : View.GONE);
        for (int index = 0; index < navPill.getChildCount(); index++) {
            View child = navPill.getChildAt(index);
            boolean selected = key.equals(child.getTag());
            child.setBackground(selected ? selectedNavBackground() : null);
            if (child instanceof LinearLayout) {
                LinearLayout item = (LinearLayout) child;
                if (item.getChildAt(0) instanceof Icon) {
                    ((Icon) item.getChildAt(0)).setIconColor(selected ? colorPrimary : colorMuted);
                }
                if (item.getChildAt(1) instanceof TextView) {
                    TextView label = (TextView) item.getChildAt(1);
                    label.setTextColor(selected ? colorPrimary : colorMuted);
                    label.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
            }
        }
        View visible = "devices".equals(key) ? devicesPage
                : "plans".equals(key) ? plansPage : settingsPage;
        if (lastPage != null && !lastPage.equals(key)) {
            if (batchMode) {
                batchMode = false;
                batchIds.clear();
                updateBatchBars();
            }
            animatePage(visible);
        }
        lastPage = key;
    }

    private void animatePage(View view) {
        String animation = store.animation();
        if ("none".equals(animation)) return;
        view.setAlpha(0f);
        if ("slide".equals(animation)) view.setTranslationX(dp(24));
        if ("scale".equals(animation)) {
            view.setScaleX(0.96f);
            view.setScaleY(0.96f);
        }
        view.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f)
                .setDuration(store.animationDuration()).start();
    }

    private boolean isDark() {
        String mode = store.themeMode();
        if ("dark".equals(mode)) return true;
        if ("light".equals(mode)) return false;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void applyThemeColors() {
        boolean dark = isDark();
        colorBg = dark ? 0xFF000000 : 0xFFF4F4F6;
        colorCard = dark ? 0xFF1C1C1E : 0xFFFFFFFF;
        colorText = dark ? 0xFFF2F2F7 : 0xFF111111;
        colorMuted = dark ? 0xFF9A9AA0 : 0xFF8A8A8E;
        colorDanger = dark ? 0xFFFF453A : 0xFFE5484D;
        if (store.blurEnabled()) colorCard = dark ? 0xE61C1C1E : 0xE6FFFFFF;
        if (store.glassEnabled()) colorCard = dark ? 0xD91C1C1E : 0xD9FFFFFF;
        colorPrimary = accentColor();
        colorOnAccent = isLightColor(colorPrimary) ? 0xFF111827 : Color.WHITE;
    }

    private int accentColor() {
        if (store.monetEnabled() && Build.VERSION.SDK_INT >= 31) {
            try {
                return getResources().getColor(android.R.color.system_accent1_500, getTheme());
            } catch (Exception ignored) {
                // Fall through to the default blue.
            }
        }
        return store.accentColor();
    }

    private void applyBackground() {
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(colorBg));
    }

    private boolean isLightColor(int color) {
        double red = ((color >> 16) & 0xFF) / 255.0;
        double green = ((color >> 8) & 0xFF) / 255.0;
        double blue = (color & 0xFF) / 255.0;
        double luminance = 0.2126 * red + 0.7152 * green + 0.0722 * blue;
        return luminance > 0.6;
    }

    /** Separable Gaussian blur on a downscaled copy, then upscaled back. */
    private static android.graphics.Bitmap gaussianBlur(android.graphics.Bitmap source, int radius) {
        int width = Math.max(1, source.getWidth() / 6);
        int height = Math.max(1, source.getHeight() / 6);
        android.graphics.Bitmap small = android.graphics.Bitmap.createScaledBitmap(source, width, height, true);
        int[] pixels = new int[width * height];
        small.getPixels(pixels, 0, width, 0, 0, width, height);
        int blurRadius = Math.max(1, radius / 2);
        for (int pass = 0; pass < 2; pass++) {
            pixels = blurAxis(pixels, width, height, blurRadius, true);
            pixels = blurAxis(pixels, width, height, blurRadius, false);
        }
        small.setPixels(pixels, 0, width, 0, 0, width, height);
        return android.graphics.Bitmap.createScaledBitmap(small, source.getWidth(), source.getHeight(), true);
    }

    private static int[] blurAxis(int[] source, int width, int height, int radius, boolean horizontal) {
        int[] target = new int[source.length];
        double sigma = Math.max(1.0, radius / 2.0);
        double[] kernel = new double[radius * 2 + 1];
        double sum = 0;
        for (int index = -radius; index <= radius; index++) {
            double weight = Math.exp(-(index * index) / (2 * sigma * sigma));
            kernel[index + radius] = weight;
            sum += weight;
        }
        for (int index = 0; index < kernel.length; index++) kernel[index] /= sum;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double alpha = 0;
                double red = 0;
                double green = 0;
                double blue = 0;
                for (int offset = -radius; offset <= radius; offset++) {
                    int sx = horizontal ? clampCoord(x + offset, width) : x;
                    int sy = horizontal ? y : clampCoord(y + offset, height);
                    int color = source[sy * width + sx];
                    double weight = kernel[offset + radius];
                    alpha += ((color >>> 24) & 0xFF) * weight;
                    red += ((color >>> 16) & 0xFF) * weight;
                    green += ((color >>> 8) & 0xFF) * weight;
                    blue += (color & 0xFF) * weight;
                }
                target[y * width + x] = ((int) alpha << 24) | ((int) red << 16)
                        | ((int) green << 8) | (int) blue;
            }
        }
        return target;
    }

    private static int clampCoord(int value, int limit) {
        if (value < 0) return 0;
        return value >= limit ? limit - 1 : value;
    }

    private int blend(int from, int to, float ratio) {
        int red = (int) (((from >> 16) & 0xFF) * (1 - ratio) + ((to >> 16) & 0xFF) * ratio);
        int green = (int) (((from >> 8) & 0xFF) * (1 - ratio) + ((to >> 8) & 0xFF) * ratio);
        int blue = (int) ((from & 0xFF) * (1 - ratio) + (to & 0xFF) * ratio);
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    private int navBackground() {
        boolean image = "image".equals(store.backgroundType()) && !store.backgroundImage().isEmpty();
        return image ? Color.TRANSPARENT : colorCard;
    }

    private GradientDrawable selectedNavBackground() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(isDark() ? 0xFF2C2C2E : 0xFFE9E9ED);
        shape.setCornerRadius(dp(22));
        return shape;
    }

    private FrameLayout.LayoutParams matchFrame() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
    }

    // ------------------------------------------------------------------ pages

    private View buildDevicesPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), "top".equals(effectiveNavMode()) ? dp(84) : dp(28), dp(24), 0);
        page.addView(pageHeader(t("tab_devices"), null, null));
        page.addView(searchRow(t("devices_search"), text -> {
            deviceQuery = text;
            render();
        }, view -> openSubpage(buildDeviceForm(null))));
        batchBarDevices = buildBatchBar(false);
        page.addView(batchBarDevices);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(6), 0, dp(120));

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable heroBackground = new GradientDrawable();
        heroBackground.setColor(blend(colorPrimary,
                isDark() ? 0xFF1C1C1E : 0xFFFFFFFF, 0.88f));
        heroBackground.setCornerRadius(dp(24));
        hero.setBackground(heroBackground);
        hero.setPadding(dp(18), dp(16), dp(18), dp(16));
        Icon heroIcon = new Icon(this);
        heroIcon.setType(Icon.CHECK);
        heroIcon.setIconColor(colorPrimary);
        LinearLayout.LayoutParams heroIconParams = new LinearLayout.LayoutParams(dp(30), dp(30));
        heroIconParams.rightMargin = dp(14);
        hero.addView(heroIcon, heroIconParams);
        LinearLayout heroTexts = new LinearLayout(this);
        heroTexts.setOrientation(LinearLayout.VERTICAL);
        hero.addView(heroTexts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        heroTitle = new TextView(this);
        heroTitle.setTextColor(colorText);
        heroTitle.setTextSize(18);
        heroTitle.setTypeface(Typeface.DEFAULT_BOLD);
        heroTexts.addView(heroTitle);
        heroSub = body("");
        heroSub.setTextSize(11);
        heroSub.setPadding(0, dp(2), 0, 0);
        heroTexts.addView(heroSub);
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        heroParams.topMargin = dp(14);
        body.addView(hero, heroParams);

        devicesList = new LinearLayout(this);
        devicesList.setOrientation(LinearLayout.VERTICAL);
        body.addView(devicesList);
        emptyDevices = body(t("devices_empty"));
        emptyDevices.setPadding(0, dp(10), 0, 0);
        body.addView(emptyDevices);

        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
    }

    private View buildPlansPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), "top".equals(effectiveNavMode()) ? dp(84) : dp(28), dp(24), 0);
        page.addView(pageHeader(t("tab_plans"), null, null));
        page.addView(searchRow(t("plans_search"), text -> {
            planQuery = text;
            render();
        }, view -> openSubpage(buildPlanForm(null))));
        batchBarPlans = buildBatchBar(true);
        page.addView(batchBarPlans);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(6), 0, dp(120));
        plansList = new LinearLayout(this);
        plansList.setOrientation(LinearLayout.VERTICAL);
        body.addView(plansList);
        emptyPlans = body(t("plans_empty"));
        emptyPlans.setPadding(0, dp(10), 0, 0);
        body.addView(emptyPlans);

        scroll.addView(body);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
    }

    private ScrollView buildSettingsPage() {
        ScrollView scroll = pageScroll();
        settingsScroll = scroll;
        settingsContainer = new LinearLayout(this);
        settingsContainer.setOrientation(LinearLayout.VERTICAL);
        settingsContainer.setPadding(dp(24),
                "top".equals(effectiveNavMode()) ? dp(84) : dp(28), dp(24), dp(120));
        scroll.addView(settingsContainer);
        boolean restore = pendingSettingsScroll >= 0;
        if (restore) scroll.setAlpha(0f);
        suppressDetailAnimation = restore;
        openSettings(settingsDetail);
        suppressDetailAnimation = false;
        if (restore) {
            final int position = pendingSettingsScroll;
            pendingSettingsScroll = -1;
            scroll.post(() -> {
                scroll.scrollTo(0, position);
                scroll.setAlpha(1f);
            });
        }
        return scroll;
    }

    private void openSettings(String detail) {
        settingsDetail = detail;
        settingsContainer.removeAllViews();
        settingsGroup = null;
        pushList = null;
        emptyPush = null;
        serviceToggle = null;
        rootStatusView = null;
        if (detail == null) {
            addSettingsHeader();
            newSettingsGroup();
            addSettingsRow("push", t("push_title"), t("settings_push_sub"));
            addSettingsRow("language", t("lang_title"), t("settings_lang_sub"));
            newSettingsGroup();
            addSettingsRow("theme", t("theme_title"), t("settings_theme_sub"));
            newSettingsGroup();
            addSettingsRow("background", t("background_title"), t("settings_bg_sub"));
            addSettingsRow("about", t("about_title"), t("about_sub"));
            updateDockVisibility();
            render();
            return;
        }
        addBackRow();
        settingsContainer.addView(detailTitle(detail));
        settingsContainer.addView(new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
        if ("push".equals(detail)) buildPushDetail();
        else if ("language".equals(detail)) buildLanguageDetail();
        else if ("theme".equals(detail)) buildThemePage();
        else if ("background".equals(detail)) buildBackgroundDetail();
        else buildAboutDetail();
        if (detail != null && !suppressDetailAnimation) animatePage(settingsContainer);
        updateDockVisibility();
        render();
    }

    private void updateDockVisibility() {
        if (navContainer == null) return;
        boolean hidden = settingsDetail != null || subpageView != null;
        navContainer.setVisibility(hidden ? View.GONE : View.VISIBLE);
    }

    private void openSubpage(View view) {
        if (subpageView != null) {
            contentHost.removeView(subpageView);
            subpageView = null;
        }
        view.setBackgroundColor(colorBg);
        subpageView = view;
        contentHost.addView(view, matchFrame());
        contentHost.bringChildToFront(view);
        updateDockVisibility();
        animatePage(view);
    }

    private void closeSubpage() {
        if (subpageView == null) return;
        final View closing = subpageView;
        subpageView = null;
        updateDockVisibility();
        String animation = store.animation();
        if ("none".equals(animation)) {
            contentHost.removeView(closing);
            return;
        }
        if ("slide".equals(animation)) closing.animate().translationX(dp(24));
        if ("scale".equals(animation)) {
            closing.setScaleX(1f);
            closing.setScaleY(1f);
            closing.animate().scaleX(0.96f).scaleY(0.96f);
        }
        closing.animate().alpha(0f)
                .setDuration(store.animationDuration())
                .withEndAction(() -> contentHost.removeView(closing))
                .start();
    }

    private void addSettingsHeader() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(4));
        TextView title = new TextView(this);
        title.setText(t("tab_settings"));
        title.setTextColor(colorText);
        title.setTextSize(28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(darkToggleButton());
        settingsContainer.addView(header);
    }

    private View darkToggleButton() {
        LinearLayout holder = new LinearLayout(this);
        holder.setGravity(Gravity.CENTER);
        holder.setPadding(dp(10), dp(4), dp(2), dp(4));
        Icon icon = new Icon(this);
        icon.setType(isDark() ? Icon.SUN : Icon.MOON);
        icon.setIconColor(colorPrimary);
        holder.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        holder.setOnClickListener(view -> toggleTheme());
        return holder;
    }

    private void toggleTheme() {
        store.setThemeMode(isDark() ? "light" : "dark");
        if (!"none".equals(store.animation())) {
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
        recreate();
    }

    private View detailTitle(String detail) {
        TextView title = new TextView(this);
        title.setText(detailTitleText(detail));
        title.setTextColor(colorText);
        title.setTextSize(28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, 0, 0, dp(4));
        return title;
    }

    private String detailTitleText(String detail) {
        if ("push".equals(detail)) return t("push_title");
        if ("language".equals(detail)) return t("lang_title");
        if ("theme".equals(detail)) return t("theme_title");
        if ("background".equals(detail)) return t("background_title");
        return t("about_title");
    }

    private String detailDescription(String detail) {
        if ("push".equals(detail)) return t("settings_push_sub");
        if ("language".equals(detail)) return t("settings_lang_sub");
        if ("theme".equals(detail)) return t("settings_theme_sub");
        if ("background".equals(detail)) return t("settings_bg_sub");
        return t("about_sub");
    }

    private LinearLayout settingsGroup;

    private void addSettingsRow(final String key, String title, String subtitle) {
        if (settingsGroup == null) newSettingsGroup();
        if (settingsGroup.getChildCount() > 0) {
            View divider = new View(this);
            divider.setBackgroundColor(isDark() ? 0xFF2C2C2E : 0xFFEDEDF0);
            LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            dividerParams.leftMargin = dp(18);
            dividerParams.rightMargin = dp(18);
            settingsGroup.addView(divider, dividerParams);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(14), dp(18), dp(14));
        row.setOnClickListener(view -> openSettings(key));
        row.addView(iconTile(settingsIcon(key)));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(colorText);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(name);

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextColor(colorMuted);
        chevron.setTextSize(20);
        row.addView(chevron);
        settingsGroup.addView(row);
    }

    private void newSettingsGroup() {
        settingsGroup = new LinearLayout(this);
        settingsGroup.setOrientation(LinearLayout.VERTICAL);
        settingsGroup.setBackground(cardBackground());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        settingsContainer.addView(settingsGroup, params);
    }

    private void addBackRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(2), 0, dp(12));
        row.setOnClickListener(view -> goBackSettings());
        TextView back = new TextView(this);
        back.setText("←");
        back.setTextColor(colorText);
        back.setTextSize(24);
        row.addView(back);
        TextView label = new TextView(this);
        label.setText(" " + t("back"));
        label.setTextColor(colorText);
        label.setTextSize(16);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(label);
        settingsContainer.addView(row);
    }

    private void goBackSettings() {
        openSettings(null);
        String animation = store.animation();
        if ("none".equals(animation)) return;
        settingsContainer.setAlpha(0f);
        if ("slide".equals(animation)) settingsContainer.setTranslationX(-dp(28));
        if ("scale".equals(animation)) {
            settingsContainer.setScaleX(0.96f);
            settingsContainer.setScaleY(0.96f);
        }
        settingsContainer.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f)
                .setDuration(store.animationDuration()).start();
    }

    private void buildPushDetail() {
        TextView add = pillButton(t("add"), colorPrimary);
        add.setPadding(dp(16), dp(8), dp(16), dp(8));
        add.setOnClickListener(view -> showPushDialog(null));
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        addParams.topMargin = dp(4);
        addParams.bottomMargin = dp(4);
        settingsContainer.addView(add, addParams);
        pushList = new LinearLayout(this);
        pushList.setOrientation(LinearLayout.VERTICAL);
        settingsContainer.addView(pushList);
        emptyPush = body(t("push_empty"));
        emptyPush.setPadding(0, dp(8), 0, 0);
        settingsContainer.addView(emptyPush);
    }

    private void buildLanguageDetail() {
        RadioGroup group = new RadioGroup(this);
        group.setSaveEnabled(false);
        group.setSaveFromParentEnabled(false);
        String[] modes = {"zh", "zh_tw", "en"};
        String[] labels = {t("lang_zh"), t("lang_zh_tw"), t("lang_en")};
        String current = Lang.mode(this);
        for (int index = 0; index < modes.length; index++) {
            RadioButton button = radioButton(labels[index]);
            button.setTag(modes[index]);
            if (modes[index].equals(current)) button.setChecked(true);
            group.addView(button);
        }
        for (Lang.Pack pack : Lang.packs(this)) {
            RadioButton button = radioButton(pack.name + "（" + pack.count + "）");
            button.setTag("pack:" + pack.id);
            if (("pack:" + pack.id).equals(current)) button.setChecked(true);
            group.addView(button);
        }
        group.setOnCheckedChangeListener((parent, checkedId) -> {
            View checked = parent.findViewById(checkedId);
            if (checked == null || checked.getTag() == null) return;
            Lang.setMode(this, String.valueOf(checked.getTag()));
            recreate();
        });
        settingsContainer.addView(group);

        List<Lang.Pack> packs = Lang.packs(this);
        if (!packs.isEmpty()) {
            settingsContainer.addView(sectionTitle(t("lang_packs")));
            for (Lang.Pack pack : packs) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView label = body(pack.name + "（" + pack.count + "）");
                label.setTextColor(colorText);
                row.addView(label, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView delete = pillButton(t("delete"), 0x00000000);
                delete.setTextColor(colorDanger);
                delete.setPadding(dp(10), dp(6), dp(4), dp(6));
                delete.setOnClickListener(view -> {
                    String mode = Lang.mode(this);
                    Lang.removePack(this, pack.id);
                    if (mode.equals("pack:" + pack.id)) Lang.setMode(this, "zh");
                    toast(t("toast_deleted"));
                    recreate();
                });
                row.addView(delete);
                settingsContainer.addView(row);
            }
        }

        TextView importButton = pillButton(t("lang_import"), colorPrimary);
        importButton.setOnClickListener(view -> importLanguage());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(14);
        settingsContainer.addView(importButton, params);

        TextView help = body(t("lang_help"));
        help.setTextSize(11);
        help.setPadding(0, dp(10), 0, 0);
        settingsContainer.addView(help);
    }

    private void buildNavDetail() {
        RadioGroup group = new RadioGroup(this);
        group.setSaveEnabled(false);
        group.setSaveFromParentEnabled(false);
        String[][] options = {
                {"top", t("nav_top")},
                {"side", t("nav_side")},
                {"bottom", t("nav_bottom")},
                {"auto", t("nav_auto")},
        };
        for (String[] option : options) {
            RadioButton button = radioButton(option[1]);
            button.setTag(option[0]);
            if (option[0].equals(store.navMode())) button.setChecked(true);
            group.addView(button);
        }
        group.setOnCheckedChangeListener((parent, checkedId) -> {
            View checked = parent.findViewById(checkedId);
            if (checked != null && checked.getTag() != null) {
                store.setNavMode(String.valueOf(checked.getTag()));
                recreate();
            }
        });
        settingsContainer.addView(group);
    }

    private void buildAccentDetail() {
        settingsContainer.addView(sectionTitle(t("accent_section")));
        int[] palette = {
                0xFFEF4444, 0xFFF97316, 0xFFF59E0B, 0xFF22C55E,
                0xFF10B981, 0xFF0EA5E9, 0xFF3B82F6, 0xFF8B5CF6,
        };
        addSwatchRow(palette, color -> {
            store.setAccentColor(color);
            recreate();
        });

        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText hex = input(t("theme_custom_hint"), InputType.TYPE_CLASS_TEXT);
        colorRow.addView(hex, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView apply = pillButton(t("theme_apply"), colorPrimary);
        apply.setPadding(dp(12), dp(6), dp(12), dp(6));
        colorRow.addView(apply);
        LinearLayout.LayoutParams colorRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        colorRowParams.topMargin = dp(10);
        settingsContainer.addView(colorRow, colorRowParams);

        final TextView colorError = body(t("err_color"));
        colorError.setTextColor(colorDanger);
        colorError.setTextSize(11);
        colorError.setVisibility(View.GONE);
        settingsContainer.addView(colorError);

        hex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // No-op.
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                boolean valid = isValidColor(text == null ? "" : text.toString());
                hex.setTextColor(valid ? colorText : colorDanger);
                colorError.setVisibility(valid ? View.GONE : View.VISIBLE);
            }

            @Override
            public void afterTextChanged(Editable editable) {
                // Handled above.
            }
        });

        apply.setOnClickListener(view -> {
            String value = hex.getText().toString().trim();
            if (!isValidColor(value)) {
                hex.setTextColor(colorDanger);
                colorError.setVisibility(View.VISIBLE);
                return;
            }
            String normalized = value.startsWith("#") ? value : "#" + value;
            try {
                int parsed = Color.parseColor(normalized);
                store.setAccentColor(0xFF000000 | parsed);
                recreate();
            } catch (IllegalArgumentException error) {
                hex.setTextColor(colorDanger);
                colorError.setVisibility(View.VISIBLE);
            }
        });

        settingsContainer.addView(sectionTitle(t("dark_title")));
        RadioGroup darkGroup = new RadioGroup(this);
        darkGroup.setSaveEnabled(false);
        darkGroup.setSaveFromParentEnabled(false);
        String[][] darkOptions = {
                {"auto", t("dark_auto")},
                {"light", t("dark_light")},
                {"dark", t("dark_dark")},
        };
        String themeMode = store.themeMode();
        for (String[] option : darkOptions) {
            RadioButton button = radioButton(option[1]);
            button.setTag(option[0]);
            if (option[0].equals(themeMode)) button.setChecked(true);
            darkGroup.addView(button);
        }
        darkGroup.setOnCheckedChangeListener((parent, checkedId) -> {
            View checked = parent.findViewById(checkedId);
            if (checked != null && checked.getTag() != null) {
                store.setThemeMode(String.valueOf(checked.getTag()));
                if (!"none".equals(store.animation())) {
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                }
                recreate();
            }
        });
        settingsContainer.addView(darkGroup);

        settingsContainer.addView(sectionTitle(t("bg_section")));
        int[] backgrounds = {0xFFFFFFFF, 0xFFF3F4F6, 0xFF1B1F27, 0xFF0F1115,
                0xFFFEF3C7, 0xFFDBEAFE, 0xFFDCFCE7, 0xFFFCE7F3};
        addSwatchGrid(backgrounds, color -> {
            store.setBackgroundType("color");
            store.setBackgroundColor(color);
            recreate();
        });

        LinearLayout bgColorRow = new LinearLayout(this);
        bgColorRow.setOrientation(LinearLayout.HORIZONTAL);
        bgColorRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText bgHex = input(t("theme_custom_hint"), InputType.TYPE_CLASS_TEXT);
        bgColorRow.addView(bgHex, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView applyBg = pillButton(t("bg_apply"), colorPrimary);
        applyBg.setPadding(dp(12), dp(6), dp(12), dp(6));
        bgColorRow.addView(applyBg);
        LinearLayout.LayoutParams bgRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bgRowParams.topMargin = dp(8);
        settingsContainer.addView(bgColorRow, bgRowParams);

        final TextView bgError = body(t("err_color"));
        bgError.setTextColor(colorDanger);
        bgError.setTextSize(11);
        bgError.setVisibility(View.GONE);
        settingsContainer.addView(bgError);

        bgHex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // No-op.
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                boolean valid = isValidColor(text == null ? "" : text.toString());
                bgHex.setTextColor(valid ? colorText : colorDanger);
                bgError.setVisibility(valid ? View.GONE : View.VISIBLE);
            }

            @Override
            public void afterTextChanged(Editable editable) {
                // Handled above.
            }
        });

        applyBg.setOnClickListener(view -> {
            String value = bgHex.getText().toString().trim();
            if (!isValidColor(value)) {
                bgHex.setTextColor(colorDanger);
                bgError.setVisibility(View.VISIBLE);
                return;
            }
            String normalized = value.startsWith("#") ? value : "#" + value;
            try {
                int parsed = Color.parseColor(normalized);
                store.setBackgroundType("color");
                store.setBackgroundColor(0xFF000000 | parsed);
                recreate();
            } catch (IllegalArgumentException error) {
                bgHex.setTextColor(colorDanger);
                bgError.setVisibility(View.VISIBLE);
            }
        });

        TextView pickImage = pillButton(t("bg_pick"), colorPrimary);
        LinearLayout.LayoutParams pickParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pickParams.topMargin = dp(10);
        pickImage.setOnClickListener(view -> pickBackgroundImage());
        settingsContainer.addView(pickImage, pickParams);

        TextView clearImage = pillButton(t("bg_clear"), 0x00000000);
        clearImage.setTextColor(colorDanger);
        clearImage.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clearParams.topMargin = dp(12);
        clearImage.setOnClickListener(view -> {
            store.setBackgroundType("color");
            store.setBackgroundImage("");
            recreate();
        });
        settingsContainer.addView(clearImage, clearParams);

        if ("image".equals(store.backgroundType()) && !store.backgroundImage().isEmpty()) {
            settingsContainer.addView(sectionTitle(t("bg_blur")));
            LinearLayout blurRow = new LinearLayout(this);
            blurRow.setOrientation(LinearLayout.HORIZONTAL);
            blurRow.setGravity(Gravity.CENTER_VERTICAL);
            final SeekBar seek = new SeekBar(this);
            seek.setMax(25);
            seek.setProgress(store.backgroundBlur());
            blurRow.addView(seek, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final EditText blurInput = input("0", InputType.TYPE_CLASS_NUMBER);
            blurInput.setText(String.valueOf(store.backgroundBlur()));
            blurRow.addView(blurInput, new LinearLayout.LayoutParams(dp(64),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser) return;
                    store.setBackgroundBlur(progress);
                    blurInput.setText(String.valueOf(progress));
                    applyBackground();
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {
                    // No-op.
                }

                @Override
                public void onStopTrackingTouch(SeekBar bar) {
                    // No-op.
                }
            });
            blurInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                    // No-op.
                }

                @Override
                public void onTextChanged(CharSequence text, int start, int before, int count) {
                    try {
                        int value = Integer.parseInt(text == null ? "" : text.toString().trim());
                        if (value < 0 || value > 25) throw new NumberFormatException();
                        blurInput.setTextColor(colorText);
                        seek.setProgress(value);
                        store.setBackgroundBlur(value);
                        applyBackground();
                    } catch (NumberFormatException error) {
                        blurInput.setTextColor(colorDanger);
                    }
                }

                @Override
                public void afterTextChanged(Editable editable) {
                    // Handled above.
                }
            });
            settingsContainer.addView(blurRow);
        }
    }

    private boolean isValidColor(String value) {
        String normalized = value == null ? "" : value.trim();
        return normalized.matches("#?[0-9a-fA-F]{6}");
    }

    private void addSwatchRow(int[] colors, java.util.function.IntConsumer listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(8);
        settingsContainer.addView(row, rowParams);
        for (int color : colors) {
            View swatch = new View(this);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(color);
            shape.setCornerRadius(dp(16));
            shape.setStroke(dp(1), colorMuted);
            swatch.setBackground(shape);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(32), dp(32));
            params.setMargins(0, 0, dp(5), 0);
            swatch.setLayoutParams(params);
            swatch.setOnClickListener(view -> listener.accept(color));
            row.addView(swatch);
        }
    }

    private void addSwatchGrid(int[] colors, java.util.function.IntConsumer listener) {
        LinearLayout row = null;
        for (int index = 0; index < colors.length; index++) {
            if (index % 6 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowParams.topMargin = dp(6);
                settingsContainer.addView(row, rowParams);
            }
            View swatch = new View(this);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(colors[index]);
            shape.setCornerRadius(dp(18));
            shape.setStroke(dp(1), colorMuted);
            swatch.setBackground(shape);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
            params.setMargins(0, 0, dp(8), 0);
            swatch.setLayoutParams(params);
            final int color = colors[index];
            swatch.setOnClickListener(view -> listener.accept(color));
            if (row != null) row.addView(swatch);
        }
    }

    private void buildAnimationDetail() {
        RadioGroup group = new RadioGroup(this);
        group.setSaveEnabled(false);
        group.setSaveFromParentEnabled(false);
        String[][] options = {
                {"none", t("anim_none")},
                {"fade", t("anim_fade")},
                {"slide", t("anim_slide")},
                {"scale", t("anim_scale")},
        };
        String current = store.animation();
        for (String[] option : options) {
            RadioButton button = radioButton(option[1]);
            button.setTag(option[0]);
            if (option[0].equals(current)) button.setChecked(true);
            group.addView(button);
        }
        group.setOnCheckedChangeListener((parent, checkedId) -> {
            View checked = parent.findViewById(checkedId);
            if (checked != null && checked.getTag() != null) {
                store.setAnimation(String.valueOf(checked.getTag()));
            }
        });
        settingsContainer.addView(group);

        LinearLayout durationRow = new LinearLayout(this);
        durationRow.setOrientation(LinearLayout.HORIZONTAL);
        durationRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText duration = input("180", InputType.TYPE_CLASS_NUMBER);
        duration.setText(String.valueOf(store.animationDuration()));
        durationRow.addView(duration, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView unit = new TextView(this);
        unit.setText("ms");
        unit.setTextColor(colorMuted);
        unit.setTextSize(13);
        unit.setPadding(dp(6), 0, dp(10), 0);
        durationRow.addView(unit);
        TextView applyDuration = pillButton(t("anim_apply"), colorPrimary);
        applyDuration.setPadding(dp(12), dp(6), dp(12), dp(6));
        durationRow.addView(applyDuration);
        LinearLayout.LayoutParams durationRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        durationRowParams.topMargin = dp(14);
        settingsContainer.addView(durationRow, durationRowParams);
        applyDuration.setOnClickListener(view -> {
            try {
                int value = Integer.parseInt(duration.getText().toString().trim());
                if (value < 50 || value > 2000) throw new NumberFormatException();
                store.setAnimationDuration(value);
                toast(t("toast_saved"));
            } catch (NumberFormatException error) {
                duration.setTextColor(colorDanger);
                toast(t("err_duration"));
            }
        });
    }

    private void buildThemePage() {
        addThemeControlCard(t("dark_title"), null, segmentedGroup(
                new String[]{t("dark_auto"), t("dark_light"), t("dark_dark")},
                new String[]{"auto", "light", "dark"}, store.themeMode(), value -> {
                    store.setThemeMode(value);
                    recreateAnimated();
                }));

        addSwitchRow(t("monet_title"), t("monet_sub"), store.monetEnabled(),
                (toggle, checked) -> {
                    store.setMonetEnabled(checked);
                    recreateAnimated();
                });

        LinearLayout accentContent = new LinearLayout(this);
        accentContent.setOrientation(LinearLayout.VERTICAL);
        int[] palette = {
                0xFF3C7DF2, 0xFF22C55E, 0xFF10B981, 0xFF0EA5E9,
                0xFF8B5CF6, 0xFFEF4444, 0xFFF59E0B, 0xFFEC4899,
        };
        accentContent.addView(accentStrip(palette, color -> {
            store.setAccentColor(color);
            store.addAccentHistory(color);
            recreateAnimated();
        }));
        LinearLayout accentRow = new LinearLayout(this);
        accentRow.setOrientation(LinearLayout.HORIZONTAL);
        accentRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText accentHex = input(t("theme_custom_hint"), InputType.TYPE_CLASS_TEXT);
        accentRow.addView(accentHex, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView applyAccent = pillButton(t("theme_apply"), colorPrimary);
        applyAccent.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout.LayoutParams applyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        applyParams.leftMargin = dp(14);
        accentRow.addView(applyAccent, applyParams);
        LinearLayout.LayoutParams accentParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        accentParams.topMargin = dp(10);
        accentContent.addView(accentRow, accentParams);
        applyAccent.setOnClickListener(view -> {
            String value = accentHex.getText().toString().trim();
            if (!isValidColor(value)) {
                accentHex.setTextColor(colorDanger);
                toast(t("err_color"));
                return;
            }
            try {
                int parsed = Color.parseColor(value.startsWith("#") ? value : "#" + value);
                int color = 0xFF000000 | parsed;
                store.setAccentColor(color);
                store.addAccentHistory(color);
                recreateAnimated();
            } catch (IllegalArgumentException error) {
                accentHex.setTextColor(colorDanger);
                toast(t("err_color"));
            }
        });
        addThemeControlCard(t("accent_section"), null, accentContent);

        addSwitchRow(t("floating_title"), t("floating_sub"), store.floatingNav(),
                (toggle, checked) -> {
                    store.setFloatingNav(checked);
                    recreateAnimated();
                });

        String navCurrent = "auto".equals(store.navMode()) ? "bottom" : store.navMode();
        addThemeControlCard(t("nav_title"), null, segmentedGroup(
                new String[]{t("nav_top"), t("nav_side"), t("nav_bottom")},
                new String[]{"top", "side", "bottom"}, navCurrent, value -> {
                    store.setNavMode(value);
                    recreateAnimated();
                }));

        LinearLayout animContent = new LinearLayout(this);
        animContent.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout durationRow = new LinearLayout(this);
        durationRow.setOrientation(LinearLayout.HORIZONTAL);
        durationRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText duration = input("180", InputType.TYPE_CLASS_NUMBER);
        duration.setText(String.valueOf(store.animationDuration()));
        durationRow.addView(duration, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView unit = new TextView(this);
        unit.setText("ms");
        unit.setTextColor(colorMuted);
        unit.setTextSize(13);
        unit.setPadding(dp(6), 0, dp(10), 0);
        durationRow.addView(unit);
        TextView applyDuration = pillButton(t("anim_apply"), colorPrimary);
        applyDuration.setPadding(dp(12), dp(6), dp(12), dp(6));
        durationRow.addView(applyDuration);

        animContent.addView(segmentedGroup(
                new String[]{t("anim_none"), t("anim_fade"), t("anim_slide"), t("anim_scale")},
                new String[]{"none", "fade", "slide", "scale"}, store.animation(),
                value -> {
                    store.setAnimation(value);
                    durationRow.setVisibility("none".equals(value) ? View.GONE : View.VISIBLE);
                }));
        LinearLayout.LayoutParams durationParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        durationParams.topMargin = dp(14);
        durationRow.setVisibility("none".equals(store.animation()) ? View.GONE : View.VISIBLE);
        animContent.addView(durationRow, durationParams);
        applyDuration.setOnClickListener(view -> {
            try {
                int value = Integer.parseInt(duration.getText().toString().trim());
                if (value < 50 || value > 2000) throw new NumberFormatException();
                store.setAnimationDuration(value);
                toast(t("toast_saved"));
            } catch (NumberFormatException error) {
                duration.setTextColor(colorDanger);
                toast(t("err_duration"));
            }
        });
        addThemeControlCard(t("anim_title"), null, animContent);
    }

    private void addThemeControlCard(String title, String subtitle, View content) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBackground());
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(colorText);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(name);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = body(subtitle);
            sub.setTextSize(11);
            sub.setPadding(0, dp(2), 0, 0);
            card.addView(sub);
        }
        LinearLayout.LayoutParams contentParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        contentParams.topMargin = dp(10);
        card.addView(content, contentParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(12);
        settingsContainer.addView(card, params);
    }

    private View segmentedGroup(String[] labels, String[] values, String current,
                                java.util.function.Consumer<String> onSelect) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setPadding(dp(3), dp(3), dp(3), dp(3));
        GradientDrawable track = new GradientDrawable();
        track.setColor(isDark() ? 0xFF2C2C2E : 0xFFE9E9ED);
        track.setCornerRadius(dp(12));
        group.setBackground(track);
        final TextView[] items = new TextView[labels.length];
        for (int index = 0; index < labels.length; index++) {
            final int selected = index;
            TextView item = new TextView(this);
            item.setText(labels[index]);
            item.setTextSize(13);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(6), dp(9), dp(6), dp(9));
            items[index] = item;
            item.setOnClickListener(view -> {
                for (int child = 0; child < items.length; child++) {
                    GradientDrawable pill = new GradientDrawable();
                    pill.setColor(child == selected ? colorCard : 0x00000000);
                    pill.setCornerRadius(dp(10));
                    items[child].setBackground(pill);
                    items[child].setTextColor(child == selected ? colorText : colorMuted);
                    items[child].setTypeface(child == selected
                            ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
                onSelect.accept(values[selected]);
            });
            group.addView(item, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        for (int index = 0; index < items.length; index++) {
            boolean active = values[index].equals(current);
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(active ? colorCard : 0x00000000);
            pill.setCornerRadius(dp(10));
            items[index].setBackground(pill);
            items[index].setTextColor(active ? colorText : colorMuted);
            items[index].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        return group;
    }

    private View accentStrip(int[] palette, java.util.function.IntConsumer listener) {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 0, dp(4), 0);
        for (int color : palette) row.addView(colorSwatch(color, false, listener));
        for (int color : store.accentHistory()) row.addView(colorSwatch(color, true, listener));
        scroll.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private View colorSwatch(int color, boolean recent,
                             java.util.function.IntConsumer listener) {
        View swatch = new View(this);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(16));
        shape.setStroke(dp(recent ? 2 : 1), recent ? colorText : colorMuted);
        swatch.setBackground(shape);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(32), dp(32));
        params.setMargins(0, 0, dp(8), 0);
        swatch.setLayoutParams(params);
        swatch.setOnClickListener(view -> listener.accept(color));
        return swatch;
    }

    private View accentSwatches(int[] colors, java.util.function.IntConsumer listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int color : colors) {
            View swatch = new View(this);
            GradientDrawable shape = new GradientDrawable();
            shape.setColor(color);
            shape.setCornerRadius(dp(16));
            shape.setStroke(dp(1), colorMuted);
            swatch.setBackground(shape);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(32), dp(32));
            params.setMargins(0, 0, dp(5), 0);
            swatch.setLayoutParams(params);
            swatch.setOnClickListener(view -> listener.accept(color));
            row.addView(swatch);
        }
        return row;
    }

    private View previewRow(String label) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextColor(colorMuted);
        view.setTextSize(12);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(isDark() ? 0xFF2C2C2E : 0xFFF4F4F6);
        shape.setCornerRadius(dp(12));
        view.setBackground(shape);
        view.setPadding(dp(12), dp(10), dp(12), dp(10));
        return view;
    }

    private void addSegmented(String[] labels, String[] values, String current,
                              java.util.function.Consumer<String> onSelect) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setPadding(dp(3), dp(3), dp(3), dp(3));
        GradientDrawable track = new GradientDrawable();
        track.setColor(isDark() ? 0xFF2C2C2E : 0xFFE9E9ED);
        track.setCornerRadius(dp(12));
        group.setBackground(track);
        final TextView[] items = new TextView[labels.length];
        for (int index = 0; index < labels.length; index++) {
            final int selected = index;
            TextView item = new TextView(this);
            item.setText(labels[index]);
            item.setTextSize(13);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(6), dp(9), dp(6), dp(9));
            items[index] = item;
            item.setOnClickListener(view -> {
                for (int child = 0; child < items.length; child++) {
                    GradientDrawable pill = new GradientDrawable();
                    pill.setColor(child == selected ? colorCard : 0x00000000);
                    pill.setCornerRadius(dp(10));
                    items[child].setBackground(pill);
                    items[child].setTextColor(child == selected ? colorText : colorMuted);
                    items[child].setTypeface(child == selected
                            ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
                onSelect.accept(values[selected]);
            });
            group.addView(item, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        for (int index = 0; index < items.length; index++) {
            boolean active = values[index].equals(current);
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(active ? colorCard : 0x00000000);
            pill.setCornerRadius(dp(10));
            items[index].setBackground(pill);
            items[index].setTextColor(active ? colorText : colorMuted);
            items[index].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        settingsContainer.addView(group, params);
    }

    private Toggle addSwitchRow(String title, String subtitle, boolean checked,
                                Toggle.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(cardBackground());
        row.setPadding(dp(18), dp(14), dp(18), dp(14));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(colorText);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(name);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = body(subtitle);
            sub.setTextSize(11);
            sub.setPadding(0, dp(2), dp(12), 0);
            texts.addView(sub);
        }
        Toggle toggle = new Toggle(this);
        toggle.setColors(colorPrimary, isDark() ? 0xFF3A3A3C : 0xFFD1D1D6, 0xFFFFFFFF);
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener(listener);
        row.addView(toggle);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        settingsContainer.addView(row, params);
        return toggle;
    }

    private void recreateAnimated() {
        if (!"none".equals(store.animation())) {
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
        recreate();
    }

    private void buildBackgroundDetail() {
        LinearLayout permissionCard = new LinearLayout(this);
        permissionCard.setOrientation(LinearLayout.VERTICAL);
        permissionCard.setBackground(cardBackground());
        TextView permissionTitle = new TextView(this);
        permissionTitle.setText(t("perm_title"));
        permissionTitle.setTextColor(colorText);
        permissionTitle.setTextSize(16);
        permissionTitle.setTypeface(Typeface.DEFAULT_BOLD);
        permissionTitle.setPadding(dp(18), dp(16), dp(18), dp(6));
        permissionCard.addView(permissionTitle);
        addPermissionRow(permissionCard, t("perm_notification"), hasNotificationPermission(), () -> {
            if (hasNotificationPermission()) {
                openNotificationSettings();
            } else {
                requestNotificationPermission();
            }
        }, false);
        addPermissionRow(permissionCard, t("perm_alarm"), AlarmScheduler.canScheduleExact(this),
                this::requestExactAlarmPermission, true);
        addPermissionRow(permissionCard, t("perm_battery"), ignoringBatteryOptimizations(),
                this::requestIgnoreBatteryOptimizations, true);
        LinearLayout.LayoutParams permissionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        permissionParams.topMargin = dp(8);
        settingsContainer.addView(permissionCard, permissionParams);

        serviceToggle = addSwitchRow(t("service_toggle"), t("service_sub"),
                store.serviceEnabled(), (toggle, checked) -> {
                    if (syncingServiceToggle) return;
                    store.setServiceEnabled(checked);
                    if (checked) {
                        if (!hasNotificationPermission()) {
                            requestNotificationPermission();
                            showNotificationPermissionDialog();
                        }
                        WolService.start(this);
                        toast(t("toast_service_on"));
                    } else {
                        WolService.stop(this);
                        toast(t("toast_service_off"));
                    }
                });

        rootToggle = addSwitchRow(t("root_mode"), t("root_sub"), false, (toggle, checked) -> {
            if (syncingRootToggle) return;
            if (checked) {
                applyRoot();
            } else {
                new Thread(() -> {
                    RootKeeper.removeWatchdog();
                    runOnUiThread(() -> {
                        toast(t("root_removed"));
                        updateRootStatus();
                    });
                }, "wol-root-remove").start();
            }
        });
        rootToggle.setEnabled(false);
        rootToggle.setAlpha(0.4f);

        TextView rootHint = body(t("root_hint"));
        rootHint.setTextSize(12);
        rootHint.setPadding(0, dp(8), 0, 0);
        settingsContainer.addView(rootHint);

        rootStatusView = body(t("root_checking"));
        rootStatusView.setTextSize(12);
        rootStatusView.setPadding(0, dp(6), 0, 0);
        settingsContainer.addView(rootStatusView);
        updateRootStatus();
    }

    private void buildAboutDetail() {
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(88), dp(88));
        iconParams.gravity = Gravity.CENTER_HORIZONTAL;
        iconParams.topMargin = dp(8);
        settingsContainer.addView(icon, iconParams);

        TextView name = new TextView(this);
        name.setText(t("app_name"));
        name.setTextColor(colorText);
        name.setTextSize(24);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(12);
        settingsContainer.addView(name, nameParams);

        TextView version = body(t("about_version_prefix") + " " + versionName());
        version.setTextSize(13);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, dp(4), 0, 0);
        settingsContainer.addView(version);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBackground());
        addInfoRow(card, "GitHub", "Alzneo/PlanWoL", false,
                view -> openUrl("https://github.com/Alzneo/PlanWoL"));
        addInfoRow(card, t("oss_label"), "", true, view -> {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(t("oss_label"))
                    .setItems(new String[]{t("oss_lucide"), t("oss_android")}, (picker, which) ->
                            openUrl(which == 0
                                    ? "https://github.com/lucide-icons/lucide"
                                    : "https://github.com/aosp-mirror/platform_frameworks_base"))
                    .setNegativeButton(t("cancel"), null)
                    .create();
            dialog.show();
            styleDialog(dialog);
        });
        addInfoRow(card, t("license_label"), t("license_value"), true, view -> {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(t("license_label"))
                    .setMessage("MIT License\n\nCopyright (c) 2026 Alzneo")
                    .setPositiveButton(t("ok"), null)
                    .create();
            dialog.show();
            styleDialog(dialog);
        });
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(18);
        settingsContainer.addView(card, cardParams);

        TextView description = body(t("about_desc"));
        description.setTextSize(12);
        description.setGravity(Gravity.CENTER);
        description.setPadding(0, dp(16), 0, 0);
        settingsContainer.addView(description);
    }

    private void addInfoRow(LinearLayout card, String label, String value, boolean divider,
                            View.OnClickListener listener) {
        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(isDark() ? 0xFF2C2C2E : 0xFFEDEDF0);
            LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            lineParams.leftMargin = dp(18);
            lineParams.rightMargin = dp(18);
            card.addView(line, lineParams);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(15), dp(18), dp(15));
        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(colorText);
        name.setTextSize(14);
        row.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!value.isEmpty()) {
            TextView extra = new TextView(this);
            extra.setText(value);
            extra.setTextColor(colorMuted);
            extra.setTextSize(13);
            extra.setPadding(0, 0, dp(6), 0);
            row.addView(extra);
        }
        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextColor(colorMuted);
        chevron.setTextSize(20);
        row.addView(chevron);
        row.setOnClickListener(listener);
        card.addView(row);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException error) {
            toast(url);
        }
    }

    private void addPermissionRow(LinearLayout card, String title, boolean granted,
                                  Runnable action, boolean divider) {
        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(isDark() ? 0xFF2C2C2E : 0xFFEDEDF0);
            LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
            lineParams.leftMargin = dp(18);
            lineParams.rightMargin = dp(18);
            card.addView(line, lineParams);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(14), dp(14), dp(14));
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(colorText);
        name.setTextSize(15);
        row.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView status = new TextView(this);
        status.setText(granted ? t("perm_granted") : t("perm_denied"));
        status.setTextColor(granted ? colorPrimary : colorDanger);
        status.setTextSize(12);
        status.setPadding(0, 0, dp(10), 0);
        row.addView(status);
        TextView actionText = new TextView(this);
        actionText.setText(granted ? t("perm_settings") : t("perm_request"));
        actionText.setTextColor(colorPrimary);
        actionText.setTextSize(13);
        actionText.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(actionText);
        row.setOnClickListener(view -> action.run());
        card.addView(row);
    }

    private boolean ignoringBatteryOptimizations() {
        android.os.PowerManager power = (android.os.PowerManager)
                getSystemService(POWER_SERVICE);
        return power != null && power.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void requestIgnoreBatteryOptimizations() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException error) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (ActivityNotFoundException ignored) {
                toast(t("err_no_settings_page"));
            }
        }
    }

    private ScrollView pageScroll() {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.TRANSPARENT);
        return scroll;
    }

    private LinearLayout pageRoot(ScrollView scroll) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int topPadding = "top".equals(effectiveNavMode()) ? dp(84) : dp(28);
        root.setPadding(dp(24), topPadding, dp(24), dp(120));
        scroll.addView(root);
        return root;
    }

    private String effectiveNavMode() {
        String mode = store.navMode();
        int widthDp = getResources().getConfiguration().screenWidthDp;
        if ("auto".equals(mode)) mode = widthDp >= 600 ? "side" : "bottom";
        return mode;
    }

    private EditText searchField(String hint, final TextListener listener) {
        EditText field = input(hint, InputType.TYPE_CLASS_TEXT);
        field.setTextSize(14);
        field.setTextColor(colorText);
        field.setHintTextColor(colorMuted);
        field.setSingleLine(true);
        field.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(isDark() ? 0xFF2C2C2E : 0xFFE9E9ED);
        shape.setCornerRadius(dp(14));
        field.setBackground(shape);
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // No-op.
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                listener.onText(text == null ? "" : text.toString());
            }

            @Override
            public void afterTextChanged(Editable editable) {
                // Handled in onTextChanged.
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        field.setLayoutParams(params);
        return field;
    }

    private View pageHeader(String title, String action, View.OnClickListener listener) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(4));
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(colorText);
        label.setTextSize(28);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (listener != null) {
            header.addView(addCircleButton(listener), new LinearLayout.LayoutParams(dp(44), dp(44)));
        }
        return header;
    }

    private boolean veryLight(int color) {
        double red = ((color >> 16) & 0xFF) / 255.0;
        double green = ((color >> 8) & 0xFF) / 255.0;
        double blue = (color & 0xFF) / 255.0;
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue > 0.8;
    }

    private TextView addCircleButton(View.OnClickListener listener) {
        TextView add = new TextView(this);
        add.setText("+");
        add.setTextSize(24);
        add.setTextColor(veryLight(colorPrimary) ? 0xFF111111 : Color.WHITE);
        add.setGravity(Gravity.CENTER);
        add.setIncludeFontPadding(false);
        add.setPadding(0, 0, 0, 0);
        GradientDrawable addBackground = new GradientDrawable();
        addBackground.setColor(colorPrimary);
        addBackground.setCornerRadius(dp(22));
        add.setBackground(new android.graphics.drawable.InsetDrawable(addBackground, dp(1)));
        add.setOnClickListener(listener);
        return add;
    }

    private View searchRow(String hint, TextListener listener, View.OnClickListener addListener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        EditText field = searchField(hint, listener);
        LinearLayout.LayoutParams fieldParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        fieldParams.topMargin = dp(5);
        row.addView(field, fieldParams);
        TextView add = addCircleButton(addListener);
        LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(dp(44), dp(44));
        addParams.leftMargin = dp(14);
        addParams.topMargin = dp(6);
        addParams.bottomMargin = dp(2);
        row.addView(add, addParams);
        return row;
    }

    private View cardHeader(String title, String action, View.OnClickListener listener) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(colorText);
        label.setTextSize(17);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView button = new TextView(this);
        button.setText(action);
        button.setTextColor(colorText);
        button.setTextSize(14);
        button.setPadding(dp(10), dp(6), dp(2), dp(6));
        button.setOnClickListener(listener);
        header.addView(button);
        return header;
    }

    private View sectionTitle(String title) {
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(colorText);
        label.setTextSize(17);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setPadding(0, 0, 0, dp(6));
        return label;
    }

    // ---------------------------------------------------------------- render

    private void render() {
        if (devicesList == null) return;
        devicesList.removeAllViews();
        plansList.removeAllViews();

        List<Store.Target> targets = store.targets();
        String query = deviceQuery.trim().toLowerCase(Locale.ROOT);
        int shownTargets = 0;
        for (Store.Target target : targets) {
            if (!query.isEmpty() && !matchesTarget(target, query)) continue;
            devicesList.addView(targetRow(target));
            shownTargets++;
        }
        emptyDevices.setText(targets.isEmpty() ? t("devices_empty") : t("no_results"));
        emptyDevices.setVisibility(shownTargets == 0 ? View.VISIBLE : View.GONE);

        List<Store.Plan> plans = store.plans();
        String planFilter = planQuery.trim().toLowerCase(Locale.ROOT);
        int shownPlans = 0;
        for (Store.Plan plan : plans) {
            if (!planFilter.isEmpty() && !matchesPlan(plan, planFilter)) continue;
            plansList.addView(planRow(plan));
            shownPlans++;
        }
        emptyPlans.setText(plans.isEmpty() ? t("plans_empty") : t("no_results"));
        emptyPlans.setVisibility(shownPlans == 0 ? View.VISIBLE : View.GONE);

        if (pushList != null) {
            pushList.removeAllViews();
            List<PushChannel> channels = store.channels();
            emptyPush.setVisibility(channels.isEmpty() ? View.VISIBLE : View.GONE);
            for (PushChannel channel : channels) pushList.addView(pushRow(channel));
        }

        if (heroTitle != null) {
            heroTitle.setText(String.format(Locale.CHINA, t("hero_counts"),
                    targets.size(), plans.size()));
            heroSub.setText(t("hero_sub"));
        }
        updateBatchBars();
    }

    private boolean matchesTarget(Store.Target target, String query) {
        return target.name.toLowerCase(Locale.ROOT).contains(query)
                || target.mac.toLowerCase(Locale.ROOT).contains(query)
                || target.broadcast.toLowerCase(Locale.ROOT).contains(query);
    }

    private boolean matchesPlan(Store.Plan plan, String query) {
        StringBuilder text = new StringBuilder();
        text.append(plan.name).append(' ')
                .append(String.format(Locale.US, "%02d:%02d", plan.hour, plan.minute)).append(' ')
                .append(describePlan(plan)).append(' ')
                .append(devicesSummary(plan));
        return text.toString().toLowerCase(Locale.ROOT).contains(query);
    }

    private GradientDrawable selectionBackground() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(blend(colorPrimary, colorCard, 0.84f));
        shape.setCornerRadius(dp(24));
        shape.setStroke(dp(1), colorPrimary);
        return shape;
    }

    private View batchCheck(boolean selected) {
        Icon icon = new Icon(this);
        icon.setType(Icon.CHECK);
        icon.setIconColor(colorPrimary);
        icon.setAlpha(selected ? 1f : 0.15f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(22), dp(22));
        params.leftMargin = dp(8);
        icon.setLayoutParams(params);
        return icon;
    }

    private void startBatch(String id, boolean plans) {
        batchMode = true;
        batchPlans = plans;
        batchIds.clear();
        batchIds.add(id);
        updateBatchBars();
        render();
    }

    private void toggleBatch(String id) {
        if (!batchIds.remove(id)) batchIds.add(id);
        if (batchIds.isEmpty()) batchMode = false;
        updateBatchBars();
        render();
    }

    private void exitBatch() {
        batchMode = false;
        batchIds.clear();
        updateBatchBars();
        render();
    }

    private void updateBatchBars() {
        if (batchLabelDevices != null) {
            batchBarDevices.setVisibility(batchMode && !batchPlans ? View.VISIBLE : View.GONE);
            batchLabelDevices.setText(String.format(Locale.CHINA, t("batch_selected"),
                    batchIds.size()));
        }
        if (batchLabelPlans != null) {
            batchBarPlans.setVisibility(batchMode && batchPlans ? View.VISIBLE : View.GONE);
            batchLabelPlans.setText(String.format(Locale.CHINA, t("batch_selected"),
                    batchIds.size()));
        }
    }

    private LinearLayout buildBatchBar(final boolean plans) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(cardBackground());
        bar.setPadding(dp(14), dp(10), dp(10), dp(10));
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.topMargin = dp(10);
        bar.setLayoutParams(barParams);

        TextView label = body("0");
        label.setTextColor(colorText);
        label.setTextSize(13);
        bar.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (plans) batchLabelPlans = label;
        else batchLabelDevices = label;

        TextView all = pillButton(t("batch_all"), 0x00000000);
        all.setTextColor(colorPrimary);
        all.setPadding(dp(10), dp(6), dp(10), dp(6));
        all.setOnClickListener(view -> {
            batchIds.clear();
            if (plans) {
                for (Store.Plan plan : store.plans()) batchIds.add(plan.id);
            } else {
                for (Store.Target target : store.targets()) batchIds.add(target.id);
            }
            updateBatchBars();
            render();
        });
        bar.addView(all);

        if (!plans) {
            TextView wake = pillButton(t("wake"), colorPrimary);
            wake.setPadding(dp(12), dp(6), dp(12), dp(6));
            wake.setOnClickListener(view -> {
                List<Store.Target> targets = new ArrayList<>(store.targets());
                for (Store.Target target : targets) {
                    if (batchIds.contains(target.id)) wakeNow(target);
                }
                exitBatch();
            });
            bar.addView(wake);
        }

        TextView delete = pillButton(t("delete"), 0x00000000);
        delete.setTextColor(colorDanger);
        delete.setPadding(dp(10), dp(6), dp(10), dp(6));
        delete.setOnClickListener(view -> {
            new AlertDialog.Builder(this)
                    .setTitle(String.format(Locale.CHINA, t("batch_delete"), batchIds.size()))
                    .setPositiveButton(t("delete"), (dialog, which) -> {
                        if (plans) {
                            for (String id : new ArrayList<>(batchIds)) {
                                AlarmScheduler.cancel(this, id);
                                store.removePlan(id);
                            }
                        } else {
                            for (String id : new ArrayList<>(batchIds)) {
                                store.removeTarget(id);
                            }
                        }
                        exitBatch();
                    })
                    .setNegativeButton(t("cancel"), null)
                    .show();
        });
        bar.addView(delete);

        TextView cancel = pillButton(t("cancel"), 0x00000000);
        cancel.setTextColor(colorMuted);
        cancel.setPadding(dp(10), dp(6), dp(10), dp(6));
        cancel.setOnClickListener(view -> exitBatch());
        bar.addView(cancel);
        return bar;
    }

    private View targetRow(final Store.Target target) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean batchActive = batchMode && !batchPlans;
        boolean selected = batchIds.contains(target.id);
        row.setBackground(batchActive && selected ? selectionBackground() : cardBackground());
        row.setPadding(dp(18), dp(16), dp(12), dp(16));
        row.setLayoutParams(rowParams());
        row.setOnClickListener(view -> {
            if (batchMode && !batchPlans) {
                toggleBatch(target.id);
            } else {
                openSubpage(buildDeviceDetail(target));
            }
        });
        row.setOnLongClickListener(view -> {
            startBatch(target.id, false);
            return true;
        });
        row.addView(iconTile(Icon.MONITOR));
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = new TextView(this);
        name.setText(target.name);
        name.setTextColor(colorText);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(name);

        TextView detail = new TextView(this);
        String maskSuffix = target.mask.isEmpty() ? "" : "  →  " + target.mask;
        detail.setText(target.mac + "  →  " + formatEndpoint(target.broadcast, target.port) + maskSuffix);
        detail.setTextColor(colorMuted);
        detail.setTextSize(12);
        detail.setPadding(0, dp(4), 0, 0);
        info.addView(detail);
        if (batchActive) row.addView(batchCheck(selected));
        return row;
    }

    private View planRow(final Store.Plan plan) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean batchActive = batchMode && batchPlans;
        boolean selected = batchIds.contains(plan.id);
        row.setBackground(batchActive && selected ? selectionBackground() : cardBackground());
        row.setPadding(dp(18), dp(16), dp(12), dp(16));
        row.setLayoutParams(rowParams());
        row.setOnClickListener(view -> {
            if (batchMode && batchPlans) {
                toggleBatch(plan.id);
            } else {
                openSubpage(buildPlanDetail(plan));
            }
        });
        row.setOnLongClickListener(view -> {
            startBatch(plan.id, true);
            return true;
        });
        row.addView(iconTile(Icon.PLAN));
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String time = String.format(Locale.US, "%02d:%02d", plan.hour, plan.minute);
        TextView title = new TextView(this);
        title.setText(plan.name.isEmpty() ? time : plan.name);
        title.setTextColor(colorText);
        title.setTextSize(plan.name.isEmpty() ? 22 : 17);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(title);

        TextView detail = new TextView(this);
        detail.setText(time + "  ·  " + describePlan(plan));
        detail.setTextColor(colorMuted);
        detail.setTextSize(12);
        detail.setPadding(0, dp(2), 0, 0);
        info.addView(detail);

        TextView devices = body(devicesSummary(plan));
        devices.setTextSize(11);
        devices.setPadding(0, dp(2), 0, 0);
        info.addView(devices);

        TextView next = new TextView(this);
        next.setText(t("next_run") + " " + formatAt(plan.at));
        next.setTextColor(colorMuted);
        next.setTextSize(11);
        next.setPadding(0, dp(2), 0, 0);
        info.addView(next);
        if (batchActive) row.addView(batchCheck(selected));
        return row;
    }

    private String devicesSummary(Store.Plan plan) {
        List<String> names = new ArrayList<>();
        boolean missing = false;
        for (String id : plan.targets) {
            Store.Target target = store.target(id);
            if (target == null) {
                missing = true;
            } else {
                names.add(target.name);
            }
        }
        String summary = names.isEmpty() ? t("plan_no_devices") : join(names);
        if (missing) summary += "  ·  " + t("plan_missing_devices");
        return summary;
    }

    private String devicesSummary(List<Store.Target> devices, List<String> selected) {
        List<String> names = new ArrayList<>();
        for (Store.Target device : devices) {
            if (selected.contains(device.id)) names.add(device.name);
        }
        return names.isEmpty() ? t("plan_no_devices") : join(names);
    }

    private void showDevicePicker(final List<Store.Target> devices, final List<String> selected,
                                  final TextView summary) {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(20), dp(8), dp(20), dp(4));
        final CheckBox[] boxes = new CheckBox[devices.size()];
        for (int index = 0; index < devices.size(); index++) {
            Store.Target device = devices.get(index);
            CheckBox box = new CheckBox(this);
            box.setText(device.name + "  (" + device.mac + ")");
            box.setTextSize(14);
            box.setTextColor(colorText);
            box.setButtonTintList(android.content.res.ColorStateList.valueOf(colorPrimary));
            box.setChecked(selected.contains(device.id));
            box.setPadding(dp(4), dp(10), dp(4), dp(10));
            boxes[index] = box;
            list.addView(box);
        }
        ScrollView scroller = new ScrollView(this);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.addView(list);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(t("select_devices"))
                .setView(scroller)
                .setPositiveButton(t("ok"), (picker, which) -> {
                    selected.clear();
                    for (int index = 0; index < boxes.length; index++) {
                        if (boxes[index].isChecked()) selected.add(devices.get(index).id);
                    }
                    summary.setText(devicesSummary(devices, selected));
                })
                .setNeutralButton(t("select_all"), null)
                .setNegativeButton(t("cancel"), null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                .setOnClickListener(view -> {
                    for (CheckBox box : boxes) box.setChecked(true);
                }));
        dialog.show();
        styleDialog(dialog);
    }

    private String join(List<String> values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) builder.append("、");
            builder.append(value);
        }
        return builder.toString();
    }

    private View pushRow(final PushChannel channel) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(cardBackground());
        row.setPadding(dp(14), dp(10), dp(8), dp(10));
        row.setLayoutParams(rowParams());
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = new TextView(this);
        name.setText(channel.name.isEmpty() ? typeLabel(channel.type) : channel.name);
        name.setTextColor(colorText);
        name.setTextSize(15);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(name);

        TextView detail = new TextView(this);
        String status = channel.lastStatus.isEmpty() ? "" : "  ·  " + channel.lastStatus;
        detail.setText(typeLabel(channel.type)
                + (channel.enabled ? "" : "  ·  " + t("disabled")) + status);
        detail.setTextColor(channel.lastStatus.startsWith(t("status_failed")) ? colorDanger : colorMuted);
        detail.setTextSize(11);
        detail.setPadding(0, dp(3), 0, 0);
        info.addView(detail);

        TextView test = pillButton(t("test"), colorPrimary);
        test.setPadding(dp(10), dp(6), dp(10), dp(6));
        test.setOnClickListener(view -> testChannel(channel));
        row.addView(test);

        TextView edit = pillButton(t("edit"), 0x00000000);
        edit.setTextColor(colorText);
        edit.setPadding(dp(10), dp(6), dp(4), dp(6));
        edit.setOnClickListener(view -> showPushDialog(channel));
        row.addView(edit);

        TextView delete = pillButton(t("delete"), 0x00000000);
        delete.setTextColor(colorDanger);
        delete.setPadding(dp(6), dp(6), dp(6), dp(6));
        delete.setOnClickListener(view -> confirmDeleteChannel(channel));
        row.addView(delete);
        return row;
    }

    // --------------------------------------------------------------- dialogs

    private void addSubpageBack(LinearLayout root) {
        TextView back = new TextView(this);
        back.setText("← " + t("back"));
        back.setTextColor(colorMuted);
        back.setTextSize(15);
        back.setPadding(0, 0, 0, dp(10));
        back.setOnClickListener(view -> closeSubpage());
        root.addView(back);
    }

    private TextView subpageTitle(String title) {
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(colorText);
        label.setTextSize(26);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setPadding(0, 0, 0, dp(10));
        return label;
    }

    private View buildDeviceForm(final Store.Target existing) {
        ScrollView scroll = pageScroll();
        LinearLayout root = pageRoot(scroll);
        addSubpageBack(root);
        root.addView(subpageTitle(existing == null ? t("add_device") : t("edit_device")));

        final EditText name = input(t("device_name_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText mac = input(t("mac_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText ip = input(t("ip_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText broadcastInput = input(t("broadcast_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText port = input(t("port"), InputType.TYPE_CLASS_NUMBER);
        if (existing == null) {
            broadcastInput.setText("");
            port.setText(String.valueOf(Wol.DEFAULT_PORT));
        } else {
            name.setText(existing.name);
            mac.setText(existing.mac);
            ip.setText(existing.broadcast);
            broadcastInput.setText(existing.mask);
            port.setText(String.valueOf(existing.port));
        }
        addField(root, t("device_name"), name);
        addField(root, t("mac"), mac);
        addField(root, t("ip_address"), ip);
        addField(root, t("broadcast_address"), broadcastInput);
        addField(root, t("port"), port);

        TextView save = pillButton(t("save"), colorPrimary);
        save.setPadding(dp(24), dp(10), dp(24), dp(10));
        save.setOnClickListener(view -> {
            String macText;
            try {
                macText = Wol.normalizeMac(mac.getText().toString());
            } catch (IllegalArgumentException error) {
                toast(t("err_mac"));
                return;
            }
            String addressText = ip.getText().toString().trim();
            String address;
            if (addressText.isEmpty()) {
                address = "";
            } else {
                try {
                    address = Wol.normalizeAddress(addressText);
                } catch (IllegalArgumentException error) {
                    toast(t("err_address"));
                    return;
                }
            }
            String broadcastText = broadcastInput.getText().toString().trim();
            if (!broadcastText.isEmpty()) {
                try {
                    broadcastText = Wol.normalizeAddress(broadcastText);
                } catch (IllegalArgumentException error) {
                    toast(t("err_address"));
                    return;
                }
            }
            int value;
            try {
                value = Integer.parseInt(port.getText().toString().trim());
            } catch (NumberFormatException error) {
                value = -1;
            }
            if (value < 1 || value > 65535) {
                toast(t("err_port"));
                return;
            }
            String label = name.getText().toString().trim();
            if (label.isEmpty()) label = macText;
            String id = existing == null ? Store.newId() : existing.id;
            Store.Target target = new Store.Target(id, label, macText, address, value, "", broadcastText);
            if (existing == null) {
                store.addTarget(target);
                toast(t("toast_added") + " " + label);
            } else {
                store.updateTarget(target);
                toast(t("toast_saved") + " " + label);
            }
            closeSubpage();
            render();
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveParams.topMargin = dp(20);
        root.addView(save, saveParams);
        return scroll;
    }

    private View buildDeviceDetail(final Store.Target target) {
        return buildDeviceDetail(target, "view");
    }

    private View buildDeviceDetail(final Store.Target target, final String mode) {
        ScrollView scroll = pageScroll();
        LinearLayout root = pageRoot(scroll);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, 0, 0, dp(4));
        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextColor(colorText);
        back.setTextSize(30);
        back.setPadding(0, 0, dp(12), 0);
        back.setOnClickListener(view -> closeSubpage());
        top.addView(back);
        TextView title = new TextView(this);
        title.setText(target.name);
        title.setTextColor(colorText);
        title.setTextSize(21);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(top);

        FrameLayout banner = new FrameLayout(this);
        banner.setClipToOutline(true);
        GradientDrawable bannerBackground = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B1B3A, 0xFF071226});
        bannerBackground.setCornerRadius(dp(18));
        banner.setBackground(bannerBackground);
        banner.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        if (target.background != null && !target.background.isEmpty()) {
            ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageURI(Uri.parse(target.background));
            banner.addView(image, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            Icon plus = new Icon(this);
            plus.setType(Icon.PLUS);
            plus.setIconColor(0xFF7DD3FC);
            FrameLayout.LayoutParams plusParams = new FrameLayout.LayoutParams(dp(48), dp(48));
            plusParams.gravity = Gravity.CENTER;
            banner.addView(plus, plusParams);
            banner.setOnClickListener(view -> pickDeviceBackground(target));
        }
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(180));
        bannerParams.topMargin = dp(12);
        root.addView(banner, bannerParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setBackground(cardBackground());
        actions.setPadding(dp(4), dp(6), dp(4), dp(6));
        String[] labels = {t("wake"), t("edit"), t("tab_plans"), t("more")};
        int[] icons = {Icon.POWER, Icon.PENCIL, Icon.CALENDAR, Icon.MORE};
        for (int index = 0; index < labels.length; index++) {
            if (index > 0) {
                View divider = new View(this);
                divider.setBackgroundColor(isDark() ? 0xFF2C2C2E : 0xFFEDEDF0);
                actions.addView(divider, new LinearLayout.LayoutParams(dp(1), dp(34)));
            }
            final int selected = index;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            Icon icon = new Icon(this);
            icon.setType(icons[index]);
            icon.setIconColor(colorText);
            item.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));
            TextView label = new TextView(this);
            label.setText(labels[index]);
            label.setTextColor(colorText);
            label.setTextSize(13);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(3), 0, 0);
            item.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            item.setOnClickListener(view -> {
                if (selected == 0) {
                    wakeNow(target);
                } else if (selected == 1) {
                    skipSubpageAnimation = true;
                    openSubpage(buildDeviceDetail(target, "edit"));
                } else if (selected == 2) {
                    skipSubpageAnimation = true;
                    openSubpage(buildDeviceDetail(target, "plans"));
                } else {
                    showDeviceMore(target);
                }
            });
            actions.addView(item, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionParams.topMargin = dp(10);
        root.addView(actions, actionParams);

        LinearLayout dashed = new LinearLayout(this);
        dashed.setOrientation(LinearLayout.VERTICAL);
        dashed.setBackground(dashedBackground());
        dashed.setPadding(dp(18), dp(16), dp(18), dp(16));

        if ("edit".equals(mode)) {
            buildInlineDeviceEdit(dashed, target);
        } else if ("plans".equals(mode)) {
            buildInlineDevicePlans(dashed, target);
        } else {
            dashed.addView(detailLine(t("mac"), target.mac));
            dashed.addView(detailLine(t("ip_address"), target.broadcast));
            dashed.addView(detailLine(t("broadcast_address"), target.mask));
            dashed.addView(detailLine(t("port"), String.valueOf(target.port)));
        }
        LinearLayout.LayoutParams dashedParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dashedParams.topMargin = dp(16);
        root.addView(dashed, dashedParams);
        return scroll;
    }

    private GradientDrawable dashedBackground() {
        GradientDrawable dashed = new GradientDrawable();
        dashed.setColor(Color.TRANSPARENT);
        dashed.setCornerRadius(dp(16));
        dashed.setStroke(dp(1), isDark() ? 0xFF3A3A3C : 0xFFD6D6DC, dp(6), dp(4));
        return dashed;
    }

    private void buildInlineDeviceEdit(LinearLayout box, final Store.Target target) {
        final EditText name = input(t("device_name_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText mac = input(t("mac_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText ip = input(t("ip_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText broadcast = input(t("broadcast_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText port = input(t("port"), InputType.TYPE_CLASS_NUMBER);
        name.setText(target.name);
        mac.setText(target.mac);
        ip.setText(target.broadcast);
        broadcast.setText(target.mask);
        port.setText(String.valueOf(target.port));
        addField(box, t("device_name"), name);
        addField(box, t("mac"), mac);
        addField(box, t("ip_address"), ip);
        addField(box, t("broadcast_address"), broadcast);
        addField(box, t("port"), port);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView save = pillButton(t("save"), colorPrimary);
        save.setPadding(dp(20), dp(8), dp(20), dp(8));
        save.setOnClickListener(view -> {
            String macText;
            try {
                macText = Wol.normalizeMac(mac.getText().toString());
            } catch (IllegalArgumentException error) {
                toast(t("err_mac"));
                return;
            }
            String addressText = ip.getText().toString().trim();
            String address;
            if (addressText.isEmpty()) {
                address = "";
            } else {
                try {
                    address = Wol.normalizeAddress(addressText);
                } catch (IllegalArgumentException error) {
                    toast(t("err_address"));
                    return;
                }
            }
            String broadcastText = broadcast.getText().toString().trim();
            if (!broadcastText.isEmpty()) {
                try {
                    broadcastText = Wol.normalizeAddress(broadcastText);
                } catch (IllegalArgumentException error) {
                    toast(t("err_address"));
                    return;
                }
            }
            int value;
            try {
                value = Integer.parseInt(port.getText().toString().trim());
            } catch (NumberFormatException error) {
                value = -1;
            }
            if (value < 1 || value > 65535) {
                toast(t("err_port"));
                return;
            }
            String label = name.getText().toString().trim();
            if (label.isEmpty()) label = macText;
            Store.Target updated = new Store.Target(target.id, label, macText, address, value,
                    target.token, broadcastText).withBackground(target.background);
            store.updateTarget(updated);
            toast(t("toast_saved"));
            skipSubpageAnimation = true;
            openSubpage(buildDeviceDetail(updated, "view"));
        });
        row.addView(save);
        TextView cancel = pillButton(t("cancel"), 0x00000000);
        cancel.setTextColor(colorMuted);
        cancel.setPadding(dp(16), dp(8), dp(8), dp(8));
        cancel.setOnClickListener(view -> {
            skipSubpageAnimation = true;
            openSubpage(buildDeviceDetail(target, "view"));
        });
        row.addView(cancel);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = dp(12);
        box.addView(row, rowParams);
    }

    private void buildInlineDevicePlans(LinearLayout box, final Store.Target target) {
        List<Store.Plan> plans = store.plans();
        if (plans.isEmpty()) {
            TextView empty = body(t("plans_empty"));
            empty.setTextSize(12);
            box.addView(empty);
            return;
        }
        final List<CheckBox> boxes = new ArrayList<>();
        for (Store.Plan plan : plans) {
            CheckBox check = new CheckBox(this);
            String time = String.format(Locale.US, "%02d:%02d", plan.hour, plan.minute);
            check.setText((plan.name.isEmpty() ? time : plan.name) + "  ·  " + time);
            check.setTextSize(13);
            check.setTextColor(colorText);
            check.setButtonTintList(android.content.res.ColorStateList.valueOf(colorPrimary));
            check.setChecked(plan.targets.contains(target.id));
            check.setPadding(0, dp(6), 0, dp(6));
            boxes.add(check);
            box.addView(check);
        }
        TextView save = pillButton(t("save"), colorPrimary);
        save.setPadding(dp(20), dp(8), dp(20), dp(8));
        save.setOnClickListener(view -> {
            List<Store.Plan> current = store.plans();
            for (int index = 0; index < current.size() && index < boxes.size(); index++) {
                Store.Plan plan = current.get(index);
                List<String> ids = new ArrayList<>(plan.targets);
                boolean checked = boxes.get(index).isChecked();
                if (checked && !ids.contains(target.id)) ids.add(target.id);
                if (!checked) ids.remove(target.id);
                if (ids.equals(plan.targets)) continue;
                Store.Plan updated = new Store.Plan(plan.id, plan.name, false, ids,
                        plan.hour, plan.minute, plan.mode, plan.weekdays,
                        plan.intervalDays, plan.anchorEpochDay, plan.at);
                AlarmScheduler.cancel(this, plan.id);
                store.upsertPlan(updated);
                AlarmScheduler.schedule(this, updated);
            }
            toast(t("toast_saved"));
            skipSubpageAnimation = true;
            openSubpage(buildDeviceDetail(target, "plans"));
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveParams.topMargin = dp(10);
        box.addView(save, saveParams);
    }

    private void pickDeviceBackground(final Store.Target target) {
        pendingBackgroundTargetId = target.id;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQUEST_DEVICE_BACKGROUND);
        } catch (ActivityNotFoundException error) {
            toast(t("err_no_file_picker"));
        }
    }

    private void showDeviceMore(final Store.Target target) {
        List<String> options = new ArrayList<>();
        options.add(t("set_background"));
        final boolean hasBackground = target.background != null && !target.background.isEmpty();
        if (hasBackground) options.add(t("clear_background"));
        options.add(t("delete"));
        final String[] items = options.toArray(new String[0]);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(t("more"))
                .setItems(items, (picker, which) -> {
                    if (which == 0) {
                        pickDeviceBackground(target);
                    } else if (hasBackground && which == 1) {
                        Store.Target cleared = target.withBackground("");
                        store.updateTarget(cleared);
                        skipSubpageAnimation = true;
                        openSubpage(buildDeviceDetail(cleared, "view"));
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle(String.format(Locale.CHINA,
                                        t("confirm_delete_device"), target.name))
                                .setPositiveButton(t("delete"), (confirm, value) -> {
                                    store.removeTarget(target.id);
                                    closeSubpage();
                                    render();
                                    toast(t("toast_deleted"));
                                })
                                .setNegativeButton(t("cancel"), null)
                                .show();
                    }
                })
                .setNegativeButton(t("cancel"), null)
                .create();
        dialog.show();
        styleDialog(dialog);
    }

    private TextView detailLine(String label, String value) {
        TextView line = new TextView(this);
        line.setText(label + "：" + value);
        line.setTextColor(colorMuted);
        line.setTextSize(13);
        line.setPadding(0, dp(6), 0, dp(6));
        return line;
    }

    private View buildPlanForm(final Store.Plan existing) {
        return buildPlanForm(existing, null);
    }

    private View buildPlanForm(final Store.Plan existing, final String preselected) {
        final List<Store.Target> targets = store.targets();
        ScrollView scroll = pageScroll();
        LinearLayout root = pageRoot(scroll);
        addSubpageBack(root);
        root.addView(subpageTitle(existing == null ? t("new_plan") : t("edit_plan")));

        final EditText nameInput = input(t("plan_name_hint"), InputType.TYPE_CLASS_TEXT);
        addField(root, t("plan_name"), nameInput);

        final List<String> selectedIds = new ArrayList<>();
        if (existing != null) {
            selectedIds.addAll(existing.targets);
        } else if (preselected != null) {
            selectedIds.add(preselected);
        }
        LinearLayout deviceRow = new LinearLayout(this);
        deviceRow.setOrientation(LinearLayout.HORIZONTAL);
        deviceRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView deviceSummary = body(devicesSummary(targets, selectedIds));
        deviceSummary.setTextColor(colorText);
        deviceRow.addView(deviceSummary, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!targets.isEmpty()) {
            TextView pick = pillButton(t("select_devices"), colorPrimary);
            pick.setPadding(dp(12), dp(6), dp(12), dp(6));
            pick.setOnClickListener(view -> showDevicePicker(targets, selectedIds, deviceSummary));
            deviceRow.addView(pick);
        }
        addField(root, t("plan_devices"), deviceRow);
        if (targets.isEmpty()) {
            TextView hint = body(t("no_devices_plan_hint"));
            hint.setTextSize(11);
            root.addView(hint);
        }

        final int[] selectedTime = new int[]{0, 0};
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView timeView = new TextView(this);
        timeView.setTextColor(colorText);
        timeView.setTextSize(22);
        timeView.setTypeface(Typeface.DEFAULT_BOLD);
        timeRow.addView(timeView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pickTime = pillButton(t("choose_time"), colorPrimary);
        pickTime.setOnClickListener(view -> showTimePicker(selectedTime, timeView));
        timeRow.addView(pickTime);
        addField(root, t("time_label"), timeRow);

        TextView repeatLabel = new TextView(this);
        repeatLabel.setText(t("repeat_label"));
        repeatLabel.setTextColor(colorMuted);
        repeatLabel.setTextSize(12);
        repeatLabel.setPadding(0, dp(12), 0, dp(2));
        root.addView(repeatLabel);

        RadioGroup modes = new RadioGroup(this);
        RadioButton onceMode = radioButton(t("repeat_once"));
        RadioButton dailyMode = radioButton(t("repeat_daily"));
        RadioButton weeklyMode = radioButton(t("repeat_weekly"));
        RadioButton intervalMode = radioButton(t("repeat_interval"));

        String[] weekdayLabels = t("week_letters").split(",");
        LinearLayout weekdayRow = new LinearLayout(this);
        weekdayRow.setOrientation(LinearLayout.HORIZONTAL);
        CheckBox[] weekdayBoxes = new CheckBox[7];
        for (int index = 0; index < weekdayBoxes.length; index++) {
            CheckBox weekday = new CheckBox(this);
            weekday.setText(index < weekdayLabels.length ? weekdayLabels[index]
                    : String.valueOf(index + 1));
            weekday.setTextSize(12);
            weekday.setPadding(0, 0, 0, 0);
            weekday.setButtonTintList(android.content.res.ColorStateList.valueOf(colorPrimary));
            weekdayBoxes[index] = weekday;
            weekdayRow.addView(weekday, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        LinearLayout intervalRow = new LinearLayout(this);
        intervalRow.setOrientation(LinearLayout.HORIZONTAL);
        intervalRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText intervalInput = input("2", InputType.TYPE_CLASS_NUMBER);
        intervalInput.setText("2");
        intervalRow.addView(intervalInput, new LinearLayout.LayoutParams(dp(90),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView intervalSuffix = new TextView(this);
        intervalSuffix.setText(t("interval_hint"));
        intervalSuffix.setTextColor(colorMuted);
        intervalSuffix.setTextSize(12);
        intervalSuffix.setPadding(dp(8), 0, 0, 0);
        intervalRow.addView(intervalSuffix);

        modes.addView(onceMode);
        modes.addView(dailyMode);
        modes.addView(weeklyMode);
        modes.addView(weekdayRow);
        modes.addView(intervalMode);
        modes.addView(intervalRow);
        root.addView(modes);

        if (existing == null) {
            Calendar now = Calendar.getInstance();
            now.add(Calendar.MINUTE, 1);
            selectedTime[0] = now.get(Calendar.HOUR_OF_DAY);
            selectedTime[1] = now.get(Calendar.MINUTE);
            dailyMode.setChecked(true);
        } else {
            selectedTime[0] = existing.hour;
            selectedTime[1] = existing.minute;
            if (!existing.name.isEmpty()) nameInput.setText(existing.name);
            if (Wol.MODE_ONCE.equals(existing.mode)) onceMode.setChecked(true);
            else if (Wol.MODE_WEEKLY.equals(existing.mode)) weeklyMode.setChecked(true);
            else if (Wol.MODE_INTERVAL.equals(existing.mode)) intervalMode.setChecked(true);
            else dailyMode.setChecked(true);
            for (int index = 0; index < 7; index++) {
                weekdayBoxes[index].setChecked((existing.weekdays & (1 << index)) != 0);
            }
            intervalInput.setText(String.valueOf(Math.max(2, existing.intervalDays)));
        }
        timeView.setText(String.format(Locale.US, "%02d:%02d", selectedTime[0], selectedTime[1]));

        Runnable refreshMode = () -> {
            weekdayRow.setVisibility(weeklyMode.isChecked() ? View.VISIBLE : View.GONE);
            intervalRow.setVisibility(intervalMode.isChecked() ? View.VISIBLE : View.GONE);
        };
        modes.setOnCheckedChangeListener((group, checkedId) -> refreshMode.run());
        refreshMode.run();

        TextView save = pillButton(t("save"), colorPrimary);
        save.setPadding(dp(24), dp(10), dp(24), dp(10));
        save.setOnClickListener(view -> {
            int hour = selectedTime[0];
            int minute = selectedTime[1];
            String mode;
            if (onceMode.isChecked()) mode = Wol.MODE_ONCE;
            else if (weeklyMode.isChecked()) mode = Wol.MODE_WEEKLY;
            else if (intervalMode.isChecked()) mode = Wol.MODE_INTERVAL;
            else mode = Wol.MODE_DAILY;

            int mask = 0;
            for (int index = 0; index < weekdayBoxes.length; index++) {
                if (weekdayBoxes[index].isChecked()) mask |= 1 << index;
            }
            if (Wol.MODE_WEEKLY.equals(mode) && mask == 0) {
                toast(t("err_weekday"));
                return;
            }
            int intervalDays = 1;
            if (Wol.MODE_INTERVAL.equals(mode)) {
                try {
                    intervalDays = Integer.parseInt(intervalInput.getText().toString().trim());
                } catch (NumberFormatException error) {
                    intervalDays = -1;
                }
                if (intervalDays < 2 || intervalDays > 365) {
                    toast(t("err_interval"));
                    return;
                }
            }
            long anchor = (existing != null && Wol.MODE_INTERVAL.equals(existing.mode))
                    ? existing.anchorEpochDay
                    : java.time.LocalDate.now().toEpochDay();
            String id = existing == null ? Store.newId() : existing.id;
            int effectiveMask = mask == 0 ? Wol.ALL_DAYS : mask;
            long at = Wol.nextOccurrence(hour, minute, mode, effectiveMask, intervalDays, anchor,
                    System.currentTimeMillis());
            String planName = nameInput.getText().toString().trim();
            Store.Plan plan = new Store.Plan(id, planName, false, selectedIds, hour, minute, mode,
                    effectiveMask, intervalDays, anchor, at);
            AlarmScheduler.cancel(this, id);
            store.upsertPlan(plan);
            AlarmScheduler.schedule(this, plan);
            closeSubpage();
            render();
            toast((existing == null ? t("toast_scheduled") : t("toast_updated")) + " "
                    + formatAt(plan.at) + "（" + describePlan(plan) + "）");
            if (!AlarmScheduler.canScheduleExact(this)) requestExactAlarmPermission();
        });
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveParams.topMargin = dp(20);
        root.addView(save, saveParams);
        return scroll;
    }

    private View buildPlanDetail(final Store.Plan plan) {
        ScrollView scroll = pageScroll();
        LinearLayout root = pageRoot(scroll);
        addSubpageBack(root);
        String time = String.format(Locale.US, "%02d:%02d", plan.hour, plan.minute);
        root.addView(subpageTitle(plan.name.isEmpty() ? time : plan.name));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBackground());
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.addView(detailLine(t("time_label"), time));
        card.addView(detailLine(t("repeat_label"), describePlan(plan)));
        card.addView(detailLine(t("plan_devices"), devicesSummary(plan)));
        card.addView(detailLine(t("next_run"), formatAt(plan.at)));
        root.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView wake = pillButton(t("wake"), colorPrimary);
        wake.setOnClickListener(view -> wakePlan(plan));
        actions.addView(wake);
        TextView edit = pillButton(t("edit"), 0x00000000);
        edit.setTextColor(colorText);
        edit.setPadding(dp(16), dp(8), dp(8), dp(8));
        edit.setOnClickListener(view -> openSubpage(buildPlanForm(plan)));
        actions.addView(edit);
        TextView delete = pillButton(t("cancel_plan"), 0x00000000);
        delete.setTextColor(colorDanger);
        delete.setPadding(dp(8), dp(8), dp(8), dp(8));
        delete.setOnClickListener(view -> new AlertDialog.Builder(this)
                .setTitle(t("cancel_plan"))
                .setPositiveButton(t("delete"), (dialog, which) -> {
                    AlarmScheduler.cancel(this, plan.id);
                    store.removePlan(plan.id);
                    closeSubpage();
                    render();
                    toast(t("toast_plan_cancelled"));
                })
                .setNegativeButton(t("cancel"), null)
                .show());
        actions.addView(delete);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionParams.topMargin = dp(18);
        root.addView(actions, actionParams);
        return scroll;
    }

    private void wakePlan(final Store.Plan plan) {
        final List<Store.Target> devices = new ArrayList<>();
        for (String id : plan.targets) {
            Store.Target target = store.target(id);
            if (target != null) devices.add(target);
        }
        if (devices.isEmpty()) {
            toast(t("wake_no_devices"));
            return;
        }
        toast(t("waking") + "…");
        new Thread(() -> {
            StringBuilder message = new StringBuilder();
            for (Store.Target target : devices) {
                String part;
                try {
                    int sent = Wol.send(target.mac,
                            Wol.wakeAddress(target.broadcast, target.mask),
                            target.port, 3, target.token);
                    part = String.format(Locale.CHINA, t("woke_format"), target.name, sent);
                } catch (Exception error) {
                    part = t("wake_failed") + "：" + target.name + " " + error.getMessage();
                }
                if (message.length() > 0) message.append("\n");
                message.append(part);
            }
            try {
                PushService.notifyAll(this, t("event_manual"), message.toString());
            } catch (RuntimeException ignored) {
                // Push failure never blocks the wake result.
            }
            final String text = message.toString();
            new Handler(Looper.getMainLooper()).post(() -> toast(text));
        }, "wol-plan-wake").start();
    }

    private void showTargetDialog(final Store.Target existing) {
        LinearLayout box = dialogBox();
        EditText name = input(t("device_name_hint"), InputType.TYPE_CLASS_TEXT);
        EditText mac = input(t("mac_hint"), InputType.TYPE_CLASS_TEXT);
        EditText ip = input(t("ip_hint"), InputType.TYPE_CLASS_TEXT);
        EditText broadcastInput = input(t("broadcast_hint"), InputType.TYPE_CLASS_TEXT);
        EditText port = input(t("port"), InputType.TYPE_CLASS_NUMBER);
        if (existing == null) {
            broadcastInput.setText("");
            port.setText(String.valueOf(Wol.DEFAULT_PORT));
        } else {
            name.setText(existing.name);
            mac.setText(existing.mac);
            ip.setText(existing.broadcast);
            broadcastInput.setText(existing.mask);
            port.setText(String.valueOf(existing.port));
        }
        addField(box, t("device_name"), name);
        addField(box, t("mac"), mac);
        addField(box, t("ip_address"), ip);
        addField(box, t("broadcast_address"), broadcastInput);
        addField(box, t("port"), port);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? t("add_device") : t("edit_device"))
                .setView(box)
                .setPositiveButton(t("save"), null)
                .setNegativeButton(t("cancel"), null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String macText;
            try {
                macText = Wol.normalizeMac(mac.getText().toString());
            } catch (IllegalArgumentException error) {
                toast(t("err_mac"));
                return;
            }
            String address;
            String addressText = ip.getText().toString().trim();
            if (addressText.isEmpty()) {
                address = "";
            } else {
                try {
                    address = Wol.normalizeAddress(addressText);
                } catch (IllegalArgumentException error) {
                    toast(t("err_address"));
                    return;
                }
            }
            String broadcastText = broadcastInput.getText().toString().trim();
            if (!broadcastText.isEmpty()) {
                try {
                    broadcastText = Wol.normalizeAddress(broadcastText);
                } catch (IllegalArgumentException error) {
                    toast(t("err_address"));
                    return;
                }
            }
            int value;
            try {
                value = Integer.parseInt(port.getText().toString().trim());
            } catch (NumberFormatException error) {
                value = -1;
            }
            if (value < 1 || value > 65535) {
                toast(t("err_port"));
                return;
            }
            String label = name.getText().toString().trim();
            if (label.isEmpty()) label = macText;
            String id = existing == null ? Store.newId() : existing.id;
            Store.Target target = new Store.Target(id, label, macText, address, value,
                    "", broadcastText);
            if (existing == null) {
                store.addTarget(target);
                toast(t("toast_added") + " " + label);
            } else {
                store.updateTarget(target);
                toast(t("toast_saved") + " " + label);
            }
            render();
            dialog.dismiss();
        }));
        dialog.show();
        styleDialog(dialog);
    }

    private void showScheduleDialog(final Store.Plan existing) {
        final List<Store.Target> targets = store.targets();
        LinearLayout box = dialogBox();
        EditText nameInput = input(t("plan_name_hint"), InputType.TYPE_CLASS_TEXT);
        addField(box, t("plan_name"), nameInput);

        final List<String> selectedIds = new ArrayList<>();
        if (existing != null) {
            selectedIds.addAll(existing.targets);
        }
        LinearLayout deviceRow = new LinearLayout(this);
        deviceRow.setOrientation(LinearLayout.HORIZONTAL);
        deviceRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView deviceSummary = body(devicesSummary(targets, selectedIds));
        deviceSummary.setTextColor(colorText);
        deviceRow.addView(deviceSummary, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!targets.isEmpty()) {
            TextView pickDevices = pillButton(t("select_devices"), colorPrimary);
            pickDevices.setPadding(dp(12), dp(6), dp(12), dp(6));
            pickDevices.setOnClickListener(view ->
                    showDevicePicker(targets, selectedIds, deviceSummary));
            deviceRow.addView(pickDevices);
        }
        addField(box, t("plan_devices"), deviceRow);
        if (targets.isEmpty()) {
            TextView hint = body(t("no_devices_plan_hint"));
            hint.setTextSize(11);
            box.addView(hint);
        }

        final int[] selectedTime = new int[]{0, 0};
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView timeView = new TextView(this);
        timeView.setTextColor(colorText);
        timeView.setTextSize(22);
        timeView.setTypeface(Typeface.DEFAULT_BOLD);
        timeRow.addView(timeView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView pickTime = pillButton(t("choose_time"), colorPrimary);
        pickTime.setOnClickListener(view -> showTimePicker(selectedTime, timeView));
        timeRow.addView(pickTime);
        addField(box, t("time_label"), timeRow);

        TextView repeatLabel = new TextView(this);
        repeatLabel.setText(t("repeat_label"));
        repeatLabel.setTextColor(colorMuted);
        repeatLabel.setTextSize(12);
        repeatLabel.setPadding(0, dp(12), 0, dp(2));
        box.addView(repeatLabel);

        RadioGroup modes = new RadioGroup(this);
        RadioButton onceMode = radioButton(t("repeat_once"));
        RadioButton dailyMode = radioButton(t("repeat_daily"));
        RadioButton weeklyMode = radioButton(t("repeat_weekly"));
        RadioButton intervalMode = radioButton(t("repeat_interval"));

        String[] weekdayLabels = t("week_letters").split(",");
        LinearLayout weekdayRow = new LinearLayout(this);
        weekdayRow.setOrientation(LinearLayout.HORIZONTAL);
        CheckBox[] weekdayBoxes = new CheckBox[7];
        for (int index = 0; index < weekdayBoxes.length; index++) {
            CheckBox weekday = new CheckBox(this);
            weekday.setText(index < weekdayLabels.length ? weekdayLabels[index] : String.valueOf(index + 1));
            weekday.setTextSize(12);
            weekday.setPadding(0, 0, 0, 0);
            weekday.setButtonTintList(android.content.res.ColorStateList.valueOf(colorPrimary));
            weekdayBoxes[index] = weekday;
            weekdayRow.addView(weekday, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        LinearLayout intervalRow = new LinearLayout(this);
        intervalRow.setOrientation(LinearLayout.HORIZONTAL);
        intervalRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText intervalInput = input("2", InputType.TYPE_CLASS_NUMBER);
        intervalInput.setText("2");
        intervalRow.addView(intervalInput, new LinearLayout.LayoutParams(dp(90),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView intervalSuffix = new TextView(this);
        intervalSuffix.setText(t("interval_hint"));
        intervalSuffix.setTextColor(colorMuted);
        intervalSuffix.setTextSize(12);
        intervalSuffix.setPadding(dp(8), 0, 0, 0);
        intervalRow.addView(intervalSuffix);

        modes.addView(onceMode);
        modes.addView(dailyMode);
        modes.addView(weeklyMode);
        modes.addView(weekdayRow);
        modes.addView(intervalMode);
        modes.addView(intervalRow);
        box.addView(modes);

        if (existing == null) {
            Calendar now = Calendar.getInstance();
            now.add(Calendar.MINUTE, 1);
            selectedTime[0] = now.get(Calendar.HOUR_OF_DAY);
            selectedTime[1] = now.get(Calendar.MINUTE);
            dailyMode.setChecked(true);
        } else {
            selectedTime[0] = existing.hour;
            selectedTime[1] = existing.minute;
            if (!existing.name.isEmpty()) nameInput.setText(existing.name);
            if (Wol.MODE_ONCE.equals(existing.mode)) onceMode.setChecked(true);
            else if (Wol.MODE_WEEKLY.equals(existing.mode)) weeklyMode.setChecked(true);
            else if (Wol.MODE_INTERVAL.equals(existing.mode)) intervalMode.setChecked(true);
            else dailyMode.setChecked(true);
            for (int index = 0; index < 7; index++) {
                weekdayBoxes[index].setChecked((existing.weekdays & (1 << index)) != 0);
            }
            intervalInput.setText(String.valueOf(Math.max(2, existing.intervalDays)));
        }
        timeView.setText(String.format(Locale.US, "%02d:%02d", selectedTime[0], selectedTime[1]));

        Runnable refreshMode = () -> {
            weekdayRow.setVisibility(weeklyMode.isChecked() ? View.VISIBLE : View.GONE);
            intervalRow.setVisibility(intervalMode.isChecked() ? View.VISIBLE : View.GONE);
        };
        modes.setOnCheckedChangeListener((group, checkedId) -> refreshMode.run());
        refreshMode.run();

        ScrollView scroller = new ScrollView(this);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? t("new_plan") : t("edit_plan"))
                .setView(scroller)
                .setPositiveButton(t("save"), null)
                .setNegativeButton(t("cancel"), null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            int hour = selectedTime[0];
            int minute = selectedTime[1];
            String mode;
            if (onceMode.isChecked()) mode = Wol.MODE_ONCE;
            else if (weeklyMode.isChecked()) mode = Wol.MODE_WEEKLY;
            else if (intervalMode.isChecked()) mode = Wol.MODE_INTERVAL;
            else mode = Wol.MODE_DAILY;

            int mask = 0;
            for (int index = 0; index < weekdayBoxes.length; index++) {
                if (weekdayBoxes[index].isChecked()) mask |= 1 << index;
            }
            if (Wol.MODE_WEEKLY.equals(mode) && mask == 0) {
                toast(t("err_weekday"));
                return;
            }
            int intervalDays = 1;
            if (Wol.MODE_INTERVAL.equals(mode)) {
                try {
                    intervalDays = Integer.parseInt(intervalInput.getText().toString().trim());
                } catch (NumberFormatException error) {
                    intervalDays = -1;
                }
                if (intervalDays < 2 || intervalDays > 365) {
                    toast(t("err_interval"));
                    return;
                }
            }
            long anchor = (existing != null && Wol.MODE_INTERVAL.equals(existing.mode))
                    ? existing.anchorEpochDay
                    : java.time.LocalDate.now().toEpochDay();
            String id = existing == null ? Store.newId() : existing.id;
            int effectiveMask = mask == 0 ? Wol.ALL_DAYS : mask;
            long at = Wol.nextOccurrence(hour, minute, mode, effectiveMask, intervalDays, anchor,
                    System.currentTimeMillis());
            String planName = nameInput.getText().toString().trim();
            Store.Plan plan = new Store.Plan(id, planName, false, selectedIds, hour, minute, mode,
                    effectiveMask, intervalDays, anchor, at);
            AlarmScheduler.cancel(this, id);
            store.upsertPlan(plan);
            AlarmScheduler.schedule(this, plan);
            render();
            dialog.dismiss();
            String when = formatAt(plan.at);
            String repeat = describePlan(plan);
            toast((existing == null ? t("toast_scheduled") : t("toast_updated")) + " " + when
                    + "（" + repeat + "）");
            if (!AlarmScheduler.canScheduleExact(this)) requestExactAlarmPermission();
        }));
        dialog.show();
        styleDialog(dialog);
    }

    private void showPushDialog(final PushChannel existing) {
        LinearLayout box = dialogBox();
        final Spinner typeSpinner = new Spinner(this);
        typeSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{t("type_email"), t("type_wecom"), t("type_serverchan"), t("type_webhook")}));
        final EditText name = input(t("push_name_hint"), InputType.TYPE_CLASS_TEXT);
        final CheckBox enabled = new CheckBox(this);
        enabled.setText(t("enabled_label"));
        enabled.setTextColor(colorText);
        enabled.setChecked(existing == null || existing.enabled);
        if (existing != null) name.setText(existing.name);
        addField(box, t("name"), name);
        addField(box, t("type"), typeSpinner);
        box.addView(enabled);

        final LinearLayout emailGroup = new LinearLayout(this);
        emailGroup.setOrientation(LinearLayout.VERTICAL);
        final EditText host = input("smtp.qq.com", InputType.TYPE_CLASS_TEXT);
        final EditText port = input("465", InputType.TYPE_CLASS_NUMBER);
        port.setText("465");
        final Spinner security = new Spinner(this);
        security.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{t("sec_ssl"), t("sec_starttls"), t("sec_none")}));
        final EditText username = input(t("smtp_user_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText password = input(t("smtp_pass_hint"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText from = input(t("smtp_from_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText to = input(t("smtp_to_hint"), InputType.TYPE_CLASS_TEXT);
        addField(emailGroup, t("smtp_host"), host);
        addField(emailGroup, t("port"), port);
        addField(emailGroup, t("smtp_security"), security);
        addField(emailGroup, t("smtp_user"), username);
        addField(emailGroup, t("smtp_pass"), password);
        addField(emailGroup, t("smtp_from"), from);
        addField(emailGroup, t("smtp_to"), to);
        box.addView(emailGroup);

        final LinearLayout wecomGroup = new LinearLayout(this);
        wecomGroup.setOrientation(LinearLayout.VERTICAL);
        final EditText wecomInput = input(t("wecom_hint"), InputType.TYPE_CLASS_TEXT);
        addField(wecomGroup, t("wecom_field"), wecomInput);
        box.addView(wecomGroup);

        final LinearLayout serverGroup = new LinearLayout(this);
        serverGroup.setOrientation(LinearLayout.VERTICAL);
        final EditText serverInput = input(t("serverchan_hint_input"), InputType.TYPE_CLASS_TEXT);
        addField(serverGroup, t("serverchan_field"), serverInput);
        box.addView(serverGroup);

        final LinearLayout webhookGroup = new LinearLayout(this);
        webhookGroup.setOrientation(LinearLayout.VERTICAL);
        final EditText hookUrl = input("https://example.com/hook", InputType.TYPE_CLASS_TEXT);
        final EditText hookHeaderName = input(t("header_name_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText hookHeaderValue = input(t("header_value_hint"), InputType.TYPE_CLASS_TEXT);
        final EditText hookTemplate = input("{\"event\":\"{event}\",\"message\":\"{message}\",\"time\":\"{time}\"}",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        hookTemplate.setText("{\"event\":\"{event}\",\"message\":\"{message}\",\"time\":\"{time}\"}");
        addField(webhookGroup, t("webhook_url"), hookUrl);
        addField(webhookGroup, t("header_name"), hookHeaderName);
        addField(webhookGroup, t("header_value"), hookHeaderValue);
        addField(webhookGroup, t("webhook_template"), hookTemplate);
        box.addView(webhookGroup);

        if (existing != null) {
            int typeIndex = 0;
            if (PushChannel.TYPE_WECOM.equals(existing.type)) typeIndex = 1;
            else if (PushChannel.TYPE_SERVERCHAN.equals(existing.type)) typeIndex = 2;
            else if (PushChannel.TYPE_WEBHOOK.equals(existing.type)) typeIndex = 3;
            typeSpinner.setSelection(typeIndex);
            host.setText(existing.host);
            port.setText(String.valueOf(existing.port));
            security.setSelection("starttls".equals(existing.security) ? 1 : "none".equals(existing.security) ? 2 : 0);
            username.setText(existing.username);
            password.setText(existing.password);
            from.setText(existing.from);
            to.setText(existing.to);
            boolean isUrl = existing.url.startsWith("http");
            wecomInput.setText(isUrl ? existing.url : existing.key);
            serverInput.setText(isUrl ? existing.url : existing.key);
            hookUrl.setText(existing.url);
            hookHeaderName.setText(existing.headerName);
            hookHeaderValue.setText(existing.headerValue);
            if (!existing.template.isEmpty()) hookTemplate.setText(existing.template);
        }

        final Runnable refresh = () -> {
            int index = typeSpinner.getSelectedItemPosition();
            emailGroup.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
            wecomGroup.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
            serverGroup.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
            webhookGroup.setVisibility(index == 3 ? View.VISIBLE : View.GONE);
        };
        typeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                refresh.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                // Keep the previous group.
            }
        });
        refresh.run();

        ScrollView scroller = new ScrollView(this);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.addView(box);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? t("add_push") : t("edit_push"))
                .setView(scroller)
                .setPositiveButton(t("save"), null)
                .setNegativeButton(t("cancel"), null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            PushChannel channel = new PushChannel();
            channel.id = existing == null ? Store.newId() : existing.id;
            int typeIndex = typeSpinner.getSelectedItemPosition();
            channel.type = typeIndex == 0 ? PushChannel.TYPE_EMAIL
                    : typeIndex == 1 ? PushChannel.TYPE_WECOM
                    : typeIndex == 2 ? PushChannel.TYPE_SERVERCHAN
                    : PushChannel.TYPE_WEBHOOK;
            channel.name = name.getText().toString().trim();
            if (channel.name.isEmpty()) channel.name = typeLabel(channel.type);
            channel.enabled = enabled.isChecked();
            if (existing != null) {
                channel.lastStatus = existing.lastStatus;
                channel.lastAt = existing.lastAt;
            }
            try {
                if (PushChannel.TYPE_EMAIL.equals(channel.type)) {
                    channel.host = host.getText().toString().trim();
                    try {
                        channel.port = Integer.parseInt(port.getText().toString().trim());
                    } catch (NumberFormatException error) {
                        channel.port = -1;
                    }
                    if (channel.host.isEmpty() || channel.port < 1 || channel.port > 65535) {
                        throw new IllegalArgumentException(t("err_smtp"));
                    }
                    channel.security = security.getSelectedItemPosition() == 0 ? "ssl"
                            : security.getSelectedItemPosition() == 1 ? "starttls" : "none";
                    channel.username = username.getText().toString().trim();
                    channel.password = password.getText().toString();
                    channel.from = from.getText().toString().trim();
                    channel.to = to.getText().toString().trim();
                    if (channel.from.isEmpty() || !channel.from.contains("@")
                            || channel.to.isEmpty() || !channel.to.contains("@")) {
                        throw new IllegalArgumentException(t("err_email"));
                    }
                } else if (PushChannel.TYPE_WECOM.equals(channel.type)
                        || PushChannel.TYPE_SERVERCHAN.equals(channel.type)) {
                    String value = (PushChannel.TYPE_WECOM.equals(channel.type) ? wecomInput : serverInput)
                            .getText().toString().trim();
                    if (value.isEmpty()) throw new IllegalArgumentException(t("err_push_key"));
                    if (value.startsWith("http")) channel.url = value;
                    else channel.key = value;
                } else {
                    channel.url = hookUrl.getText().toString().trim();
                    if (!channel.url.startsWith("http")) {
                        throw new IllegalArgumentException(t("err_webhook"));
                    }
                    channel.headerName = hookHeaderName.getText().toString().trim();
                    channel.headerValue = hookHeaderValue.getText().toString();
                    channel.template = hookTemplate.getText().toString().trim();
                }
            } catch (IllegalArgumentException error) {
                toast(error.getMessage());
                return;
            }
            store.upsertChannel(channel);
            render();
            dialog.dismiss();
            toast(t("toast_saved") + " " + channel.name);
        }));
        dialog.show();
        styleDialog(dialog);
    }

    // --------------------------------------------------------------- actions

    private void wakeNow(final Store.Target target) {
        toast(t("waking") + " " + target.name + "…");
        new Thread(() -> {
            String message;
            try {
                int sent = Wol.send(target.mac,
                        Wol.wakeAddress(target.broadcast, target.mask),
                        target.port, 3, target.token);
                message = String.format(Locale.CHINA, t("woke_format"), target.name, sent)
                        + " → " + formatEndpoint(target.broadcast, target.port);
            } catch (Exception error) {
                message = t("wake_failed") + "：" + error.getMessage();
            }
            try {
                PushService.notifyAll(this, t("event_manual"), message);
            } catch (RuntimeException ignored) {
                // Push failure never blocks the wake result.
            }
            final String text = message;
            new Handler(Looper.getMainLooper()).post(() -> toast(text));
        }, "wol-wake").start();
    }

    private void testChannel(final PushChannel channel) {
        toast(t("testing") + " " + channel.name + "…");
        new Thread(() -> {
            String result;
            try {
                String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date());
                PushService.deliver(channel, t("app_name") + " · " + t("event_test"),
                        t("test_message") + "\n" + t("time_prefix") + time);
                result = t("status_success");
            } catch (Exception error) {
                result = t("status_failed") + "：" + PushService.shorten(error.getMessage());
            }
            store.setChannelStatus(channel.id, result, System.currentTimeMillis());
            final String text = result;
            runOnUiThread(() -> {
                toast(text);
                render();
            });
        }, "wol-push-test").start();
    }

    private void confirmDeleteTarget(final Store.Target target) {
        new AlertDialog.Builder(this)
                .setTitle(String.format(Locale.CHINA, t("confirm_delete_device"), target.name))
                .setPositiveButton(t("delete"), (dialog, which) -> {
                    store.removeTarget(target.id);
                    render();
                    toast(t("toast_deleted"));
                })
                .setNegativeButton(t("cancel"), null)
                .show();
    }

    private void confirmDeleteChannel(final PushChannel channel) {
        new AlertDialog.Builder(this)
                .setTitle(String.format(Locale.CHINA, t("confirm_delete_push"), channel.name))
                .setPositiveButton(t("delete"), (dialog, which) -> {
                    store.removeChannel(channel.id);
                    render();
                    toast(t("toast_deleted"));
                })
                .setNegativeButton(t("cancel"), null)
                .show();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
    }

    private void applyRoot() {
        if (rootStatusView != null) rootStatusView.setText(t("root_applying"));
        new Thread(() -> {
            String report = RootKeeper.provision(this);
            store.setRootStatus(report);
            boolean installed = RootKeeper.watchdogInstalled();
            runOnUiThread(() -> {
                if (installed) {
                    store.setServiceEnabled(true);
                    syncServiceToggle();
                    WolService.start(this);
                    toast(t("toast_root_applied"));
                } else {
                    toast(t("toast_root_failed"));
                }
                updateRootStatus();
            });
        }, "wol-root-apply").start();
    }

    private void updateRootStatus() {
        if (rootStatusView == null) return;
        String stored = compact(store.rootStatus());
        new Thread(() -> {
            boolean root = RootKeeper.hasRoot();
            boolean installed = root && RootKeeper.watchdogInstalled();
            String text = t("root_status_auth") + "：" + (root ? t("yes") : t("no"))
                    + "  ·  " + t("watchdog") + "：" + (installed ? t("installed") : t("not_installed"));
            final String finalText = stored.isEmpty() ? text : text + "\n" + stored;
            runOnUiThread(() -> {
                if (rootStatusView != null) rootStatusView.setText(finalText);
                if (rootToggle != null) {
                    syncingRootToggle = true;
                    rootToggle.setChecked(installed);
                    rootToggle.setEnabled(root);
                    rootToggle.setAlpha(root ? 1f : 0.4f);
                    syncingRootToggle = false;
                }
            });
        }, "wol-root-check").start();
    }

    private void syncServiceToggle() {
        if (serviceToggle == null) return;
        syncingServiceToggle = true;
        serviceToggle.setChecked(store.serviceEnabled());
        syncingServiceToggle = false;
    }

    private boolean hasNotificationPermission() {
        return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void showNotificationPermissionDialog() {
        new AlertDialog.Builder(this)
                .setTitle(t("notif_title"))
                .setMessage(t("notif_message"))
                .setPositiveButton(t("go_settings"), (dialog, which) -> openNotificationSettings())
                .setNegativeButton(t("later"), null)
                .show();
    }

    private void openNotificationSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            toast(t("err_no_settings_page"));
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 7 && results.length > 0
                && results[0] != PackageManager.PERMISSION_GRANTED) {
            showNotificationPermissionDialog();
        }
    }

    @Override
    public void onBackPressed() {
        if (batchMode) {
            exitBatch();
            return;
        }
        if (subpageView != null) {
            closeSubpage();
            return;
        }
        if (settingsDetail != null) {
            goBackSettings();
            return;
        }
        AlertDialog exit = new AlertDialog.Builder(this)
                .setTitle(t("exit_title"))
                .setMessage(t("exit_message"))
                .setPositiveButton(t("exit_confirm"), (dialog, which) -> super.onBackPressed())
                .setNegativeButton(t("cancel"), null)
                .create();
        exit.show();
        styleDialog(exit);
    }

    private void pickBackgroundImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQUEST_BACKGROUND);
        } catch (ActivityNotFoundException error) {
            toast(t("err_no_file_picker"));
        }
    }

    private void requestExactAlarmPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        new AlertDialog.Builder(this)
                .setTitle(t("exact_alarm_title"))
                .setMessage(t("exact_alarm_message"))
                .setPositiveButton(t("go_settings"), (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())));
                    } catch (ActivityNotFoundException error) {
                        toast(t("err_no_settings_page"));
                    }
                })
                .setNegativeButton(t("later"), null)
                .show();
    }

    // --------------------------------------------------------------- language

    private void importLanguage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQUEST_LANGUAGE);
        } catch (ActivityNotFoundException error) {
            toast(t("err_no_file_picker"));
        }
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (Exception ignored) {
            // Fall back to a generated name.
        }
        return null;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_DEVICE_BACKGROUND) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null
                    && pendingBackgroundTargetId != null) {
                Uri uri = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException ignored) {
                    // Some providers do not grant persistable access.
                }
                Store.Target current = store.target(pendingBackgroundTargetId);
                if (current != null) {
                    Store.Target updated = current.withBackground(uri.toString());
                    store.updateTarget(updated);
                    if (subpageView != null) openSubpage(buildDeviceDetail(updated, "view"));
                }
            }
            pendingBackgroundTargetId = null;
            return;
        }
        if (requestCode == REQUEST_BACKGROUND) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri uri = data.getData();
                try {
                    getContentResolver().takePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException ignored) {
                    // Some providers do not grant persistable access.
                }
                store.setBackgroundImage(uri.toString());
                store.setBackgroundType("image");
                recreate();
            }
            return;
        }
        if (requestCode != REQUEST_LANGUAGE || resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IllegalStateException(t("lang_import_failed"));
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) text.append(line).append('\n');
            Map<String, String> parsed = LangText.parse(text.toString());
            if (parsed.isEmpty()) {
                toast(t("lang_import_empty"));
                return;
            }
            String invalid = LangText.invalidLine(text.toString());
            if (invalid != null) {
                toast(t("lang_bad_line") + " " + invalid);
                return;
            }
            if (parsed.size() < 5 || !parsed.containsKey("app_name")) {
                toast(t("lang_import_bad"));
                return;
            }
            java.util.Set<String> allowed = new java.util.HashSet<>(Lang.keys());
            for (String key : parsed.keySet()) {
                if (!allowed.contains(key)) {
                    toast(t("lang_unknown_key") + " " + key);
                    return;
                }
            }
            String name = displayName(uri);
            if (name != null && name.contains(".")) name = name.substring(0, name.lastIndexOf('.'));
            String mode = Lang.addPack(this, name, text.toString());
            Lang.setMode(this, mode);
            toast(String.format(Locale.CHINA, t("lang_imported"), parsed.size()));
            recreate();
        } catch (Exception error) {
            toast(t("lang_import_failed") + "：" + error.getMessage());
        }
    }

    // ---------------------------------------------------------------- helpers

    private String typeLabel(String type) {
        if (PushChannel.TYPE_EMAIL.equals(type)) return t("type_email");
        if (PushChannel.TYPE_WECOM.equals(type)) return t("type_wecom");
        if (PushChannel.TYPE_SERVERCHAN.equals(type)) return t("type_serverchan");
        return t("type_webhook");
    }

    private String describePlan(Store.Plan plan) {
        if (Wol.MODE_DAILY.equals(plan.mode)) return t("repeat_daily");
        if (Wol.MODE_WEEKLY.equals(plan.mode)) {
            if (plan.weekdays == 0 || plan.weekdays == Wol.ALL_DAYS) return t("repeat_daily");
            return t("weekly_prefix") + describeWeekdays(plan.weekdays);
        }
        if (Wol.MODE_INTERVAL.equals(plan.mode)) {
            return plan.intervalDays <= 1 ? t("repeat_daily")
                    : String.format(Locale.CHINA, t("interval_prefix"), plan.intervalDays);
        }
        return t("repeat_once");
    }

    private String describeWeekdays(int mask) {
        String[] labels = t("week_letters").split(",");
        StringBuilder builder = new StringBuilder();
        for (int index = 0; index < labels.length; index++) {
            if ((mask & (1 << index)) == 0) continue;
            if (builder.length() > 0) builder.append("、");
            builder.append(labels[index]);
        }
        return builder.toString();
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception error) {
            return "1.6.0";
        }
    }

    private String formatEndpoint(String address, int port) {
        return (address.indexOf(':') >= 0 ? "[" + address + "]" : address) + ":" + port;
    }

    private String formatAt(long at) {
        if (at <= 0) return "—";
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(at);
        Calendar today = Calendar.getInstance();
        String pattern;
        if (sameDay(target, today)) {
            pattern = "'" + t("today").replace("'", "''") + "' HH:mm";
        } else {
            today.add(Calendar.DAY_OF_YEAR, 1);
            pattern = sameDay(target, today)
                    ? "'" + t("tomorrow").replace("'", "''") + "' HH:mm"
                    : "MMM d HH:mm";
        }
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(at));
    }

    private boolean sameDay(Calendar left, Calendar right) {
        return left.get(Calendar.YEAR) == right.get(Calendar.YEAR)
                && left.get(Calendar.DAY_OF_YEAR) == right.get(Calendar.DAY_OF_YEAR);
    }

    private void styleDialog(AlertDialog dialog) {
        if (dialog.getWindow() == null) return;
        GradientDrawable background = new GradientDrawable();
        background.setColor(colorCard);
        background.setCornerRadius(dp(28));
        dialog.getWindow().setBackgroundDrawable(background);
        if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(colorPrimary);
        }
        if (dialog.getButton(AlertDialog.BUTTON_NEGATIVE) != null) {
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(colorMuted);
        }
        if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null) {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(colorPrimary);
        }
    }

    private void showTimePicker(final int[] selectedTime, final TextView timeView) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(20), dp(12), dp(20), dp(4));
        content.addView(row);

        final NumberPicker hourPicker = new NumberPicker(this);
        hourPicker.setMinValue(0);
        hourPicker.setMaxValue(23);
        hourPicker.setValue(selectedTime[0]);
        hourPicker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        row.addView(hourPicker, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView colon = new TextView(this);
        colon.setText(":");
        colon.setTextColor(colorText);
        colon.setTextSize(26);
        colon.setTypeface(Typeface.DEFAULT_BOLD);
        colon.setPadding(dp(6), 0, dp(6), 0);
        row.addView(colon);

        final NumberPicker minutePicker = new NumberPicker(this);
        minutePicker.setMinValue(0);
        minutePicker.setMaxValue(59);
        minutePicker.setValue(selectedTime[1]);
        minutePicker.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
        row.addView(minutePicker, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout manual = new LinearLayout(this);
        manual.setOrientation(LinearLayout.HORIZONTAL);
        manual.setGravity(Gravity.CENTER_VERTICAL);
        manual.setPadding(dp(20), dp(4), dp(20), dp(4));
        final EditText hourInput = input("时", InputType.TYPE_CLASS_NUMBER);
        hourInput.setText(String.format(Locale.US, "%02d", selectedTime[0]));
        manual.addView(hourInput, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView manualColon = new TextView(this);
        manualColon.setText(" : ");
        manualColon.setTextColor(colorMuted);
        manualColon.setTextSize(16);
        manual.addView(manualColon);
        final EditText minuteInput = input("分", InputType.TYPE_CLASS_NUMBER);
        minuteInput.setText(String.format(Locale.US, "%02d", selectedTime[1]));
        manual.addView(minuteInput, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(manual);

        final boolean[] syncing = new boolean[]{false};
        hourPicker.setOnValueChangedListener((picker, oldValue, newValue) -> {
            if (syncing[0]) return;
            syncing[0] = true;
            hourInput.setText(String.format(Locale.US, "%02d", newValue));
            syncing[0] = false;
        });
        minutePicker.setOnValueChangedListener((picker, oldValue, newValue) -> {
            if (syncing[0]) return;
            syncing[0] = true;
            minuteInput.setText(String.format(Locale.US, "%02d", newValue));
            syncing[0] = false;
        });
        hourInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // No-op.
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                if (syncing[0]) return;
                try {
                    int value = Integer.parseInt(text == null ? "" : text.toString().trim());
                    if (value < 0 || value > 23) return;
                    syncing[0] = true;
                    hourPicker.setValue(value);
                    syncing[0] = false;
                } catch (NumberFormatException ignored) {
                    // Keep the previous value until the input is complete.
                }
            }

            @Override
            public void afterTextChanged(Editable editable) {
                // Handled above.
            }
        });
        minuteInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
                // No-op.
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                if (syncing[0]) return;
                try {
                    int value = Integer.parseInt(text == null ? "" : text.toString().trim());
                    if (value < 0 || value > 59) return;
                    syncing[0] = true;
                    minutePicker.setValue(value);
                    syncing[0] = false;
                } catch (NumberFormatException ignored) {
                    // Keep the previous value until the input is complete.
                }
            }

            @Override
            public void afterTextChanged(Editable editable) {
                // Handled above.
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(t("choose_time"))
                .setView(content)
                .setPositiveButton(t("ok"), null)
                .setNegativeButton(t("cancel"), null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    int hour;
                    int minute;
                    try {
                        hour = Integer.parseInt(hourInput.getText().toString().trim());
                        minute = Integer.parseInt(minuteInput.getText().toString().trim());
                    } catch (NumberFormatException error) {
                        toast(t("err_time"));
                        return;
                    }
                    if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                        toast(t("err_time"));
                        return;
                    }
                    selectedTime[0] = hour;
                    selectedTime[1] = minute;
                    timeView.setText(String.format(Locale.US, "%02d:%02d", hour, minute));
                    dialog.dismiss();
                }));
        dialog.show();
        styleDialog(dialog);
    }

    private EditText input(String hint, int inputType) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setInputType(inputType);
        field.setTextSize(14);
        field.setTextColor(colorText);
        field.setHintTextColor(colorMuted);
        field.setPadding(dp(14), dp(11), dp(14), dp(11));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(isDark() ? 0xFF2C2C2E : 0xFFFFFFFF);
        shape.setCornerRadius(dp(12));
        shape.setStroke(dp(2), isDark() ? 0xFF48484A : 0xFFD6D6DC);
        field.setBackground(shape);
        return field;
    }

    private LinearLayout dialogBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        return box;
    }

    private void addField(LinearLayout box, String label, View field) {
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextColor(colorMuted);
        text.setTextSize(12);
        text.setPadding(0, dp(12), 0, dp(2));
        box.addView(text);
        box.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private TextView body(String value) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(colorMuted);
        text.setTextSize(13);
        text.setLineSpacing(dp(3), 1f);
        return text;
    }

    private TextView pillButton(String label, int background) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextSize(14);
        button.setTextColor(colorOnAccent);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(20));
        shape.setColor(background);
        button.setBackground(shape);
        return button;
    }

    private RadioButton radioButton(String label) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setText(label);
        button.setTextSize(14);
        button.setTextColor(colorText);
        button.setButtonTintList(android.content.res.ColorStateList.valueOf(colorPrimary));
        button.setPadding(0, 0, dp(12), 0);
        return button;
    }

    private View iconTile(int type) {
        FrameLayout tile = new FrameLayout(this);
        GradientDrawable background = new GradientDrawable();
        background.setColor(blend(colorPrimary, isDark() ? 0xFF1C1C1E : 0xFFFFFFFF, 0.86f));
        background.setCornerRadius(dp(12));
        tile.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(40), dp(40));
        params.rightMargin = dp(12);
        tile.setLayoutParams(params);
        Icon icon = new Icon(this);
        icon.setType(type);
        icon.setIconColor(colorPrimary);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(22), dp(22));
        iconParams.gravity = Gravity.CENTER;
        tile.addView(icon, iconParams);
        return tile;
    }

    private int settingsIcon(String key) {
        if ("push".equals(key)) return Icon.PUSH;
        if ("language".equals(key)) return Icon.LANGUAGE;
        if ("theme".equals(key)) return Icon.PALETTE;
        if ("background".equals(key)) return Icon.BACKGROUND;
        if ("about".equals(key)) return Icon.INFO;
        return Icon.SETTINGS;
    }

    private View avatar(String label) {
        TextView view = new TextView(this);
        String text = label == null ? "" : label.trim();
        view.setText(text.isEmpty() ? "·" : text.substring(0, 1).toUpperCase());
        view.setTextSize(18);
        view.setTextColor(colorPrimary);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setGravity(Gravity.CENTER);
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(blend(colorPrimary, isDark() ? 0xFF1C1C1E : 0xFFFFFFFF, 0.84f));
        view.setBackground(shape);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(42), dp(42));
        params.rightMargin = dp(12);
        view.setLayoutParams(params);
        return view;
    }

    private GradientDrawable cardBackground() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colorCard);
        shape.setCornerRadius(dp(24));
        return shape;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String compact(String value) {
        String oneLine = value == null ? "" : value.replace("\r", "").replace("\n", " · ").trim();
        if (oneLine.length() > 200) oneLine = oneLine.substring(0, 200) + "…";
        return oneLine;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /** Tiny functional interface for search callbacks. */
    private interface TextListener {
        void onText(String text);
    }
}
