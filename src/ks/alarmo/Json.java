// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON as maps, lists, strings, numbers, booleans and null, the shapes Kiosk Satellite hands to plugins. */
final class Json {
    private final String text;
    private int at;

    private Json(String text) { this.text = text; }

    /** Throws IllegalArgumentException for anything that is not one JSON value. */
    static Object parse(String text) {
        Json json = new Json(text);
        Object value = json.value(0);
        json.space();
        if (json.at != text.length()) throw json.wrong();
        return value;
    }

    static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        if (value instanceof Map) {
            char before = '{';
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                out.append(before);
                write(String.valueOf(entry.getKey()), out);
                out.append(':');
                write(entry.getValue(), out);
                before = ',';
            }
            out.append(before == '{' ? "{}" : "}");
        } else if (value instanceof Iterable) {
            char before = '[';
            for (Object item : (Iterable<?>) value) {
                out.append(before);
                write(item, out);
                before = ',';
            }
            out.append(before == '[' ? "[]" : "]");
        } else if (value instanceof String) {
            out.append('"');
            String words = (String) value;
            for (int i = 0; i < words.length(); i++) {
                char c = words.charAt(i);
                if (c == '"' || c == '\\') out.append('\\').append(c);
                else if (c == '\n') out.append("\\n");
                else if (c < ' ' || c == '\u2028' || c == '\u2029') out.append(String.format("\\u%04x", (int) c));
                else out.append(c);
            }
            out.append('"');
        } else if (value instanceof Double && ((Double) value) == Math.rint((Double) value) && Math.abs((Double) value) < 1e15) {
            // Kiosk Satellite can hand a whole number over as a double.
            out.append(((Double) value).longValue());
        } else {
            out.append(value);
        }
    }

    private Object value(int depth) {
        if (depth > 64) throw wrong();
        space();
        if (at >= text.length()) throw wrong();
        char c = text.charAt(at);
        if (c == '{') {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            at++;
            if (next('}')) return map;
            do {
                space();
                if (at >= text.length() || text.charAt(at) != '"') throw wrong();
                String key = string();
                if (!next(':')) throw wrong();
                map.put(key, value(depth + 1));
            } while (next(','));
            if (!next('}')) throw wrong();
            return map;
        }
        if (c == '[') {
            List<Object> list = new ArrayList<Object>();
            at++;
            if (next(']')) return list;
            do list.add(value(depth + 1)); while (next(','));
            if (!next(']')) throw wrong();
            return list;
        }
        if (c == '"') return string();
        if (word("true")) return true;
        if (word("false")) return false;
        if (word("null")) return null;
        int start = at;
        while (at < text.length() && "+-.0123456789eE".indexOf(text.charAt(at)) >= 0) at++;
        String number = text.substring(start, at);
        if (!number.matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][-+]?[0-9]+)?")) throw wrong();
        if (number.matches("-?[0-9]{1,18}")) return Long.valueOf(number);
        return new BigDecimal(number).doubleValue();
    }

    private String string() {
        StringBuilder out = new StringBuilder();
        at++;
        while (at < text.length()) {
            char c = text.charAt(at++);
            if (c == '"') return out.toString();
            if (c != '\\') { out.append(c); continue; }
            if (at >= text.length()) break;
            char escaped = text.charAt(at++);
            int plain = "\"\\/bfnrt".indexOf(escaped);
            if (plain >= 0) out.append("\"\\/\b\f\n\r\t".charAt(plain));
            else if (escaped == 'u' && at + 4 <= text.length()) {
                out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                at += 4;
            } else throw wrong();
        }
        throw wrong();
    }

    private void space() { while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) at++; }
    private boolean next(char c) {
        space();
        if (at >= text.length() || text.charAt(at) != c) return false;
        at++;
        return true;
    }
    private boolean word(String word) {
        if (!text.startsWith(word, at)) return false;
        at += word.length();
        return true;
    }
    private IllegalArgumentException wrong() { return new IllegalArgumentException("Not valid JSON near character " + (at + 1)); }
}
