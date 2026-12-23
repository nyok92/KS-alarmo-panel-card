// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The House Mode of House Modes &amp; Alarm Center, as its card shows it. The integration owns the modes and decides
 * whether one may be set: this reads them, asks for one and says why it was refused. Used under the plugin's lock.
 */
final class House {
    static final long MESSAGE_MS = 8_000;
    /** A message that lists sensors takes longer to read and act on. */
    static final long SENSORS_MS = 30_000;
    /** The integration waits up to three minutes for the alarm, longer than Kiosk Satellite waits for an answer. */
    static final long ASKED_MS = 200_000;
    /** A mode's look can change without its entity saying so. */
    static final long REFRESH_MS = 300_000;
    private static final int MAX_MODES = 36;
    private static final int MAX_SENSORS = 12;

    /** What the plugin does for this class. */
    interface Link {
        void ask(Map<String, Object> message, AlarmoPanel.Answer answer);
        void follow(String entity);
        void unfollow(String entity);
        /** Something the card shows is different. */
        void changed();
        /** Whether the integration is there may have changed: {@link #here}. */
        void answered();
        /** Try again in a while. */
        void later();
    }

    private final Link link;
    private boolean placed;
    /** What the integration last said, or null before it has. */
    private Map<?, ?> house;
    private String problem;
    private final Map<String, String> states = new LinkedHashMap<String, String>();
    private boolean loading;
    private boolean again;
    private long loadedAt;

    /** The mode asked for here, until its outcome is known. */
    private String asked;
    private Object askedBefore;
    private long askedUntil;
    private boolean answered;
    private boolean refused;
    private int round;
    /** The mode this kiosk set last: the alarm can still refuse to arm at the end of the exit delay. */
    private String ours;
    /** The sensors of the alarm's last refusal since the mode was asked for. */
    private List<Object> open = Collections.emptyList();

    private String[] message;
    private boolean bad;
    private List<Object> sensors = Collections.emptyList();
    private long messageUntil;

    House(Link link) { this.link = link; }

    boolean placed() { return placed; }
    boolean here() { return placed && house != null && problem == null; }
    int follows() { return states.size(); }
    boolean follows(String entity) { return states.containsKey(entity); }

    /** Whether a dashboard of this kiosk has the card. Reads the modes again each time it is told so. */
    void place(boolean now) {
        placed = now;
        if (now) {
            load();
            return;
        }
        for (String id : states.keySet()) link.unfollow(id);
        states.clear();
        house = null;
        problem = null;
        asked = null;
        ours = null;
        message = null;
    }

    void entity(String id, Map<String, Object> payload) {
        Object state = payload.get("state");
        states.put(id, "available".equals(payload.get("status")) && state instanceof String ? (String) state : "");
        load();
        link.changed();
    }

    /** One question at a time. A change while it is out is asked about after it. */
    void load() {
        if (!placed) return;
        if (loading) {
            again = true;
            return;
        }
        loading = true;
        Map<String, Object> message = new HashMap<String, Object>();
        message.put("type", "house_modes/ext/card/get");
        link.ask(message, new AlarmoPanel.Answer() {
            @Override public void ok(Object data) {
                Object said = data instanceof Map ? ((Map<?, ?>) data).get("house") : null;
                loaded(said instanceof Map ? (Map<?, ?>) said : null, said instanceof Map ? null : "unknown_command");
            }
            @Override public void failed(String code) { loaded(null, code); }
        });
    }

    private void loaded(Map<?, ?> said, String error) {
        loading = false;
        boolean more = again;
        again = false;
        if (!placed) return;
        loadedAt = System.currentTimeMillis();
        if (said != null) {
            house = said;
            problem = null;
            follow();
        } else {
            if (Backend.missing(error)) problem = "no_house";
            link.later();
        }
        link.answered();
        if (asked != null && !more) settle();
        if (more) load();
        link.changed();
    }

    /** The integration's own entity, and in Shadow the helper that holds the user's own House Mode. */
    private void follow() {
        Set<String> wanted = new LinkedHashSet<String>();
        wanted.add("select.house_mode");
        for (String key : new String[] {"select_entity", "display_entity"}) {
            Object id = house.get(key);
            if (id instanceof String && ((String) id).matches("(select|input_select|input_text)\\.[a-z0-9_]+")) wanted.add((String) id);
        }
        for (String id : new ArrayList<String>(states.keySet())) {
            if (wanted.contains(id)) continue;
            states.remove(id);
            link.unfollow(id);
        }
        for (String id : wanted) {
            if (states.containsKey(id)) continue;
            states.put(id, "");
            link.follow(id);
        }
    }

    // ── Setting a mode ─────────────────────────────────────────────

    /** [id] comes from a link on the dashboard. */
    void choose(String id, long now) {
        Map<?, ?> mode = here() ? mode(id) : null;
        if (mode == null || id.equals(asked)) return;
        String entity = String.valueOf(house.get("select_entity"));
        if (!entity.matches("(select|input_select)\\.[a-z0-9_]+")) return;
        asked = id;
        askedBefore = result().get("at");
        askedUntil = now + ASKED_MS;
        answered = false;
        refused = false;
        ours = null;
        open = Collections.emptyList();
        message = null;
        final int mine = ++round;
        Map<String, Object> data = new HashMap<String, Object>();
        data.put("entity_id", entity);
        data.put("option", mode.get("name"));
        Map<String, Object> call = new HashMap<String, Object>();
        call.put("type", "call_service");
        call.put("domain", entity.substring(0, entity.indexOf('.')));
        call.put("service", "select_option");
        call.put("service_data", data);
        link.ask(call, new AlarmoPanel.Answer() {
            @Override public void ok(Object data) { done(false); }
            @Override public void failed(String code) {
                // Still waiting for the alarm: the entity tells how it ends.
                if (!code.startsWith("timeout")) done(true);
            }
            private void done(boolean error) {
                if (mine != round || asked == null) return;
                answered = true;
                refused = error;
                load();
            }
        });
        link.changed();
    }

    /** Looks for the outcome of what was asked in what the integration last said. */
    private void settle() {
        Map<?, ?> result = result();
        Map<?, ?> mode = mode(asked);
        String name = mode == null ? asked : String.valueOf(mode.get("name"));
        boolean fresh = result.get("at") != null && !result.get("at").equals(askedBefore) && name.equals(result.get("requested"));
        // With a helper of the user's own, Shadow only looks on: its opinion is no answer to the touch.
        if (fresh && "shadow".equals(result.get("result")) && !"select.house_mode".equals(house.get("select_entity"))) fresh = false;
        if (!fresh && !answered) return;
        String id = asked;
        asked = null;
        if (fresh) outcome(id, name, result);
        else if (refused) say(true, null, "house_failed", name);
    }

    private void outcome(String id, String name, Map<?, ?> result) {
        String what = String.valueOf(result.get("result"));
        String reason = result.get("reason") instanceof String ? (String) result.get("reason") : null;
        if (what.equals("changed")) ours = id;
        else if (what.equals("blocked") || what.equals("error") || what.equals("skipped")) {
            if (reason == null) say(true, null, "house_failed", name);
            else say(true, null, "house_blocked", name, reason);
        } else if (what.equals("not_ready")) say(true, Panel.ids(result.get("open")), "house_not_ready", name);
        else if (what.equals("failed")) say(true, open, "house_not_armed", name);
        else if (what.equals("delayed")) say(false, null, "house_delayed", name, minutes(result));
        else if (what.equals("shadow")) {
            Object would = result.get("would");
            if ("changed".equals(would)) say(false, null, "shadow_changed", name);
            else if ("delayed".equals(would)) say(false, null, "shadow_delayed", name, minutes(result));
            else say(false, null, "shadow_refused", name);
        }
    }

    private static String minutes(Map<?, ?> result) {
        Object minutes = result.get("minutes");
        return minutes instanceof Number ? String.valueOf(((Number) minutes).longValue()) : "?";
    }

    /** The alarm refused to arm because of [ids]: at once, or at the end of the exit delay. */
    void refused(List<Object> ids) {
        if (!here()) return;
        if (asked != null) {
            open = ids;
        } else if (ours != null && ours.equals(current())) {
            String name = String.valueOf(mode(ours).get("name"));
            ours = null;
            say(true, ids, "house_not_armed", name);
        }
    }

    private void say(boolean bad, List<Object> ids, String... words) {
        this.bad = bad;
        message = words;
        sensors = ids == null ? Collections.<Object>emptyList() : ids.size() > MAX_SENSORS ? ids.subList(0, MAX_SENSORS) : ids;
        messageUntil = System.currentTimeMillis() + (sensors.isEmpty() ? MESSAGE_MS : SENSORS_MS);
    }

    /** Whether something the card shows ended. */
    boolean tick(long now) {
        if (!placed) return false;
        boolean changed = false;
        if (message != null && now >= messageUntil) {
            message = null;
            changed = true;
        }
        if (asked != null && now >= askedUntil) {
            asked = null;
            changed = true;
        }
        if (here() && now - loadedAt >= REFRESH_MS) load();
        return changed;
    }

    // ── What the card shows ────────────────────────────────────────

    private Map<?, ?> result() {
        Object result = house == null ? null : house.get("last_result");
        return result instanceof Map ? (Map<?, ?>) result : Collections.emptyMap();
    }

    private List<Map<?, ?>> modes() {
        List<Map<?, ?>> modes = new ArrayList<Map<?, ?>>();
        Object all = house == null ? null : house.get("modes");
        if (all instanceof Collection) {
            for (Object mode : (Collection<?>) all) {
                if (mode instanceof Map && ((Map<?, ?>) mode).get("name") instanceof String && modes.size() < MAX_MODES) modes.add((Map<?, ?>) mode);
            }
        }
        return modes;
    }

    private Map<?, ?> mode(String id) {
        for (Map<?, ?> mode : modes()) if (String.valueOf(mode.get("id")).equals(id)) return mode;
        return null;
    }

    private String named(String name) {
        for (Map<?, ?> mode : modes()) {
            if (((String) mode.get("name")).toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) return String.valueOf(mode.get("id"));
        }
        return null;
    }

    private String current() {
        Object own = house.get("display_entity");
        if (own instanceof String) return named(String.valueOf(states.get(own)));
        Object id = house.get("current");
        return id instanceof String ? (String) id : null;
    }

    private static Map<?, ?> targets(Map<?, ?> mode) {
        Object targets = mode == null ? null : mode.get("targets");
        return targets instanceof Map ? (Map<?, ?>) targets : Collections.emptyMap();
    }

    /** Whether [mode] disarms something the mode of the moment does not already keep disarmed. */
    private static boolean disarms(Map<?, ?> mode, Map<?, ?> from) {
        for (Map.Entry<?, ?> target : targets(mode).entrySet()) {
            if ("disarmed".equals(target.getValue()) && !"disarmed".equals(targets(from).get(target.getKey()))) return true;
        }
        return false;
    }

    Map<String, Object> data(Texts texts) {
        Map<String, Object> data = new HashMap<String, Object>();
        boolean off = house != null && (!Boolean.TRUE.equals(house.get("enabled")) || modes().isEmpty());
        data.put("problem", problem != null ? texts.get(problem) : house == null ? "…" : off ? texts.get("house_off") : "");
        List<Object> buttons = new ArrayList<Object>();
        data.put("modes", buttons);
        if (problem != null || house == null || off) return data;

        String id = current();
        Map<?, ?> now = id == null ? null : mode(id);
        String to = house.get("changing_to") instanceof String ? (String) house.get("changing_to") : null;
        String busy = to != null ? named(to) : asked;
        for (Map<?, ?> mode : modes()) {
            String key = String.valueOf(mode.get("id"));
            boolean disarms = disarms(mode, now);
            Map<String, Object> button = new HashMap<String, Object>();
            button.put("id", key);
            button.put("name", mode.get("name"));
            button.put("icon", icon(mode));
            button.put("color", mode.get("color"));
            button.put("on", key.equals(id));
            button.put("busy", key.equals(busy));
            button.put("disarms", disarms);
            button.put("ask", texts.fill(disarms ? "house_ask_disarm" : "house_ask", (String) mode.get("name")));
            buttons.add(button);
        }
        data.put("mode", id);
        data.put("name", now == null ? texts.get("house_unknown") : now.get("name"));
        data.put("icon", now == null ? "mdi:home-switch" : icon(now));
        // The time is that of the integration's own mode, not of the user's helper in Shadow.
        data.put("since", now == null || house.get("display_entity") instanceof String ? null : house.get("changed_at"));
        Map<?, ?> next = busy == null ? null : mode(busy);
        data.put("changing", next == null || busy.equals(id) ? "" : texts.fill("house_changing", (String) next.get("name")));
        String[] words = message;
        data.put("message", words == null ? "" : texts.fill(words[0], java.util.Arrays.copyOfRange(words, 1, words.length)));
        data.put("bad", bad);
        data.put("sensors", words == null ? Collections.emptyList() : sensors);
        return data;
    }

    private static String icon(Map<?, ?> mode) {
        Object icon = mode.get("icon");
        return icon instanceof String && ((String) icon).startsWith("mdi:") ? (String) icon : "mdi:home";
    }
}
