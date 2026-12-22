package dev.pgrazor;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Home tab of the {@link RazorSheet}. From top to bottom it shows what runs now (with Stop), quick
 * switches, shortcuts, the last hour's numbers and the session stats. State is read from {@link Control} and {@link RunningTasks}; map, walk and location actions
 * go to the host through {@link Listener}, so map handling is never duplicated here.
 */
public final class QuickMenu {
    public interface Listener {
        void onMap();
        /** Cycles the walk speed and returns the new value (km/h); the tile refreshes from it. */
        double onCycleWalkSpeed();
        void onAutoWalk();
        void onStopWalk();
        void onGameRoutes();
        void onFeeds();
        void onFavorites();
        void onHotspots();
        void onTeleport();
        void onAccounts();
        /** Shows the Automations tab. */
        void onAutomations();
        /** Closes the sheet, before a shortcut opens its own window. */
        void close();
        /** Asks to hide every PGRazor overlay (three fingers on screen show them again). */
        void onHideOverlays();
    }

    // Append-only order: persisted visibility bits are 1 << index.
    static final String[] CUSTOMIZABLE = {"Map", "Walking speed", "Autowalk", "In-game Routes", "Feeds", "Favorites", "Hotspots", "Teleport", "Switch account", "Events", "Automation", "Research", "Hide overlay", "Auto throw", "Game map tap", "Send & Open Gifts", "Autopilot: shinies only", "Transfer catches", "Mini window", "Profiles"};
    /** Entries that walk or teleport: dimmed, with a hint instead of their action, while Location spoofing is off. */
    private static final int SPOOFING_BITS = 2 | 4 | 8 | 32 | 64 | 128 | 16384;
    /** Goes to another tab, so the sheet stays open. */
    private static final int AUTOMATIONS_BIT = 1 << 10;
    private static final String[] MAP_TAP_LABELS = {"Off", "Walk", "Teleport", "Walk / jump"};
    private static final int SWITCHES_PER_ROW = 3, SHORTCUTS_PER_ROW = 4, SIDE = 16, GAP = 8;

    private interface Text { String get(); }
    private interface Flag { boolean get(); }

    /** One tile. Entries with a value are quick switches and keep the sheet open; the others are shortcuts. */
    private final class Entry {
        final LinearLayout view = new LinearLayout(activity);
        final int bit; final String label, icon; final Hue hue; final Text value; final Flag on;
        final TextView name = new TextView(activity), state = new TextView(activity);
        private int look = -1; private String said = "";

        Entry(int bit, String label, String icon, Hue hue, Text value, Flag on, Runnable action) {
            this.bit = bit; this.label = label; this.icon = icon; this.hue = hue; this.value = value; this.on = on;
            view.setOrientation(LinearLayout.VERTICAL); view.setClickable(true); view.setFocusable(true);
            name.setText(label); name.setTypeface(Theme.medium()); name.setMaxLines(2); name.setEllipsize(TextUtils.TruncateAt.END);
            if (value != null) {
                view.setPadding(dp(10), dp(10), dp(8), dp(9));
                view.addView(new View(activity), new LinearLayout.LayoutParams(dp(28), dp(28)));
                name.setTextSize(13); name.setMaxLines(1);
                LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2); nl.topMargin = dp(8); view.addView(name, nl);
                state.setTextSize(12); state.setMaxLines(1); state.setEllipsize(TextUtils.TruncateAt.END); view.addView(state, new LinearLayout.LayoutParams(-1, -2));
            } else {
                view.setGravity(Gravity.CENTER_HORIZONTAL); view.setPadding(dp(2), dp(6), dp(2), dp(6));
                view.addView(IconTile.view(activity, new IconTile(activity, icon, hue, 38)), new LinearLayout.LayoutParams(dp(38), dp(38)));
                name.setTextSize(12); name.setGravity(Gravity.CENTER_HORIZONTAL);
                LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2); nl.topMargin = dp(6); view.addView(name, nl);
                view.setContentDescription(label);
            }
            view.setOnClickListener(v -> {
                if ((bit & SPOOFING_BITS) != 0 && !Control.desiredEnabled()) { Toast.makeText(activity, Control.NEEDS_SPOOFING, Toast.LENGTH_SHORT).show(); return; }
                if (value == null && bit != AUTOMATIONS_BIT) listener.close();
                action.run();
                if (value != null) update();
            });
        }

        void refresh() {
            boolean dim = (bit & SPOOFING_BITS) != 0 && !Control.desiredEnabled(), active = on != null && on.get();
            int now = (dim ? 1 : 0) | (active ? 2 : 0) | (Theme.dark() ? 4 : 0);
            if (now != look) {
                look = now; view.setAlpha(dim ? 0.45f : 1f);
                if (value == null) { view.setBackground(ripple(null)); name.setTextColor(Theme.ink()); }
                else {
                    view.setBackground(ripple(SettingsUi.shape(activity, active ? Theme.accentFill() : Theme.raised(), Theme.RADIUS_CARD, active ? 0 : Theme.border())));
                    IconTile tile = new IconTile(activity, icon, hue, 28);
                    view.getChildAt(0).setBackground(active ? new OnIcon(icon) : tile);
                    name.setTextColor(active ? Theme.accentInk() : Theme.ink()); state.setTextColor(active ? Theme.accentInk() : Theme.muted());
                }
            }
            if (value == null) return;
            String text = value.get();
            if (text.equals(said)) return;
            said = text; state.setText(text);
            view.setContentDescription(label + ", " + text);
        }
    }

    /** The icon of a switch that is on: ink on the accent fill. */
    private final class OnIcon extends Drawable {
        private final String icon; private final android.graphics.Paint paint = RailIcon.stroke();
        OnIcon(String icon) { this.icon = icon; }
        @Override public void draw(android.graphics.Canvas c) {
            Rect b = getBounds(); RailIcon.draw(c, icon, b.left + dp(10), b.exactCenterY(), dp(20), Theme.accentInk(), paint);
        }
        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private final Entry[] entries = new Entry[CUSTOMIZABLE.length];
    private final Entry autopilot;
    private final Activity activity;
    private final Listener listener;
    private final LinearLayout content, running, switches, shortcuts, stats;
    private final ScrollView scroll;
    private final List<TextView> heads = new ArrayList<>(), numbers = new ArrayList<>(), captions = new ArrayList<>();
    private final List<LiveCard> cards = new ArrayList<>();
    private final SessionStatsCard session;
    private final TextView runningHead, encounters;
    private int appliedHidden = -1;
    private int[] appliedOrder;
    private long statsAt;

    QuickMenu(Activity activity, Listener listener) {
        this.activity = activity; this.listener = listener;
        content = new LinearLayout(activity); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(dp(SIDE), dp(2), dp(SIDE), dp(12));
        runningHead = head("Running now");
        running = column(); content.addView(running);
        head("Quick switches");
        switches = column(); content.addView(switches);
        head("Shortcuts");
        shortcuts = column(); content.addView(shortcuts);
        head("Last hour");
        stats = new LinearLayout(activity); stats.setPadding(dp(4), dp(12), dp(4), dp(12)); content.addView(stats);
        for (String caption : new String[]{"caught", "seen", "PokéStops", "walked"}) {
            LinearLayout cell = new LinearLayout(activity); cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView n = text("–", 17); n.setTypeface(Theme.medium()); n.setSingleLine(true); TextView c = text(caption, 11); c.setSingleLine(true);
            n.setGravity(Gravity.CENTER); c.setGravity(Gravity.CENTER); cell.addView(n); cell.addView(c); numbers.add(n); captions.add(c);
            stats.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        session = new SessionStatsCard(activity);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2); sl.topMargin = dp(GAP); content.addView(session.view(), sl);
        encounters = text("", Theme.TYPE_MICRO); encounters.setPadding(dp(2), dp(8), 0, 0); encounters.setVisibility(View.GONE); content.addView(encounters);
        scroll = new ScrollView(activity); scroll.setVerticalScrollBarEnabled(false); scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        // Entry index = its place in CUSTOMIZABLE; arrange() places them in the saved order.
        shortcut(0, "Map", "map", Hue.MOVE, listener::onMap);
        toggle(1, "Walk speed", "gauge", Hue.MOVE, () -> String.format(Locale.US, "%.1f km/h", Control.engine.speedKmh), null, listener::onCycleWalkSpeed);
        shortcut(2, "Autowalk", "walk", Hue.MOVE, listener::onAutoWalk);
        shortcut(3, "Routes", "route", Hue.MOVE, listener::onGameRoutes);
        shortcut(4, "Feeds", "radar", Hue.EXPLORE, listener::onFeeds);
        shortcut(5, "Favorites", "star", Hue.MOVE, listener::onFavorites);
        shortcut(6, "Hotspots", "fire", Hue.MOVE, listener::onHotspots);
        shortcut(7, "Teleport", "pin", Hue.MOVE, listener::onTeleport);
        shortcut(8, "Accounts", "users", Hue.APP, listener::onAccounts);
        shortcut(9, "Events", "calendar", Hue.EXPLORE, () -> dev.pgrazor.events.EventPanel.showSelector(activity, Control.darkTheme()));
        shortcut(10, "Automations", "play", Hue.AUTO, listener::onAutomations);
        shortcut(11, "Research", "clipboard", Hue.AUTO, () -> ResearchSettings.show(activity));
        shortcut(12, "Hide buttons", "eyeoff", Hue.APP, listener::onHideOverlays);
        toggle(13, "Auto throw", "ball", Hue.CATCH, () -> onOff(Control.autoThrow()), Control::autoThrow, () -> Control.setAutoThrow(!Control.autoThrow()));
        toggle(14, "Map tap", "target", Hue.MOVE, () -> MAP_TAP_LABELS[Math.max(0, Math.min(3, Control.mapTapMode()))], () -> Control.mapTapMode() != 0,
            () -> Control.setMapTapMode((Control.mapTapMode() + 1) % MAP_TAP_LABELS.length));
        shortcut(15, "Gifts", "gift", Hue.SOCIAL, () -> GiftBatchDialog.show(activity));
        // Autopilot's "Catch only shinies" option; no other catching reads it.
        toggle(16, "Shinies only", "sparkle", Hue.CATCH, () -> onOff(SmartCatchSettings.shinyOnly()), SmartCatchSettings::shinyOnly, () -> SmartCatchSettings.setShinyOnly(!SmartCatchSettings.shinyOnly()));
        // The "Transfer new catches" switch, not item cleanup.
        toggle(17, "Transfer", "trash", Hue.KEEP, () -> onOff(Control.autoTransferEnabled()), Control::autoTransferEnabled, () -> Control.setAutoTransferEnabled(!Control.autoTransferEnabled()));
        // The game in Android's picture-in-picture window; its expand button brings it back.
        shortcut(18, "Mini window", "grid", Hue.APP, () -> PipMode.enter(activity));
        shortcut(19, "Profiles", "sliders", Hue.APP, () -> ProfilesDialog.show(activity));
        autopilot = new Entry(0, "Autopilot", "spin", Hue.EXPLORE, () -> Control.vgpEnabled() ? "On" : Control.vgpStatusNeedsAttention() ? "Paused" : "Off", Control::vgpEnabled, Control::toggleAutopilot);

    }

    private void shortcut(int id, String label, String icon, Hue hue, Runnable action) { entries[id] = new Entry(1 << id, label, icon, hue, null, null, action); }
    private void toggle(int id, String label, String icon, Hue hue, Text value, Flag on, Runnable action) { entries[id] = new Entry(1 << id, label, icon, hue, value, on, action); }
    private static String onOff(boolean on) { return on ? "On" : "Off"; }

    private LinearLayout column() { LinearLayout c = new LinearLayout(activity); c.setOrientation(LinearLayout.VERTICAL); return c; }
    private TextView head(String label) {
        TextView t = text(label, Theme.TYPE_META); t.setTypeface(Theme.medium()); t.setPadding(dp(2), dp(14), 0, dp(8));
        heads.add(t); content.addView(t); return t;
    }
    private TextView text(String s, float size) { TextView t = new TextView(activity); t.setText(s); t.setTextSize(size); return t; }
    private Drawable ripple(Drawable fill) {
        return new RippleDrawable(ColorStateList.valueOf(Theme.rippleColor()), fill, fill == null ? SettingsUi.rounded(activity, 0xffffffff, Theme.RADIUS_CARD) : null);
    }

    /** Fills the two grids with the visible entries in the saved order. */
    private void arrange() {
        int[] order = Control.quickMenuOrder(); int hidden = Control.quickMenuHidden();
        if (hidden == appliedHidden && java.util.Arrays.equals(order, appliedOrder)) return;
        appliedOrder = order; appliedHidden = hidden;
        List<Entry> top = new ArrayList<>(), rest = new ArrayList<>();
        top.add(autopilot);
        for (int id : order) if (id >= 0 && id < entries.length && (hidden & entries[id].bit) == 0) (entries[id].value != null ? top : rest).add(entries[id]);
        grid(switches, top, SWITCHES_PER_ROW, GAP); grid(shortcuts, rest, SHORTCUTS_PER_ROW, 4);
        heads.get(2).setVisibility(rest.isEmpty() ? View.GONE : View.VISIBLE);
    }
    private void grid(LinearLayout into, List<Entry> list, int perRow, int gap) {
        for (int i = 0; i < into.getChildCount(); i++) ((ViewGroup) into.getChildAt(i)).removeAllViews();
        into.removeAllViews();
        for (int i = 0; i < list.size(); i += perRow) {
            LinearLayout row = new LinearLayout(activity); row.setBaselineAligned(false);
            // Every child fills the row, and Space asks for no height: a fixed-height filler would make the row 0 high.
            for (int j = 0; j < perRow; j++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f); if (j > 0) lp.leftMargin = dp(gap);
                row.addView(i + j < list.size() ? list.get(i + j).view : new Space(activity), lp);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2); if (i > 0) rl.topMargin = dp(gap);
            into.addView(row, rl);
        }
    }

    private void update() {
        arrange();
        for (Entry e : entries) e.refresh();
        autopilot.refresh();
        updateRunning();
        updateStats();
    }
    private void updateRunning() {
        List<RunningTasks.Task> tasks = RunningTasks.all(activity);
        if (Control.engine.activeRouteToken() != 0) {
            MotionEngine.RouteProgress p = Control.engine.routeProgress();
            tasks.add(new RunningTasks.Task("Walk", "walk", Hue.MOVE,
                String.format(Locale.US, "%.1f km left", p.remainingMeters / 1000) + (p.total > 1 ? " · " + p.visited + "/" + p.total : ""), listener::onStopWalk));
        }
        while (cards.size() < tasks.size()) cards.add(new LiveCard(activity));
        while (running.getChildCount() > tasks.size()) running.removeViewAt(running.getChildCount() - 1);
        for (int i = 0; i < tasks.size(); i++) {
            LiveCard card = cards.get(i);
            if (i >= running.getChildCount()) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); if (i > 0) lp.topMargin = dp(GAP);
                running.addView(card, lp);
            }
            card.show(tasks.get(i), 0);
        }
        int head = tasks.isEmpty() ? View.GONE : View.VISIBLE;
        if (runningHead.getVisibility() != head) runningHead.setVisibility(head);
    }
    private void updateStats() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (statsAt != 0 && now - statsAt < 1000) return;
        statsAt = now;
        SessionStatsHistory.Change c = SessionStats.change(SessionStatsHistory.HOUR_MS);
        int[] fields = {SessionStatsHistory.CAUGHT, SessionStatsHistory.SEEN, SessionStatsHistory.STOPS, SessionStatsHistory.KM};
        for (int i = 0; i < fields.length; i++)
            set(numbers.get(i), c == null ? "–" : i == 3 ? String.format(Locale.US, "%.1f km", c.get(fields[i])) : String.format(Locale.US, "%,d", (long) c.get(fields[i])));
        session.refresh(false);
        String count = EncounterCounter.total() < 0 ? "" : EncounterCounter.label();
        set(encounters, count); encounters.setVisibility(count.isEmpty() ? View.GONE : View.VISIBLE);
    }
    private static void set(TextView v, String text) { if (!TextUtils.equals(v.getText(), text)) v.setText(text); }

    View view() { return scroll; }
    void refresh() { update(); }
    /** Back to the top with fresh numbers, each time the tab opens. */
    void restart() { statsAt = 0; update(); scroll.scrollTo(0, 0); }

    void applyTheme() {
        for (TextView t : heads) t.setTextColor(Theme.muted());
        for (TextView t : numbers) t.setTextColor(Theme.ink());
        for (TextView t : captions) t.setTextColor(Theme.muted());
        encounters.setTextColor(Theme.muted());
        stats.setBackground(SettingsUi.cardBackground(activity));
        SettingsUi.styleTree(activity, session.view()); session.applyTheme();
        for (LiveCard c : cards) c.applyTheme();
        update();
    }

    private int dp(float x) { return Math.round(x * activity.getResources().getDisplayMetrics().density); }
}
