// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/** Plays Home Assistant and Alarmo for the plugin. Writes what it published to build/scenes.json for the preview. */
public final class AlarmoPanelTest {
    static final String HOME = "alarm_control_panel.maison", GARAGE = "alarm_control_panel.garage";
    /** The integration being played, and another one that has a panel too, or "none". */
    static String domain = "alarmo", second = "none";
    static final Map<String, Object> scenes = new LinkedHashMap<String, Object>();

    static final class Host implements PluginHost {
        final List<Map<String, Object>> services = new ArrayList<Map<String, Object>>();
        final List<Long> times = new ArrayList<Long>();
        final List<String> commandLog = new ArrayList<String>();
        final StringBuilder said = new StringBuilder();
        Map<String, Object> data = new HashMap<String, Object>();
        String missing, language = "fr-FR";
        double remaining = 30;
        int busy, opened;
        boolean open, listing, awake;
        String blocking = "card", triggering = "card";
        final List<String> screen = new ArrayList<String>();
        final java.util.Set<String> heard = new java.util.TreeSet<String>();
        final List<String> followed = new ArrayList<String>();
        String refuse;
        List<String> cards = new ArrayList<String>(Arrays.asList(HOME, GARAGE));

        @Override public void executeCommand(String c, Map<String, Object> a, CommandCallback done) {
            if (c.equals("postponeScreensaver") || c.equals("screenOn")) { screen.add(c); done.onResult(true, null, null); return; }
            if (c.equals("stopScreensaver")) { screen.add("wake"); done.onResult(true, null, null); return; }
            check(c.equals("getCardSettings"), "read " + c);
            List<Object> list = new ArrayList<Object>();
            for (String id : cards) list.add(map("entity", id, "blocking", blocking, "triggering", triggering, "show_messages", true, "key_size", 56));
            list.add(map("keypad", "auto"));
            done.onResult(true, map("cards", map("alarmo", list)), null);
        }
        @Override public void subscribe(String event) { followed.add(event); check(followed.size() <= 17, "followed entities"); }
        @Override public void unsubscribe(String event) { check(followed.remove(event), "unsubscribe " + event); }
        @Override public void haSubscribe(String key, Map<String, Object> m, CommandCallback done) {
            check(m.get("type").equals(key + "_updated") && (key.equals(domain) || key.equals(second)), "subscription " + m);
            heard.add(key);
            if (missing != null) done.onResult(false, map("code", missing), missing); else done.onResult(true, null, null);
        }
        @Override public void haUnsubscribe(String key) { heard.remove(key); }
        @Override public void haCall(Map<String, Object> m, CommandCallback done) {
            if (busy > 0) { busy--; throw new IllegalStateException("At most 8 KS commands may be pending"); }
            String type = (String) m.get("type");
            if (type.contains("/") && !type.startsWith(domain + "/") && !type.startsWith(second + "/")) { done.onResult(false, map("code", "unknown_command"), "unknown_command: Unknown command."); return; }
            if (type.startsWith(second + "/")) { done.onResult(true, Arrays.asList(map("entity_id", "alarm_control_panel.autre", "area_id", "5")), null); return; }
            if (type.contains("/") && missing != null) { done.onResult(false, map("code", missing), missing); return; }
            if (type.equals(domain + "/entities")) done.onResult(true, Arrays.asList(
                map("entity_id", GARAGE, "area_id", "17000"), map("entity_id", HOME, "area_id", 0)), null);
            else if (type.equals(domain + "/ready_to_arm_modes")) done.onResult(true, map("modes", Arrays.asList("armed_home", "armed_night")), null);
            else if (type.equals(domain + "/countdown")) done.onResult(true, map("delay", 60, "remaining", remaining), null);
            else if (type.equals("get_config")) done.onResult(true, map("language", language), null);
            else { check(m.get("type").equals("call_service") && m.get("domain").equals(domain), "service " + m); services.add(m); if (refuse != null) event(refuse, null); done.onResult(true, map(), null); }
        }
        @Override public synchronized void publishCardData(String key, Map<String, Object> data) {
            times.add(System.currentTimeMillis());
            this.data = data;
        }
        @Override public void showOverlay(String key, OverlaySpec spec, OverlayFactory factory) { if (key.equals("awake")) awake = true; else if (key.equals("sensors")) listing = true; else { open = true; opened++; } }
        @Override public void hideOverlay(String key) { if (key.equals("awake")) awake = false; else if (key.equals("sensors")) listing = false; else open = false; }
        @Override public void showWindow(String a, String b, String c) {}
        @Override public void hideWindow() {}
        @Override public void runAction(String setting, CommandCallback done) { screen.add(setting); done.onResult(true, null, null); }
        @Override public void log(String m) { said.append(m); }
        @Override public void status(String m, boolean e) { said.append(m); }

        Map<?, ?> panel(String id) throws Exception {
            Thread.sleep(150);
            for (Object p : (List<?>) data.get("panels")) if (((Map<?, ?>) p).get("id").equals(id)) return (Map<?, ?>) p;
            return null;
        }
        Map<String, Object> last() { return (Map<String, Object>) services.get(services.size() - 1).get("service_data"); }
    }

    static AlarmoPanel plugin;
    static Host host;

    static void boot(Host h) { host = h; plugin = new AlarmoPanel(); plugin.start(h, map("language", "auto")); }
    static void state(String id, String state, Object... attributes) {
        Map<String, Object> all = map("supported_features", 7 | 32, "code_format", "number", "open_sensors", null, "bypassed_sensors", null, "arm_mode", null, "delay", null);
        all.putAll(map(attributes));
        plugin.onEvent("ks.ha.entity." + id, map("status", "available", "state", state, "attributes", all));
    }
    static void sensor(String id, String state, String name, String kind) {
        plugin.onEvent("ks.ha.entity." + id, map("status", "available", "state", state, "attributes", map("friendly_name", name, "device_class", kind)));
    }
    static void event(String name, Object area, Object... more) {
        Map<String, Object> data = map("event", name, "area_id", area);
        data.putAll(map(more));
        plugin.onEvent("ks.ha.subscription." + domain, map("type", "event", "event", map("data", data)));
    }
    static void run(String command, String... args) {
        host.commandLog.add(command + " " + Arrays.asList(args)); // What Kiosk Satellite writes to its log.
        plugin.execute(command, args.length == 0 ? map() : map("args", Arrays.asList(args)));
    }
    static String token(Map<?, ?> panel, char digit) {
        for (Object row : (List<?>) panel.get("keys")) for (Object key : (List<?>) row)
            if (((Map<?, ?>) key).get("label").equals("" + digit)) return (String) ((Map<?, ?>) key).get("token");
        return (String) ((Map<?, ?>) panel.get("zero")).get("token");
    }
    static void type(String id, String code) throws Exception {
        for (char c : code.toCharArray()) run("key", id, token(host.panel(id), c));
    }
    static void scene(String name) throws Exception {
        Thread.sleep(150);
        scenes.put(name, host.data);
    }

    public static void main(String[] args) {
        // Threads still running would keep a failed test from ending.
        try {
            run(args);
            domain = "house_modes";
            run(new String[0]);
            both();
            System.exit(0);
        }
        catch (Throwable failed) { failed.printStackTrace(); System.exit(1); }
    }

    private static void run(String[] args) throws Exception {
        host = null;
        boot(new Host());
        host.commandLog.clear();
        state(HOME, "disarmed");
        state(GARAGE, "disarmed", "code_format", null, "supported_features", 2);
        Map<?, ?> p = host.panel(HOME);
        check(p.get("problem").equals(""), "no problem");
        check(((List<?>) p.get("modes")).size() == 5, "disarm and four modes");
        check(((Map<?, ?>) host.data.get("t")).get("code").equals("Code"), "words");
        check(((Map<?, ?>) ((List<?>) p.get("modes")).get(2)).get("label").equals("Présent"), "French from Home Assistant");
        check(Boolean.FALSE.equals(((Map<?, ?>) ((List<?>) p.get("modes")).get(1)).get("ready")), "away is blocked");
        check(Boolean.TRUE.equals(((Map<?, ?>) ((List<?>) p.get("modes")).get(2)).get("ready")), "home is ready");
        scene("desarme");

        // The code reaches Alarmo and neither the command log nor the card's data.
        type(HOME, "7707");
        p = host.panel(HOME);
        check(p.get("mask").equals("\u2022\u2022\u2022\u2022"), "four dots");
        check(!host.data.toString().contains("7707"), "code is not published");
        List<String> tokens = new ArrayList<String>();
        for (String line : host.commandLog) if (line.startsWith("key ")) tokens.add(line);
        check(new java.util.HashSet<String>(tokens).size() == 4, "a repeated digit does not show in the log");
        scene("code_saisi");
        run("option", HOME, "skip_delay");
        run("mode", HOME, "armed_away");
        check(host.last().get("code").equals("7707") && host.last().get("mode").equals("armed_away"), "armed with the code");
        check(host.last().get("skip_delay").equals(true) && host.last().get("force").equals(false), "options");
        check(host.last().get("entity_id").equals(HOME), "entity");
        p = host.panel(HOME);
        check(p.get("mask").equals("") && p.get("skip_delay").equals(false), "code and options are gone");

        // Blocked by a sensor, then armed anyway without typing the code again.
        event("failed_to_arm", null, "open_sensors", map("binary_sensor.porte_entree", "on", "binary_sensor.fenetre_cuisine", "on"), "command", "arm_away");
        state(HOME, "disarmed", "open_sensors", map("binary_sensor.porte_entree", "on", "binary_sensor.fenetre_cuisine", "on"));
        p = host.panel(HOME);
        check(p.get("notice").equals("blocking") && ((List<?>) p.get("sensors")).size() == 2 && p.get("can_force").equals(true), "blocked");
        check(host.panel(GARAGE).get("notice").equals(""), "the other area is not");
        scene("bloque");
        run("forceArm", HOME);
        check(host.last().get("force").equals(true) && host.last().get("code").equals("7707"), "forced with the same code");

        // Exit delay, then armed with bypassed sensors.
        state(HOME, "arming", "arm_mode", "armed_away", "delay", 60);
        p = host.panel(HOME);
        long left = (Long) p.get("deadline") - System.currentTimeMillis();
        check(left > 28_000 && left <= 30_000 && p.get("duration").equals(60.0), "countdown " + left);
        check(p.get("mode").equals("armed_away") && p.get("notice").equals(""), "arming away");
        scene("compte_a_rebours");
        state(HOME, "armed_away", "arm_mode", "armed_away", "bypassed_sensors", Arrays.asList("binary_sensor.porte_entree"));
        p = host.panel(HOME);
        check(p.get("deadline").equals(0L) && p.get("notice").equals("bypassed"), "armed, bypassed");
        scene("arme");

        // A wrong code, and an alarm.
        type(HOME, "1111");
        run("mode", HOME, "disarmed");
        check(!host.last().containsKey("mode") && host.last().get("code").equals("1111"), "disarm takes no mode");
        event("invalid_code_provided", null, "command", "disarm");
        check(host.panel(HOME).get("error").equals("Code incorrect"), "wrong code");
        state(HOME, "triggered", "arm_mode", "armed_away", "open_sensors", map("binary_sensor.porte_entree", "on"));
        check(host.panel(HOME).get("notice").equals("triggered"), "triggered");
        scene("declenchee");
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.ERROR_MS + 1);
        check(host.panel(HOME).get("error").equals(""), "the message leaves");

        // Typing, erasing and a code left on the screen.
        type(HOME, "12");
        run("erase", HOME, "last");
        check(host.panel(HOME).get("mask").equals("\u2022"), "one digit left");
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.CODE_MS + 1);
        check(host.panel(HOME).get("mask").equals(""), "an abandoned code is cleared");

        // Fast fingers: tokens of the last redraw still count, and data stays within ten changes a second.
        p = host.panel(HOME);
        host.times.clear();
        for (int i = 0; i < 5; i++) run("key", HOME, token(p, (char) ('1' + i)));
        run("mode", HOME, "disarmed");
        check(host.last().get("code").equals("12345"), "five quick digits");
        for (int i = 0; i < 40; i++) { run("option", HOME, "force"); Thread.sleep(25); }
        Thread.sleep(150);
        for (int i = 10; i < host.times.size(); i++) check(host.times.get(i) - host.times.get(i - 10) >= 1000, "publish budget");

        // The keypad window: it knows the mode, stays for a wrong code and closes once Alarmo takes one.
        state(HOME, "disarmed");
        run("ask", HOME, "armed_night", "56");
        check(host.open && host.opened == 1, "the window opens");
        int sent = host.services.size();
        plugin.padKey(CodePad.SUBMIT);
        check(host.services.size() == sent, "nothing to send yet");
        for (char c : "99185".toCharArray()) plugin.padKey(c);
        plugin.padKey(CodePad.ERASE);
        check(host.panel(HOME).get("mask").equals("\u2022\u2022\u2022\u2022"), "typed and erased");
        host.refuse = "invalid_code_provided";
        plugin.padKey(CodePad.SUBMIT);
        check(host.open && host.last().get("code").equals("9918"), "a wrong code leaves it open");
        check(host.panel(HOME).get("error").equals("Code incorrect"), "and says so");
        host.refuse = null;
        for (char c : "7707".toCharArray()) plugin.padKey(c);
        plugin.padKey(CodePad.SUBMIT);
        check(!host.open && host.last().get("code").equals("7707") && host.last().get("mode").equals("armed_night"), "a good one closes it");
        for (String line : host.commandLog) check(!line.contains("9918") && !line.contains("7707"), "no code in the log");

        // The entry delay runs out while the code is being typed.
        state(HOME, "pending", "arm_mode", "armed_away", "delay", 30);
        run("ask", HOME, "disarmed", "56");
        plugin.padKey('7');
        state(HOME, "triggered", "arm_mode", "armed_away");
        check(host.open && host.panel(HOME).get("mask").equals("\u2022"), "the digits stay");
        state(HOME, "disarmed");
        check(!host.open && host.panel(HOME).get("mask").equals(""), "disarmed elsewhere closes it");
        run("ask", HOME, "armed_home", "what");
        plugin.padKey('7');
        plugin.onEvent("overlay.closed", map("key", "code"));
        plugin.padKey('7');
        check(host.panel(HOME).get("mask").equals(""), "a touch outside drops the code");
        run("ask", HOME, "armed_home", "56");
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.PAD_MS + 1);
        check(!host.open, "an abandoned window closes");

        // Refused by a sensor for someone else's request: the code is asked for, then the sensors are bypassed.
        event("failed_to_arm", null, "open_sensors", map("binary_sensor.porte_entree", "on"), "command", "arm_home");
        run("forceArm", HOME, "popup", "56");
        check(host.open, "asks for the code");
        plugin.padKey('7');
        plugin.padKey(CodePad.SUBMIT);
        check(!host.open && host.last().get("force").equals(true) && host.last().get("mode").equals("armed_home"), "forced from the window");
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.RETRY_CODE_MS + 1);

        // Blocking sensors in a window.
        check(!host.listing, "not while the card shows them");
        host.blocking = "popup";
        plugin.onEvent("ks.cards.settings", map());
        Map<String, Object> open = map("binary_sensor.porte_entree", "on", "binary_sensor.couloir", "on");
        event("failed_to_arm", null, "open_sensors", open, "command", "arm_away");
        check(!host.listing, "another kiosk asked");
        state(HOME, "armed_away", "arm_mode", "armed_away");
        state(HOME, "disarmed");
        type(HOME, "7707");
        run("mode", HOME, "armed_away");
        int followed = host.followed.size();
        event("failed_to_arm", null, "open_sensors", open, "command", "arm_away");
        check(host.listing && host.followed.size() == followed + 2, "the window opens and follows its sensors");
        sensor("binary_sensor.porte_entree", "on", "Porte d'entrée", "door");
        sensor("binary_sensor.couloir", "off", "Couloir", "motion");
        List<SensorList.Row> rows = plugin.listRows();
        check(rows.get(0).name.equals("Porte d'entrée") && rows.get(0).state.equals("Ouvert") && rows.get(0).open, "an open door");
        check(rows.get(1).state.equals("RAS") && !rows.get(1).open, "a sensor that is clear again");
        plugin.listChosen(true);
        check(!host.listing && host.followed.size() == followed, "it closes and lets the sensors go");
        check(host.last().get("force").equals(true) && host.last().get("code").equals("7707"), "arm anyway from the window");
        event("failed_to_arm", null, "open_sensors", open, "command", "arm_away");
        check(host.listing, "opens again");
        plugin.onEvent("overlay.closed", map("key", "sensors"));
        host.listing = false;
        check(host.followed.size() == followed, "a touch outside lets the sensors go");
        event("failed_to_arm", null, "open_sensors", open, "command", "arm_away");
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.LIST_MS + 1);
        check(!host.listing, "an abandoned window closes");
        event("failed_to_arm", null, "open_sensors", open, "command", "arm_away");
        state(HOME, "arming", "arm_mode", "armed_away", "delay", 60);
        check(!host.listing, "arming closes it");
        state(HOME, "disarmed");
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.RETRY_CODE_MS + 1);

        // The sensors that set the alarm off, in a window.
        state(HOME, "triggered", "arm_mode", "armed_away", "open_sensors", map("binary_sensor.couloir", "on"));
        check(!host.listing, "not while the card shows them");
        state(HOME, "disarmed");
        host.triggering = "popup";
        plugin.onEvent("ks.cards.settings", map());
        state(HOME, "triggered", "arm_mode", "armed_away", "open_sensors", map("binary_sensor.couloir", "on"));
        check(host.listing && plugin.listRows().size() == 1, "the alarm opens it");
        state(HOME, "triggered", "arm_mode", "armed_away", "open_sensors", map("binary_sensor.couloir", "on", "binary_sensor.porte_entree", "on"));
        check(plugin.listRows().size() == 2, "a second sensor joins");
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.LIST_MS + 1);
        check(host.listing, "it stays as long as the alarm");
        plugin.listChosen(false);
        state(HOME, "triggered", "arm_mode", "armed_away", "delay", 1, "open_sensors", map("binary_sensor.couloir", "on"));
        check(!host.listing && host.followed.size() == followed, "once closed it stays closed");
        run("sensors", HOME);
        check(host.listing, "the card opens it again");
        plugin.listChosen(true);
        check(!host.listing && host.open, "disarm leads to the keypad");
        for (char c : "7707".toCharArray()) plugin.padKey(c);
        plugin.padKey(CodePad.SUBMIT);
        check(!host.open && !host.last().containsKey("mode") && host.last().get("code").equals("7707"), "and disarms");
        state(HOME, "disarmed");
        state(HOME, "pending", "arm_mode", "armed_away", "delay", 30);
        run("ask", HOME, "disarmed", "56");
        state(HOME, "triggered", "arm_mode", "armed_away", "open_sensors", map("binary_sensor.couloir", "on"));
        check(host.open && !host.listing, "a code being typed is not covered");
        state(HOME, "disarmed");
        state(HOME, "triggered", "arm_mode", "armed_away", "open_sensors", map("binary_sensor.couloir", "on"));
        check(host.listing, "the next alarm opens it");
        state(HOME, "disarmed");
        check(!host.listing && host.followed.size() == followed, "the end of the alarm closes it");
        run("sensors", HOME);
        check(!host.listing, "nothing to show without an alarm");

        // The screen answers an alarm, if asked to.
        check(host.screen.isEmpty(), "the screen is left alone by default");
        Map<String, Object> triggered = map("binary_sensor.couloir", "on");
        plugin.configure(map("language", "auto", "wake_on_alarm", true, "alarm_page", map("type", "native_dashboard")));
        state(HOME, "triggered", "open_sensors", triggered);
        check(host.screen.equals(Arrays.asList("wake", "alarm_page")), "wakes, then opens the page: " + host.screen);
        plugin.listChosen(false);
        plugin.onEvent("ks.ha.entity." + HOME, map("status", "disconnected", "state", null, "attributes", map()));
        state(HOME, "triggered", "open_sensors", triggered);
        check(host.screen.size() == 2 && !host.listing, "a lost connection is not a new alarm");
        state(HOME, "disarmed");
        state(HOME, "triggered", "open_sensors", triggered);
        check(host.screen.size() == 2, "once for alarms that go off together");
        state(HOME, "disarmed");
        host.screen.clear();
        plugin.configure(map("language", "auto", "wake_on_alarm", true, "alarm_page", map()));
        run("testAlarm");
        check(host.screen.equals(Arrays.asList("wake")), "no page chosen");
        plugin.configure(map("language", "auto", "wake_on_alarm", false, "alarm_page", map()));

        // The page stays for as long as the alarm.
        Map<String, Object> keep = map("language", "auto", "wake_on_alarm", true, "alarm_page", map(), "keep_on", true, "keep_minutes", 5);
        plugin.configure(keep);
        host.screen.clear();
        long start = System.currentTimeMillis();
        state(HOME, "triggered", "open_sensors", triggered);
        check(host.awake, "the display is held on");
        host.screen.clear();
        plugin.tick(start + 5_000);
        check(host.screen.isEmpty(), "not every second");
        plugin.tick(start + 11_000);
        plugin.onEvent("ks.screen.state", map("on", false, "source", "system"));
        plugin.onEvent("ks.screen.state", map("on", true, "source", "system"));
        check(host.screen.equals(Arrays.asList("postponeScreensaver", "screenOn")), "no screensaver, no dark display: " + host.screen);
        plugin.onEvent("ks.ha.entity." + HOME, map("status", "disconnected", "state", null, "attributes", map()));
        plugin.tick(start + 22_000);
        check(host.awake && host.screen.size() == 3, "also while the connection is lost");
        state(HOME, "triggered", "open_sensors", triggered);
        run("testAlarm");
        plugin.tick(start + 90_000);
        check(host.awake, "a try does not cut the alarm short");
        state(HOME, "disarmed");
        plugin.tick(start + 91_000);
        check(!host.awake, "the end of the alarm lets go");
        state(HOME, "triggered", "open_sensors", triggered);
        plugin.tick(System.currentTimeMillis() + 5 * 60_000 + 1);
        check(!host.awake, "and so does the limit");
        state(HOME, "disarmed");
        run("testAlarm");
        check(host.awake, "a try holds it");
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.TRY_MS + 1);
        check(!host.awake, "for a minute");
        run("testAlarm");
        plugin.configure(map("language", "auto", "wake_on_alarm", false, "alarm_page", map(), "keep_on", true, "keep_minutes", 5));
        check(!host.awake && host.followed.size() == followed, "turning it off lets go");

        // Links from a dashboard hold anything.
        int before = host.services.size();
        run("mode"); run("mode", "x"); run("mode", HOME); run("mode", HOME, "armed_custom_bypass"); run("mode", HOME, "explode");
        run("key", HOME, "5"); run("option", HOME, "x"); run("forceArm", HOME);
        check(host.services.size() == before, "nothing odd is sent");

        // An area by its id, a card that goes and an entity Alarmo does not know.
        event("ready_to_arm_modes_changed", "17000", "modes", Arrays.asList("armed_away"));
        check(Boolean.TRUE.equals(((Map<?, ?>) ((List<?>) host.panel(GARAGE).get("modes")).get(1)).get("ready")), "garage is ready");
        host.cards = Arrays.asList(HOME, "alarm_control_panel.autre");
        plugin.onEvent("ks.cards.settings", map());
        check(host.panel(GARAGE) == null, "garage left");
        check(host.panel("alarm_control_panel.autre").get("problem").equals("Cette entité ne vient ni d'Alarmo ni de House Modes & Alarm Center"), "unknown to Alarmo");
        check(host.said.length() == 0, "nothing logged: " + host.said);
        plugin.stop();

        // Home Assistant starts before Alarmo.
        Host late = new Host();
        late.missing = "unknown_command";
        boot(late);
        state(HOME, "disarmed");
        check(host.panel(HOME).get("problem").equals("L'intégration d'alarme est indisponible dans Home Assistant"), "Alarmo missing");
        late.missing = null;
        plugin.tick(System.currentTimeMillis() + AlarmoPanel.RECONNECT_MS + 1);
        check(host.panel(HOME).get("problem").equals(""), "found once it is loaded");
        late.busy = 1;
        type(HOME, "1");
        run("mode", HOME, "armed_home");
        check(host.panel(HOME).get("error").equals("Home Assistant n'a pas répondu"), "a busy host does not end the plugin");
        plugin.stop();

        if (args.length > 0) {
            FileWriter out = new FileWriter(args[0]);
            out.write(json(scenes));
            out.close();
        }
        System.out.println("AlarmoPanelTest: ok with " + domain);
    }

    /** Both at once, as while someone moves from one to the other, and Alarmo disabled without a restart. */
    static void both() throws Exception {
        domain = "house_modes";
        second = "alarmo";
        Host host = new Host();
        host.cards = Arrays.asList(HOME, "alarm_control_panel.autre");
        boot(host);
        state(HOME, "disarmed");
        state("alarm_control_panel.autre", "disarmed");
        check(host.panel(HOME).get("domain").equals("house_modes") && host.panel("alarm_control_panel.autre").get("domain").equals("alarmo"), "each panel has its own");
        check(host.panel("alarm_control_panel.autre").get("problem").equals(""), "both work");
        check(host.heard.toString().equals("[alarmo, house_modes]"), "both are heard");
        plugin.onEvent("ks.ha.subscription.alarmo", map("type", "event", "event", map("data", map("event", "invalid_code_provided", "area_id", null))));
        check(host.panel(HOME).get("error").equals(""), "the other alarm's events are not this one's");
        host.cards = Arrays.asList(HOME);
        plugin.onEvent("ks.cards.settings", map());
        check(host.heard.toString().equals("[house_modes]"), "only what is used is heard");
        plugin.stop();

        second = "none";
        host = new Host();
        host.missing = "unknown_error";
        boot(host);
        state(HOME, "disarmed");
        check(!host.panel(HOME).get("problem").equals(""), "one that is disabled is not there");
        run("mode", HOME, "armed_home");
        check(host.services.isEmpty() && !host.panel(HOME).get("error").equals(""), "and gets no command");
        plugin.stop();
        System.out.println("AlarmoPanelTest: both ok");
    }

    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
    static String json(Object v) {
        StringBuilder out = new StringBuilder();
        if (v instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) out.append(out.length() == 0 ? "" : ",").append(json(e.getKey())).append(':').append(json(e.getValue()));
            return "{" + out + "}";
        }
        if (v instanceof List) {
            for (Object e : (List<?>) v) out.append(out.length() == 0 ? "" : ",").append(json(e));
            return "[" + out + "]";
        }
        return v instanceof String ? "\"" + ((String) v).replace("\\", "\\\\").replace("\"", "\\\"") + "\"" : String.valueOf(v);
    }
}
