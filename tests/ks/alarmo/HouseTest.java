// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import static ks.alarmo.AlarmoPanelTest.check;
import static ks.alarmo.AlarmoPanelTest.map;

import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/** Plays House Modes &amp; Alarm Center for the House Modes card. Writes its scenes to build/house.json for the preview. */
public final class HouseTest {
    static final class Host implements PluginHost {
        Map<String, Object> data = map(), house = house();
        final List<Map<String, Object>> calls = new ArrayList<Map<String, Object>>();
        final java.util.Set<String> followed = new java.util.TreeSet<String>();
        String missing, heard = "", refuse;
        int asked;
        boolean card = true;
        CommandCallback held;
        boolean hold;

        @Override public void executeCommand(String c, Map<String, Object> a, CommandCallback done) {
            done.onResult(true, map("cards", map("alarmo", new ArrayList<Object>(), "house-modes", card ? Arrays.asList(map("columns", 3)) : new ArrayList<Object>())), null);
        }
        @Override public void subscribe(String event) { followed.add(event); }
        @Override public void unsubscribe(String event) { check(followed.remove(event), "unsubscribe " + event); }
        @Override public void haSubscribe(String key, Map<String, Object> m, CommandCallback done) { heard = key; done.onResult(true, null, null); }
        @Override public void haUnsubscribe(String key) { heard = ""; }
        @Override public void haCall(Map<String, Object> m, CommandCallback done) {
            Object type = m.get("type");
            if (type.equals("get_config")) { done.onResult(true, map("language", "en"), null); return; }
            if (type.equals("call_service")) {
                calls.add(m);
                if (hold) held = done;
                else if (refuse != null) done.onResult(false, map("code", refuse), refuse);
                else done.onResult(true, map(), null);
                return;
            }
            check(type.equals("house_modes/ext/card/get"), "asks " + type);
            asked++;
            if (missing != null) done.onResult(false, map("code", missing), missing);
            else done.onResult(true, map("house", house), null);
        }
        @Override public void publishCardData(String key, Map<String, Object> data) { check(key.equals("alarmo"), "one key"); this.data = data; }
        @Override public void showOverlay(String key, OverlaySpec spec, OverlayFactory factory) {}
        @Override public void hideOverlay(String key) {}
        @Override public void showWindow(String a, String b, String c) {}
        @Override public void hideWindow() {}
        @Override public void log(String m) {}
        @Override public void status(String m, boolean e) { throw new AssertionError(m); }

        Map<?, ?> card() throws Exception { Thread.sleep(150); return (Map<?, ?>) data.get("house"); }
        void result(String result, Object... more) {
            Map<String, Object> all = map("result", result, "requested", "Away", "at", "t" + System.nanoTime());
            all.putAll(map(more));
            house.put("last_result", all);
        }
    }

    static AlarmoPanel plugin;

    static Map<String, Object> mode(String id, String name, String icon, String color, String target) {
        return map("id", id, "name", name, "icon", icon, "color", color, "targets", map("1", target));
    }
    static Map<String, Object> house() {
        return map("enabled", true, "shadow", false, "select_entity", "select.house_mode", "display_entity", null, "current", "stay",
            "changed_at", "2026-12-23T16:00:00+00:00", "last_result", map("result", "blocked", "requested", "Away", "at", "old", "reason", "old news"), "changing_to", null,
            "modes", Arrays.asList(mode("home", "Home", "mdi:home", "#ffa500", "disarmed"), mode("stay", "Stay", "mdi:home-lock", "#30a46c", "armed_home"),
                mode("away", "Away", "mdi:lock", "#ff0000", "armed_away"), mode("sleep", "Sleep", "mdi:weather-night", "#5d5df4", "armed_night"),
                mode("guest", "Guest", "mdi:account-group", "#990099", "disarmed")));
    }
    static Host boot() {
        Host host = new Host();
        plugin = new AlarmoPanel();
        plugin.start(host, map("language", "auto"));
        return host;
    }
    static void tap(String id) { plugin.execute("house", map("args", Arrays.asList(id))); }
    static void moved() { plugin.onEvent("ks.ha.entity.select.house_mode", map("status", "available", "state", "x", "attributes", map())); }
    static Map<?, ?> button(Map<?, ?> card, String id) {
        for (Object mode : (List<?>) card.get("modes")) if (((Map<?, ?>) mode).get("id").equals(id)) return (Map<?, ?>) mode;
        return null;
    }

    public static void main(String[] args) {
        try { run(args); System.exit(0); }
        catch (Throwable failed) { failed.printStackTrace(); System.exit(1); }
    }

    private static void run(String[] args) throws Exception {
        Map<String, Object> scenes = map();
        Host host = boot();
        Map<?, ?> card = host.card();
        check(card.get("problem").equals("") && card.get("mode").equals("stay") && ((List<?>) card.get("modes")).size() == 5, "the modes");
        check(host.heard.equals("house_modes") && host.followed.contains("ha.entity.select.house_mode"), "it follows the integration");
        check(card.get("message").equals(""), "an old refusal is not told");
        check(button(card, "home").get("disarms").equals(true) && button(card, "away").get("disarms").equals(false), "which modes disarm");
        check(button(card, "home").get("ask").equals("Home disarms the alarm. Continue?"), "and the question");
        scenes.put("normal", host.data);

        // Only modes the integration has, through its own entity.
        tap("nope");
        check(host.calls.isEmpty(), "an unknown mode");
        host.hold = true;
        tap("away");
        tap("away");
        check(host.calls.size() == 1, "touched twice");
        Map<?, ?> call = host.calls.get(0);
        check(call.get("domain").equals("select") && call.get("service").equals("select_option")
            && call.get("service_data").equals(map("entity_id", "select.house_mode", "option", "Away")), "the call");
        host.house.put("changing_to", "Away");
        moved();
        card = host.card();
        check(card.get("changing").equals("Changing to Away\u2026") && button(card, "away").get("busy").equals(true), "under way");
        scenes.put("changing", host.data);

        // The alarm refuses, then the integration says so, then the service returns.
        plugin.onEvent("ks.ha.subscription.house_modes", map("type", "event", "event", map("data", map("event", "failed_to_arm", "area_id", "1", "open_sensors", map("binary_sensor.porte_entree", "on", "binary_sensor.fenetre_cuisine", "on")))));
        host.house.put("changing_to", null);
        host.result("failed", "failed", Arrays.asList("alarm_control_panel.alarm"));
        host.held.onResult(true, map(), null);
        card = host.card();
        check(card.get("message").equals("Away: the alarm did not arm") && ((List<?>) card.get("sensors")).size() == 2 && card.get("bad").equals(true), "refused, by which sensors");
        check(button(card, "away").get("busy").equals(false), "no longer under way");
        scenes.put("failed", host.data);
        plugin.tick(System.currentTimeMillis() + House.MESSAGE_MS + 1);
        check(!host.card().get("message").equals(""), "sensors stay longer");
        plugin.tick(System.currentTimeMillis() + House.SENSORS_MS + 1);
        check(host.card().get("message").equals(""), "then leave");

        // Someone else's refusal is not told here.
        host.result("blocked", "reason", "x");
        moved();
        check(host.card().get("message").equals(""), "not asked here");

        host.hold = false;
        host.result("same");
        host.refuse = "home_assistant_error";
        Object before = ((Map<?, ?>) host.house.get("last_result")).get("at");
        tap("away");
        check(((Map<?, ?>) host.house.get("last_result")).get("at").equals(before) && host.card().get("message").equals("Away could not be set"), "an error without a reason");
        // Home Assistant answers after Kiosk Satellite stopped waiting.
        host.refuse = "timeout";
        tap("away");
        check(host.card().get("message").equals("") && button(host.card(), "away").get("busy").equals(true), "still waiting");
        host.result("blocked", "reason", "Away cannot be selected by 100%s manual");
        moved();
        check(host.card().get("message").equals("Away not set: Away cannot be selected by 100%s manual"), "the reason comes later");
        scenes.put("blocked", host.data);
        host.refuse = null;

        // Set, then refused at the end of the exit delay.
        host.hold = true;
        tap("away");
        host.result("changed");
        host.house.put("current", "away");
        host.held.onResult(true, map(), null);
        check(host.card().get("message").equals("") && host.card().get("mode").equals("away"), "set");
        plugin.onEvent("ks.ha.subscription.house_modes", map("type", "event", "event", map("data", map("event", "failed_to_arm", "area_id", "1", "open_sensors", map("binary_sensor.porte_entree", "on")))));
        check(host.card().get("message").equals("Away: the alarm did not arm"), "refused after the delay");

        // Shadow, with a helper of the user's own.
        host.hold = false;
        host.house.put("shadow", true);
        host.house.put("select_entity", "input_select.mode");
        host.house.put("display_entity", "input_select.mode");
        moved();
        check(host.followed.contains("ha.entity.input_select.mode"), "follows the helper");
        plugin.onEvent("ks.ha.entity.input_select.mode", map("status", "available", "state", "guest", "attributes", map()));
        check(host.card().get("mode").equals("guest") && host.card().get("since") == null, "shows the helper's mode");
        host.result("shadow", "would", "changed");
        tap("away");
        call = host.calls.get(host.calls.size() - 1);
        check(call.get("domain").equals("input_select") && host.card().get("message").equals(""), "and sets it");

        host.house.put("enabled", false);
        moved();
        check(host.card().get("problem").toString().startsWith("House Modes are off"), "off");
        host.missing = "unknown_command";
        moved();
        check(host.card().get("problem").toString().contains("not available") && host.heard.equals(""), "not there");
        int asked = host.asked;
        host.missing = null;
        host.house = house();
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.RECONNECT_MS + 1);
        check(host.asked > asked && host.card().get("problem").equals("") && host.heard.equals("house_modes"), "back");
        asked = host.asked;
        plugin.tick(System.currentTimeMillis() + House.REFRESH_MS + 1);
        check(host.asked == asked + 1, "read again now and then");

        host.card = false;
        plugin.onEvent("ks.cards.settings", map());
        Thread.sleep(150);
        check(!host.data.containsKey("house") && host.heard.equals("") && host.followed.toString().equals("[cards.settings]"), "nothing left without the card");
        plugin.stop();
        if (args.length > 0) try (FileWriter out = new FileWriter(args[0])) { out.write(Json.write(scenes)); }
        System.out.println("HouseTest: ok");
    }
}
