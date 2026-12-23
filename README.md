# Alarm Panel

Alarm and House Modes cards for the native dashboards of [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite), inspired by [alarmo-card](https://github.com/nielsfaber/alarmo-card). It works with [Alarmo](https://github.com/nielsfaber/alarmo) and with [House Modes & Alarm Center](https://github.com/Ltek/house-modes-alarm-center).

- A button for each arm mode, with a green or red dot that says whether it is ready to arm
- A keypad in the card or in a popup that opens when a mode needs the code
- A countdown for exit and entry delays
- The sensors that block arming, triggered the alarm or are bypassed, with their state
- **Skip delay** and **Bypass sensors** for the next arming, and **Arm anyway** after a refusal
- An option to wake the screen and open a page of your choice when the alarm goes off
- Alarmo's actions, its notifications and automations, in the plugin's settings: change, add and delete them
- With House Modes & Alarm Center, a second card that shows and changes the House Mode
- Card texts in English and French

It needs Kiosk Satellite 2026.12.32 or later and one of these integrations in Home Assistant:

| Integration | What works |
| --- | --- |
| [Alarmo](https://github.com/nielsfaber/alarmo) | Everything here |
| [House Modes & Alarm Center](https://github.com/Ltek/house-modes-alarm-center) | Everything here, for its alarm partitions. The **House Modes** card adds its House Modes. The keypad of a physical panel is not shown |

The plugin finds out which integration an entity belongs to by itself. There is nothing to set. Where this page says Alarmo, it means either.

## Installation

### Community Plugins (Recommended)

Alarm Panel is listed in [Community Plugins](https://kiosksatellite.com/plugins/). Use the button below to open it in your Kiosk Satellite and install it.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=nyok92/KS-alarmo-panel-card)

Or search for `Alarm Panel` in **Settings > Plugin Manager > Browse plugins** in Kiosk Satellite.

### Manual

1. Open **Settings > Plugin Manager** in Kiosk Satellite and turn on **Enable Plugins**.
2. Choose **Add plugin**, paste `https://github.com/nyok92/KS-alarmo-panel-card` and choose **Preview**.
3. Review the plugin and choose **Trust and install**.

## Use

1. Turn the plugin on and add the **Alarmo** card, under **Controls**, to a native dashboard.
2. Pick the `alarm_control_panel` entity Alarmo or House Modes & Alarm Center created.
3. Type the code, then tap a mode.

With House Modes & Alarm Center, also add the **House Modes** card if you use its House Modes. It has no entity to pick.

## Settings

The plugin has these settings, for the whole kiosk:

| Setting | What it does |
| --- | --- |
| Card language | `auto` (the language of Home Assistant), `fr` or `en` |
| Wake the screen when the alarm goes off | Turns the screen on and closes the screensaver. Off by default |
| Page to open | What opens then, such as a view of a native dashboard. Empty stays on the current page |
| Keep the page on screen during the alarm | Holds off the screensaver and keeps the display on until the alarm ends. Off by default |
| Keep it for at most | 5 minutes to 12 hours, 60 minutes by default. Then the screensaver and the display follow their own settings again |

Both answer the alarms that have an **Alarmo** card on one of this kiosk's native dashboards. The page does not open over a code being typed, nor while Lockdown Mode is on. The plugin's **Try the alarm screen** action shows the result without setting off the alarm, and keeps the page for a minute if that is on.

While the page is kept, a display someone turns off comes back on. The plugin does not hold people on the page: they can still open another one. A native dashboard with **Return when idle** on goes back to its own view after its time, so turn that off on the dashboard you open, or let it return to the same view.

### Alarm actions

The **Alarm actions** group shows what Alarmo has under **Actions** in Home Assistant, or House Modes & Alarm Center under **Alarm Events**.

1. In Home Assistant, create a user for the kiosk that is not an administrator, log in as that user and create a long-lived access token under **Security** in its profile.
2. Paste the token in **Home Assistant token** and press **Check**. Fill in **Home Assistant address** if the check cannot find it.
3. Press **Load**. The list also loads when the settings open, unless it holds changes you have not saved.
4. Change, add or delete actions, then press **Save**. Only what you changed goes to Alarmo, and deleting asks first.

- Changes stay on the kiosk until you press **Save**. With fleet management, press it on one kiosk only.
- An action with several triggers, several notifications or a text over 512 characters is marked **Managed in Home Assistant**. Here you can rename, switch or delete it. The rest of it stays as it is.
- If an action was changed in Alarmo after the list was loaded, saving a change to it stops and asks you to load again.
- The page holds 32 actions.

### Alarmo card

Each card has its own settings:

| Setting | What it does |
| --- | --- |
| Alarm entity | The alarm to control |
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

### House Modes card

For House Modes & Alarm Center only. It shows the current House Mode and a button for each mode, with the names, icons and colors set in the integration.

> **Changing the House Mode needs no code.** House Modes & Alarm Center arms and disarms the alarm for a House Mode without asking for one, as with its own card. So anyone who can touch this card can disarm the alarm with a mode that disarms it. Leave those modes out with **Modes shown**, or do not add this card where that matters. Leaving a mode out only removes its button here: it is not a lock.

| Setting | What it does |
| --- | --- |
| Name | The small line above the mode |
| Current mode | Shows the mode at the top of the card |
| Time since the last change | Shows it next to the mode |
| Ask before changing | When the mode disarms the alarm, always or never. It prevents a touch by mistake, not an unwanted person |
| Buttons per row | 1 to 6, 3 by default |
| Button height | 48 to 140, 64 by default |
| Modes shown | Which buttons show, their order, texts, icons and colors. Type each mode's name as it is in Home Assistant. Empty shows them all |

- When a mode this kiosk asked for is refused, the card says why, and names the open sensors when they are the reason. Reasons that come from the integration are in English.
- The card cannot arm in spite of open sensors: the integration keeps that for administrators. Use **Arm anyway** on the Alarmo card.
- In **Shadow**, a button sets your own House Mode helper if the integration has one, and the card shows that helper's mode. Without one, the card says what would have happened and nothing changes.

## Data and security

The plugin talks only to your Home Assistant: through Kiosk Satellite's connection and, for changes to Alarmo's actions, directly at the address in its settings. It sends nothing anywhere else.

The token is optional. Alarmo accepts changes to its actions only with one, and Kiosk Satellite does not share its own with plugins. Kiosk Satellite masks it in the settings. The plugin never logs it and does not follow redirects with it. Over plain `http://` it crosses your network unencrypted, as Kiosk Satellite's own does. Anyone who can open the plugin's settings can change Alarmo's actions, so protect the kiosk's settings with a PIN.

Kiosk Satellite writes the arguments of plugin commands to its log. So a key sends a random token that changes after each digit, never the digit itself. The popup's keys go straight to the plugin and are not logged at all. The code is kept in memory only and is cleared when it is sent or after 30 seconds without a key press. For **Arm anyway**, the last arming code is kept for up to 5 minutes.

If Alarmo uses a **text** code, the card opens Kiosk Satellite's text dialog, where the code is **readable on screen** while you type it.

## Development

```sh
export ANDROID_HOME=/path/to/android-sdk
python3 tools/make_templates.py   # writes assets/cards
python3 tools/test.py             # tests
python3 tools/build.py            # dist/alarmo-panel-<version>.zip
```

- `src/ks/alarmo/AlarmoPanel.java`: Home Assistant and the card's commands
- `src/ks/alarmo/Backend.java`: the names each integration uses
- `src/ks/alarmo/Panel.java`: the state of one alarm and the data its card reads
- `src/ks/alarmo/House.java`: the House Mode, for the House Modes card
- `src/ks/alarmo/Keypad.java`: the tokens of the keys
- `src/ks/alarmo/CodePad.java`: the keypad popup
- `src/ks/alarmo/SensorList.java`, `Sensors.java`: the popup of blocking or triggering sensors
- `src/ks/alarmo/ActionSync.java`, `Actions.java`, `HaHttp.java`, `Json.java`: Alarmo's actions in the settings
- `src/ks/alarmo/StayAwake.java`: keeps the display on during an alarm
- `src/ks/alarmo/Texts.java`: the English and French texts
- `tools/make_templates.py`: how the cards look. Do not edit the JSON files by hand

Publishing a GitHub release runs `.github/workflows/build.yml`, which builds the package and attaches it.

## Changelog

See [CHANGELOG.md](CHANGELOG.md).

## Credits

- [alarmo-card](https://github.com/nielsfaber/alarmo-card) by nielsfaber (Apache-2.0). This card follows its features, mode order and icons. The code and the drawing were rewritten for Kiosk Satellite.
- [Alarmo](https://github.com/nielsfaber/alarmo) by nielsfaber and [House Modes & Alarm Center](https://github.com/Ltek/house-modes-alarm-center) by Ltek, the Home Assistant integrations the card controls.
- [Kiosk Satellite Community SDK](https://github.com/jxlarrea/kiosk-satellite-plugins) (Apache-2.0), the source of `sdk/`, the workflow and part of `tools/`.

This plugin is not affiliated with Alarmo, House Modes & Alarm Center or Kiosk Satellite.

## License

[Apache-2.0](LICENSE)
