#!/usr/bin/env python3
"""Compile the plugin with its test, run it, and check that the templates match their generator."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

from android_sdk import android_platform

ROOT = Path(__file__).resolve().parents[1]
home = os.environ.get('JAVA_HOME')


def tool(name):
    return str(Path(home) / 'bin' / name) if home else name


sdk = Path(os.environ.get('ANDROID_HOME', os.environ.get('ANDROID_SDK_ROOT', str(Path.home() / 'android-sdk'))))
platform = str(android_platform(sdk))
cards = {p: p.read_bytes() for p in (ROOT / 'assets/cards').glob('*.json')}
subprocess.run([sys.executable, str(ROOT / 'tools/make_templates.py')], check=True)
if cards != {p: p.read_bytes() for p in (ROOT / 'assets/cards').glob('*.json')}:
    raise SystemExit('assets/cards was out of date and has been written again. Commit it.')
sources = [str(p) for folder in ('sdk/src', 'src', 'tests') for p in sorted((ROOT / folder).rglob('*.java'))]
(ROOT / 'build').mkdir(exist_ok=True)
with tempfile.TemporaryDirectory() as out:
    subprocess.run([tool('javac'), '-nowarn', '-encoding', 'UTF-8', '--release', '8', '-cp', platform, '-d', out, *sources], check=True)
    subprocess.run([tool('java'), '-ea', '-cp', os.pathsep.join([out, platform]), 'ks.alarmo.AlarmoPanelTest', str(ROOT / 'build/scenes.json')], check=True)
    subprocess.run([tool('java'), '-ea', '-cp', os.pathsep.join([out, platform]), 'ks.alarmo.ActionsTest'], check=True)
    subprocess.run([tool('java'), '-ea', '-cp', os.pathsep.join([out, platform]), 'ks.alarmo.HouseTest', str(ROOT / 'build/house.json')], check=True)
