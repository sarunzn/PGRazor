package dev.pgrazor;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.Locale;

/**
 * The one PGRazor window: a sheet at the bottom of the game with three tabs. Home is the {@link QuickMenu},
 * Automations and Settings are pages of the {@link SettingsPanel}. The sheet owns what they share: the
 * header with your location, the tab bar, its place on the screen, and how it opens and closes.
 */
final class RazorSheet {
    static final int HOME = 0, AUTOMATIONS = 1, SETTINGS = 2;
    private static final String[] TABS = {"Home", "Automations", "Settings"}, TAB_ICONS = {"home", "play", "sliders"};
    private static final int MAX_WIDTH = 480, MAX_HEIGHT = 760, SHORT_WINDOW = 480, SIDE = 16;
    /** The sheet follows the UI scale, but stays readable: the setting itself is in here. */
    private static final float MIN_SCALE = .75f;

    private final Activity activity;
    private final SettingsPanel settings;
    private final QuickMenu home;
    private final Runnable changed;
    private final FrameLayout root;
    private final LinearLayout sheet, tabs;
    private final View grabber, back, search, theme, close;
    private final SettingsUi.Dot dot;
    private final TextView title, place, coords;
    private final TextView[] tabNames = new TextView[TABS.length];
    private final View[] tabIcons = new View[TABS.length];
    private int tab = HOME;

    /** @param themeAction switches between light and dark; @param changed runs after the sheet opened or closed */
    RazorSheet(Activity activity, ViewGroup parent, SettingsPanel settings, QuickMenu home, Runnable themeAction, Runnable changed) {
        this.activity = activity; this.settings = settings; this.home = home; this.changed = changed;
        root = new FrameLayout(activity);
        View outside = new View(activity); outside.setClickable(true); outside.setContentDescription("Close"); outside.setOnClickListener(v -> hide());
        root.addView(outside, new FrameLayout.LayoutParams(-1, -1));
        sheet = new LinearLayout(activity); sheet.setOrientation(LinearLayout.VERTICAL); sheet.setClickable(true); sheet.setElevation(dp(12));

        LinearLayout header = new LinearLayout(activity); header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(SIDE), dp(8), dp(SIDE - 6), dp(8));
        grabber = new View(activity); LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(dp(36), dp(4)); gl.gravity = Gravity.CENTER_HORIZONTAL; gl.bottomMargin = dp(6);
        header.addView(grabber, gl);
        LinearLayout line = new LinearLayout(activity); line.setGravity(Gravity.CENTER_VERTICAL); line.setMinimumHeight(dp(44));
        back = action(line, "back", "Back to all settings", settings::openHome);
        dot = new SettingsUi.Dot(activity, Theme.faint()); LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(10), dp(10)); dl.rightMargin = dp(10); line.addView(dot, dl);
        LinearLayout words = new LinearLayout(activity); words.setOrientation(LinearLayout.VERTICAL);
        title = line(Theme.TYPE_SECTION); title.setTypeface(Theme.medium());
        place = line(Theme.TYPE_META); place.setVisibility(View.GONE);
        coords = line(Theme.TYPE_MICRO); coords.setTypeface(Theme.mono());
        words.addView(title); words.addView(place); words.addView(coords);
        line.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        search = action(line, "search", "Search settings", this::openSearch);
        theme = action(line, "moon", "Switch theme", themeAction);
        close = action(line, "close", "Close PGRazor settings", this::hide);
        header.addView(line);
        header.setOnTouchListener(new Swipe());
        sheet.addView(header);

        FrameLayout body = new FrameLayout(activity);
        body.addView(home.view(), new FrameLayout.LayoutParams(-1, -1)); body.addView(settings.view(), new FrameLayout.LayoutParams(-1, -1));
        sheet.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        tabs = new LinearLayout(activity);
        for (int i = 0; i < TABS.length; i++) {
            final int which = i;
            LinearLayout cell = new LinearLayout(activity); cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER);
            cell.setClickable(true); cell.setFocusable(true); cell.setBackground(ripple()); cell.setMinimumHeight(dp(52)); cell.setPadding(0, dp(6), 0, dp(6));
            tabIcons[i] = new View(activity); cell.addView(tabIcons[i], new LinearLayout.LayoutParams(dp(20), dp(20)));
            tabNames[i] = line(Theme.TYPE_MICRO); tabNames[i].setText(TABS[i]); tabNames[i].setTypeface(Theme.medium()); tabNames[i].setPadding(0, dp(3), 0, 0);
            tabNames[i].setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(tabNames[i], new LinearLayout.LayoutParams(-2, -2));
            cell.setContentDescription(TABS[i] + " tab"); cell.setOnClickListener(v -> select(which));
            tabs.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        sheet.addView(tabs, new LinearLayout.LayoutParams(-1, -2));

        root.addView(sheet, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (isShowing() && (r - l != or - ol || b - t != ob - ot)) sheet.post(this::position); });
        root.setOnApplyWindowInsetsListener((v, insets) -> { if (isShowing()) sheet.post(this::position); return insets; });
        root.setVisibility(View.GONE);
        parent.addView(root, new FrameLayout.LayoutParams(-1, -1));
        // A page can also open from a search result, so the tab follows the page.
        settings.onPage(() -> { tab = settings.current() == SettingsPanel.AUTOMATIONS ? AUTOMATIONS : SETTINGS; showTab(); });
        applyTheme();
    }

    /** What your location does now, in a few words; also a line of the diagnostics. */
    static String movement() {
        if (!Control.desiredEnabled()) return "Your real location";
        MotionEngine.RouteProgress route = Control.engine.routeProgress();
        if (route.total > 1 && route.active) return String.format(Locale.US, "Route %d/%d  ·  %.0f m left", route.visited + 1, route.total, route.remainingMeters);
        if (route.total > 1 && route.visited == route.total) return "Route complete";
        if (!Control.engine.enabled) return "Waiting for the game";
        return Control.engine.walking ? String.format(Locale.US, "Walking at %.1f km/h", Control.engine.speedKmh) : "Standing still";
    }

    boolean isShowing() { return root.getVisibility() == View.VISIBLE; }
    void toggleHome() { if (isShowing()) hide(); else open(HOME); }
    /** Opens the sheet on one tab; Settings starts on its list of pages. */
    void open(int which) { select(which); reveal(); }
    /** Opens one settings page ({@link SettingsPanel#CATCH} and so on), or the list of pages for -1. */
    void openPage(int page) { settings.show(page); reveal(); }
    void openSearch() { openPage(-1); settings.focusSearch(); }

    private void select(int which) {
        if (which == HOME) { settings.hideKeyboard(); tab = HOME; home.restart(); showTab(); }
        else settings.show(which == AUTOMATIONS ? SettingsPanel.AUTOMATIONS : -1);
    }
    /** The Back key: out of a search, then out of a page, then out of the sheet. */
    void back() { if (tab != SETTINGS || !settings.back()) hide(); }
    void hide() {
        if (!isShowing()) return;
        settings.hideKeyboard(); sheet.animate().cancel(); sheet.setTranslationY(0); root.setVisibility(View.GONE); changed.run();
    }
    private void reveal() {
        if (isShowing()) return;
        root.setVisibility(View.VISIBLE); root.bringToFront(); root.requestApplyInsets(); refresh();
        sheet.setAlpha(0f);
        sheet.post(() -> {
            if (!isShowing()) return;
            position(); sheet.setAlpha(1f); sheet.setTranslationY(dp(120));
            sheet.animate().translationY(0).setDuration(160).setInterpolator(new DecelerateInterpolator()).start();
        });
        changed.run();
    }

    private boolean onPage() { return tab == SETTINGS && settings.current() >= 0; }
    private void showTab() {
        home.view().setVisibility(tab == HOME ? View.VISIBLE : View.GONE); settings.view().setVisibility(tab == HOME ? View.GONE : View.VISIBLE);
        boolean page = onPage();
        back.setVisibility(page ? View.VISIBLE : View.GONE); dot.setVisibility(page ? View.GONE : View.VISIBLE);
        search.setVisibility(tab == SETTINGS && !page ? View.GONE : View.VISIBLE); theme.setVisibility(page ? View.GONE : View.VISIBLE);
        paintTabs(); refreshHeader();
    }
    private void paintTabs() {
        for (int i = 0; i < TABS.length; i++) {
            boolean on = i == tab;
            tabIcons[i].setBackground(new IconTile(activity, TAB_ICONS[i], on ? Hue.AUTO : Hue.APP, 20).bare());
            tabNames[i].setTextColor(on ? Theme.hue(Hue.AUTO) : Theme.muted());
            ((View) tabNames[i].getParent()).setSelected(on);
        }
    }

    void refresh() {
        if (!isShowing()) return;
        refreshHeader();
        if (tab == HOME) home.refresh(); else settings.refresh();
    }
    private void refreshHeader() {
        boolean spoofing = Control.desiredEnabled(), page = onPage();
        String here = spoofing ? Places.label(activity, Control.engine.latitude, Control.engine.longitude) : "", now = movement();
        dot.setColor(!spoofing ? Theme.faint() : Control.engine.enabled ? Theme.success() : Theme.warn());
        set(title, page ? settings.title() : now);
        set(place, page ? here.isEmpty() ? now : now + " · " + here : here);
        int seen = place.length() == 0 ? View.GONE : View.VISIBLE;
        if (place.getVisibility() != seen) place.setVisibility(seen);
        set(coords, spoofing ? String.format(Locale.US, "%.6f, %.6f", Control.engine.latitude, Control.engine.longitude) : "Location spoofing is off");
        int numbers = page ? View.GONE : View.VISIBLE;
        if (coords.getVisibility() != numbers) coords.setVisibility(numbers);
    }
    private static void set(TextView v, String text) { if (!TextUtils.equals(v.getText(), text)) v.setText(text); }

    void applyScale(float scale) {
        float s = Math.max(MIN_SCALE, scale);
        if (sheet.getScaleX() == s) return;
        sheet.setScaleX(s); sheet.setScaleY(s); if (isShowing()) sheet.post(this::position);
    }
    /** Keeps the sheet inside the bars and above the keyboard, with a strip of the map free above it. */
    private void position() {
        if (root.getWidth() <= 0 || root.getHeight() <= 0) return;
        Rect safe = UiViewport.bounds(root);
        float scale = sheet.getScaleX();
        int width = Math.min(Math.round(safe.width() / scale), dp(MAX_WIDTH));
        int below = Math.round(Math.max(0, root.getHeight() - safe.bottom) / scale);
        if (sheet.getPaddingBottom() != below) sheet.setPadding(0, 0, 0, below);
        int room = Math.round(safe.height() / scale) - dp(8);
        int height = root.getHeight() < dp(SHORT_WINDOW) ? room : Math.min(room, Math.min(Math.round(root.getHeight() * .82f / scale), dp(MAX_HEIGHT)));
        height += below;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sheet.getLayoutParams();
        // Beside a cutout or a side bar the sheet moves to the middle of the free part.
        int shift = Math.round(safe.exactCenterX() - root.getWidth() / 2f);
        if (lp.width != width || lp.height != height || lp.leftMargin != shift) { lp.width = width; lp.height = height; lp.leftMargin = shift; lp.rightMargin = -shift; sheet.setLayoutParams(lp); }
        sheet.setPivotX(width / 2f); sheet.setPivotY(height);
        // The tab bar makes room for the keyboard.
        boolean typing = below > dp(120) && tab == SETTINGS;
        if ((tabs.getVisibility() == View.GONE) != typing) tabs.setVisibility(typing ? View.GONE : View.VISIBLE);
    }

    void applyTheme() {
        GradientDrawable fill = SettingsUi.shape(activity, Theme.bg(), Theme.RADIUS_SHEET, Theme.border());
        float r = dp(Theme.RADIUS_SHEET); fill.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(fill); sheet.setPadding(0, 0, 0, sheet.getPaddingBottom());
        grabber.setBackground(SettingsUi.rounded(activity, Theme.border(), 2));
        tabs.setBackgroundColor(Theme.surface());
        title.setTextColor(Theme.ink()); place.setTextColor(Theme.ink()); coords.setTextColor(Theme.muted());
        theme.setContentDescription(Control.darkTheme() ? "Switch to light theme" : "Switch to dark theme");
        icon(theme, Control.darkTheme() ? "sun" : "moon");
        for (View v : new View[]{back, search, theme, close}) v.invalidate();
        settings.applyTheme(); home.applyTheme(); showTab();
    }

    void destroy() {
        sheet.animate().cancel(); root.setVisibility(View.GONE); settings.close(); root.setOnApplyWindowInsetsListener(null);
        if (root.getParent() instanceof ViewGroup) ((ViewGroup) root.getParent()).removeView(root);
    }

    private TextView line(float size) { TextView t = new TextView(activity); t.setTextSize(size); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); return t; }
    private View action(LinearLayout line, String icon, String label, Runnable run) {
        FrameLayout b = new FrameLayout(activity); b.setClickable(true); b.setFocusable(true); b.setContentDescription(label); b.setBackground(ripple());
        b.addView(new View(activity), new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)); icon(b, icon);
        b.setOnClickListener(v -> run.run());
        line.addView(b, new LinearLayout.LayoutParams(dp(42), dp(42)));
        return b;
    }
    private void icon(View button, String icon) { ((ViewGroup) button).getChildAt(0).setBackground(new IconTile(activity, icon, Hue.APP, 20).bare()); }
    private Drawable ripple() { return new RippleDrawable(ColorStateList.valueOf(Theme.rippleColor()), null, SettingsUi.rounded(activity, 0xffffffff, Theme.RADIUS_CARD)); }
    private int dp(float x) { return SettingsUi.dp(activity, x); }

    /** Pulling the header down closes the sheet. */
    private final class Swipe implements View.OnTouchListener {
        private float down;
        @Override public boolean onTouch(View v, MotionEvent e) {
            float dy = Math.max(0, e.getRawY() - down);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: down = e.getRawY(); return true;
                case MotionEvent.ACTION_MOVE: sheet.setTranslationY(dy); return true;
                case MotionEvent.ACTION_UP: if (dy > dp(72)) { hide(); return true; }
                default: sheet.animate().translationY(0).setDuration(120).start(); return true;
            }
        }
    }
}
