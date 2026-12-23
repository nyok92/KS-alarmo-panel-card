// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** A sensor's state from Home Assistant as a line of the window. */
final class Sensors {
    private static final List<String> OPENINGS = Arrays.asList("door", "garage_door", "window", "opening");
    private static final List<String> DETECTORS = Arrays.asList("motion", "moving", "occupancy", "presence", "vibration", "sound", "smoke", "gas", "carbon_monoxide", "moisture", "tamper");

    private Sensors() {}

    /** [payload] is what an entity subscription delivers, or null before its first event. */
    static SensorList.Row row(String id, Map<String, Object> payload, Texts texts) {
        Object raw = payload == null ? null : payload.get("attributes");
        Map<?, ?> attributes = raw instanceof Map ? (Map<?, ?>) raw : Collections.emptyMap();
        Object friendly = attributes.get("friendly_name");
        String name = friendly instanceof String ? (String) friendly : id.substring(id.indexOf('.') + 1).replace('_', ' ');
        String kind = String.valueOf(attributes.get("device_class"));
        if (payload == null) return new SensorList.Row(icon(attributes, kind), name, "", true);

        String state = "available".equals(payload.get("status")) ? String.valueOf(payload.get("state")) : "";
        boolean on = state.equals("on") || state.equals("open"), off = state.equals("off") || state.equals("closed");
        String words;
        if (state.isEmpty()) words = texts.get("unavailable");
        else if (!on && !off) words = state;
        else if (OPENINGS.contains(kind) || state.equals("open") || state.equals("closed")) words = texts.get(on ? "open" : "closed");
        else if (DETECTORS.contains(kind)) words = texts.get(on ? "detected" : "clear");
        else words = texts.get(on ? "on" : "off");
        return new SensorList.Row(off ? "mdi:check-circle" : icon(attributes, kind), name, words, !off);
    }

    private static String icon(Map<?, ?> attributes, String kind) {
        Object own = attributes.get("icon");
        if (own instanceof String && ((String) own).startsWith("mdi:")) return (String) own;
        if (kind.equals("door") || kind.equals("opening")) return "mdi:door-open";
        if (kind.equals("window")) return "mdi:window-open";
        if (kind.equals("garage_door")) return "mdi:garage-open";
        if (kind.equals("motion") || kind.equals("moving") || kind.equals("occupancy") || kind.equals("presence")) return "mdi:motion-sensor";
        return "mdi:alert-circle-outline";
    }
}
