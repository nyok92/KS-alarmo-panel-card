// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;

/**
 * The keypad in a window of its own: the line of the code and twelve keys. Its touches come straight to the plugin, so
 * they never pass through a command. Views live on the main thread. The plugin only calls {@link #show}.
 */
final class CodePad implements OverlayFactory {
    static final char ERASE = '<';
    static final char SUBMIT = '>';
    private static final char[] KEYS = {'1', '2', '3', '4', '5', '6', '7', '8', '9', ERASE, '0', SUBMIT};

    interface Listener { void pressed(char key); }

    private final int wanted;
    private final Listener listener;
    private volatile String text = "";
    private volatile boolean typed;
    private volatile boolean error;
    private volatile LinearLayout root;
    /** Main thread only. */
    private TextView line;
    private KsTheme theme;

    /** [size] is the size of a key in dp, made smaller on a screen too short for it. */
    CodePad(int size, Listener listener) {
        this.wanted = size;
        this.listener = listener;
    }

    /** What the line says: the dots of a code being [typed], a hint or an [error]. Any thread. */
    void show(String text, boolean typed, boolean error) {
        this.text = text;
        this.typed = typed;
        this.error = error;
        View view = root;
        if (view != null) view.post(new Runnable() {
            @Override public void run() { refresh(); }
        });
    }

    @Override public View create(Context context, KsTheme theme) {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        fill(panel, theme);
        root = panel;
        // The line may have changed between reading it and keeping the view.
        refresh();
        return panel;
    }

    @Override public void onThemeChanged(View view, KsTheme theme) {
        if (view == root) fill((LinearLayout) view, theme);
    }

    @Override public void onDestroy(View view) {
        if (view != root) return;
        root = null;
        line = null;
    }

    private void fill(LinearLayout panel, KsTheme theme) {
        this.theme = theme;
        Context context = panel.getContext();
        panel.removeAllViews();
        panel.setBackground(theme.card());
        int pad = theme.px(theme.inset());
        panel.setPadding(pad, theme.px(12), pad, pad);

        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        // Four rows with their gaps, the line, the padding and some room around the window.
        int room = Math.round(metrics.heightPixels / metrics.density) - 40 - 32 - 36 - 24;
        int key = theme.px(Math.max(36, Math.min(wanted, room / 4)));
        int across = theme.px(16), down = theme.px(12);

        line = new TextView(context);
        line.setGravity(Gravity.CENTER);
        line.setSingleLine(true);
        line.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(line, new LinearLayout.LayoutParams(3 * key + 2 * across, theme.px(40)));

        LinearLayout row = null;
        for (int i = 0; i < KEYS.length; i++) {
            if (i % 3 == 0) {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i > 0) place.topMargin = down;
                panel.addView(row, place);
            }
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(key, key);
            if (i % 3 > 0) place.leftMargin = across;
            row.addView(key(context, theme, KEYS[i], key), place);
        }
        refresh();
    }

    private View key(Context context, KsTheme theme, final char key, int size) {
        FrameLayout button = new FrameLayout(context);
        boolean submit = key == SUBMIT;
        String ink = submit ? "onPrimary" : "onSurface";
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(submit ? theme.color("primary") : tint(theme.color("onSurface"), 20));
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(tint(theme.color(ink), 50)), shape, mask));

        Drawable icon = submit ? theme.icon("mdi:check", ink) : key == ERASE ? theme.icon("mdi:backspace-outline", ink) : null;
        if (icon != null) {
            ImageView image = new ImageView(context);
            image.setImageDrawable(icon);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int side = Math.round(size * 0.42f);
            button.addView(image, new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
        } else {
            TextView label = new TextView(context);
            label.setText(submit ? "OK" : key == ERASE ? "\u232b" : String.valueOf(key));
            theme.styleText(label, size * 0.4f / theme.px(1), 500, ink);
            label.setGravity(Gravity.CENTER);
            button.addView(label, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        button.setContentDescription(submit ? "OK" : key == ERASE ? "\u232b" : String.valueOf(key));
        button.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                // Outside the callbacks Kiosk Satellite guards: an exception here would end the app.
                try {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    listener.pressed(key);
                } catch (RuntimeException ended) { /* The session is over. */ }
            }
        });
        return button;
    }

    private void refresh() {
        TextView view = line;
        if (view == null) return;
        view.setText(text);
        theme.styleText(view, typed ? 26 : 15, 500, error ? "error" : typed ? "onSurface" : "onSurfaceVariant");
    }

    private static int tint(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }
}
