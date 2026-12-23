# Changelog

Each version here has a [release](https://github.com/nyok92/KS-alarmo-panel-card/releases). Versions that were never released are part of the next one that was.

## 0.9.0 - 2026-12-23

### Added

- A **House Modes** card for House Modes & Alarm Center. It shows the current House Mode, changes it, and says why a mode was refused and which sensors are open. Changing the House Mode needs no code, even to disarm: read [House Modes card](README.md#house-modes-card) before you add it.

### Changed

- The plugin is now called **Alarm Panel** instead of Alarmo Panel. Its ID is the same, so it updates as usual and keeps its settings.

## 0.8.0 - 2026-12-23

### Added

- Support for [House Modes & Alarm Center](https://github.com/Ltek/house-modes-alarm-center), next to Alarmo. The plugin finds out by itself which one an alarm belongs to.

### Changed

- The **Alarmo actions** settings are now called **Alarm actions**.

## 0.7.0 - 2026-12-23

First release.

- An **Alarmo** card with a button for each arm mode, a ready to arm indicator, a countdown and the arming options **Skip delay** and **Bypass sensors**.
- A keypad in the card or in a popup.
- Blocking and triggering sensors in a popup or in the card, with **Arm anyway** and **Disarm**.
- When the alarm goes off, an option to wake the screen, open a page of your choice and keep it on screen.
- Alarmo's actions in the plugin's settings: change, add and delete them.
- Card texts in English and French.
