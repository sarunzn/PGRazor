package dev.pgrazor;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.BooleanSupplier;

/**
 * The look of a task dialog. The title says it all: the icon (filled while the task runs), the name, the state
 * below it, a progress bar when there is a count, and Start or Stop at the right. More status lines and other
 * actions stay at the top while the rest scrolls. Then come options with icons and pills, quiet help text and
 * coloured headings. Call {@link #dress} once, after {@link Theme#style}, when the dialog shows.
 */
final class TaskForm {
    private TaskForm() {}
    /** Tag for a part that a dialog fills and styles itself. */
    static final String OWN = "task-form-own";
    /** In a shorter window the part below the title scrolls with the rest, to leave room for the options. */
    private static final int PIN_MIN_HEIGHT_DP = 420;

    /** {@code title} is the dialog's title: it gives the icon and colour. {@code status} may be null. */
    static void dress(LinearLayout body, String title, TextView status, Button... actions) { dress(body, title, null, status, actions); }

    /** {@code running} is for a task without a Stop button; null reads it from Start and Stop. */
    static void dress(LinearLayout body, String title, BooleanSupplier running, TextView status, Button... actions) {
        Context c = body.getContext();
        FeatureIcons.Mark known = FeatureIcons.dialog(title);
        FeatureIcons.Mark mark = known == null ? new FeatureIcons.Mark("play", Hue.AUTO) : known;
        TextView more = null;
        if (status != null) {
            more = new TextView(c); more.setTextColor(Theme.ink()); more.setTextSize(Theme.TYPE_META); more.setLineSpacing(Theme.dp(c, 2), 1f);
            int pad = Theme.dp(c, 12); more.setPadding(pad, Theme.dp(c, 10), pad, Theme.dp(c, 10)); more.setBackground(SettingsUi.cardBackground(c));
        }
        if (status != null || actions.length > 0) {
            Button[] rest = header(c, body, mark, running, status, more, actions);
            if (status != null) body.removeView(status);
            top(c, body, more, rest);
        } else body.setPadding(body.getPaddingLeft(), Theme.dp(c, 6), body.getPaddingRight(), body.getPaddingBottom());
        children(c, body, mark);
    }

    private static void children(Context c, ViewGroup g, FeatureIcons.Mark mark) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i), next = i + 1 < g.getChildCount() ? g.getChildAt(i + 1) : null;
            boolean explained = v instanceof CheckBox && next != null && next.getClass() == TextView.class && !bold((TextView) next);
            dress(c, v, mark, !explained);
            // Help text after a switch sits under that switch's name.
            if (explained && next.getTag() != OWN) next.setPadding(Theme.dp(c, 52), 0, Theme.dp(c, 60), Theme.dp(c, 10));
        }
    }
    private static boolean bold(TextView t) { return t.getTypeface() != null && t.getTypeface().isBold(); }

    private static void dress(Context c, View v, FeatureIcons.Mark mark, boolean hints) {
        if (v.getTag() == OWN || v instanceof EditText) return;
        if (v instanceof Stepper) {
            Stepper s = (Stepper) v; String name = String.valueOf(s.getTag(SettingsUi.TAG_SEARCH_ROW));
            s.icon(FeatureIcons.row(name, mark.icon), mark.hue); if (hints) s.hint(SettingsSearch.hint(name)); return;
        }
        if (v instanceof CheckBox || v instanceof SettingsUi.RowButton) {
            SettingRows.option(c, (TextView) v, mark.icon, mark.hue, hints);
        } else if (v instanceof Button) {
            if (!(v instanceof CompoundButton)) action((Button) v);
        } else if (v instanceof TextView) {
            TextView t = (TextView) v;
            if (t.getTag(SettingsUi.TAG_TINT) != null) return;
            if (bold(t)) SettingsUi.asSubhead(t, mark.hue);
            else SettingsUi.asNote(t);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (g.getChildAt(i) instanceof android.widget.Switch) { SettingRows.decorate(c, g, mark.icon, mark.hue); return; }
            children(c, g, mark);
        }
    }

    /**
     * Rebuilds the title bar: icon, title with the first status line below it, and Start or Stop at the right.
     * Later status lines go to {@code more}. Returns the buttons that stay below the title.
     */
    private static Button[] header(Context c, LinearLayout body, FeatureIcons.Mark mark, BooleanSupplier running, TextView status, TextView more, Button[] actions) {
        java.util.List<Button> rest = new java.util.ArrayList<>();
        Button start = null, stop = null;
        for (Button b : actions) {
            String text = b.getText().toString();
            if (start == null && text.startsWith("Start")) start = b;
            else if (stop == null && text.startsWith("Stop")) stop = b;
            else rest.add(b);
        }
        // A window with one other action, such as "Read again", has room for it here.
        Button only = start == null && stop == null && rest.size() == 1 ? rest.remove(0) : null;

        int id = c.getResources().getIdentifier("alertTitle", "id", "android");
        TextView title = body.getRootView().findViewById(id);
        LinearLayout bar = (LinearLayout) title.getParent();
        IconTile tile = new IconTile(c, mark.icon, mark.hue, 36).round();
        LinearLayout words = new LinearLayout(c); words.setOrientation(LinearLayout.VERTICAL);
        TextView line = new TextView(c); line.setTextSize(Theme.TYPE_META); line.setEllipsize(TextUtils.TruncateAt.END);
        final int few = shortWindow(c) ? 2 : 3;
        line.setMaxLines(few);
        line.setOnClickListener(v -> line.setMaxLines(line.getMaxLines() == few ? Integer.MAX_VALUE : few));  // a long state opens on a tap
        LiveCard.Bar progress = new LiveCard.Bar(c); progress.setVisibility(View.GONE);

        int at = bar.indexOfChild(title);
        bar.removeView(title); title.setTag(OWN);
        words.addView(title, new LinearLayout.LayoutParams(-1, -2));
        if (status != null) words.addView(line, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(-1, Theme.dp(c, 4)); pp.topMargin = Theme.dp(c, 5);
        words.addView(progress, pp);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Theme.dp(c, 36), Theme.dp(c, 36)); ip.rightMargin = Theme.dp(c, 12);
        bar.addView(IconTile.view(c, tile), at, ip);
        bar.addView(words, at + 1, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.setGravity(Gravity.CENTER_VERTICAL); bar.setBaselineAligned(false); bar.setClipToPadding(false);
        bar.setPadding(bar.getPaddingLeft(), bar.getPaddingTop(), bar.getPaddingRight(), bar.getPaddingBottom() + Theme.dp(c, 8));
        for (Button b : new Button[]{start, stop, only}) {
            if (b == null) continue;
            ((ViewGroup) b.getParent()).removeView(b); paint(b);
            b.setSingleLine(true); b.setMinWidth(Theme.dp(c, 84)); b.setMinimumWidth(Theme.dp(c, 84));
            b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(Theme.dp(c, 16), 0, Theme.dp(c, 16), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Theme.dp(c, 40)); lp.leftMargin = Theme.dp(c, 10);
            bar.addView(b, lp);
        }

        // The dialogs only enable and disable their buttons; what shows follows from that.
        final Button go = start, halt = stop;
        Runnable sync = () -> {
            boolean stops = halt != null && halt.isEnabled();
            if (halt != null) {
                show(halt, stops);
                if (go != null) show(go, !stops);
            }
            // Shiny Sniper has one button that changes its word.
            boolean busy = running != null ? running.getAsBoolean() : stops || go != null && go.getText().toString().startsWith("Stop");
            tile.solid(busy);
            int color = busy ? Theme.hue(mark.hue) : Theme.muted();
            if (line.getCurrentTextColor() != color) line.setTextColor(color);
            show(progress, busy && progress.fraction() >= 0);
        };
        if (status != null) {
            Runnable read = () -> {
                String[] lines = TaskProgress.lines(status.getText().toString());
                set(line, lines[0]); show(line, !lines[0].isEmpty());
                set(more, lines[1]); show(more, !lines[1].isEmpty());
                progress.set(TaskProgress.of(lines[0]).fraction, mark.hue);
            };
            read.run();
            status.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                public void onTextChanged(CharSequence s, int start, int before, int count) {}
                public void afterTextChanged(android.text.Editable s) { read.run(); sync.run(); }
            });
        }
        sync.run();
        bar.getViewTreeObserver().addOnPreDrawListener(() -> { sync.run(); return true; });
        return rest.toArray(new Button[0]);
    }
    private static void show(View v, boolean on) { int now = on ? View.VISIBLE : View.GONE; if (v.getVisibility() != now) v.setVisibility(now); }
    private static void set(TextView v, String text) { if (!TextUtils.equals(v.getText(), text)) v.setText(text); }
    private static boolean shortWindow(Context c) { return c.getResources().getConfiguration().screenHeightDp < PIN_MIN_HEIGHT_DP; }

    /** Puts the other status lines and actions below the title, above the scrolling part: always in reach. */
    private static void top(Context c, LinearLayout body, TextView more, Button[] actions) {
        int at = 0;
        while (at < body.getChildCount() && intro(body.getChildAt(at))) at++;
        LinearLayout card = new LinearLayout(c); card.setOrientation(LinearLayout.VERTICAL); card.setTag(OWN);
        if (more != null) card.addView(more, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = null;
        for (Button b : actions) {
            ((ViewGroup) b.getParent()).removeView(b); paint(b); b.setPadding(Theme.dp(c, 12), 0, Theme.dp(c, 12), 0);
            // Two short actions share a line; a longer one gets its own.
            boolean shared = b.getText().length() <= 14;
            if (row == null || !shared) {
                row = new LinearLayout(c); card.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Theme.dp(c, 40), 1f);
            lp.topMargin = lp.bottomMargin = Theme.dp(c, 4);  // on the button, so a hidden one takes no room
            if (row.getChildCount() > 0) lp.leftMargin = Theme.dp(c, 8);
            row.addView(b, lp);
            if (!shared) row = null;
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.bottomMargin = Theme.dp(c, 4);
        if (!pin(c, body, card)) {
            body.setPadding(body.getPaddingLeft(), Theme.dp(c, 6), body.getPaddingRight(), body.getPaddingBottom());
            body.addView(card, Math.min(at, body.getChildCount()), cp);
        }
    }
    /** Puts the card above the scroll view of {@code body}. False when there is none, or when the window is too short. */
    private static boolean pin(Context c, LinearLayout body, View card) {
        if (!(body.getParent() instanceof ScrollView) || !(body.getParent().getParent() instanceof ViewGroup)) return false;
        if (shortWindow(c)) return false;
        ScrollView scroll = (ScrollView) body.getParent();
        ViewGroup holder = (ViewGroup) scroll.getParent();
        int at = holder.indexOfChild(scroll);
        ViewGroup.LayoutParams place = scroll.getLayoutParams();
        holder.removeView(scroll);
        LinearLayout column = new LinearLayout(c); column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.setMargins(body.getPaddingLeft(), 0, body.getPaddingRight(), 0);
        column.addView(card, cp);
        // The scroll view gives up height first, so the card is never cut.
        column.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1f));
        body.setPadding(body.getPaddingLeft(), Theme.dp(c, 6), body.getPaddingRight(), body.getPaddingBottom());
        scroll.setVerticalFadingEdgeEnabled(true); scroll.setFadingEdgeLength(Theme.dp(c, 18));
        holder.addView(column, at, place);
        return true;
    }
    private static boolean intro(View v) {
        if (v instanceof EditText || v instanceof Button) return false;
        return v instanceof TextView || v.getTag() == null && v instanceof LinearLayout && ((LinearLayout) v).getOrientation() == LinearLayout.HORIZONTAL;
    }

    /** Start in the accent fill, Stop in the warning colour, by the button's own word. */
    static void action(Button b) {
        String text = b.getText().toString();
        if (text.startsWith("Stop") || text.startsWith("Start")) paint(b);
    }
    private static void paint(Button b) {
        String text = b.getText().toString();
        boolean stop = text.startsWith("Stop"), start = text.startsWith("Start");
        if (!stop && !start) {
            GradientDrawable plain = new GradientDrawable(); plain.setCornerRadius(Theme.dp(b.getContext(), Theme.RADIUS_CONTROL)); plain.setColor(Theme.raised());
            b.setBackground(new RippleDrawable(ColorStateList.valueOf(Theme.rippleColor()), plain, null)); return;
        }
        Context c = b.getContext();
        int on = start ? Theme.accentFill() : (Theme.danger() & 0x00ffffff) | 0x26000000;
        GradientDrawable fill = new GradientDrawable(); fill.setCornerRadius(Theme.dp(c, Theme.RADIUS_CONTROL));
        fill.setColor(states(Theme.raised(), on));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(start ? Theme.inkRipple() : Theme.rippleColor()), fill, null));
        b.setTextColor(states(Theme.faint(), start ? Theme.accentInk() : Theme.danger()));
    }
    private static ColorStateList states(int disabled, int enabled) {
        return new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{disabled, enabled});
    }
}
