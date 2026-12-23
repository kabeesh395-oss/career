#!/usr/bin/env python3
"""Record the actual no-key interview flow on a clean CI Android emulator."""
import argparse
import json
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ElementTree
from pathlib import Path

PACKAGE = 'com.aistudio.careerpilot.vynwkq'
REMOTE_VIDEO = '/sdcard/career-hub-demo.mp4'
REMOTE_LAYOUT = '/sdcard/career-hub-demo.xml'


def adb(*args, timeout=15):
    return subprocess.check_output(['adb', *args], timeout=timeout)


def layout():
    adb('shell', 'uiautomator', 'dump', REMOTE_LAYOUT)
    blob = adb('exec-out', 'cat', REMOTE_LAYOUT)
    return ElementTree.fromstring(blob).findall('.//node')


def locate(nodes, query, exact=False):
    query = query.casefold()
    for node in nodes:
        labels = [node.get(key, '').casefold() for key in ('text', 'content-desc', 'resource-id')]
        if any(query == label if exact else query in label for label in labels):
            coordinates = [int(v) for v in re.findall(r'\d+', node.get('bounds', ''))]
            if len(coordinates) != 4:
                continue
            x1, y1, x2, y2 = coordinates
            if x2 > x1 and y2 > y1:
                return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def screen_size():
    matches = re.findall(rb'(\d+)x(\d+)', adb('shell', 'wm', 'size'))
    return tuple(map(int, matches[-1]))


def find(query, *, exact=False, scroll=False, attempts=8):
    width, height = screen_size()
    for _ in range(attempts):
        try:
            position = locate(layout(), query, exact)
            if position:
                return position
        except (ElementTree.ParseError, subprocess.SubprocessError):
            pass
        if scroll:
            adb('shell', 'input', 'swipe', str(width // 2), str(int(height * .77)),
                str(width // 2), str(int(height * .31)), '420')
        time.sleep(.65)
    raise RuntimeError(f'Not visible: {query}')


def tap(query, **options):
    adb('shell', 'input', 'tap', *map(str, find(query, **options)))
    time.sleep(1)


def capture(out):
    if os.environ.get('CI') != 'true' or adb('shell', 'getprop', 'ro.kernel.qemu').strip() != b'1':
        raise RuntimeError('Recording is restricted to CI emulators.')
    out.mkdir(parents=True, exist_ok=True)
    find('career_hub_dashboard_heading', exact=True)
    marks = {}
    adb('shell', 'rm', '-f', REMOTE_VIDEO)
    with (out / 'forge-demo-recorder.log').open('wb') as log:
        recorder = subprocess.Popen(
            ['adb', 'shell', f'echo $$; exec screenrecord --size 540x960 --bit-rate 1200000 --time-limit 150 {REMOTE_VIDEO}'],
            stdout=subprocess.PIPE,
            stderr=log,
        )
        start = time.monotonic()
        guest_pid = recorder.stdout.readline().strip().decode()
        if not guest_pid.isdecimal():
            recorder.terminate()
            raise RuntimeError('Screen recorder did not start.')
        try:
            time.sleep(2)
            tap('More', exact=True)
            tap('Integrations', scroll=True)
            find('Offline mode', scroll=True, attempts=10)
            marks['no_key_setting'] = round(time.monotonic() - start, 2)
            (out / 'forge-demo-offline-setting.png').write_bytes(adb('exec-out', 'screencap', '-p'))
            time.sleep(3)

            adb('shell', 'input', 'keyevent', '4')
            tap('Interviews', exact=True)
            tap('Begin Conversational Probing Simulation', scroll=True)
            marks['interview_started'] = round(time.monotonic() - start, 2)
            tap('Insert Locking Sample', scroll=True)
            tap('Submit Response & Defend Decisions', scroll=True)
            find('Follow-up practice challenge', scroll=True, attempts=9)
            tap('Insert Failover Sample', scroll=True)
            tap('Submit Response & Defend Decisions', scroll=True)
            find('Offline practice estimate', scroll=True, attempts=9)
            marks['offline_feedback'] = round(time.monotonic() - start, 2)
            (out / 'forge-demo-offline-feedback.png').write_bytes(adb('exec-out', 'screencap', '-p'))
            time.sleep(5)
            (out / 'forge-demo-verified.json').write_text(json.dumps(marks, indent=2) + '\n')
        finally:
            subprocess.run(['adb', 'shell', 'kill', '-2', guest_pid], timeout=10, check=False)
            try:
                recorder.wait(timeout=10)
            except subprocess.TimeoutExpired:
                recorder.terminate()
            subprocess.run(['adb', 'pull', REMOTE_VIDEO, str(out / 'forge-demo-raw.mp4')],
                           timeout=20, check=False)
            subprocess.run(['adb', 'shell', 'rm', '-f', REMOTE_LAYOUT, REMOTE_VIDEO],
                           timeout=10, check=False)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output_directory', type=Path)
    capture(parser.parse_args().output_directory)
