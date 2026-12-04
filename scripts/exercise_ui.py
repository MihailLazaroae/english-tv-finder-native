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

def captions(root):
    return [n.get('text') for n in root.iter('node')
            if n.get('content-desc') == 'Generated English captions' and n.get('text')]

try:
    time.sleep(20)
    root = snapshot('native-playback')
    assert any(n.get('content-desc') == 'TV playing' for n in root.iter('node')), 'Native TV not playing'
    assert tap(root, ['CC · EN OFF'])
    for index in range(10):
        time.sleep(3)
        root = snapshot('consent-' + str(index))
        if any(n.get('text') == 'CC · EN ON' for n in root.iter('node')):
            break
        tap(root, ['While using the app', 'Allow', 'Start now', 'Start', 'Share screen', 'Share entire screen', 'Entire screen', 'Share one app'])
    recognized = []
    for index in range(6):
        time.sleep(10)
        root = snapshot('recognition-' + str(index))
        recognized.extend(captions(root))
        if recognized:
            break
    assert recognized, 'No locally generated captions observed'
    assert tap(root, ['Ecran complet'])
    time.sleep(3)
    root = snapshot('fullscreen')
    if tap(root, ['Got it']):
        time.sleep(3)
        root = snapshot('fullscreen-confirmed')
    assert any(n.get('text', '').casefold() == 'ieșire ecran complet' for n in root.iter('node'))
    adb('shell', 'settings', 'put', 'system', 'accelerometer_rotation', '0')
    adb('shell', 'settings', 'put', 'system', 'user_rotation', '1')
    time.sleep(3)
    root = snapshot('landscape')
    started = time.monotonic()
    pid = adb('shell', 'pidof', 'ro.englishtv.finder').strip()
    samples = []
    for minute in range(31):
        if minute:
            time.sleep(max(0, started + minute * 60 - time.monotonic()))
        assert adb('shell', 'pidof', 'ro.englishtv.finder').strip() == pid, 'App restarted'
        root = snapshot('stability-' + str(minute))
        assert any(n.get('text') == 'CC · EN ON' for n in root.iter('node')), 'CC stopped'
        assert any(n.get('content-desc') == 'TV playing' for n in root.iter('node')), 'Player stalled'
        samples.append(dict(elapsed=time.monotonic()-started, generated_captions=captions(root)))
        (out / ('memory-' + str(minute) + '.txt')).write_bytes(adb('shell', 'dumpsys', 'meminfo', 'ro.englishtv.finder'))
    root = snapshot('before-stop')
    assert tap(root, ['CC · EN ON'])
    time.sleep(3)
    root = snapshot('cc-off')
    assert any(n.get('text') == 'CC · EN OFF' for n in root.iter('node'))
    assert not captions(root), 'Caption remains after CC off'
    (out / 'stability.json').write_text(json.dumps(dict(duration=time.monotonic()-started, samples=samples), indent=2))
finally:
    (out / 'ui-events.json').write_text(json.dumps(events, indent=2, ensure_ascii=False))
    logs = adb('logcat', '-d')
    (out / 'logcat.txt').write_bytes(logs)
    timings = [int(value) for value in re.findall(rb'word_end_to_ui_ms=(\\d+)', logs)]
    if timings:
        timings.sort()
        (out / 'latency.json').write_text(json.dumps(dict(
            method='Vosk word-end offset mapped to AudioRecord monotonic timestamp, then next UI animation callback; timestamp estimate, no independent acoustic ground truth',
            invalid_negative_count=len(all_timings)-len(timings), count=len(timings), median_ms=timings[len(timings)//2],
            p95_ms=timings[min(len(timings)-1, int(len(timings)*0.95))], max_ms=max(timings)), indent=2))
    (out / 'crash.log').write_bytes(adb('logcat', '-d', '-b', 'crash'))
