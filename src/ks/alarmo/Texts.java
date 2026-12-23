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
        {"no_house", "House Modes & Alarm Center is not available in Home Assistant", "House Modes & Alarm Center est indisponible dans Home Assistant"},
        {"house_off", "House Modes are off, or none is set up, in House Modes & Alarm Center", "Les modes de la maison sont désactivés ou absents dans House Modes & Alarm Center"},
        {"house_title", "House Mode", "Mode de la maison"},
        {"house_unknown", "No House Mode", "Aucun mode"},
        {"house_none", "None of the modes in the card's settings exists", "Aucun des modes choisis dans les réglages de la carte n'existe"},
        {"house_changing", "Changing to %s…", "Passage à %s…"},
        {"house_ask", "Change the House Mode to %s?", "Passer la maison en mode %s ?"},
        {"house_ask_disarm", "%s disarms the alarm. Continue?", "%s désarme l'alarme. Continuer ?"},
        {"house_blocked", "%s not set: %s", "%s refusé : %s"},
        {"house_not_ready", "%s not set. Still open:", "%s refusé. Encore ouvert :"},
        {"house_not_armed", "%s: the alarm did not arm", "%s : l'alarme ne s'est pas armée"},
        {"house_delayed", "%s in %s min", "%s dans %s min"},
        {"house_failed", "%s could not be set", "%s n'a pas pu être activé"},
        {"shadow_changed", "Shadow: %s would be set. Nothing was changed", "Shadow : %s serait activé. Rien n'a changé"},
        {"shadow_delayed", "Shadow: %s would be set in %s min. Nothing was changed", "Shadow : %s serait activé dans %s min. Rien n'a changé"},
        {"shadow_refused", "Shadow: %s would be refused. Nothing was changed", "Shadow : %s serait refusé. Rien n'a changé"},
        {"offline", "Alarm unavailable", "Alarme indisponible"},
    };

    private final Map<String, Object> words = new HashMap<String, Object>();

    Texts(String language) {
        int column = language != null && language.toLowerCase(java.util.Locale.ROOT).startsWith("fr") ? 2 : 1;
        for (String[] row : WORDS) words.put(row[0], row[column]);
    }

    String get(String key) { return (String) words.get(key); }
    /** [key] with each %s replaced by the next of [values]. */
    String fill(String key, String... values) { return String.format(get(key), (Object[]) values); }
    Map<String, Object> all() { return words; }
}
