# Alarmo Panel

An [Alarmo](https://github.com/nielsfaber/alarmo) card for the native dashboards of [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite), inspired by [alarmo-card](https://github.com/nielsfaber/alarmo-card).

- A button for each arm mode, with a green or red dot that says whether it is ready to arm
- A keypad in the card or in a popup that opens when a mode needs the code
- A countdown for exit and entry delays
- The sensors that block arming, triggered the alarm or are bypassed, with their state
- **Skip delay** and **Bypass sensors** for the next arming, and **Arm anyway** after a refusal
- An option to wake the screen and open a page of your choice when the alarm goes off
- Card texts in English and French

It needs Kiosk Satellite 2026.12.32 or later and the Alarmo integration in Home Assistant.

## Installation

### Community Plugins (Recommended)

Alarmo Panel is listed in [Community Plugins](https://kiosksatellite.com/plugins/). Use the button below to open it in your Kiosk Satellite and install it.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=nyok92/KS-alarmo-panel-card)

Or search for `Alarmo Panel` in **Settings > Plugin Manager > Browse plugins** in Kiosk Satellite.

### Manual

1. Open **Settings > Plugin Manager** in Kiosk Satellite and turn on **Enable Plugins**.
2. Choose **Add plugin**, paste `https://github.com/nyok92/KS-alarmo-panel-card` and choose **Preview**.
3. Review the plugin and choose **Trust and install**.

## Use

1. Turn the plugin on and add the **Alarmo** card, under **Controls**, to a native dashboard.
2. Pick the `alarm_control_panel` entity Alarmo created.
3. Type the code, then tap a mode.

## Settings

The plugin has these settings, for the whole kiosk:

| Setting | What it does |
| --- | --- |
| Card language | `auto` (the language of Home Assistant), `fr` or `en` |
| Wake the screen when the alarm goes off | Turns the screen on and closes the screensaver. Off by default |
| Page to open | What opens then, such as a view of a native dashboard. Empty stays on the current page |

Both answer the alarms that have a card on one of this kiosk's native dashboards. The page does not open over a code being typed, nor while Lockdown Mode is on. The plugin's **Try the alarm screen** action shows the result without setting off the alarm.

Each card has its own settings:

| Setting | What it does |
| --- | --- |
| Alarmo entity | The alarm to control |
| Name | Replaces the entity's name |
| Keypad | When a code is needed, always, in a popup or hidden |
| Key size | 44 to 120, 56 by default |
| Mode button height | 48 to 140, 64 by default |
| Arming options | Shows **Skip delay** and **Bypass sensors** |
| Blocking and triggering sensors | Shows the sensors that prevent arming or set off the alarm |
| Blocking sensors | Where the sensors that prevent arming show: in a popup or in the card |
| Triggering sensors | Where the sensors that set off the alarm show: in a popup or in the card |
| Bypassed sensors | Names them while the alarm is armed |
| Ready to arm indicator | A green or red dot on each mode |
| Modes shown | Which buttons show, their order, texts, icons and colors |

With **Keypad** set to **In a popup**, the card shows no keypad. Tap a mode, type the code in the popup and confirm with the check. The popup closes when Alarmo accepts the code, on a tap outside it or after a minute.

With **Blocking sensors** set to **In a popup**, a popup lists the open sensors when Alarmo refuses to arm. It follows their state, offers **Arm anyway** and closes on a tap outside it or after two minutes. It opens only on the kiosk that asked to arm, except with a text code, where it opens on every kiosk that has the card.

With **Triggering sensors** set to **In a popup**, a popup opens on every kiosk that has the card when the alarm goes off. It lists the sensors, offers **Disarm** and stays until it is closed or the alarm ends. It does not open over a code being typed. The card keeps a **Show the sensors** button to open it again.

**Modes shown** replaces the default list: only the modes you add have a button, in that order. A row for `arming`, `pending` or `triggered` only changes the text, icon and color of that state. **Show the button** limits a button to `disarmed` (the alarm is disarmed) or `armed` (any other state).

## Data and security

The plugin talks only to your Home Assistant, through Kiosk Satellite's connection. It sends nothing anywhere else.

Kiosk Satellite writes the arguments of plugin commands to its log. So a key sends a random token that changes after each digit, never the digit itself. The popup's keys go straight to the plugin and are not logged at all. The code is kept in memory only and is cleared when it is sent or after 30 seconds without a key press. For **Arm anyway**, the last arming code is kept for up to 5 minutes.

If Alarmo uses a **text** code, the card opens Kiosk Satellite's text dialog, where the code is **readable on screen** while you type it.

## Development

```sh
export ANDROID_HOME=/path/to/android-sdk
python3 tools/make_templates.py   # writes assets/cards/alarmo.json
python3 tools/test.py             # tests
python3 tools/build.py            # dist/alarmo-panel-<version>.zip
```

- `src/ks/alarmo/AlarmoPanel.java`: Home Assistant and the card's commands
- `src/ks/alarmo/Panel.java`: the state of one alarm and the data its card reads
- `src/ks/alarmo/Keypad.java`: the tokens of the keys
- `src/ks/alarmo/CodePad.java`: the keypad popup
- `src/ks/alarmo/SensorList.java`, `Sensors.java`: the popup of blocking or triggering sensors
- `src/ks/alarmo/Texts.java`: the English and French texts
- `tools/make_templates.py`: how the card looks. Do not edit the JSON file by hand

Publishing a GitHub release runs `.github/workflows/build.yml`, which builds the package and attaches it.

## Credits

- [alarmo-card](https://github.com/nielsfaber/alarmo-card) by nielsfaber (Apache-2.0). This card follows its features, mode order and icons. The code and the drawing were rewritten for Kiosk Satellite.
- [Alarmo](https://github.com/nielsfaber/alarmo) by nielsfaber, the Home Assistant integration the card controls.
- [Kiosk Satellite Community SDK](https://github.com/jxlarrea/kiosk-satellite-plugins) (Apache-2.0), the source of `sdk/`, the workflow and part of `tools/`.

This plugin is not affiliated with Alarmo or Kiosk Satellite.

## License

[Apache-2.0](LICENSE)
