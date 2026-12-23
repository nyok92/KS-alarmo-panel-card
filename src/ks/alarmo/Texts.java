// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import java.util.HashMap;
import java.util.Map;

/** The card's own words. State names come from Kiosk Satellite, which already translates them. */
final class Texts {
    private static final String[][] WORDS = {
        // key, English, French
        {"armed_away", "Away", "Absent"},
        {"armed_home", "Home", "Présent"},
        {"armed_night", "Night", "Nuit"},
        {"armed_vacation", "Vacation", "Vacances"},
        {"armed_custom_bypass", "Custom", "Personnalisé"},
        {"disarmed", "Disarmed", "Désarmé"},
        {"disarm", "Disarm", "Désarmer"},
        {"skip_delay", "Skip delay", "Sans délai"},
        {"force", "Bypass sensors", "Ignorer capteurs"},
        {"blocking", "Open sensors prevent arming", "Des capteurs ouverts empêchent l'armement"},
        {"triggered", "Triggered by", "Déclenchée par"},
        {"bypassed", "Bypassed sensors", "Capteurs ignorés"},
        {"force_retry", "Arm anyway", "Armer quand même"},
        {"invalid", "Wrong code", "Code incorrect"},
        {"required", "Enter the code first", "Saisissez d'abord le code"},
        {"denied", "Not possible right now", "Action impossible pour le moment"},
        {"failed", "Home Assistant did not answer", "Home Assistant n'a pas répondu"},
        {"see_sensors", "Show the sensors", "Voir les capteurs"},
        {"close", "Close", "Fermer"},
        {"open", "Open", "Ouvert"},
        {"closed", "Closed", "Fermé"},
        {"detected", "Detected", "Détecté"},
        {"clear", "Clear", "RAS"},
        {"on", "On", "Actif"},
        {"off", "Off", "Inactif"},
        {"unavailable", "Unavailable", "Indisponible"},
        {"code", "Code", "Code"},
        {"no_entity", "Choose an alarm entity in the card's settings", "Choisissez une entité d'alarme dans les réglages de la carte"},
        {"no_alarmo", "The alarm integration is not available in Home Assistant", "L'intégration d'alarme est indisponible dans Home Assistant"},
        {"not_alarmo", "This entity is not from Alarmo or House Modes & Alarm Center", "Cette entité ne vient ni d'Alarmo ni de House Modes & Alarm Center"},
        {"offline", "Alarm unavailable", "Alarme indisponible"},
    };

    private final Map<String, Object> words = new HashMap<String, Object>();

    Texts(String language) {
        int column = language != null && language.toLowerCase(java.util.Locale.ROOT).startsWith("fr") ? 2 : 1;
        for (String[] row : WORDS) words.put(row[0], row[column]);
    }

    String get(String key) { return (String) words.get(key); }
    Map<String, Object> all() { return words; }
}
