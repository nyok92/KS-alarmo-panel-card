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
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Feeds the Alarmo card, and the House Modes card with {@link House}. The template draws, this class talks to Alarmo, or to House Modes &amp; Alarm Center, which is
 * built on it (see {@link Backend}): it follows the entities the cards name, hears the alarm's events, keeps the code being typed and publishes what the cards show as {@code data.alarmo}.
 */
public final class AlarmoPanel implements KioskPlugin {
    static final long CODE_MS = 30_000;
    static final long ERROR_MS = 8_000;
    /** How long "arm anyway" may reuse the code. Alarmo can refuse as late as the end of the exit delay. */
    static final long RETRY_CODE_MS = 300_000;
    static final long RECONNECT_MS = 15_000;
    /** Kiosk Satellite allows ten changes of card data a second. */
    static final long PUBLISH_MS = 120;
    /** An open keypad nobody touches closes. */
    static final long PAD_MS = 60_000;
    static final String PAD = "code";
    static final long LIST_MS = 120_000;
    static final String LIST = "sensors";
    /** An area and the master alarm go off together: the screen answers once. */
    static final long WAKE_MS = 10_000;
    /** How often the screensaver is put off while the page stays. */
    static final long KEEP_MS = 10_000;
    static final long TRY_MS = 60_000;
    static final String AWAKE = "awake";
    /** Entities one plugin may follow. */
    private static final int MAX_ENTITIES = 16;
    private static final int MAX_PANELS = 8;
    private static final int MAX_CODE = 32;

    private final Map<String, Panel> panels = new LinkedHashMap<String, Panel>();
    private PluginHost host;
    private ActionSync actions;
    private final House house = new House(new House.Link() {
        @Override public void ask(Map<String, Object> message, Answer answer) { AlarmoPanel.this.ask(message, answer); }
        @Override public void follow(String entity) { host.subscribe("ha.entity." + entity); }
        @Override public void unfollow(String entity) { host.unsubscribe("ha.entity." + entity); }
        @Override public void changed() { publish(); }
        @Override public void answered() { listen(); }
        @Override public void later() { retrySoon(); }
    });
    private ScheduledExecutorService timer;
    private Texts texts = new Texts("en");
    private String language = "auto";
    private boolean wakes;
    private boolean opensPage;
    private long woken;
    /** Whether the page stays for the whole alarm, and for how long at most. */
    private boolean keeps;
    private long keepsFor;
    /** While the screen is being kept on: until when, whether it is only a try, and the last time it was. 0 when it is not. */
    private long keepUntil;
    private boolean trying;
    private long kept;
    private boolean stopped;
    private final Set<Backend> subscribed = java.util.EnumSet.noneOf(Backend.class);
    /** The entities of each integration that answered, for the question numbered [asking]. */
    private final Map<Backend, Map<String, String>> answers = new java.util.EnumMap<Backend, Map<String, String>>(Backend.class);
    private int asking;
    private int waiting;
    private boolean unsure;
    private boolean publishing;
    private long published;
    private long retryAt;

    /** The keypad window, what it is for and when it closes by itself. Null while it is shut. */
    private CodePad pad;
    private Panel padPanel;
    private String padMode;
    private boolean padForce;
    private long padUntil;

    /** The window of blocking sensors, with what Home Assistant says of each. Null while it is shut. */
    private SensorList list;
    private Panel listPanel;
    private final Map<String, Map<String, Object>> listed = new LinkedHashMap<String, Map<String, Object>>();
    /** Whether the window is about an alarm that went off, and offers to disarm it. */
    private boolean listAlarm;
    private long listUntil;

    @Override public synchronized void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        actions = new ActionSync(host) {
            @Override Backend preferred() {
                synchronized (AlarmoPanel.this) {
                    for (Panel panel : panels.values()) if (panel.backend != null) return panel.backend;
                    return null;
                }
            }
        };
        actions.configure(settings);
        ScheduledThreadPoolExecutor pool = new ScheduledThreadPoolExecutor(1);
        pool.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        timer = pool;
        language(settings);
        screen(settings);
        host.subscribe("cards.settings");
        readCards();
        timer.scheduleWithFixedDelay(new Task() {
            @Override void work() { tick(System.currentTimeMillis()); }
        }, 1, 1, TimeUnit.SECONDS);
    }

    @Override public synchronized void configure(Map<String, Object> settings) {
        if (actions != null) actions.configure(settings);
        language(settings);
        screen(settings);
    }

    @Override public synchronized void stop() {
        stopped = true;
        if (actions != null) actions.stop();
        if (timer != null) timer.shutdownNow();
        for (Panel panel : panels.values()) {
            panel.clearCode();
            panel.forget();
        }
        panels.clear();
        house.place(false);
        pad = null;
        padPanel = null;
        list = null;
        listPanel = null;
        listed.clear();
    }

    // ── Cards ──────────────────────────────────────────────────────

    private void readCards() {
        PluginHost.CommandCallback done = new PluginHost.CommandCallback() {
            @Override public void onResult(boolean ok, Object data, String error) {
                if (ok && data instanceof Map) follow((Map<?, ?>) data);
                else retrySoon();
            }
        };
        try { host.executeCommand("getCardSettings", Collections.<String, Object>emptyMap(), done); }
        catch (IllegalStateException busy) { retrySoon(); }
    }

    private static Set<String> entities(Map<?, ?> data) {
        Set<String> found = new LinkedHashSet<String>();
        Object cards = data.get("cards");
        if (!(cards instanceof Map)) return found;
        for (Object list : ((Map<?, ?>) cards).values()) {
            if (!(list instanceof Collection)) continue;
            for (Object card : (Collection<?>) list) {
                Object entity = card instanceof Map ? ((Map<?, ?>) card).get("entity") : null;
                if (entity instanceof String && ((String) entity).matches("alarm_control_panel\\.[a-z0-9_]+") && found.size() < MAX_PANELS) {
                    found.add((String) entity);
                }
            }
        }
        return found;
    }

    private synchronized void follow(Map<?, ?> data) {
        if (stopped) return;
        Set<String> wanted = entities(data);
        for (String id : new ArrayList<String>(panels.keySet())) {
            if (wanted.contains(id)) continue;
            host.unsubscribe("ha.entity." + id);
            Panel gone = panels.remove(id);
            if (padPanel == gone) closePad();
            if (listPanel == gone) closeList();
        }
        for (String id : wanted) {
            if (panels.containsKey(id)) continue;
            panels.put(id, new Panel(id));
            host.subscribe("ha.entity." + id);
        }
        windows(data);
        Object houses = ((Map<?, ?>) data.get("cards")).get("house-modes");
        house.place(houses instanceof Collection && !((Collection<?>) houses).isEmpty());
        speak();
        if (panels.isEmpty()) {
            asking++;
            listen();
        } else {
            connect();
        }
        publish();
    }

    /** What the cards say about the windows the plugin opens for them. */
    private void windows(Map<?, ?> data) {
        for (Panel panel : panels.values()) {
            panel.listInWindow = false;
            panel.alarmInWindow = false;
        }
        for (Object cards : ((Map<?, ?>) data.get("cards")).values()) {
            if (!(cards instanceof Collection)) continue;
            for (Object item : (Collection<?>) cards) {
                if (!(item instanceof Map)) continue;
                Map<?, ?> card = (Map<?, ?>) item;
                Panel panel = panels.get(String.valueOf(card.get("entity")));
                if (panel == null) continue;
                if (!Boolean.FALSE.equals(card.get("show_messages"))) {
                    panel.listInWindow |= "popup".equals(card.get("blocking"));
                    panel.alarmInWindow |= "popup".equals(card.get("triggering"));
                }
                panel.keySize = card.get("key_size");
            }
        }
    }

    // ── Alarmo ─────────────────────────────────────────────────────

    /** Asks each integration for its entities. Runs again until every panel is known. */
    private void connect() {
        final int round = ++asking;
        answers.clear();
        waiting = Backend.values().length;
        unsure = false;
        for (final Backend backend : Backend.values()) {
            ask(message(backend.command("entities")), new Answer() {
                @Override public void ok(Object data) { answered(round, backend, areas(data)); }
                @Override public void failed(String code) {
                    if (round == asking && !Backend.missing(code)) unsure = true;
                    answered(round, backend, null);
                }
            });
        }
    }

    /** Asks Home Assistant for its language, unless the user chose one. */
    private void speak() {
        if (!language.equals("auto") || panels.isEmpty() && !house.placed()) return;
        ask(message("get_config"), new Answer() {
            @Override public void ok(Object data) {
                Object spoken = data instanceof Map ? ((Map<?, ?>) data).get("language") : null;
                if (spoken instanceof String && language.equals("auto")) texts = new Texts((String) spoken);
                publish();
            }
            @Override public void failed(String code) {}
        });
    }

    /** Each entity's area. */
    private static Map<String, String> areas(Object data) {
        Map<String, String> areas = new HashMap<String, String>();
        if (data instanceof Collection) {
            for (Object row : (Collection<?>) data) {
                if (row instanceof Map) areas.put(String.valueOf(((Map<?, ?>) row).get("entity_id")), area(((Map<?, ?>) row).get("area_id")));
            }
        }
        return areas;
    }

    /** Once every integration has answered, gives each panel to the one that has it. [areas] is null for one that is not there. */
    private void answered(int round, Backend backend, Map<String, String> areas) {
        if (round != asking) return;
        if (areas != null) answers.put(backend, areas);
        if (--waiting > 0) return;
        boolean missing = false;
        for (Panel panel : panels.values()) {
            Backend owner = null;
            for (Map.Entry<Backend, Map<String, String>> answer : answers.entrySet()) {
                if (answer.getValue().containsKey(panel.id)) owner = answer.getKey();
            }
            if (owner == null) {
                missing = true;
                // An answer that did not come says nothing about whose panel it is.
                if (unsure) continue;
                panel.known = false;
                panel.backend = null;
                panel.problem = answers.isEmpty() ? "no_alarmo" : "not_alarmo";
                continue;
            }
            panel.known = true;
            panel.backend = owner;
            panel.area = answers.get(owner).get(panel.id);
            panel.problem = null;
        }
        listen();
        for (Panel panel : panels.values()) {
            if (!panel.known) continue;
            fetchReady(panel);
            if (panel.counting()) fetchCountdown(panel);
        }
        if (missing) retrySoon();
        publish();
    }

    /** Hears the events of the integrations that have a card here, and no others. */
    private void listen() {
        for (final Backend backend : Backend.values()) {
            boolean used = backend == Backend.HOUSE_MODES && house.here();
            for (Panel panel : panels.values()) used |= panel.backend == backend;
            if (used == subscribed.contains(backend)) continue;
            if (!used) {
                subscribed.remove(backend);
                host.haUnsubscribe(backend.domain);
                continue;
            }
            subscribed.add(backend);
            try {
                host.haSubscribe(backend.domain, message(backend.updates()), new PluginHost.CommandCallback() {
                    @Override public void onResult(boolean ok, Object data, String error) {
                        if (ok) return;
                        synchronized (AlarmoPanel.this) { subscribed.remove(backend); }
                        retrySoon();
                    }
                });
            } catch (IllegalStateException busy) {
                subscribed.remove(backend);
                retrySoon();
            }
        }
    }

    /** The master alarm is area 0 in the entity list and null in the events. */
    private static String area(Object value) {
        if (value == null || value instanceof Number && ((Number) value).intValue() == 0 || value.equals("0")) return null;
        return String.valueOf(value);
    }

    private void fetchReady(final Panel panel) {
        ask(about("ready_to_arm_modes", panel), new Answer() {
            @Override public void ok(Object data) {
                Object modes = data instanceof Map ? ((Map<?, ?>) data).get("modes") : null;
                panel.ready = modes instanceof Collection ? (Collection<?>) modes : null;
                publish();
            }
            @Override public void failed(String code) { panel.ready = null; retrySoon(); }
        });
    }

    private void fetchCountdown(final Panel panel) {
        ask(about("countdown", panel), new Answer() {
            @Override public void ok(Object data) {
                if (!(data instanceof Map) || !panel.counting()) return;
                double remaining = number(((Map<?, ?>) data).get("remaining"));
                panel.duration = number(((Map<?, ?>) data).get("delay"));
                panel.deadline = remaining > 0 ? System.currentTimeMillis() + Math.round(remaining * 1000) : 0;
                publish();
            }
            @Override public void failed(String code) {}
        });
    }

    @Override public synchronized void onEvent(String event, Map<String, Object> payload) {
        if (stopped) return;
        if (event.startsWith("settings.")) {
            actions.onEvent(event, payload);
        } else if (event.equals("overlay.closed")) {
            if (PAD.equals(payload.get("key"))) forgetPad();
            else if (LIST.equals(payload.get("key"))) forgetList();
        } else if (event.equals("ks.screen.state")) {
            if (keepUntil > 0 && Boolean.FALSE.equals(payload.get("on"))) control("screenOn");
        } else if (event.equals("ks.cards.settings")) {
            readCards();
        } else if (event.startsWith("ks.ha.entity.")) {
            String id = event.substring("ks.ha.entity.".length());
            Panel panel = panels.get(id);
            if (panel != null) entity(panel, payload);
            else if (house.follows(id)) house.entity(id, payload);
            else if (listed.containsKey(id)) {
                listed.put(id, payload);
                updateList();
            }
        } else if (event.startsWith("ks.ha.subscription.")) {
            for (Backend backend : Backend.values()) {
                if (event.equals("ks.ha.subscription." + backend.domain)) heard(backend, payload);
            }
        }
    }

    private void heard(Backend backend, Map<String, Object> payload) {
        Object type = payload.get("type");
        if ("event".equals(type)) {
            Object body = payload.get("event");
            Object data = body instanceof Map ? ((Map<?, ?>) body).get("data") : null;
            if (data instanceof Map) alarmo(backend, (Map<?, ?>) data);
        } else if ("resubscribed".equals(type) || "overflow".equals(type)) {
            if (!panels.isEmpty()) connect();
            house.load();
        } else if ("ended".equals(type)) {
            subscribed.remove(backend);
            retrySoon();
        }
    }

    private void entity(Panel panel, Map<String, Object> payload) {
        String before = panel.state;
        Object delay = panel.attributes.get("delay");
        Object state = payload.get("state");
        Object attributes = payload.get("attributes");
        panel.available = "available".equals(payload.get("status")) && state instanceof String;
        panel.state = state instanceof String ? (String) state : "";
        panel.attributes = attributes instanceof Map ? (Map<?, ?>) attributes : Collections.emptyMap();

        if (!panel.state.equals(before)) {
            // A code being typed in the window outlives a change such as the end of the entry delay.
            if (padPanel != panel) panel.clearCode();
            else if (panel.state.equals(padMode) || panel.state.equals("arming") && !padMode.equals("disarmed")) closePad();
            // A refusal arrives before the state goes back to disarmed, so only a start of arming ends it.
            if (panel.state.startsWith("armed_") || panel.state.equals("arming")) {
                panel.blocked = false;
                if (listPanel == panel) closeList();
            }
            if (panel.state.startsWith("armed_")) panel.forget();
        }
        alarm(panel);
        if (!panel.counting()) {
            panel.deadline = 0;
        } else if (panel.known && (!panel.state.equals(before) || !same(delay, panel.attributes.get("delay")))) {
            fetchCountdown(panel);
        }
        publish();
    }

    /** Opens the window once for each alarm, adds sensors that join in and closes it when the alarm is over. */
    private void alarm(Panel panel) {
        boolean mine = listPanel == panel && listAlarm;
        if (!panel.state.equals("triggered")) {
            // A lost connection is not the end of an alarm, and must not start it over when it comes back.
            if (!panel.available) return;
            panel.announced = false;
            panel.answered = false;
            if (mine) closeList();
            return;
        }
        if (!panel.answered) {
            panel.answered = true;
            long now = System.currentTimeMillis();
            if (wakes) keep(now, keepsFor, false);
            if (wakes && (now - woken >= WAKE_MS || now < woken)) {
                woken = now;
                wake();
            }
        }
        List<Object> sensors = Panel.ids(panel.attributes.get("open_sensors"));
        if (mine) {
            for (Object id : sensors) watch((String) id);
            updateList();
        } else if (panel.alarmInWindow && !panel.announced && !sensors.isEmpty()) {
            panel.announced = true;
            // Someone typing a code to disarm is not interrupted. The card has a button to open it.
            if (pad == null) openAlarm(panel);
        }
    }

    private void screen(Map<String, Object> settings) {
        wakes = Boolean.TRUE.equals(settings.get("wake_on_alarm"));
        Object page = settings.get("alarm_page");
        opensPage = page instanceof Map && !((Map<?, ?>) page).isEmpty();
        keeps = wakes && Boolean.TRUE.equals(settings.get("keep_on"));
        keepsFor = Math.max(1, Math.round(number(settings.get("keep_minutes")))) * 60_000;
        if (!keeps) letGo();
    }

    /** Holds off the screensaver and the display's own timeout until the alarm ends or [most] milliseconds have passed. */
    private void keep(long now, long most, boolean only) {
        if (!keeps) return;
        // A try does not cut a real alarm short.
        if (only && keepUntil > 0 && !trying) return;
        boolean held = keepUntil > 0 && !only && !trying;
        if (!held) {
            letGo();
            keepUntil = now + most;
            trying = only;
            kept = now;
            host.subscribe("screen.state");
            host.showOverlay(AWAKE, OverlaySpec.at(OverlaySpec.TOP_LEFT).size(1, 1).touchable(false).closeOnBack(false)
                .layer(OverlaySpec.LAYER_TOP), new StayAwake(most));
        }
    }

    private void letGo() {
        if (keepUntil == 0) return;
        keepUntil = 0;
        trying = false;
        host.unsubscribe("screen.state");
        host.hideOverlay(AWAKE);
    }

    private void stillThere(long now) {
        if (keepUntil == 0) return;
        boolean alarm = trying;
        // An alarm whose connection is lost for a moment is still on.
        for (Panel panel : panels.values()) alarm |= panel.answered;
        if (!alarm || now >= keepUntil) {
            letGo();
        } else if (now - kept >= KEEP_MS || now < kept) {
            kept = now;
            control("postponeScreensaver");
        }
    }

    private void control(String command) {
        try {
            host.executeCommand(command, Collections.<String, Object>emptyMap(), new PluginHost.CommandCallback() {
                @Override public void onResult(boolean ok, Object data, String error) {}
            });
        } catch (IllegalStateException busy) { /* The next round does it. */ }
    }

    /** Lights the screen, ends the screensaver, then opens the page the user chose. */
    private void wake() {
        try {
            host.executeCommand("stopScreensaver", Collections.<String, Object>emptyMap(), new PluginHost.CommandCallback() {
                @Override public void onResult(boolean ok, Object data, String error) {
                    if (!ok) problem("Could not wake the screen", error);
                    synchronized (AlarmoPanel.this) { if (!stopped) openPage(); }
                }
            });
        } catch (IllegalStateException busy) {
            openPage();
        }
    }

    private void openPage() {
        // Someone typing a code keeps the page they are on.
        if (!opensPage || pad != null) return;
        try {
            host.runAction("alarm_page", new PluginHost.CommandCallback() {
                @Override public void onResult(boolean ok, Object data, String error) {
                    if (!ok) problem("Could not open the page", error);
                }
            });
        } catch (IllegalStateException busy) {
            problem("Could not open the page", busy.getMessage());
        }
    }

    private void problem(String what, String error) {
        synchronized (this) { if (!stopped) host.status(what + ": " + error, true); }
    }

    private void alarmo(Backend backend, Map<?, ?> data) {
        String area = area(data.get("area_id"));
        String event = String.valueOf(data.get("event"));
        if (backend == Backend.HOUSE_MODES && event.equals("failed_to_arm")) house.refused(Panel.ids(data.get("open_sensors")));
        for (Panel panel : panels.values()) {
            if (panel.backend != backend || !same(area, panel.area)) continue;
            if (event.equals("arm") || event.equals("disarm")) {
                if (padPanel != panel) panel.clearCode();
                panel.error = null;
                panel.blocked = false;
                if (listPanel == panel) closeList();
                // A text code goes to Alarmo straight from the card, so the options end here for it.
                panel.skipDelay = false;
                panel.force = false;
            } else if (event.equals("invalid_code_provided") || event.equals("no_code_provided")) {
                fail(panel, event.startsWith("no") ? "required" : "invalid");
                panel.forget();
            } else if (event.equals("command_not_allowed")) {
                fail(panel, "denied");
            } else if (event.equals("failed_to_arm")) {
                if (padPanel == panel) closePad();
                panel.clearCode();
                panel.blocked = true;
                panel.blockedBy = Panel.ids(data.get("open_sensors"));
                String mode = String.valueOf(data.get("command")).replaceFirst("^arm_", "armed_");
                boolean ours = panel.requested && mode.equals(panel.lastMode);
                if (!Panel.isMode(mode) || mode.equals("disarmed")) {
                    panel.forget();
                } else if (!mode.equals(panel.lastMode)) {
                    // Refused for someone else's request: it can be forced here, with a code typed here.
                    panel.lastMode = mode;
                    panel.lastCode = "";
                    panel.requested = false;
                    panel.lastUntil = System.currentTimeMillis() + RETRY_CODE_MS;
                }
                // Only where the arming was asked for, not on every kiosk of the house. A text code goes from the
                // card to Alarmo without the plugin, which then cannot tell.
                if (panel.listInWindow && (ours || panel.codeFormat().equals("text"))) openBlocked(panel);
            } else if (event.equals("ready_to_arm_modes_changed")) {
                Object modes = data.get("modes");
                panel.ready = modes instanceof Collection ? (Collection<?>) modes : null;
            }
        }
        publish();
    }

    // ── The card's buttons ─────────────────────────────────────────

    /** Arguments come from links on the dashboard, so each one is checked. */
    @Override public synchronized void execute(String command, Map<String, Object> arguments) {
        if (command.equals("testAlarm")) {
            if (stopped) return;
            keep(System.currentTimeMillis(), TRY_MS, true);
            wake();
            return;
        }
        Object raw = arguments.get("args");
        if (stopped || !(raw instanceof List)) return;
        List<?> args = (List<?>) raw;
        if (command.equals("house")) {
            if (!args.isEmpty()) house.choose(String.valueOf(args.get(0)), System.currentTimeMillis());
            return;
        }
        Panel panel = args.isEmpty() ? null : panels.get(String.valueOf(args.get(0)));
        if (panel == null) return;
        String value = args.size() > 1 ? String.valueOf(args.get(1)) : "";

        if (command.equals("key")) {
            Character digit = panel.keypad.digit(value);
            if (digit == null || !panel.codeFormat().equals("number") || panel.code.length() >= MAX_CODE) return;
            panel.code.append(digit.charValue());
            panel.codeUntil = System.currentTimeMillis() + CODE_MS;
            panel.error = null;
            panel.keypad.rotate();
        } else if (command.equals("erase")) {
            panel.error = null;
            if (value.equals("last") && panel.code.length() > 1) panel.code.setLength(panel.code.length() - 1);
            else panel.clearCode();
        } else if (command.equals("option")) {
            if (value.equals("skip_delay")) panel.skipDelay = !panel.skipDelay;
            else if (value.equals("force")) panel.force = !panel.force;
        } else if (command.equals("ask")) {
            if (!Panel.isMode(value) || !panel.supports(value)) return;
            openPad(panel, value, false, args.size() > 2 ? args.get(2) : null);
        } else if (command.equals("sensors")) {
            if (panel.state.equals("triggered")) openAlarm(panel);
        } else if (command.equals("mode")) {
            if (!Panel.isMode(value) || !panel.supports(value)) return;
            send(panel, value, panel.code.toString(), panel.skipDelay, panel.force);
        } else if (command.equals("forceArm")) {
            if (!panel.blocked || panel.lastMode == null) return;
            force(panel, value.equals("popup"), args.size() > 2 ? args.get(2) : null);
        }
        publish();
    }

    private void force(Panel panel, boolean window, Object size) {
        String code = panel.code.length() > 0 ? panel.code.toString() : panel.lastCode;
        // Without a keypad in the card there is nowhere else to type a code the plugin does not have.
        if (code.isEmpty() && window && panel.codeFormat().equals("number")) openPad(panel, panel.lastMode, true, size);
        else send(panel, panel.lastMode, code, false, true);
    }

    private void send(final Panel panel, String mode, String code, boolean skipDelay, boolean force) {
        if (panel.backend == null) {
            // The windows open from the entity's state alone, before anyone has said whose it is.
            fail(panel, "failed");
            return;
        }
        Map<String, Object> data = new HashMap<String, Object>();
        data.put("entity_id", panel.id);
        data.put("code", code);
        boolean disarm = mode.equals("disarmed");
        if (disarm) {
            panel.forget();
        } else {
            data.put("mode", mode);
            data.put("skip_delay", skipDelay);
            data.put("force", force);
            panel.lastMode = mode;
            panel.lastCode = code;
            panel.requested = true;
            panel.lastUntil = System.currentTimeMillis() + RETRY_CODE_MS;
        }
        panel.clearCode();
        panel.error = null;
        panel.blocked = false;
        panel.skipDelay = false;
        panel.force = false;
        if (listPanel == panel) closeList();

        Map<String, Object> message = message("call_service");
        message.put("domain", panel.backend.domain);
        message.put("service", disarm ? "disarm" : "arm");
        message.put("service_data", data);
        ask(message, new Answer() {
            @Override public void ok(Object result) {
                // Alarmo's refusals come before this answer, so without one the window has done its work.
                if (padPanel == panel && panel.error == null && panel.code.length() == 0) closePad();
            }
            @Override public void failed(String error) {
                fail(panel, "failed");
                publish();
            }
        });
    }

    // ── The keypad window ──────────────────────────────────────────

    private void openPad(Panel panel, String mode, boolean force, Object size) {
        if (listPanel != null) closeList();
        if (padPanel != null && padPanel != panel) padPanel.clearCode();
        panel.clearCode();
        panel.error = null;
        if (!panel.codeFormat().equals("number")) {
            // The code stopped being needed between the draw and the touch.
            send(panel, mode, "", panel.skipDelay, force || panel.force);
            return;
        }
        padPanel = panel;
        padMode = mode;
        padForce = force;
        padUntil = System.currentTimeMillis() + PAD_MS;
        CodePad opened = new CodePad(keySize(size), new CodePad.Listener() {
            // On the main thread, which must not wait for the plugin's.
            @Override public void pressed(final char key) {
                timer.execute(new Task() {
                    @Override void work() { padKey(key); }
                });
            }
        });
        pad = opened;
        updatePad();
        host.showOverlay(PAD, OverlaySpec.at(OverlaySpec.CENTER).inset(8).layer(OverlaySpec.LAYER_VIEWS)
            .closeOnOutsideTouch(true).enter(OverlaySpec.SCALE).exit(OverlaySpec.FADE).transitionDuration(160), opened);
    }

    /** One key of the window, on the plugin's own thread. */
    synchronized void padKey(char key) {
        Panel panel = padPanel;
        if (stopped || panel == null) return;
        long now = System.currentTimeMillis();
        padUntil = now + PAD_MS;
        if (key == CodePad.SUBMIT) {
            if (panel.code.length() == 0) return;
            send(panel, padMode, panel.code.toString(), !padForce && panel.skipDelay, padForce || panel.force);
        } else {
            panel.error = null;
            if (key != CodePad.ERASE) {
                if (panel.code.length() < MAX_CODE) panel.code.append(key);
            } else if (panel.code.length() > 0) {
                panel.code.setLength(panel.code.length() - 1);
            }
            panel.codeUntil = now + CODE_MS;
        }
        publish();
    }

    private void updatePad() {
        if (pad == null) return;
        boolean typed = padPanel.code.length() > 0;
        pad.show(padPanel.error != null ? texts.get(padPanel.error) : typed ? padPanel.mask() : texts.get("code"),
            typed && padPanel.error == null, padPanel.error != null);
    }

    private void closePad() {
        if (pad == null) return;
        forgetPad();
        host.hideOverlay(PAD);
    }

    private void forgetPad() {
        if (padPanel != null) padPanel.clearCode();
        pad = null;
        padPanel = null;
        padMode = null;
    }

    // ── The window of blocking sensors ─────────────────────────────

    private void openBlocked(Panel panel) {
        List<Object> sensors = panel.blockedBy.isEmpty() ? Panel.ids(panel.attributes.get("open_sensors")) : panel.blockedBy;
        boolean can = panel.lastMode != null && !panel.codeFormat().equals("text");
        openList(panel, sensors, "blocking", can ? "force_retry" : null, false);
    }

    private void openAlarm(Panel panel) {
        // A text code has no keypad: it is typed from the card.
        openList(panel, Panel.ids(panel.attributes.get("open_sensors")), "triggered", panel.codeFormat().equals("text") ? null : "disarm", true);
    }

    private void openList(Panel panel, List<Object> sensors, String title, String action, boolean alarm) {
        if (sensors.isEmpty()) return;
        if (listPanel != null) closeList();
        listPanel = panel;
        listAlarm = alarm;
        listUntil = System.currentTimeMillis() + LIST_MS;
        list = new SensorList(texts.get(title), texts.get("close"), action == null ? null : texts.get(action), new SensorList.Listener() {
            @Override public void chosen(final boolean acts) {
                timer.execute(new Task() {
                    @Override void work() { listChosen(acts); }
                });
            }
        });
        for (Object id : sensors) watch((String) id);
        updateList();
        host.showOverlay(LIST, OverlaySpec.at(OverlaySpec.CENTER).inset(8).layer(OverlaySpec.LAYER_VIEWS)
            .closeOnOutsideTouch(true).enter(OverlaySpec.SCALE).exit(OverlaySpec.FADE).transitionDuration(160), list);
    }

    private void watch(String id) {
        if (listed.containsKey(id)) return;
        boolean follows = panels.size() + house.follows() + listed.size() < MAX_ENTITIES;
        listed.put(id, null);
        if (follows) host.subscribe("ha.entity." + id);
    }

    /** A button of the window, on the plugin's own thread. */
    synchronized void listChosen(boolean acts) {
        Panel panel = listPanel;
        if (stopped || panel == null) return;
        boolean disarms = listAlarm;
        closeList();
        if (acts && disarms) openPad(panel, "disarmed", false, panel.keySize);
        else if (acts && panel.lastMode != null) force(panel, true, panel.keySize);
        publish();
    }

    List<SensorList.Row> listRows() {
        List<SensorList.Row> rows = new ArrayList<SensorList.Row>();
        for (Map.Entry<String, Map<String, Object>> sensor : listed.entrySet()) rows.add(Sensors.row(sensor.getKey(), sensor.getValue(), texts));
        return rows;
    }

    private void updateList() { if (list != null) list.show(listRows()); }

    private void closeList() {
        if (list == null) return;
        forgetList();
        host.hideOverlay(LIST);
    }

    private void forgetList() {
        for (String id : listed.keySet()) host.unsubscribe("ha.entity." + id);
        listed.clear();
        list = null;
        listPanel = null;
    }

    private static int keySize(Object size) {
        try { return Math.max(44, Math.min(120, Math.round(Float.parseFloat(String.valueOf(size))))); }
        catch (NumberFormatException none) { return 56; }
    }

    private static void fail(Panel panel, String error) {
        panel.clearCode();
        panel.error = error;
        panel.errorUntil = System.currentTimeMillis() + ERROR_MS;
    }

    // ── Time ───────────────────────────────────────────────────────

    synchronized void tick(long now) {
        if (stopped) return;
        boolean changed = false;
        for (Panel panel : panels.values()) {
            if (panel.code.length() > 0 && now >= panel.codeUntil) { panel.clearCode(); changed = true; }
            if (panel.error != null && now >= panel.errorUntil) { panel.error = null; changed = true; }
            if (panel.lastMode != null && now >= panel.lastUntil) { panel.forget(); changed = true; }
        }
        changed |= house.tick(now);
        stillThere(now);
        if (pad != null && now >= padUntil) closePad();
        if (list != null && !listAlarm && now >= listUntil) closeList();
        if (changed) publish();
        if (retryAt > 0 && now >= retryAt) {
            retryAt = 0;
            readCards(); // Connects again once it has the cards.
        }
    }

    private synchronized void retrySoon() {
        if (retryAt == 0) retryAt = System.currentTimeMillis() + RECONNECT_MS;
    }

    /** Publishes now, or once the last change is old enough. Changes in between go out together. */
    private void publish() {
        if (stopped) return;
        updatePad();
        if (publishing) return;
        long wait = published + PUBLISH_MS - System.currentTimeMillis();
        if (wait <= 0 || wait > PUBLISH_MS) {
            publishNow();
            return;
        }
        publishing = true;
        timer.schedule(new Task() {
            @Override void work() {
                publishing = false;
                publishNow();
            }
        }, wait, TimeUnit.MILLISECONDS);
    }

    private void publishNow() {
        List<Object> list = new ArrayList<Object>();
        for (Panel panel : panels.values()) list.add(panel.data(texts));
        Map<String, Object> data = new HashMap<String, Object>();
        data.put("panels", list);
        if (house.placed()) data.put("house", house.data(texts));
        data.put("t", texts.all());
        published = System.currentTimeMillis();
        host.publishCardData("alarmo", data);
    }

    // ── Helpers ────────────────────────────────────────────────────

    private void language(Map<String, Object> settings) {
        Object chosen = settings.get("language");
        language = chosen instanceof String ? (String) chosen : "auto";
        // Until Home Assistant has said which language it speaks, the kiosk's own.
        texts = new Texts(language.equals("auto") ? Locale.getDefault().getLanguage() : language);
        if (!panels.isEmpty() || house.placed()) {
            speak();
            publish();
        }
    }

    interface Answer {
        void ok(Object data);
        void failed(String code);
    }

    /** Sends [message]. Nothing about it is logged: it can hold the code. */
    private void ask(Map<String, Object> message, final Answer answer) {
        try {
            host.haCall(message, new PluginHost.CommandCallback() {
                @Override public void onResult(boolean ok, Object data, String error) {
                    synchronized (AlarmoPanel.this) {
                        if (stopped) return;
                        if (ok) answer.ok(data);
                        else answer.failed(code(data, error));
                    }
                }
            });
        } catch (IllegalStateException busy) {
            answer.failed("busy");
        }
    }

    private static String code(Object data, String error) {
        Object code = data instanceof Map ? ((Map<?, ?>) data).get("code") : null;
        return code instanceof String ? (String) code : String.valueOf(error);
    }

    private static Map<String, Object> message(String type) {
        Map<String, Object> message = new HashMap<String, Object>();
        message.put("type", type);
        return message;
    }

    private static Map<String, Object> about(String name, Panel panel) {
        Map<String, Object> message = message(panel.backend.command(name));
        message.put("entity_id", panel.id);
        return message;
    }

    private static double number(Object value) { return value instanceof Number ? ((Number) value).doubleValue() : 0; }
    private static boolean same(Object a, Object b) { return a == null ? b == null : a.equals(b); }

    /** Work on the timer thread, where an escaped exception would silently end the schedule. */
    private abstract class Task implements Runnable {
        abstract void work();
        @Override public void run() {
            synchronized (AlarmoPanel.this) {
                if (stopped) return;
                try { work(); }
                catch (RuntimeException error) {
                    try { host.status("Alarmo: " + error.getClass().getSimpleName(), true); }
                    catch (RuntimeException ended) { /* The session is over. */ }
                }
            }
        }
    }
}
