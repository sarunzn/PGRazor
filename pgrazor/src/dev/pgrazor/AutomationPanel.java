package dev.pgrazor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The task list of the Automations tab (Shiny Sniper and one-shot tasks) and two task dialogs. Shiny Sniper runs until stopped; every other task runs once when the user starts it, with no recurring
 * toggles. The Daily Incense Session and Remote Gym Feeding dialogs drive the coordinator-owned
 * {@link OneShotAutomation} runtime; Mass Evolve reuses the existing {@link BatchEvolutionSettings}.
 * Chrome follows {@link Theme}; polling and dialogs stay scoped through {@link DialogLifecycle}.
 */
public final class AutomationPanel {
    private AutomationPanel() {}

    /**
     * The task list of the Automations tab: tasks grouped by category, two to a row. Each tile carries the game's
     * own icon for the task (bundled PokeMiners art, see assets/map-icons/NOTICE.txt), a line on what it does, and
     * "Running now" while it runs. Every automation is listed here and nowhere else.
     */
    static final class TaskList {
        private final Activity activity;
        private final Runnable close;
        private final LinearLayout body;
        private final java.util.List<Tile> tiles = new java.util.ArrayList<>();
        private LinearLayout group, row;
        private long refreshedAt;

        /** @param close runs before a task opens its dialog */
        TaskList(Activity activity, Runnable close) {
            this.activity = activity; this.close = close;
            body = new LinearLayout(activity); body.setOrientation(LinearLayout.VERTICAL);
            category("Daily", Hue.AUTO);
            task("auto-plan.png", false, "Daily plan", "Runs dailies, gifts, raids and other tasks one after another", () -> DayPlanner.running(), () -> DayPlanDialog.show(activity));
            task("auto-dailies.png", false, "EZ Button Dailies", "Runs your daily tasks in one go", () -> EzDailies.running() && !EzDailies.training(), () -> EzDailiesDialog.show(activity));
            task("auto-medals.png", false, "Medal planner", "Shows what is left for each medal and what helps", () -> false, () -> MedalsDialog.show(activity));
            category("Catching", Hue.CATCH);
            task("auto-shundo.png", true, "Shiny Sniper*", "Walks or teleports to spawns and catches the shiny ones", () -> ShundoSniper.active(), () -> ShundoSniper.show(activity));
            task("auto-shiny-scan.png", true, "Shiny Scanner", "Looks for shinies within 80 m (experimental)", () -> ShinyScanner.enabled(), () -> ShinyScanner.show(activity));
            task("auto-hunter.png", false, "Pokédex Hunter", "Finds and catches species that you do not have yet", () -> ShundoSniper.hunting(), () -> HunterDialog.show(activity));
            category("Battles", Hue.BATTLE);
            task("auto-raid.png", false, "Auto-Raid*", "Joins nearby raids of the tiers and bosses you pick", () -> AutoRaid.running(), () -> AutoRaidDialog.show(activity));
            task("auto-rocket.png", false, "Auto Rocket*", "Battles Team GO Rocket at nearby PokéStops", () -> AutoRocket.running(), () -> AutoRocketDialog.show(activity));
            task("auto-max.png", false, "Auto Max*", "Joins Max Battles at nearby Power Spots", () -> AutoMax.running(), () -> AutoMaxDialog.show(activity));
            task("gym.png", false, "Auto Gym*", "Battles gyms in an area and places defenders", () -> AutoGym.running(), () -> AutoGymDialog.show(activity));
            task("auto-training.png", false, "Training battles", "Fights the Team Leaders again and again", () -> EzDailies.training(), () -> TrainingDialog.show(activity));
            category("Exploring", Hue.MOVE);
            task("auto-tour.png", false, "PokéStop Tour*", "Visits a GPX list of PokéStops to stamp or spin them", () -> StampRally.running(), () -> StampRallyDialog.show(activity));
            category("Gyms, Friends & Pokémon", Hue.SOCIAL);
            task("auto-gym-feed.png", false, "Remote Gym Feeding", "Feeds the gyms you defend with surplus berries", () -> OneShotAutomation.remoteFeedRunning(), () -> showRemoteFeed(activity));
            task("auto-gifts.png", false, "Send & Open Gifts", "Sends gifts to friends, then opens the ones you received", () -> GiftBatchSettings.running(), () -> GiftBatchDialog.show(activity));
            task("auto-friends.png", false, "Friends", "Adds new friends or removes old ones", () -> Friends.running(), () -> FriendsDialog.show(activity));
            task("auto-trade.png", false, "Trade", "Trades tagged Pokémon between your accounts", () -> Trade.running(), () -> TradeDialog.show(activity));
            task("auto-evolve.png", false, "Mass Evolve", "Evolves a tagged group of Pokémon", () -> BatchEvolutionSettings.enabled(), () -> BatchEvolutionSettings.show(activity));
            task("auto-rename.png", false, "Rename Pokémon", "Puts IVs or PvP ranks in Pokémon names", () -> RenamePokemon.running(), () -> RenameDialog.show(activity));
            task("auto-cleanup.png", false, "Storage clean-up", "Tags spare Pokémon with weak IVs, so you can transfer them", () -> CleanupPokemon.running(), () -> CleanupDialog.show(activity));
            applyTheme();
        }
        View view() { return body; }
        int size() { return tiles.size(); }

        private void category(String label, Hue hue) {
            group = new LinearLayout(activity); group.setOrientation(LinearLayout.VERTICAL); group.setTag(SettingsUi.TAG_GROUP, label); row = null;
            TextView t = new TextView(activity); t.setText(label); t.setTextSize(13); t.setTypeface(Theme.medium()); t.setTextColor(Theme.hue(hue)); t.setTag(SettingsUi.TAG_TINT, hue);
            t.setPadding(dp(4), dp(body.getChildCount() == 0 ? 4 : 10), 0, dp(6));
            group.addView(t); body.addView(group);
        }
        private void task(String icon, boolean tint, String label, String about, java.util.function.BooleanSupplier running, Runnable open) {
            Tile tile = new Tile(icon, tint, label, about, running, open); tiles.add(tile);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            if (row == null) {
                row = new LinearLayout(activity); row.addView(tile.view, lp);
                // An odd last tile keeps its half width. Space asks for no height.
                LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f); rest.leftMargin = dp(6);
                row.addView(new android.widget.Space(activity), rest);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT); rl.bottomMargin = dp(6);
                group.addView(row, rl);
            } else { lp.leftMargin = dp(6); row.removeViewAt(1); row.addView(tile.view, lp); row = null; }
        }

        /** Shows which tasks run now and which wait for Location spoofing. */
        void refresh() {
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - refreshedAt < 500) return;
            refreshedAt = now;
            for (Tile t : tiles) t.refresh();
        }
        void applyTheme() { for (Tile t : tiles) t.applyTheme(); }
        private int dp(float x) { return Theme.dp(activity, x); }

        /** One task: icon, name, and what it does (or that it runs, or is blocked); a tap opens its dialog. */
        private final class Tile {
            private static final int READY = 0, BLOCKED = 1, RUNNING = 2;
            final LinearLayout view = new LinearLayout(activity);
            private final LinearLayout box = new LinearLayout(activity);
            private final ImageView art = new ImageView(activity);
            private final TextView title = new TextView(activity), line = new TextView(activity);
            private final FeatureIcons.Mark mark;
            private final boolean travel, tint;
            private final String about;
            private final java.util.function.BooleanSupplier running;
            private IconTile drawn;  // the icon of a task without art
            private int state = -1;

            Tile(String icon, boolean tint, String label, String about, java.util.function.BooleanSupplier running, Runnable open) {
                // A trailing * marks a task that walks or teleports: it is shown switched off while Location spoofing is off.
                travel = label.endsWith("*"); this.tint = tint; this.about = about; this.running = running;
                String name = travel ? label.substring(0, label.length() - 1) : label;
                FeatureIcons.Mark known = FeatureIcons.dialog(name);
                mark = known == null ? new FeatureIcons.Mark("play", Hue.AUTO) : known;
                view.setGravity(Gravity.TOP); view.setMinimumHeight(dp(60)); view.setPadding(dp(10), dp(10), dp(8), dp(10));
                view.setClickable(true); view.setFocusable(true); view.setTag(SettingsUi.TAG_SEARCH_ROW, name); view.setContentDescription(name + ". " + about);
                box.setGravity(Gravity.CENTER); art.setScaleType(ImageView.ScaleType.FIT_CENTER);
                Bitmap bitmap = null;
                try (java.io.InputStream in = PgAssets.open(activity, "pgrazor/map-icons/" + icon)) { bitmap = BitmapFactory.decodeStream(in); }
                catch (Exception missing) { }
                if (bitmap != null) { art.setImageBitmap(bitmap); box.addView(art, new LinearLayout.LayoutParams(dp(28), dp(28))); }
                else box.addView(IconTile.view(activity, drawn = new IconTile(activity, mark.icon, mark.hue, 20).bare()), new LinearLayout.LayoutParams(dp(20), dp(20)));
                view.addView(box, new LinearLayout.LayoutParams(dp(36), dp(36)));
                LinearLayout texts = new LinearLayout(activity); texts.setOrientation(LinearLayout.VERTICAL); texts.setPadding(dp(10), 0, 0, 0);
                title.setText(NewFeatures.label(name)); title.setTextSize(14); title.setTypeface(Theme.medium()); title.setMaxLines(2); texts.addView(title);
                line.setTextSize(12); line.setMaxLines(4); line.setEllipsize(android.text.TextUtils.TruncateAt.END); line.setPadding(0, dp(2), 0, 0); texts.addView(line);
                view.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                view.setOnClickListener(v -> {
                    refresh();
                    if (state == BLOCKED) { Toast.makeText(activity, Control.NEEDS_SPOOFING, Toast.LENGTH_SHORT).show(); return; }
                    close.run(); open.run();
                });
            }
            void refresh() {
                int now = running.getAsBoolean() ? RUNNING : travel && !Control.desiredEnabled() ? BLOCKED : READY;
                if (now != state) { state = now; paint(); }
            }
            private void paint() {
                line.setText(state == RUNNING ? "Running now" : state == BLOCKED ? "Turn on Location spoofing first" : about);
                line.setTypeface(state == RUNNING ? Theme.medium() : android.graphics.Typeface.DEFAULT);
                line.setTextColor(state == RUNNING ? Theme.hue(mark.hue) : Theme.muted());
                view.setAlpha(state == BLOCKED ? 0.6f : 1f);
                // Filled while it runs, like the icon in the task's own window and on the live card.
                boolean on = state == RUNNING;
                box.setBackground(SettingsUi.rounded(activity, on ? Theme.hue(mark.hue) : Theme.hueSoft(mark.hue), 10));
                if (tint) art.setColorFilter(on ? Theme.hueInk() : Theme.hue(mark.hue), PorterDuff.Mode.SRC_IN);  // white art: the feature's colour
                if (drawn != null) drawn.solid(on);
            }
            void applyTheme() {
                view.setBackground(SettingsUi.ripple(SettingsUi.cardBackground(activity)));
                title.setTextColor(Theme.ink()); state = -1; refresh();
            }
        }
    }

    /** The status overlay's tap: the dialog of the automation it is showing, else the Automations tab. */
    public static void showRunning(Activity activity) {
        MultiAccount.Kind multi = MultiAccount.overlayVisible() ? MultiAccount.kind() : null;
        if (multi == MultiAccount.Kind.RAID) AutoRaidDialog.show(activity);
        else if (multi == MultiAccount.Kind.GYM) AutoGymDialog.show(activity);
        else if (multi == MultiAccount.Kind.ROCKET) AutoRocketDialog.show(activity);
        else if (multi == MultiAccount.Kind.MAX) AutoMaxDialog.show(activity);
        else if (multi == MultiAccount.Kind.DAILIES) EzDailiesDialog.show(activity);
        else if (Trade.overlayVisible()) TradeDialog.show(activity);
        else if (EzDailies.training()) TrainingDialog.show(activity);
        else if (EzDailies.running()) EzDailiesDialog.show(activity);
        else if (AutoRaid.running()) AutoRaidDialog.show(activity);
        else if (AutoRocket.running()) AutoRocketDialog.show(activity);
        else if (AutoMax.running()) AutoMaxDialog.show(activity);
        else if (AutoGym.running()) AutoGymDialog.show(activity);
        else if (StampRally.running()) StampRallyDialog.show(activity);
        else if (OneShotAutomation.remoteFeedRunning()) showRemoteFeed(activity);
        else if (OneShotAutomation.overlayVisible()) showIncense(activity);  // a session, or the hold after one
        else Control.openAutomations();
    }

    // While the incense is being started the walk isn't running yet: show the step's own progress.
    private static String incenseStatus() {
        return EzDailies.running() && !OneShotAutomation.incenseRunning() ? EzDailies.status() : OneShotAutomation.incenseStatus();
    }

    public static void showIncense(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = Theme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = Theme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);
        body.addView(SettingsUi.note(ui, "Uses today's Daily Adventure Incense, or the one already running, and walks a straight line "
            + "at 10.5 km/h until it ends. The walk pauses for Galarian birds and resumes when the map returns."));
        CheckBox birdAuto = new CheckBox(ui); birdAuto.setText("Auto-catch Galarian birds"); birdAuto.setChecked(Control.incenseBirdAuto());
        birdAuto.setOnCheckedChangeListener((button, on) -> Control.setIncenseBirdAuto(on)); body.addView(birdAuto);
        TextView headingLabel = new TextView(ui); headingLabel.setText("Heading (0–359°)"); body.addView(headingLabel);
        EditText headingInput = new EditText(ui); headingInput.setSingleLine(true);
        headingInput.setInputType(InputType.TYPE_CLASS_NUMBER); headingInput.setText(defaultHeading());
        body.addView(headingInput);
        TextView status = new TextView(ui); status.setText(incenseStatus()); body.addView(status);
        Button start = new Button(ui); start.setAllCaps(false); start.setText("Start"); body.addView(start);
        Button stop = new Button(ui); stop.setAllCaps(false); stop.setText("Stop"); body.addView(stop);
        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle("Daily Incense Session").setView(scroll)
            .setPositiveButton("Close", null).create();
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable update = () -> {
            boolean running = OneShotAutomation.incenseRunning() || EzDailies.running();
            SettingsUi.enabled(headingInput, !running);
            SettingsUi.enabled(birdAuto, !running);
            start.setEnabled(!running); stop.setEnabled(running||OneShotAutomation.idleBlocked());
            status.setText(incenseStatus());
        };
        Runnable refresh = new Runnable() { public void run() { if (dialog.isShowing()) { update.run(); handler.postDelayed(this, 1000); } } };
        start.setOnClickListener(v -> {
            int heading;
            try { heading = parseHeading(headingInput.getText().toString()); }
            catch (IllegalArgumentException invalid) { headingInput.setError(invalid.getMessage()); return; }
            // Starts the incense, or picks up the one running, and walks for the time it has left (EZ Dailies' step).
            try { EzDailies.startIncense(heading); }
            catch (IllegalArgumentException | IllegalStateException refused) { toast(activity, refused.getMessage()); }
            update.run();
        });
        stop.setOnClickListener(v -> { EzDailies.stop(); OneShotAutomation.stopIncense(); update.run(); });
        DialogLifecycle.bind(activity, dialog, () -> handler.removeCallbacks(refresh));
        dialog.setOnShowListener(d -> {
            Theme.style(body); TaskForm.dress(body, "Daily Incense Session", status, start, stop); Theme.chrome(dialog);
            Theme.card(dialog);
            handler.post(refresh);
        });
        dialog.show();
    }

    /** Remote Gym Feeding: one batch across currently defended gyms, using surplus berries. */
    public static void showRemoteFeed(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        Context ui = Theme.wrap(activity);
        LinearLayout body = new LinearLayout(ui); body.setOrientation(LinearLayout.VERTICAL);
        int pad = Theme.dp(ui, 16); body.setPadding(pad, pad, pad, pad);
        body.addView(SettingsUi.note(ui, "Feeds the gyms you defend once, with berries you do not need. Nanab goes first, then Razz. "
            + "Each berry stops at the reserve you set below. Pinap is off until you turn it on. It runs one time, not on a schedule. "
            + "The game has its own limits, so it can refuse some feeds. Dust and candy are not certain."));
        EditText nanab = numberField(ui, "0");
        TextView nanabLabel = new TextView(ui); nanabLabel.setText("Nanab Berry reserve (0–1000)"); body.addView(nanabLabel); body.addView(nanab);
        EditText razz = numberField(ui, "20");
        TextView razzLabel = new TextView(ui); razzLabel.setText("Razz Berry reserve (0–1000)"); body.addView(razzLabel); body.addView(razz);
        CheckBox pinap = new CheckBox(ui); pinap.setText("Also feed surplus Pinap berries"); pinap.setChecked(false); body.addView(pinap);
        EditText pinapReserve = numberField(ui, "50");
        TextView pinapLabel = new TextView(ui); pinapLabel.setText("Pinap Berry reserve (0–1000)"); body.addView(pinapLabel); body.addView(pinapReserve);
        TextView status = new TextView(ui); status.setText(OneShotAutomation.remoteFeedStatus()); body.addView(status);
        Button start = new Button(ui); start.setAllCaps(false); start.setText("Start"); body.addView(start);
        Button stop = new Button(ui); stop.setAllCaps(false); stop.setText("Stop"); body.addView(stop);
        ScrollView scroll = new ScrollView(ui); scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(ui).setTitle("Remote Gym Feeding").setView(scroll)
            .setPositiveButton("Close", null).create();
        Handler handler = new Handler(Looper.getMainLooper());
        Runnable update = () -> {
            boolean running = OneShotAutomation.remoteFeedRunning();
            SettingsUi.enabled(nanab, !running); SettingsUi.enabled(razz, !running); pinap.setEnabled(!running);
            SettingsUi.enabled(pinapReserve, !running && pinap.isChecked());
            start.setEnabled(!running); stop.setEnabled(running);
            status.setText(OneShotAutomation.remoteFeedStatus());
        };
        Runnable refresh = new Runnable() { public void run() { if (dialog.isShowing()) { update.run(); handler.postDelayed(this, 1000); } } };
        pinap.setOnCheckedChangeListener((v, on) -> update.run());
        start.setOnClickListener(v -> {
            int nanabReserve, razzReserve;
            try { nanabReserve = parseReserve(nanab.getText().toString()); }
            catch (IllegalArgumentException invalid) { nanab.setError(invalid.getMessage()); return; }
            try { razzReserve = parseReserve(razz.getText().toString()); }
            catch (IllegalArgumentException invalid) { razz.setError(invalid.getMessage()); return; }
            boolean feedPinap = pinap.isChecked();
            int pinapReserveValue;
            if (feedPinap) {
                try { pinapReserveValue = parseReserve(pinapReserve.getText().toString()); }
                catch (IllegalArgumentException invalid) { pinapReserve.setError(invalid.getMessage()); return; }
            } else {
                pinapReserveValue = reserveOr(pinapReserve.getText().toString(), 50);
            }
            try { OneShotAutomation.startRemoteFeed(nanabReserve, razzReserve, feedPinap, pinapReserveValue); }
            catch (IllegalArgumentException | IllegalStateException refused) { toast(activity, refused.getMessage()); }
            update.run();
        });
        stop.setOnClickListener(v -> { OneShotAutomation.stopRemoteFeed(); update.run(); });
        DialogLifecycle.bind(activity, dialog, () -> handler.removeCallbacks(refresh));
        dialog.setOnShowListener(d -> {
            Theme.style(body); TaskForm.dress(body, "Remote Gym Feeding", status, start, stop); Theme.chrome(dialog);
            Theme.card(dialog);
            handler.post(refresh);
        });
        dialog.show();
    }

    private static EditText numberField(Context ui, String initial) {
        EditText field = new EditText(ui); field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER); field.setText(initial); return field;
    }

    /** The current engine bearing is the sensible default, falling back to due north if non-finite. */
    private static String defaultHeading() {
        double bearing = Control.engine.bearing;
        if (!Double.isFinite(bearing)) return "0";
        int heading = (((int) Math.round(bearing)) % 360 + 360) % 360;
        return String.valueOf(heading);
    }

    private static int parseHeading(String value) {
        try { int n = Integer.parseInt(value.trim()); if (n >= 0 && n <= 359) return n; }
        catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Enter a heading from 0 to 359.");
    }

    private static int parseReserve(String value) {
        try { int n = Integer.parseInt(value.trim()); if (n >= 0 && n <= 1000) return n; }
        catch (NumberFormatException ignored) {}
        throw new IllegalArgumentException("Enter a whole number from 0 to 1000.");
    }

    private static int reserveOr(String value, int fallback) {
        try { int n = Integer.parseInt(value.trim()); if (n >= 0 && n <= 1000) return n; }
        catch (NumberFormatException ignored) {}
        return fallback;
    }

    private static void toast(Activity activity, String message) {
        Toast.makeText(activity, message == null || message.isEmpty() ? "Could not start." : message, Toast.LENGTH_SHORT).show();
    }
}
