#!/usr/bin/env python3
"""Drive the verified Career Hub APK with real touchscreen events on a fresh CI emulator."""
import argparse
import hashlib
import json
import os
import re
import sqlite3
import subprocess
import tempfile
import time
import xml.etree.ElementTree as ET
from pathlib import Path

APP = 'com.aistudio.careerpilot.vynwkq'
ACTIVITY = APP + '/com.example.careerpilot.MainActivity'
DB = 'databases/careerpilot_database'
LAYOUT = '/sdcard/careerhub-touch-qa.xml'
DIALOG = 'Track New Opportunity'
OWNER = 'careerhub_device_local_v1'
TRACE = []


def adb(*args, timeout=25):
    return subprocess.check_output(['adb', *map(str, args)], timeout=timeout)


def mark(kind, **values):
    event = {'event': kind, **values}
    TRACE.append(event)
    print(json.dumps(event), flush=True)


def inspect(out):
    adb('shell', 'uiautomator', 'dump', LAYOUT, timeout=18)
    xml = adb('exec-out', 'cat', LAYOUT)
    (out / 'last-window.xml').write_bytes(xml)
    return ET.fromstring(xml).findall('.//node')


def matches(node, labels):
    if node.get('package') != APP:
        return False
    text = node.get('text', '')
    desc = node.get('content-desc', '')
    res = node.get('resource-id', '').rsplit('/', 1)[-1]
    expected = {item.casefold() for item in labels}
    return any(value.casefold() in expected for value in (text, desc, res))


def coordinate(node):
    box = tuple(map(int, re.findall(r'\d+', node.get('bounds', ''))))
    if len(box) != 4:
        raise RuntimeError('Element has no usable screen bounds')
    x0, y0, x1, y1 = box
    if x1 - x0 < 3 or y1 - y0 < 3:
        raise RuntimeError('Element is outside its visible viewport')
    return (x0 + x1) // 2, (y0 + y1) // 2


def wait_for(out, labels, *, scroll=False, attempts=10):
    for index in range(attempts):
        try:
            nodes = inspect(out)
            for node in nodes:
                if matches(node, labels) and node.get('enabled') != 'false':
                    coordinate(node)
                    return node
        except (ET.ParseError, RuntimeError, subprocess.SubprocessError):
            pass
        if scroll and index + 1 < attempts:
            best = re.findall(rb'(\d+)x(\d+)', adb('shell', 'wm', 'size'))
            if not best:
                raise RuntimeError('Could not determine device dimensions')
            width, height = map(int, best[-1])
            adb('shell', 'input', 'touchscreen', 'swipe',
                width // 2, int(height * .77), width // 2, int(height * .32), 460)
        time.sleep(.40)
    raise RuntimeError(f'Expected Android element not visible: {labels}')


def touch_at(node, target):
    point = coordinate(node)
    adb('shell', 'input', 'touchscreen', 'tap', *point)
    mark('adb_touchscreen_tap', target=target, x=point[0], y=point[1])
    time.sleep(.48)


def touch(out, target, *labels, scroll=False):
    touch_at(wait_for(out, labels, scroll=scroll), target)


def enter(out, target, index, value):
    wait_for(out, [DIALOG])
    nodes = inspect(out)
    fields = [node for node in nodes if node.get('package') == APP and
              node.get('class') == 'android.widget.EditText' and node.get('enabled') == 'true']
    if len(fields) <= index:
        raise RuntimeError(f'Could not identify enabled text input #{index + 1}')
    touch_at(fields[index], target)
    # Fixture strings are restricted to safe ASCII and have no shell metacharacters.
    if not value.isascii() or not value.isalnum():
        raise RuntimeError('Fixture may only contain synthetic alphanumeric characters')
    adb('shell', 'input', 'text', value)
    mark('fixture_text_entered', field=target, characters=len(value))
    keyboard = adb('shell', 'dumpsys', 'input_method').decode(errors='replace')
    if re.search(r'\bmInputShown=true\b', keyboard):
        adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')
        mark('ime_hidden_with_back_key', after=target)
        time.sleep(.42)
    wait_for(out, [DIALOG])


def screenshot(out, name):
    data = adb('exec-out', 'screencap', '-p')
    if not data.startswith(b'\x89PNG\r\n\x1a\n'):
        raise RuntimeError('Android screenshot was not a PNG')
    (out / name).write_bytes(data)


def launch(out):
    adb('shell', 'am', 'start', '-W', '-n', ACTIVITY)
    wait_for(out, ['career_hub_dashboard_heading', 'More', 'nav_hub'])
    mark('android_launcher_activity_ready', activity=ACTIVITY)


def open_applications(out):
    touch(out, 'More', 'nav_hub', 'More')
    touch(out, 'Applications', 'hub_item_applications', 'Applications', scroll=True)
    wait_for(out, ['Job Application CRM', 'application_tracker', 'Add Job', 'add_application_button'])


def check_storage(company, role):
    # The process is stopped before copying the database and its WAL, so this is a
    # consistent on-disk snapshot, not a view-model or test fake.
    with tempfile.TemporaryDirectory() as directory:
        path = Path(directory) / 'db'
        names = adb('shell', 'run-as', APP, 'ls', 'databases').decode().splitlines()
        for suffix in ('', '-wal'):
            if suffix and 'careerpilot_database' + suffix not in names:
                continue
            Path(str(path) + suffix).write_bytes(adb('exec-out', 'run-as', APP, 'cat', DB + suffix))
        with sqlite3.connect(path) as db:
            rows = db.execute(
                'SELECT userId, roleTitle, stage FROM job_applications WHERE company=?', (company,)
            ).fetchall()
            assert rows == [(OWNER, role, 'APPLIED')], f'Expected one local application; got {rows!r}'
            events = db.execute(
                'SELECT COUNT(*) FROM analytics_events WHERE userId=? AND eventName=? AND detail LIKE ?',
                (OWNER, 'Job Application Added', '%' + company + '%')
            ).fetchone()[0]
            assert events == 1, f'Expected one application-added event; got {events}'
    mark('stopped_process_sqlite_verification', row_count=len(rows), add_event_count=events,
         storage_scope='device-only fixture')


def run(apk, out):
    if os.environ.get('CI') != 'true':
        raise RuntimeError('Refusing to touch a device outside CI')
    devices = adb('devices').decode().splitlines()[1:]
    attached = [row.split() for row in devices if row.split()]
    if len(attached) != 1 or not attached[0][0].startswith('emulator-') or attached[0][1] != 'device':
        raise RuntimeError('Require exactly one fresh Android emulator; no physical device')
    if adb('shell', 'getprop', 'ro.kernel.qemu').strip() != b'1':
        raise RuntimeError('QEMU flag absent; no test performed')
    apk_sha = hashlib.file_digest(apk.open('rb'), 'sha256').hexdigest()
    mark('verified_debug_apk', source_run=51284246759, source_artifact=17643000543,
         source_head='27732553f7c4167ab78ae371e4935029993a6f27', apk_sha256=apk_sha)
    adb('install', '-r', '-g', apk, timeout=70)
    if adb('shell', 'pm', 'clear', APP).strip() != b'Success':
        raise RuntimeError('Could not initialize a clean test application')
    company = 'TouchQACareerHub'
    role = 'SyntheticAndroidEngineer'
    launch(out)
    open_applications(out)
    touch(out, 'Add Job', 'add_application_button', 'Add Job')
    enter(out, 'Company field', 0, company)
    enter(out, 'Role field', 1, role)
    screenshot(out, 'real-touch-before-save.png')
    touch(out, 'Save to Pipeline', 'application_save_button', 'Save to Pipeline')
    wait_for(out, [company], scroll=True)
    screenshot(out, 'real-touch-first-visible-row.png')
    mark('visible_application', company=company, phase='after-real-save-tap')

    adb('shell', 'am', 'force-stop', APP)
    mark('android_process_forced_stopped', after='first-visible-row')
    check_storage(company, role)
    launch(out)
    open_applications(out)
    node = wait_for(out, [company], scroll=True)
    same_visible = [other for other in inspect(out) if matches(other, [company])]
    assert len(same_visible) == 1, f'Expected one visible job after cold restart, got {len(same_visible)}'
    mark('cold_restart_visible_application', exact_text=company, matches=len(same_visible), center=coordinate(node))
    screenshot(out, 'real-touch-row-after-cold-relaunch.png')
    adb('shell', 'am', 'force-stop', APP)
    check_storage(company, role)
    mark('journey_passed', save_taps=1, data_scope='clean Android emulator only')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('apk', type=Path)
    parser.add_argument('out', type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    try:
        run(args.apk, args.out)
    finally:
        (args.out / 'touch-trace.json').write_text(json.dumps(TRACE, indent=2) + '\n')
