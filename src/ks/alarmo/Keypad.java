// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stand-ins for the digits of a keypad.
 *
 * Kiosk Satellite writes the arguments of every plugin command to its app log, and people paste that log into public
 * issues. So a key never sends its digit: it sends a random token only this object can read. The tokens change after
 * each digit, so the log does not even show whether a digit was used twice.
 */
final class Keypad {
    /** Tokens of the last few rounds stay valid, for a finger that is quicker than the card's redraw. */
    private static final int KEPT = 60;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final SecureRandom random = new SecureRandom();
    private final LinkedHashMap<String, Character> digits = new LinkedHashMap<String, Character>();
    private final String[] current = new String[10];

    Keypad() { rotate(); }

    void rotate() {
        for (int digit = 0; digit < 10; digit++) {
            byte[] bytes = new byte[8];
            random.nextBytes(bytes);
            StringBuilder token = new StringBuilder("t");
            for (byte b : bytes) token.append(HEX[(b >> 4) & 15]).append(HEX[b & 15]);
            current[digit] = token.toString();
            digits.put(current[digit], (char) ('0' + digit));
        }
        while (digits.size() > KEPT) digits.remove(digits.keySet().iterator().next());
    }

    /** The digit [token] stands for, or null. */
    Character digit(String token) { return digits.get(token); }

    /** The keys 1 to 9 in three rows, then 0 on its own, as the template draws them. */
    List<Object> rows() {
        List<Object> rows = new ArrayList<Object>();
        for (int row = 0; row < 3; row++) {
            List<Object> keys = new ArrayList<Object>();
            for (int column = 1; column <= 3; column++) keys.add(key(row * 3 + column));
            rows.add(keys);
        }
        return rows;
    }

    Map<String, Object> key(int digit) {
        Map<String, Object> key = new LinkedHashMap<String, Object>();
        key.put("label", String.valueOf(digit));
        key.put("token", current[digit]);
        return key;
    }
}
