// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;

/** The window that names the sensors which kept the alarm from arming or set it off. Views live on the main thread. */
final class SensorList implements OverlayFactory {
    /** One line: an icon, a name and a state in words. */
    static final class Row {
        final String icon, name, state;
        final boolean open;
        Row(String icon, String name, String state, boolean open) {
            this.icon = icon;
            this.name = name;
            this.state = state;
            this.open = open;
        }
    }

    interface Listener { void chosen(boolean acts); }

    private final String title, close, action;
    private final Listener listener;
    private volatile List<Row> rows = Collections.emptyList();
    private volatile LinearLayout root;
    /** Main thread only. */
    private KsTheme theme;

    /** [action] is the text of the button that arms anyway or disarms, or null for none. */
    SensorList(String title, String close, String action, Listener listener) {
        this.title = title;
        this.close = close;
        this.action = action;
        this.listener = listener;
    }

    /** Any thread. */
    void show(List<Row> rows) {
        this.rows = rows;
        final LinearLayout view = root;
        if (view != null) view.post(new Runnable() {
            @Override public void run() { if (view == root) fill(view); }
        });
    }

    @Override public View create(Context context, KsTheme theme) {
        this.theme = theme;
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        root = panel;
        fill(panel);
        return panel;
    }

    @Override public void onThemeChanged(View view, KsTheme theme) {
        if (view != root) return;
        this.theme = theme;
        fill((LinearLayout) view);
    }

    @Override public void onDestroy(View view) { if (view == root) root = null; }

    private void fill(LinearLayout panel) {
        Context context = panel.getContext();
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        panel.removeAllViews();
        panel.setBackground(theme.card());
        int pad = theme.px(theme.inset());
        panel.setPadding(pad, pad, pad, theme.px(12));
        int width = Math.min(theme.px(380), metrics.widthPixels - theme.px(32)) - 2 * pad;

        LinearLayout head = row(context);
        icon(context, head, "mdi:alert", "error", 26);
        TextView words = new TextView(context);
        words.setText(title);
        words.setMaxLines(2);
        theme.styleText(words, 16, 600, "onSurface");
        head.addView(words, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        panel.addView(head, new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT));

        // As many lines as the screen has room for between the title and the buttons.
        List<Row> all = rows;
        int fits = Math.max(1, (Math.round(metrics.heightPixels / metrics.density) - 190) / 50);
        int shown = all.size() <= fits ? all.size() : Math.max(1, fits - 1);
        for (int i = 0; i < shown; i++) {
            Row sensor = all.get(i);
            LinearLayout line = row(context);
            GradientDrawable ground = new GradientDrawable();
            ground.setColor(theme.color("surfaceContainerHighest"));
            ground.setCornerRadius(theme.px(theme.radiusRow()));
            line.setBackground(ground);
            line.setPadding(theme.px(12), 0, theme.px(12), 0);
            icon(context, line, sensor.icon, sensor.open ? "error" : "success", 22);
            TextView name = text(context, sensor.name, 14, "onSurface");
            line.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            TextView state = text(context, sensor.state, 13, sensor.open ? "onSurfaceVariant" : "success");
            LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            beside.leftMargin = theme.px(10);
            line.addView(state, beside);
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(width, theme.px(42));
            place.topMargin = theme.px(i == 0 ? 14 : 8);
            panel.addView(line, place);
        }
        if (shown < all.size()) {
            TextView rest = text(context, "+" + (all.size() - shown), 13, "onSurfaceVariant");
            rest.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT);
            place.topMargin = theme.px(8);
            panel.addView(rest, place);
        }

        LinearLayout buttons = row(context);
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        buttons.addView(button(context, close, false, false));
        if (action != null) buttons.addView(button(context, action, true, true));
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        place.topMargin = theme.px(12);
        panel.addView(buttons, place);
    }

    private static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView text(Context context, String words, float size, String role) {
        TextView view = new TextView(context);
        view.setText(words);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        theme.styleText(view, size, 500, role);
        return view;
    }

    private void icon(Context context, LinearLayout row, String name, String role, int size) {
        Drawable icon = theme.icon(name, role);
        if (icon == null) icon = theme.icon("mdi:alert-circle-outline", role);
        ImageView image = new ImageView(context);
        image.setImageDrawable(icon);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(theme.px(size), theme.px(size));
        place.rightMargin = theme.px(10);
        row.addView(image, place);
    }

    private TextView button(Context context, String words, boolean filled, final boolean acts) {
        TextView view = new TextView(context);
        view.setText(words);
        view.setSingleLine(true);
        theme.stylePill(view, filled);
        view.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View clicked) {
                // Outside the callbacks Kiosk Satellite guards: an exception here would end the app.
                try { listener.chosen(acts); } catch (RuntimeException ended) { /* The session is over. */ }
            }
        });
        return view;
    }
}
