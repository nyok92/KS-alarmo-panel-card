// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * The "Alarmo actions" part of the plugin's settings. Opening the page loads Alarmo's actions into the list. Nothing
 * goes back until someone presses Save, on the kiosk they press it: a fleet copies the list to every kiosk, so a list
 * that saved itself would create an action once for each of them.
 *
 * Work runs on a thread of its own, one job after another, because plugin callbacks have to return at once.
 */
class ActionSync {
    private final PluginHost host;
    private final ExecutorService jobs = Executors.newSingleThreadExecutor();
    private final Set<String> ended = Collections.synchronizedSet(new HashSet<String>());

    private volatile boolean stopped;
    private volatile String address = "";
    private volatile String token = "";
    /** The list as the settings hold it. */
    private volatile List<?> rows = Collections.emptyList();
    /** Alarmo's actions when the list was loaded, or null before that. Only the job thread writes it. */
    private volatile Map<?, ?> loaded;
    private Set<String> areas = Collections.emptySet();

    /** Where the actions are. Only the job thread uses it. */
    private Backend source = Backend.ALARMO;

    /** A save that waits for the person to agree to removals. */
    private String asking;
    private Actions.Plan asked;

    ActionSync(PluginHost host) { this.host = host; }

    void configure(Map<String, Object> settings) {
        address = text(settings.get("ha_url"));
        token = text(settings.get("ha_token"));
        rows = settings.get("actions") instanceof List ? (List<?>) settings.get("actions") : Collections.emptyList();
    }

    void stop() {
        stopped = true;
        jobs.shutdownNow();
    }

    /** Takes the settings events. Any other is ignored. */
    void onEvent(String event, final Map<String, Object> payload) {
        final String run = payload.get("run") instanceof String ? (String) payload.get("run") : null;
        if (event.equals("settings.page")) {
            if (Boolean.TRUE.equals(payload.get("open"))) job(null, new Job() {
                @Override public String work(String none) throws Exception {
                    // What someone has changed and not saved stays.
                    if (loaded == null || rows.equals(Actions.rows(loaded))) load();
                    return null;
                }
            });
        } else if (event.equals("settings.cancel") && run != null) {
            ended.add(run);
        } else if (event.equals("settings.confirm") && run != null) {
            job(run, new Job() {
                @Override public String work(String run) throws Exception {
                    if (!run.equals(asking)) return null;
                    Actions.Plan plan = asked;
                    asking = null;
                    asked = null;
                    return Boolean.TRUE.equals(payload.get("accepted")) ? send(run, plan) : "Nothing was saved.";
                }
            });
        } else if (event.equals("settings.button") && run != null) {
            final Object button = payload.get("id");
            job(run, new Job() {
                @Override public String work(String run) throws Exception {
                    if ("loadActions".equals(button)) return load();
                    if ("saveActions".equals(button)) return save(run);
                    if ("checkToken".equals(button)) return check();
                    return null;
                }
            });
        } else if (event.equals("settings.choices") && run != null) {
            job(run, new Job() {
                @Override public String work(String run) throws Exception {
                    if ("actions.area".equals(payload.get("key"))) {
                        find();
                        loadAreas();
                        return "The areas are up to date.";
                    }
                    loadServices();
                    return "The list is up to date.";
                }
            });
        }
    }

    /** The integration the cards on this kiosk use, or null if there is none yet. */
    Backend preferred() { return null; }

    private static final class Missing extends IOException {
        Missing() { super("Neither Alarmo nor House Modes & Alarm Center is available in Home Assistant."); }
    }

    /** Settles where the actions are: with the cards' alarm, else with the first integration that has one. */
    private void find() throws Exception {
        List<Backend> order = new ArrayList<Backend>(java.util.Arrays.asList(Backend.values()));
        Backend first = preferred();
        if (first != null) {
            order.remove(first);
            order.add(0, first);
        }
        Backend found = null;
        for (Backend backend : order) {
            Object entities;
            try { entities = ask(backend.command("entities")); }
            catch (Missing absent) { continue; }
            // One that was disabled since Home Assistant started still answers, with no entities.
            boolean active = entities instanceof List && !((List<?>) entities).isEmpty();
            if (found == null || active) found = backend;
            if (active) break;
        }
        if (found == null) throw new Missing();
        if (found != source) {
            // The list is from the other one. Saving it here would mix the two up.
            loaded = null;
            source = found;
        }
    }

    // ── Jobs ───────────────────────────────────────────────────────

    private String check() throws Exception {
        http().get("/api/");
        loadServices();
        return "Home Assistant accepted the token.";
    }

    /** Reads Alarmo's actions into the list, over anything changed there. */
    private String load() throws Exception {
        find();
        loadAreas();
        Map<?, ?> automations = map(ask(source.command("automations")));
        List<Object> next = Actions.rows(automations);
        if (!next.equals(rows)) {
            try { host.updateSettings(Collections.<String, Object>singletonMap("actions", next)); }
            catch (IllegalArgumentException large) { throw new IOException("There are more actions than this page can hold. Change them in Home Assistant."); }
            rows = next;
        }
        loaded = automations;
        if (!token.isEmpty()) {
            // The choices only help to edit. The list is right without them.
            try { loadServices(); } catch (IOException unreachable) { /* Check says why. */ }
        }
        return automations.size() > next.size()
            ? "Loaded the first " + next.size() + " of " + automations.size() + " actions."
            : "Loaded " + count(next.size()) + " from " + source.title + ".";
    }

    private String save(String run) throws Exception {
        if (loaded == null) throw new IOException("Load the actions first.");
        http();
        final Actions.Plan plan = Actions.plan(loaded, rows, areas);
        if (plan.size() == 0) return source.title + " already has these actions.";
        // Someone may have used Alarmo's own panel since.
        Map<?, ?> now = map(ask(source.command("automations")));
        for (String id : plan.touched) {
            if (!Json.write(sorted(now.get(id))).equals(Json.write(sorted(loaded.get(id))))) {
                throw new IOException("An action was changed in Home Assistant in the meantime. Load the actions again, then make your changes.");
            }
        }
        if (plan.removals.isEmpty()) return send(run, plan);
        StringBuilder names = new StringBuilder();
        for (String name : plan.removed) names.append("\n\u2022 ").append(name.length() > 60 ? name.substring(0, 60) : name);
        String question = source.title + " will no longer run:" + names;
        if (host.confirmSetup(run, "Delete " + count(plan.removals.size()) + "?", question.length() > 900 ? question.substring(0, 900) : question, "Delete")) {
            asking = run;
            asked = plan;
        }
        return null;
    }

    private String send(String run, Actions.Plan plan) throws Exception {
        HaHttp http = http();
        int done = 0;
        try {
            List<Map<String, Object>> all = new ArrayList<Map<String, Object>>(plan.updates);
            all.addAll(plan.removals);
            all.addAll(plan.creations);
            for (Map<String, Object> change : all) {
                host.setupResult(run, "running", "Saving " + (done + 1) + " of " + all.size());
                http.post(source.api("automations"), change);
                done++;
                // Alarmo names a new action after the second it was made in, and a second one would replace it.
                if (!change.containsKey("automation_id") && done < all.size()) pause();
            }
        } catch (IOException failed) {
            if (done == 0) throw failed;
            String shows = "";
            try { load(); shows = " The list shows what Home Assistant has now."; } catch (IOException unreachable) { loaded = null; }
            throw new IOException("Saved " + done + " of " + plan.size() + " changes. " + failed.getMessage() + shows);
        }
        load();
        List<String> parts = new ArrayList<String>();
        if (!plan.creations.isEmpty()) parts.add(plan.creations.size() + " created");
        if (!plan.updates.isEmpty()) parts.add(plan.updates.size() + " changed");
        if (!plan.removals.isEmpty()) parts.add(plan.removals.size() + " deleted");
        StringBuilder message = new StringBuilder("Saved to " + source.title + ": ");
        for (String part : parts) message.append(message.charAt(message.length() - 1) == ' ' ? "" : ", ").append(part);
        return message.append('.').toString();
    }

    void pause() throws InterruptedException { Thread.sleep(1_100); }

    // ── What the pickers offer ─────────────────────────────────────

    private void loadAreas() throws Exception {
        Map<?, ?> config = map(ask(source.command("config"))), found = map(ask(source.command("areas")));
        Map<?, ?> master = config.get("master") instanceof Map ? (Map<?, ?>) config.get("master") : Collections.emptyMap();
        boolean whole = Boolean.TRUE.equals(master.get("enabled")) && found.size() > 1;
        List<Map<String, Object>> choices = new ArrayList<Map<String, Object>>();
        Set<String> ids = new HashSet<String>();
        if (whole || found.size() <= 1) {
            String name = whole ? text(master.get("name")) : "";
            choices.add(choice("0", name.isEmpty() ? "Whole alarm" : name, null, null));
            ids.add("0");
        }
        for (Map.Entry<?, ?> entry : found.entrySet()) {
            String name = entry.getValue() instanceof Map ? text(((Map<?, ?>) entry.getValue()).get("name")) : "";
            choices.add(choice(String.valueOf(entry.getKey()), name.isEmpty() ? String.valueOf(entry.getKey()) : name, null, null));
            ids.add(String.valueOf(entry.getKey()));
        }
        areas = ids;
        host.setSettingChoices("actions.area", choices);
    }

    private void loadServices() throws Exception {
        HaHttp http = http();
        Object domains;
        try { domains = Json.parse(http.get("/api/services")); }
        catch (IllegalArgumentException wrong) { throw new IOException("Home Assistant's answer could not be read."); }
        List<Map<String, Object>> services = new ArrayList<Map<String, Object>>(), targets = new ArrayList<Map<String, Object>>();
        Set<String> known = new HashSet<String>();
        if (domains instanceof List) {
            for (Object item : (List<?>) domains) {
                if (!(item instanceof Map) || !(((Map<?, ?>) item).get("services") instanceof Map)) continue;
                String domain = String.valueOf(((Map<?, ?>) item).get("domain"));
                for (Object key : new TreeSet<Object>(((Map<?, ?>) ((Map<?, ?>) item).get("services")).keySet())) {
                    String service = domain + "." + key;
                    if (services.size() < 2000) services.add(choice(service, service, domain, null));
                    boolean notifies = domain.equals("notify") && !key.equals("send_message") || service.equals("telegram_bot.send_message");
                    if (notifies && known.add(service)) targets.add(choice(service, String.valueOf(key).replace("mobile_app_", "").replace('_', ' '), "Services", service));
                }
            }
        }
        // Rendering a template would be shorter, but Home Assistant answers a user who is not an administrator with the
        // same 401 as a wrong token, and counts it as a failed login.
        try {
            Object states = Json.parse(http.get("/api/states"));
            for (Object item : (List<?>) states) {
                Map<?, ?> state = (Map<?, ?>) item;
                String id = text(state.get("entity_id"));
                if (!id.startsWith("notify.")) continue;
                Object name = state.get("attributes") instanceof Map ? ((Map<?, ?>) state.get("attributes")).get("friendly_name") : null;
                String target = Actions.target("notify.send_message", id);
                if (known.add(target)) targets.add(choice(target, name instanceof String ? (String) name : id, "Entities", id));
            }
        } catch (RuntimeException unreadable) { /* The services are enough. */ }
        catch (IOException unreachable) { /* The services are enough. */ }
        host.setSettingChoices("actions.target", targets.size() > 2000 ? targets.subList(0, 2000) : targets);
        host.setSettingChoices("actions.steps.service", services);
    }

    private static Map<String, Object> choice(String id, String label, String group, String detail) {
        Map<String, Object> choice = new LinkedHashMap<String, Object>();
        choice.put("id", id);
        choice.put("label", label.length() > 120 ? label.substring(0, 120) : label);
        if (group != null) choice.put("group", group);
        if (detail != null && detail.length() <= 120) choice.put("detail", detail);
        return choice;
    }

    // ── Home Assistant ─────────────────────────────────────────────

    /** The connection for changes. Replaced in tests. */
    HaHttp http(String address, String token) throws IOException { return new HaHttp(address, token); }

    private HaHttp http() throws Exception {
        if (token.trim().isEmpty()) throw new IOException("Enter a Home Assistant token first.");
        String to = address.trim();
        if (to.isEmpty()) {
            Object config = null;
            try { config = ask("get_config"); } catch (IOException unknown) { /* Asked for below. */ }
            if (config instanceof Map) {
                to = text(((Map<?, ?>) config).get("internal_url"));
                if (to.isEmpty()) to = text(((Map<?, ?>) config).get("external_url"));
            }
            if (to.isEmpty()) throw new IOException("Enter the address of Home Assistant, such as http://192.168.1.10:8123.");
        }
        return http(to, token);
    }

    /** Reads over Kiosk Satellite's own connection. Only on the job thread: the answer comes on the plugin's. */
    private Object ask(String type) throws Exception {
        final Object[] answer = new Object[2];
        final CountDownLatch waiting = new CountDownLatch(1);
        for (int attempt = 1; ; attempt++) {
            try {
                Map<String, Object> message = new HashMap<String, Object>();
                message.put("type", type);
                host.haCall(message, new PluginHost.CommandCallback() {
                    @Override public void onResult(boolean ok, Object data, String error) {
                        answer[0] = data;
                        Object code = data instanceof Map ? ((Map<?, ?>) data).get("code") : null;
                        if (!ok) answer[1] = code instanceof String ? code : String.valueOf(error);
                        waiting.countDown();
                    }
                });
                break;
            } catch (IllegalStateException busy) {
                if (stopped || attempt == 5) throw new IOException("Kiosk Satellite is busy. Try again.");
                Thread.sleep(400);
            }
        }
        if (!waiting.await(35, TimeUnit.SECONDS)) throw new IOException("Home Assistant did not answer.");
        if (answer[1] == null) return answer[0];
        String error = (String) answer[1];
        if (Backend.missing(error.split(":")[0])) throw new Missing();
        if (error.startsWith("too_large")) throw new IOException("There are more actions than this page can hold. Change them in Home Assistant.");
        throw new IOException("Home Assistant could not be reached.");
    }

    // ── Helpers ────────────────────────────────────────────────────

    private interface Job {
        /** What to tell the person once it is done, or null to say nothing yet. */
        String work(String run) throws Exception;
    }

    private void job(final String run, final Job job) {
        try {
            jobs.execute(new Runnable() {
                @Override public void run() {
                    String state = "success", message;
                    try {
                        if (stopped || run != null && ended.contains(run)) return;
                        if (run != null) host.setupResult(run, "running", "Asking Home Assistant");
                        message = job.work(run);
                    } catch (InterruptedException end) {
                        return;
                    } catch (Actions.Refused refused) {
                        state = "error";
                        message = refused.getMessage();
                    } catch (IOException failed) {
                        state = "error";
                        // The platform's own messages can name hosts and files, which helps, and never the token.
                        message = failed.getMessage() == null ? "Home Assistant could not be reached." : failed.getMessage();
                    } catch (Exception broken) {
                        state = "error";
                        message = "Something went wrong (" + broken.getClass().getSimpleName() + ").";
                    }
                    if (run == null || message == null || stopped) return;
                    try { host.setupResult(run, state, message.length() > 1000 ? message.substring(0, 1000) : message); }
                    catch (RuntimeException over) { /* The session has ended. */ }
                }
            });
        } catch (RejectedExecutionException over) { /* The plugin has stopped. */ }
    }

    /** Maps in one order, so two answers can be compared as text. */
    private static Object sorted(Object value) {
        if (value instanceof Map) {
            Map<String, Object> out = new java.util.TreeMap<String, Object>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) out.put(String.valueOf(entry.getKey()), sorted(entry.getValue()));
            return out;
        }
        if (value instanceof List) {
            List<Object> out = new ArrayList<Object>();
            for (Object item : (List<?>) value) out.add(sorted(item));
            return out;
        }
        return value;
    }

    private static String count(int n) { return n + (n == 1 ? " action" : " actions"); }
    private static Map<?, ?> map(Object value) throws IOException {
        if (value instanceof Map) return (Map<?, ?>) value;
        // Home Assistant sends an empty object as {}, but be sure.
        if (value instanceof List && ((List<?>) value).isEmpty()) return Collections.emptyMap();
        throw new IOException("Home Assistant's answer could not be read.");
    }
    private static String text(Object value) { return value instanceof String ? (String) value : ""; }
}
