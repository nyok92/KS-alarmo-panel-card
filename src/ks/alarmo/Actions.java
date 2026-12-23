// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Alarmo's actions as rows of the plugin's settings, and the changes between two states of those rows as the requests
 * Alarmo takes. A request names only the fields that changed. An action that uses something the rows cannot hold is
 * "advanced": its name, its switch and its removal are the only things that can change here.
 */
final class Actions {
    static final int MAX_ROWS = 32;
    private static final int MAX_TEXT = 512;
    private static final int MAX_STEPS = 16;
    private static final String NOTIFICATION = "Notification", ACTION = "Action";

    /** What the setting says and what Alarmo stores. */
    private static final String[][] EVENTS = {
        {"Alarm is armed", "armed"}, {"Alarm is disarmed", "disarmed"}, {"Alarm is triggered", "triggered"},
        {"Alarm is no longer triggered", "untriggered"}, {"Arming failed", "arm_failure"},
        {"Exit delay starts", "arming"}, {"Entry delay starts", "pending"},
    };
    private static final String[] MODES = {"armed_away", "armed_home", "armed_night", "armed_vacation", "armed_custom_bypass"};

    /** A row that cannot be saved as it is. The message is for the person. */
    static final class Refused extends Exception {
        Refused(String message) { super(message); }
    }

    static final class Plan {
        final List<Map<String, Object>> updates = new ArrayList<Map<String, Object>>();
        final List<Map<String, Object>> creations = new ArrayList<Map<String, Object>>();
        final List<Map<String, Object>> removals = new ArrayList<Map<String, Object>>();
        final List<String> removed = new ArrayList<String>();
        /** The existing actions this touches. */
        final Set<String> touched = new HashSet<String>();
        int size() { return updates.size() + creations.size() + removals.size(); }
    }

    private Actions() {}

    // ── From Alarmo ────────────────────────────────────────────────

    /** The first {@link #MAX_ROWS} actions. */
    static List<Object> rows(Map<?, ?> automations) {
        List<Object> rows = new ArrayList<Object>();
        for (Map.Entry<?, ?> entry : automations.entrySet()) {
            if (rows.size() < MAX_ROWS && entry.getValue() instanceof Map) rows.add(row(String.valueOf(entry.getKey()), (Map<?, ?>) entry.getValue()));
        }
        return rows;
    }

    static Map<String, Object> row(String id, Map<?, ?> automation) {
        Map<String, Object> row = blank();
        row.put("id", id);
        String name = text(automation.get("name"));
        row.put("name", name.length() > MAX_TEXT ? name.substring(0, MAX_TEXT) : name);
        row.put("enabled", !Boolean.FALSE.equals(automation.get("enabled")));
        boolean notification = "notification".equals(automation.get("type"));
        row.put("kind", notification ? NOTIFICATION : ACTION);
        boolean simple = (notification || "action".equals(automation.get("type"))) && name.length() <= MAX_TEXT;
        simple &= trigger(automation.get("triggers"), row);
        simple &= notification ? message(automation.get("actions"), row) : steps(automation.get("actions"), row);
        if (!simple) {
            // Nothing half read is left to be taken for the whole.
            Map<String, Object> empty = blank();
            for (String key : new String[] {"id", "name", "enabled", "kind"}) empty.put(key, row.get(key));
            empty.put("advanced", true);
            return empty;
        }
        return row;
    }

    private static Map<String, Object> blank() {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("name", "");
        row.put("enabled", true);
        row.put("advanced", false);
        row.put("kind", NOTIFICATION);
        row.put("id", "");
        row.put("event", EVENTS[0][0]);
        row.put("area", "");
        for (String mode : MODES) row.put(mode, false);
        row.put("target", "");
        row.put("title", "");
        row.put("message", "");
        row.put("steps", new ArrayList<Object>());
        return row;
    }

    private static boolean trigger(Object triggers, Map<String, Object> row) {
        Object only = only(triggers);
        if (!(only instanceof Map)) return false;
        Map<?, ?> trigger = (Map<?, ?>) only;
        String event = null;
        for (String[] pair : EVENTS) if (pair[1].equals(trigger.get("event"))) event = pair[0];
        if (event == null) return false;
        row.put("event", event);
        row.put("area", area(trigger.get("area")));
        Object modes = trigger.get("modes");
        if (modes instanceof List) {
            for (Object mode : (List<?>) modes) {
                if (!Arrays.asList(MODES).contains(mode)) return false;
                row.put((String) mode, true);
            }
        }
        return true;
    }

    private static boolean message(Object actions, Map<String, Object> row) {
        Object only = only(actions);
        if (!(only instanceof Map)) return false;
        Map<?, ?> action = (Map<?, ?>) only;
        Map<?, ?> data = action.get("data") instanceof Map ? (Map<?, ?>) action.get("data") : Collections.emptyMap();
        Object service = action.get("service"), entity = action.get("entity_id");
        Object title = data.get("title"), message = data.get("message");
        if (!(service instanceof String) || entity != null && !(entity instanceof String)) return false;
        if (title != null && !fits(title) || !fits(message)) return false;
        row.put("target", target((String) service, (String) entity));
        row.put("title", text(title));
        row.put("message", message);
        return true;
    }

    private static boolean steps(Object actions, Map<String, Object> row) {
        if (!(actions instanceof List) || ((List<?>) actions).isEmpty() || ((List<?>) actions).size() > MAX_STEPS) return false;
        List<Object> steps = new ArrayList<Object>();
        for (Object item : (List<?>) actions) {
            if (!(item instanceof Map)) return false;
            Map<?, ?> action = (Map<?, ?>) item;
            Object service = action.get("service"), entity = action.get("entity_id"), data = action.get("data");
            if (!(service instanceof String) || entity != null && !isEntity(entity) || data != null && !(data instanceof Map)) return false;
            String extra = data == null || ((Map<?, ?>) data).isEmpty() ? "" : Json.write(data);
            if (extra.length() > MAX_TEXT) return false;
            Map<String, Object> step = new LinkedHashMap<String, Object>();
            step.put("service", service);
            step.put("entity", text(entity));
            step.put("data", extra);
            steps.add(step);
        }
        row.put("steps", steps);
        return true;
    }

    // ── To Alarmo ──────────────────────────────────────────────────

    /** What turns [automations], as Alarmo had them when they were loaded, into [rows]. */
    static Plan plan(Map<?, ?> automations, List<?> rows, Set<String> areas) throws Refused {
        Plan plan = new Plan();
        Set<String> kept = new HashSet<String>();
        // Beyond what the list could show, an action is neither kept nor removed here.
        Set<String> shown = new HashSet<String>();
        for (Object row : rows(automations)) shown.add((String) ((Map<?, ?>) row).get("id"));

        for (Object item : rows) {
            Map<?, ?> row = (Map<?, ?>) item;
            String id = text(row.get("id")), name = text(row.get("name")).trim();
            if (name.isEmpty()) throw new Refused("An action has no name.");
            if (id.isEmpty()) {
                Map<String, Object> created = new LinkedHashMap<String, Object>();
                created.put("name", name);
                created.put("type", type(row));
                created.put("enabled", !Boolean.FALSE.equals(row.get("enabled")));
                created.put("triggers", triggers(row, name, areas));
                created.put("actions", actions(row, name, null));
                plan.creations.add(created);
                continue;
            }
            Object automation = automations.get(id);
            if (!(automation instanceof Map) || !kept.add(id)) throw new Refused("\u201c" + name + "\u201d is no longer the action Home Assistant has. Load the actions again.");
            Map<String, Object> before = row(id, (Map<?, ?>) automation);
            Map<String, Object> change = new LinkedHashMap<String, Object>();
            if (!name.equals(before.get("name"))) change.put("name", name);
            if (!before.get("enabled").equals(row.get("enabled"))) change.put("enabled", row.get("enabled"));
            if (!Boolean.TRUE.equals(before.get("advanced"))) {
                boolean other = !before.get("kind").equals(row.get("kind"));
                if (other) change.put("type", type(row));
                if (differs(before, row, "event", "area") || differs(before, row, MODES)) change.put("triggers", triggers(row, name, areas));
                boolean notification = NOTIFICATION.equals(row.get("kind"));
                if (other || notification && differs(before, row, "target", "title", "message") || !notification && differs(before, row, "steps")) {
                    change.put("actions", actions(row, name, other ? null : (Map<?, ?>) automation));
                }
            }
            if (change.isEmpty()) continue;
            change.put("automation_id", id);
            plan.updates.add(change);
            plan.touched.add(id);
        }
        for (Object key : automations.keySet()) {
            String id = String.valueOf(key);
            if (kept.contains(id) || !shown.contains(id)) continue;
            Map<String, Object> removal = new LinkedHashMap<String, Object>();
            removal.put("automation_id", id);
            removal.put("remove", true);
            plan.removals.add(removal);
            plan.removed.add(text(((Map<?, ?>) automations.get(key)).get("name")));
            plan.touched.add(id);
        }
        if (automations.size() + plan.creations.size() - plan.removals.size() > MAX_ROWS && !plan.creations.isEmpty()) {
            throw new Refused("This page holds " + MAX_ROWS + " actions. Add more in Home Assistant.");
        }
        return plan;
    }

    private static String type(Map<?, ?> row) { return NOTIFICATION.equals(row.get("kind")) ? "notification" : "action"; }

    private static List<Object> triggers(Map<?, ?> row, String name, Set<String> areas) throws Refused {
        Map<String, Object> trigger = new LinkedHashMap<String, Object>();
        for (String[] pair : EVENTS) if (pair[0].equals(row.get("event"))) trigger.put("event", pair[1]);
        if (trigger.isEmpty()) throw new Refused("Choose when \u201c" + name + "\u201d runs.");
        String area = text(row.get("area"));
        // Alarmo takes 0 for the master alarm, and for the only area where there is no master.
        if (area.isEmpty()) area = "0";
        if (!areas.isEmpty() && !areas.contains(area)) throw new Refused("Choose an area for \u201c" + name + "\u201d.");
        trigger.put("area", area.equals("0") ? (Object) 0 : area);
        List<Object> modes = new ArrayList<Object>();
        for (String mode : MODES) if (Boolean.TRUE.equals(row.get(mode))) modes.add(mode);
        trigger.put("modes", modes);
        return Collections.<Object>singletonList(trigger);
    }

    /** [automation] is the action being changed, whose other data stays, or null for a new one. */
    private static List<Object> actions(Map<?, ?> row, String name, Map<?, ?> automation) throws Refused {
        List<Object> actions = new ArrayList<Object>();
        if (NOTIFICATION.equals(row.get("kind"))) {
            String target = text(row.get("target")), title = text(row.get("title")), message = text(row.get("message"));
            if (target.isEmpty()) throw new Refused("Choose who \u201c" + name + "\u201d notifies.");
            if (message.trim().isEmpty()) throw new Refused("\u201c" + name + "\u201d has no message.");
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            if (automation != null) {
                Object old = ((Map<?, ?>) only(automation.get("actions"))).get("data");
                if (old instanceof Map) for (Map.Entry<?, ?> entry : ((Map<?, ?>) old).entrySet()) data.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            if (title.isEmpty()) data.remove("title"); else data.put("title", title);
            data.put("message", message);
            int at = target.indexOf('@');
            actions.add(action(at < 0 ? target : target.substring(0, at), at < 0 ? "" : target.substring(at + 1), data));
            return actions;
        }
        List<?> steps = row.get("steps") instanceof List ? (List<?>) row.get("steps") : Collections.emptyList();
        if (steps.isEmpty()) throw new Refused("\u201c" + name + "\u201d does nothing yet. Add a step.");
        for (Object item : steps) {
            Map<?, ?> step = (Map<?, ?>) item;
            String service = text(step.get("service")).trim(), extra = text(step.get("data")).trim();
            if (!service.matches("[a-z0-9_]+\\.[a-z0-9_]+")) throw new Refused("Choose an action for each step of \u201c" + name + "\u201d.");
            Object data = Collections.emptyMap();
            if (!extra.isEmpty()) {
                try { data = Json.parse(extra); }
                catch (IllegalArgumentException wrong) { throw new Refused("The data of a step of \u201c" + name + "\u201d: " + wrong.getMessage() + "."); }
                if (!(data instanceof Map)) throw new Refused("The data of a step of \u201c" + name + "\u201d must look like {\"key\": \"value\"}.");
            }
            actions.add(action(service, text(step.get("entity")), data));
        }
        return actions;
    }

    /** Alarmo refuses an entity_id that is null, so an action without one leaves it out. */
    private static Map<String, Object> action(String service, String entity, Object data) {
        Map<String, Object> action = new LinkedHashMap<String, Object>();
        action.put("service", service);
        if (!entity.isEmpty()) action.put("entity_id", entity);
        action.put("data", data);
        return action;
    }

    // ── Helpers ────────────────────────────────────────────────────

    /** How the Notify setting names a service, and the entity it sends to if it takes one. */
    static String target(String service, String entity) { return entity == null || entity.isEmpty() ? service : service + "@" + entity; }

    static String area(Object value) {
        if (value == null || value instanceof Number && ((Number) value).intValue() == 0 || value.equals("")) return "0";
        return value instanceof Number ? String.valueOf(((Number) value).longValue()) : String.valueOf(value);
    }

    private static boolean differs(Map<?, ?> a, Map<?, ?> b, String... keys) {
        for (String key : keys) {
            Object x = a.get(key), y = b.get(key);
            if (key.equals("area")) { x = area(x); y = area(y); }
            if (x == null ? y != null : !x.equals(y)) return true;
        }
        return false;
    }

    private static Object only(Object list) { return list instanceof List && ((List<?>) list).size() == 1 ? ((List<?>) list).get(0) : null; }
    private static boolean fits(Object value) { return value instanceof String && ((String) value).length() <= MAX_TEXT; }
    private static boolean isEntity(Object value) { return value instanceof String && ((String) value).matches("[a-z0-9_]+\\.[a-z0-9_]+"); }
    private static String text(Object value) { return value instanceof String ? (String) value : ""; }
}
