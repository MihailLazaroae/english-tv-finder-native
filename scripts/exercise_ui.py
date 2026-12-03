"""Exercise the installed app through Android UI and retain observable evidence."""
import json
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

out = Path('evidence')
out.mkdir(exist_ok=True)
events = []

def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=35)

def snapshot(label):
    adb('shell', 'uiautomator', 'dump', '/sdcard/view.xml')
    xml = adb('shell', 'cat', '/sdcard/view.xml').decode()
    (out / (label + '.xml')).write_text(xml)
    (out / (label + '.png')).write_bytes(adb('exec-out', 'screencap', '-p'))
    root = ET.fromstring(xml)
    texts = [n.get('text') or n.get('content-desc') for n in root.iter('node')]
    texts = [t for t in texts if t]
    events.append({'seconds': time.monotonic(), 'screen': label, 'text': texts})
    print(label, json.dumps(texts, ensure_ascii=False), flush=True)
    return root

def tap(root, labels):
    for label in labels:
        for node in root.iter('node'):
            text = node.get('text') or node.get('content-desc') or ''
            if label.casefold() == text.casefold():
                coords = list(map(int, re.findall(r'\d+', node.get('bounds', ''))))
                if len(coords) == 4:
                    adb('shell', 'input', 'tap', str((coords[0] + coords[2]) // 2), str((coords[1] + coords[3]) // 2))
                    return True
    return False

try:
    time.sleep(20)
    root = snapshot('initial')
    tap(root, ['Accept all', 'Accept', 'I agree', 'Agree and close', 'Allow all'])
    time.sleep(10)
    root = snapshot('page')
    tap(root, ['Play', 'Play video', 'Watch live', 'Play Video'])
    time.sleep(10)
    root = snapshot('play-attempt')
    tap(root, ['Subtitles/CC turned on'])
    if not tap(root, ['CC · EN OFF']):
        raise RuntimeError('CC control not found')
    for index in range(10):
        time.sleep(3)
        root = snapshot('consent-' + str(index))
        tap(root, ['While using the app', 'Allow', 'Start now', 'Start', 'Share screen', 'Share entire screen', 'Entire screen', 'Share one app'])
    time.sleep(30)
    root = snapshot('cc-result')
    if not tap(root, ['CC · EN ON']):
        raise RuntimeError('Capture did not reach CC ON')
    time.sleep(3)
    root = snapshot('cc-off')
    assert any(n.get('text') == 'CC · EN OFF' for n in root.iter('node'))
    adb('shell', 'settings', 'put', 'system', 'accelerometer_rotation', '0')
    adb('shell', 'settings', 'put', 'system', 'user_rotation', '1')
    time.sleep(3)
    snapshot('landscape')
finally:
    (out / 'ui-events.json').write_text(json.dumps(events, indent=2, ensure_ascii=False))
    (out / 'logcat.txt').write_bytes(adb('logcat', '-d'))
    (out / 'crash.log').write_bytes(adb('logcat', '-d', '-b', 'crash'))
    print('UI exercise captures observations. Live playback and caption accuracy require review.')
