# Alarmo Panel

Une carte [Alarmo](https://github.com/nielsfaber/alarmo) pour les native dashboards de [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite), inspirée d'[alarmo-card](https://github.com/nielsfaber/alarmo-card).

- Boutons de mode, avec un voyant vert ou rouge selon que le mode est prêt à armer
- Clavier dans la carte ou dans une fenêtre
- Compte à rebours des délais d'entrée et de sortie
- Capteurs bloquants, déclencheurs et ignorés, avec leur état
- Options « Sans délai » et « Ignorer capteurs », et « Armer quand même » après un refus

Il faut Kiosk Satellite 2026.12.32 ou plus récent et l'intégration Alarmo dans Home Assistant.

## Installation

<!-- Avant publication : remplacez VOTRE-COMPTE/VOTRE-DEPOT partout par votre dépôt. -->

### Community Plugins (recommandé)

Alarmo Panel figure dans [Community Plugins](https://kiosksatellite.com/plugins/). Le bouton l'ouvre dans votre Kiosk Satellite pour l'installer.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=VOTRE-COMPTE/VOTRE-DEPOT)

Ou cherchez `Alarmo Panel` dans **Settings > Plugin Manager > Browse plugins**.

### Manuelle

1. Ouvrez **Settings > Plugin Manager** dans Kiosk Satellite et activez **Enable Plugins**.
2. Choisissez **Add plugin**, collez `https://github.com/VOTRE-COMPTE/VOTRE-DEPOT` puis **Preview**.
3. Vérifiez le plugin et choisissez **Trust and install**.

## Données

Le plugin ne parle qu'à votre Home Assistant, par la connexion de Kiosk Satellite. Il n'envoie rien ailleurs. Il n'est affilié ni à Alarmo ni à Kiosk Satellite.

## Utilisation

1. Activez le plugin, puis ajoutez la carte **Alarmo** (groupe Controls) à un native dashboard.
2. Choisissez l'entité `alarm_control_panel` créée par Alarmo.
3. Tapez le code, puis le mode voulu.

**Modes affichés** remplace la liste par défaut : seuls les modes ajoutés ont un bouton, dans cet ordre. Une ligne `arming`, `pending` ou `triggered` ne change que le texte, l'icône et la couleur de cet état. **Bouton visible** limite un bouton à `disarmed` (alarme désarmée) ou `armed` (tout autre état).

## Réglages

Le plugin a un réglage, **Langue des textes** : `auto` (celle de Home Assistant), `fr` ou `en`. Chaque carte a les siens :

| Réglage | Effet |
| --- | --- |
| Entité Alarmo | L'alarme à piloter |
| Nom | Remplace le nom de l'entité |
| Clavier | Quand un code est requis, toujours visible, dans une fenêtre ou masqué |
| Taille des touches | De 44 à 120, 56 par défaut |
| Hauteur des boutons de mode | De 48 à 140, 64 par défaut |
| Options d'armement | Affiche « Sans délai » et « Ignorer capteurs » |
| Capteurs bloquants et déclencheurs | Affiche les capteurs qui empêchent l'armement ou ont déclenché l'alarme |
| Capteurs ignorés | Les signale quand l'alarme est armée |
| Voyant prêt à armer | Point vert ou rouge sur chaque mode |
| Modes affichés | Choix, ordre, textes, icônes et couleurs des boutons |

## Sécurité du code

Kiosk Satellite écrit les arguments des commandes de plugin dans son journal. Chaque touche envoie donc un jeton aléatoire, renouvelé après chaque chiffre, et jamais le chiffre. Le code reste en mémoire : il est effacé à l'envoi ou après 30 secondes sans appui. Pour « Armer quand même », le dernier code d'armement est gardé 5 minutes au plus.

Si Alarmo utilise un code **texte**, la carte ouvre la boîte de saisie de Kiosk Satellite, où le code est **visible à l'écran** pendant la frappe.

## Développement

```sh
export ANDROID_HOME=/chemin/vers/android-sdk
python3 tools/make_templates.py   # écrit assets/cards/*.json
python3 tools/test.py             # tests
python3 tools/build.py            # dist/alarmo-panel-<version>.zip
```

- `src/ks/alarmo/AlarmoPanel.java` : échanges avec Home Assistant et commandes de la carte
- `src/ks/alarmo/Panel.java` : état d'une alarme et données lues par la carte
- `src/ks/alarmo/Keypad.java` : jetons des touches
- `src/ks/alarmo/Texts.java` : textes français et anglais
- `tools/make_templates.py` : dessin de la carte et de sa fenêtre. Ne modifiez pas les JSON à la main

Publier une release GitHub lance `.github/workflows/build.yml`, qui construit et joint le paquet.

## Crédits

- [alarmo-card](https://github.com/nielsfaber/alarmo-card) de nielsfaber (Apache-2.0), dont cette carte reprend les fonctions, l'ordre des modes et leurs icônes. Le code et le dessin ont été réécrits pour Kiosk Satellite.
- [Alarmo](https://github.com/nielsfaber/alarmo) de nielsfaber, l'intégration Home Assistant que la carte pilote.
- [Kiosk Satellite Community SDK](https://github.com/jxlarrea/kiosk-satellite-plugins) (Apache-2.0), dont viennent le dossier `sdk/`, le workflow et une partie de `tools/`.

## Licence

[Apache-2.0](LICENSE)
