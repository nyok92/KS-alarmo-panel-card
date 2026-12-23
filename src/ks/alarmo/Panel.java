// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One Alarmo entity: what Home Assistant says about it and what is being typed for it. */
final class Panel {
    /** Mode, its bit in supported_features and its icon, in the order Alarmo's own card shows them. */
    static final Object[][] MODES = {
        {"disarmed", 0, "mdi:shield-off"},
        {"armed_away", 2, "mdi:lock"},
        {"armed_home", 1, "mdi:home"},
        {"armed_night", 4, "mdi:moon-waning-crescent"},
        {"armed_vacation", 32, "mdi:airplane"},
        {"armed_custom_bypass", 16, "mdi:shield"},
    };
    private static final int MAX_SENSORS = 12;

    final String id;
    final Keypad keypad = new Keypad();
    final StringBuilder code = new StringBuilder();

    /** The integration this entity is from, or null while that is not known. */
    Backend backend;
    /** Its area there, null for the master alarm. Only meaningful once [known]. */
    String area;
    boolean known;
    String problem;

    String state = "";
    boolean available;
    Map<?, ?> attributes = Collections.emptyMap();

    /** Modes no sensor blocks, or null while Alarmo has not said. */
    Collection<?> ready;
    /** When the countdown ends, in this kiosk's milliseconds. 0 when none runs. */
    long deadline;
    double duration;

    String error;
    boolean blocked;
    List<Object> blockedBy = Collections.emptyList();
    boolean skipDelay;
    boolean force;

    /** The last arm request, so "arm anyway" need not ask for the code again. */
    String lastMode;
    String lastCode = "";

    /** Whether the last arm request came from this kiosk. */
    boolean requested;
    /** Whether the window for the alarm going off has opened. */
    boolean announced;
    /** Whether the screen has answered the alarm going off. */
    boolean answered;

    /** From the card's settings. */
    boolean listInWindow;
    boolean alarmInWindow;
    Object keySize;

    long codeUntil;
    long errorUntil;
    long lastUntil;

    Panel(String id) { this.id = id; }

    static boolean isMode(Object state) {
        for (Object[] mode : MODES) if (mode[0].equals(state)) return true;
        return false;
    }

    boolean supports(String mode) {
        if (mode.equals("disarmed")) return true;
        Object features = attributes.get("supported_features");
        int bits = features instanceof Number ? ((Number) features).intValue() : 0;
        for (Object[] row : MODES) if (row[0].equals(mode)) return (bits & (Integer) row[1]) != 0;
        return false;
    }

    boolean counting() { return state.equals("arming") || state.equals("pending"); }

    /** "number", "text" or empty when no code is asked for at the moment. */
    String codeFormat() {
        Object format = attributes.get("code_format");
        return format instanceof String ? (String) format : "";
    }

    void clearCode() {
        code.setLength(0);
        codeUntil = 0;
    }

    void forget() {
        lastMode = null;
        requested = false;
        lastCode = "";
        lastUntil = 0;
    }

    static List<Object> ids(Object sensors) {
        Collection<?> all = sensors instanceof Map ? ((Map<?, ?>) sensors).keySet()
            : sensors instanceof Collection ? (Collection<?>) sensors : Collections.emptyList();
        List<Object> ids = new ArrayList<Object>();
        for (Object id : all) if (id instanceof String && ids.size() < MAX_SENSORS) ids.add(id);
        return ids;
    }

    /** A dot for each digit typed. */
    String mask() {
        char[] dots = new char[code.length()];
        Arrays.fill(dots, '\u2022');
        return new String(dots);
    }

    /** What the card's template reads for this entity. It never holds the code, only a dot for each digit. */
    Map<String, Object> data(Texts texts) {
        boolean armed = !state.equals("disarmed");
        Object current = isMode(state) ? state : attributes.get("arm_mode");
        List<Object> modes = new ArrayList<Object>();
        for (Object[] row : MODES) {
            String mode = (String) row[0];
            if (!supports(mode)) continue;
            Map<String, Object> button = new HashMap<String, Object>();
            button.put("state", mode);
            button.put("icon", row[2]);
            button.put("label", texts.get(mode.equals("disarmed") && armed ? "disarm" : mode));
            button.put("on", mode.equals(current));
            button.put("ready", ready == null || mode.equals("disarmed") || mode.equals(current) ? null : (Object) ready.contains(mode));
            modes.add(button);
        }

        String notice = "";
        List<Object> sensors = Collections.emptyList();
        List<Object> open = ids(attributes.get("open_sensors"));
        if (blocked) {
            notice = "blocking";
            sensors = open.isEmpty() ? blockedBy : open;
        } else if (state.equals("triggered") && !open.isEmpty()) {
            notice = "triggered";
            sensors = open;
        } else if (state.startsWith("armed_")) {
            sensors = ids(attributes.get("bypassed_sensors"));
            if (!sensors.isEmpty()) notice = "bypassed";
        }

        Map<String, Object> data = new HashMap<String, Object>();
        data.put("id", id);
        data.put("domain", (backend == null ? Backend.ALARMO : backend).domain);
        data.put("problem", problem == null ? (available ? "" : texts.get("offline")) : texts.get(problem));
        data.put("state", state);
        data.put("armed", armed);
        data.put("mode", current instanceof String ? current : state);
        data.put("modes", modes);
        data.put("code", codeFormat());
        data.put("mask", mask());
        data.put("error", error == null ? "" : texts.get(error));
        data.put("keys", keypad.rows());
        data.put("zero", keypad.key(0));
        data.put("skip_delay", skipDelay);
        data.put("force", force);
        data.put("notice", notice);
        data.put("notice_text", notice.isEmpty() ? "" : texts.get(notice));
        data.put("sensors", sensors);
        data.put("can_force", blocked && lastMode != null && !codeFormat().equals("text"));
        data.put("deadline", deadline);
        data.put("duration", duration);
        return data;
    }
}
