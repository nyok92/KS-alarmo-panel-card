// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import me.jxl.kiosk.plugins.PluginHost;

/** Alarmo's actions in the settings, against a stand-in for Alarmo that keeps its rules. */
public final class ActionsTest {
    /** Alarmo's store and its request rules, from websockets.py and store.py. */
    static final class Alarmo extends HaHttp {
        final Map<String, Object> automations = new LinkedHashMap<String, Object>();
        final List<Map<?, ?>> requests = new ArrayList<Map<?, ?>>();
        int second = 1766490000, failAt = -1;

        Alarmo() throws IOException { super("http://ha:8123", "token"); }

        @Override String send(String method, String path, String body) throws IOException {
            if (path.equals("/api/")) return "{\"message\": \"API running.\"}";
            if (path.equals("/api/services")) return "[{\"domain\":\"notify\",\"services\":{\"mobile_app_nyok\":{},\"send_message\":{}}},{\"domain\":\"light\",\"services\":{\"turn_on\":{\"name\":\"\\u00c9clairage\"},\"turn_off\":{}}}]";
            if (path.equals("/api/states")) return "[{\"entity_id\":\"notify.salon\",\"state\":\"unknown\",\"attributes\":{\"friendly_name\":\"Salon\"}},{\"entity_id\":\"sun.sun\",\"state\":\"x\",\"attributes\":{}}]";
            // The user of the token is not an administrator: Home Assistant answers the rest with 401.
            if (!path.equals("/api/" + domain + "/automations")) throw new AssertionError("needs an administrator: " + path);
            check(path.equals("/api/" + domain + "/automations") && method.equals("POST"), path);
            if (requests.size() == failAt) throw new IOException("Home Assistant could not be reached.");
            Map<String, Object> data = new LinkedHashMap<String, Object>((Map<String, Object>) Json.parse(body));
            requests.add(new LinkedHashMap<String, Object>(data));
            if (data.get("triggers") != null) for (Object t : (List<?>) data.get("triggers")) {
                Map<?, ?> trigger = (Map<?, ?>) t;
                check(trigger.get("event") instanceof String && trigger.containsKey("area") && trigger.get("area") != null && trigger.get("modes") instanceof List, "trigger " + trigger);
            }
            if (data.get("actions") != null) for (Object a : (List<?>) data.get("actions")) {
                Map<?, ?> action = (Map<?, ?>) a;
                check(action.get("service") instanceof String && action.get("data") instanceof Map, "action " + action);
                check(!action.containsKey("entity_id") || action.get("entity_id") instanceof String, "a null entity_id is refused");
            }
            Object id = data.remove("automation_id");
            if (Boolean.TRUE.equals(data.get("remove"))) { automations.remove(id); return "{}"; }
            if (id == null) {
                String made = String.valueOf(second);
                check(!automations.containsKey(made), "two actions made in one second");
                data.put("automation_id", made);
                automations.put(made, stored(data));
            } else {
                Map<String, Object> next = new LinkedHashMap<String, Object>((Map<String, Object>) automations.get(id));
                next.putAll(data);
                automations.put((String) id, stored(next));
            }
            return "{\"success\": true}";
        }

        /** Alarmo gives an action without an entity a null one back. */
        private static Map<String, Object> stored(Map<String, Object> data) {
            List<Object> actions = new ArrayList<Object>();
            for (Object a : (List<?>) data.get("actions")) {
                Map<String, Object> action = new LinkedHashMap<String, Object>((Map<String, Object>) a);
                if (!action.containsKey("entity_id")) action.put("entity_id", null);
                actions.add(action);
            }
            data.put("actions", actions);
            return data;
        }
    }

    static final class Host implements PluginHost {
        final Alarmo alarmo;
        final ExecutorService plugin = Executors.newSingleThreadExecutor();
        final Map<String, Object> settings = new HashMap<String, Object>(map("ha_url", "", "ha_token", "secret-token", "actions", new ArrayList<Object>()));
        final Map<String, List<Map<String, Object>>> choices = new HashMap<String, List<Map<String, Object>>>();
        final AtomicReference<String> outcome = new AtomicReference<String>();
        volatile CountDownLatch done = new CountDownLatch(1);
        volatile String question;
        int written;

        Host(Alarmo alarmo) { this.alarmo = alarmo; }

        @Override public void haCall(Map<String, Object> m, final CommandCallback done) {
            final String type = (String) m.get("type");
            final Object answer = type.endsWith("/entities") ? (type.startsWith(domain + "/") ? Arrays.asList(map("entity_id", "alarm_control_panel.x", "area_id", 0)) : new ArrayList<Object>())
                : type.equals(domain + "/automations") ? Json.parse(Json.write(alarmo.automations))
                : type.equals(domain + "/config") ? map("master", map("enabled", true, "name", "Maison"))
                : type.equals(domain + "/areas") ? map("111", map("name", "Garage"), "222", map("name", "\u00c9tage"))
                : map("internal_url", "http://homeassistant.local:8123");
            final boolean absent = type.contains("/") && !type.startsWith(domain + "/") && !type.startsWith(disabled + "/");
            plugin.execute(new Runnable() { @Override public void run() {
                if (absent) done.onResult(false, map("code", "unknown_command", "message", "Unknown command."), "unknown_command: Unknown command.");
                else done.onResult(true, answer, null);
            } });
        }
        @Override public void updateSettings(Map<String, Object> values) { written++; settings.putAll(values); }
        @Override public void setSettingChoices(String key, List<Map<String, Object>> list) { choices.put(key, list); }
        @Override public boolean setupResult(String run, String state, String message) {
            check(!message.contains("secret-token"), "the token stays out of messages");
            if (!state.equals("running")) { outcome.set(state + ": " + message); done.countDown(); }
            return true;
        }
        @Override public boolean confirmSetup(String run, String title, String message, String label) { question = title + " " + message; done.countDown(); return true; }
        @Override public void showWindow(String a, String b, String c) {}
        @Override public void hideWindow() {}
        @Override public void log(String m) { throw new AssertionError("logged " + m); }

        List<Map<String, Object>> rows() { return (List<Map<String, Object>>) settings.get("actions"); }
    }

    /** The integration being played, and one that was disabled without a restart and still answers. */
    static String domain = "alarmo", title = "Alarmo", disabled = "none";
    static Host host;
    static ActionSync sync;
    static int runs;

    static String press(String button) throws Exception { return send("settings.button", map("id", button, "run", "run" + ++runs)); }
    static String send(String event, Map<String, Object> payload) throws Exception {
        host.done = new CountDownLatch(1);
        host.outcome.set(null);
        host.question = null;
        sync.configure(host.settings);
        sync.onEvent(event, payload);
        check(host.done.await(10, TimeUnit.SECONDS), "an answer to " + event + " " + payload);
        return host.question != null ? "asks: " + host.question : host.outcome.get();
    }
    /** What the row editor saves: a copy of the row with some fields changed. */
    static Map<String, Object> edit(int index, Object... changes) {
        List<Map<String, Object>> next = new ArrayList<Map<String, Object>>(host.rows());
        Map<String, Object> row = new LinkedHashMap<String, Object>(index < 0 ? Actions.row("", map("name", "", "type", "notification",
            "triggers", Arrays.asList(map("event", "armed", "area", 0, "modes", new ArrayList<Object>())),
            "actions", Arrays.asList(map("service", "", "data", map("message", "")))))
            : next.get(index));
        if (index < 0) { row.put("target", ""); row.put("area", ""); }
        row.putAll(map(changes));
        if (index < 0) next.add(row); else next.set(index, row);
        host.settings.put("actions", next);
        return row;
    }
    static void remove(int index) {
        List<Map<String, Object>> next = new ArrayList<Map<String, Object>>(host.rows());
        next.remove(index);
        host.settings.put("actions", next);
    }

    public static void main(String[] args) {
        // Threads still running would keep a failed test from ending.
        try {
            run(args);
            domain = "house_modes";
            title = "House Modes & Alarm Center";
            disabled = "alarmo";
            run(args);
            System.exit(0);
        }
        catch (Throwable failed) { failed.printStackTrace(); System.exit(1); }
    }

    private static void run(String[] args) throws Exception {
        json();
        http();

        final Alarmo alarmo = new Alarmo();
        alarmo.automations.put("1", map("automation_id", "1", "type", "notification", "name", "Alerte", "enabled", true,
            "triggers", Arrays.asList(map("event", "triggered", "area", null, "modes", new ArrayList<Object>())),
            "actions", Arrays.asList(map("service", "notify.mobile_app_nyok", "entity_id", null, "data",
                map("title", "Alarme", "message", "D\u00e9clench\u00e9e : {{open_sensors}}", "data", map("push", map("critical", 1, "volume", 0.5)))))));
        alarmo.automations.put("2", map("automation_id", "2", "type", "action", "name", "Lumi\u00e8res", "enabled", true,
            "triggers", Arrays.asList(map("event", "triggered", "area", "111", "modes", Arrays.asList("armed_night"))),
            "actions", Arrays.asList(map("service", "light.turn_on", "entity_id", "light.entree", "data", map("brightness_pct", 100)))));
        Object complex = map("automation_id", "3", "type", "action", "name", "Ancienne", "enabled", true,
            "triggers", Arrays.asList(map("event", "armed", "area", null, "modes", new ArrayList<Object>()), map("entity_id", "sun.sun", "state", "below_horizon")),
            "actions", Arrays.asList(map("service", "siren.turn_on", "entity_id", "siren.x", "data", map())));
        alarmo.automations.put("3", complex);
        String original = Json.write(alarmo.automations);

        host = new Host(alarmo);
        sync = new ActionSync(host) {
            @Override HaHttp http(String address, String token) {
                check(address.equals("http://homeassistant.local:8123") && token.equals("secret-token"), "address from Home Assistant");
                return alarmo;
            }
            @Override void pause() { alarmo.second++; }
        };
        check(press("saveActions").startsWith("error: Load"), "nothing to compare with yet");

        // Loading, and saving what nobody changed.
        check(press("loadActions").equals("success: Loaded 3 actions from " + title + "."), "load: " + host.outcome);
        check(host.rows().get(0).get("target").equals("notify.mobile_app_nyok") && host.rows().get(0).get("area").equals("0"), "a notification");
        check(host.rows().get(1).get("armed_night").equals(true) && host.rows().get(1).get("event").equals("Alarm is triggered"), "an action");
        check(host.rows().get(2).get("advanced").equals(true) && host.rows().get(2).get("steps").equals(new ArrayList<Object>()), "one the page cannot hold");
        check(host.choices.get("actions.area").size() == 3 && host.choices.get("actions.area").get(0).get("label").equals("Maison"), "areas");
        check(host.choices.get("actions.target").size() == 2 && host.choices.get("actions.target").get(1).get("id").equals("notify.send_message@notify.salon"), "targets " + host.choices.get("actions.target"));
        check(host.choices.get("actions.steps.service").size() == 4, "services");
        check(press("saveActions").equals("success: " + title + " already has these actions."), "nothing to save: " + host.outcome);
        check(Json.write(alarmo.automations).equals(original) && alarmo.requests.isEmpty(), "Alarmo is untouched");

        // Only what changed is sent, and what the page does not show survives.
        edit(0, "enabled", false);
        check(press("saveActions").equals("success: Saved to " + title + ": 1 changed."), "switch: " + host.outcome);
        check(alarmo.requests.get(0).equals(map("enabled", false, "automation_id", "1")), "only the switch: " + alarmo.requests.get(0));
        edit(0, "message", "Nouveau \"texte\"\nligne", "title", "");
        press("saveActions");
        Map<?, ?> sent = alarmo.requests.get(1);
        check(sent.size() == 2 && Json.write(sent.get("actions")).equals("[{\"service\":\"notify.mobile_app_nyok\",\"data\":{\"message\":\"Nouveau \\\"texte\\\"\\nligne\",\"data\":{\"push\":{\"critical\":1,\"volume\":0.5}}}}]"), "keeps the critical push: " + Json.write(sent));
        edit(1, "armed_night", false, "event", "Arming failed", "area", "0");
        press("saveActions");
        check(Json.write(alarmo.requests.get(2).get("triggers")).equals("[{\"event\":\"arm_failure\",\"area\":0,\"modes\":[]}]") && !alarmo.requests.get(2).containsKey("actions"), "the trigger only");
        edit(2, "name", "Renomm\u00e9e", "advanced", false, "steps", Arrays.asList(map("service", "light.turn_on", "entity", "", "data", "")));
        press("saveActions");
        check(alarmo.requests.get(3).equals(map("name", "Renomm\u00e9e", "automation_id", "3")), "an advanced action keeps its content");
        check(((Map<?, ?>) alarmo.automations.get("3")).get("triggers").equals(Json.parse(Json.write(((Map<?, ?>) complex).get("triggers")))) || ((List<?>) ((Map<?, ?>) alarmo.automations.get("3")).get("triggers")).size() == 2, "and its triggers");

        // Two new ones at once.
        edit(-1, "name", "Arm\u00e9e", "target", "notify.send_message@notify.salon", "message", "Arm\u00e9e par {{changed_by}}", "armed_away", true);
        edit(-1, "name", "Tout \u00e9teindre", "kind", "Action", "event", "Alarm is armed", "area", "222",
            "steps", Arrays.asList(map("service", "light.turn_off", "entity", "light.salon", "data", ""), map("service", "script.depart", "entity", "", "data", "{\"mode\": [1, true]}")));
        check(press("saveActions").equals("success: Saved to " + title + ": 2 created."), "create: " + host.outcome);
        check(alarmo.automations.size() == 5 && host.rows().size() == 5 && !host.rows().get(3).get("id").equals(""), "both are there");
        check(press("saveActions").equals("success: " + title + " already has these actions."), "and are not made again");

        // Mistakes are named before anything is sent.
        int before = alarmo.requests.size();
        edit(-1, "name", "Vide");
        check(press("saveActions").contains("Choose who \u201cVide\u201d notifies"), "no target");
        remove(5);
        edit(4, "steps", Arrays.asList(map("service", "light.turn_off", "entity", "", "data", "{oops}")));
        check(press("saveActions").contains("Not valid JSON"), "bad data: " + host.outcome);
        press("loadActions");
        check(alarmo.requests.size() == before, "nothing was sent");

        // Deleting asks first.
        remove(3);
        String asked = press("saveActions");
        check(asked.startsWith("asks: Delete 1 action?") && asked.contains("Arm\u00e9e"), asked);
        check(send("settings.confirm", map("run", "run" + runs, "accepted", false)).contains("Nothing was saved") && alarmo.automations.size() == 5, "refused");
        press("saveActions");
        check(send("settings.confirm", map("run", "run" + runs, "accepted", true)).equals("success: Saved to " + title + ": 1 deleted."), "deleted: " + host.outcome);
        check(alarmo.automations.size() == 4 && !alarmo.automations.containsKey("1766490000"), "that one only");

        // Changed in Alarmo's own panel in the meantime.
        ((Map<String, Object>) alarmo.automations.get("1")).put("name", "Autre");
        edit(0, "enabled", true);
        check(press("saveActions").contains("changed in Home Assistant in the meantime"), "conflict: " + host.outcome);
        edit(0, "enabled", false);
        edit(1, "enabled", false);
        check(press("saveActions").equals("success: Saved to " + title + ": 1 changed."), "another action is not a conflict");
        check(host.rows().get(0).get("name").equals("Autre"), "and the list catches up");

        // Home Assistant leaves halfway.
        edit(0, "name", "A");
        edit(1, "name", "B");
        alarmo.failAt = alarmo.requests.size() + 1;
        check(press("saveActions").contains("Saved 1 of 2 changes"), "half: " + host.outcome);
        check(host.rows().get(0).get("name").equals("A") && host.rows().get(1).get("name").equals("Lumi\u00e8res"), "the list shows what Alarmo has");
        alarmo.failAt = -1;

        // Opening the page brings news, but not over unsaved work.
        ((Map<String, Object>) alarmo.automations.get("1")).put("name", "Frais");
        int written = host.written;
        sync.onEvent("settings.page", map("open", true));
        press("checkToken");
        check(host.written == written + 1 && host.rows().get(0).get("name").equals("Frais"), "fresh");
        edit(0, "name", "En cours");
        sync.configure(host.settings);
        sync.onEvent("settings.page", map("open", true));
        check(press("checkToken").equals("success: Home Assistant accepted the token."), "token");
        check(host.rows().get(0).get("name").equals("En cours"), "unsaved work stays");

        host.settings.put("ha_token", "");
        check(press("saveActions").contains("Enter a Home Assistant token"), "no token");
        check(press("loadActions").startsWith("success"), "reading needs none");
        sync.stop();
        host.plugin.shutdownNow();
        System.out.println("ActionsTest: ok with " + domain);
    }

    static void json() {
        String text = "{\"a\":[1,2.5,-3,true,null,\"\u00e9\\\"\\\\\\n\"],\"b\":{},\"c\":[]}";
        check(Json.write(Json.parse(text)).equals(text), Json.write(Json.parse(text)));
        check(Json.parse(" \"\\u00e9\\/\" ").equals("\u00e9/"), "escapes");
        for (String bad : new String[] {"", "{", "{a:1}", "[1,]", "01", "1 2", "\"x", "tru", "{\"a\" 1}"}) {
            try { Json.parse(bad); throw new AssertionError("took " + bad); } catch (IllegalArgumentException right) { /* Refused. */ }
        }
    }

    /** One real request each way, and redirects that do not take the token along. */
    static void http() throws Exception {
        for (String bad : new String[] {"", "ha.local", "ftp://ha", "http://user:pass@ha", "http://"}) {
            try { HaHttp.clean(bad); throw new AssertionError("took " + bad); } catch (IOException right) { /* Refused. */ }
        }
        check(HaHttp.clean(" HTTP://ha.local:8123/lovelace/0 ").equals("http://ha.local:8123"), "only the origin is kept");
        final ServerSocket server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
        final List<String> seen = Collections.synchronizedList(new ArrayList<String>());
        final String[] answers = {"200 OK", "401 Unauthorized", "302 Found"};
        Thread thread = new Thread(new Runnable() { @Override public void run() {
            try {
                for (String answer : answers) {
                    Socket socket = server.accept();
                    BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "UTF-8"));
                    StringBuilder request = new StringBuilder();
                    int length = 0;
                    for (String line = in.readLine(); line != null && !line.isEmpty(); line = in.readLine()) {
                        request.append(line).append('\n');
                        if (line.toLowerCase().startsWith("content-length:")) length = Integer.parseInt(line.substring(15).trim());
                    }
                    // The body is plain ASCII, so characters are bytes.
                    for (int i = 0; i < length; i++) request.append((char) in.read());
                    seen.add(request.toString());
                    socket.getOutputStream().write(("HTTP/1.1 " + answer + "\r\nLocation: http://127.0.0.1:1/\r\nContent-Length: 4\r\nConnection: close\r\n\r\ntrue").getBytes("UTF-8"));
                    socket.close();
                }
            } catch (IOException over) { /* The test ends. */ }
        } });
        thread.setDaemon(true);
        thread.start();
        HaHttp http = new HaHttp("http://127.0.0.1:" + server.getLocalPort(), "abc.def");
        check(http.post("/api/" + domain + "/automations", map("enabled", true)).equals("true"), "answer");
        check(seen.get(0).startsWith("POST /api/" + domain + "/automations ") && seen.get(0).contains("Authorization: Bearer abc.def") && seen.get(0).endsWith("{\"enabled\":true}"), seen.get(0));
        for (String word : new String[] {"refused the token", "leads to another one"}) {
            try { http.get("/api/"); throw new AssertionError("no error"); }
            catch (IOException right) { check(right.getMessage().contains(word) && !right.getMessage().contains("abc.def"), right.getMessage()); }
        }
        server.close();
    }

    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static Map<String, Object> map(Object... pairs) { return AlarmoPanelTest.map(pairs); }
}
