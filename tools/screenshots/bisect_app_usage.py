#!/usr/bin/env python3
"""Binary-search App usage view creation against one booted test emulator."""
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
import xml.etree.ElementTree as ET

import capture as c

GOOD = 'a5c71675e1c57eb8a674dad06ec5c8c688974df6'
BAD = '023b6f209ecd47bf3dd2158729327d5fc054a2ac'
FIRST = '29131e7fe5a6112094b7f968071f623aa1018a90'
ROOT = Path(c.ROOT)
OUT = Path(c.OUT) / 'bisect'
TARGET = 'bottom_menu_app_data_usage'
EMPTY = 'INCONCLUSIVE'
MARKER = re.compile(r'\bAppDataUsageFragment:\s+onCreateView:\s+(true|false)\s*$', re.M)


def git(*args, cwd=ROOT):
    return subprocess.check_output(['git', *args], cwd=cwd, text=True).strip()


def built_apk(sha, checkout, dest):
    git('checkout', '--detach', sha, cwd=checkout)
    assert sha == git('rev-parse', 'HEAD', cwd=checkout)
    (checkout / 'local.properties').write_text(f"sdk.dir={os.environ['ANDROID_HOME']}\n")
    with (dest / 'build.txt').open('w') as f:
        process = subprocess.run(['./gradlew', ':app:assembleDebug', '--console=plain'],
                                 cwd=checkout, stdout=f, stderr=subprocess.STDOUT, timeout=420)
    if process.returncode:
        raise RuntimeError('assembleDebug failed; see build.txt')
    files = list((checkout / 'app/build/outputs/apk/debug').glob('*.apk'))
    if len(files) != 1:
        raise RuntimeError(f'expected one APK, found {len(files)}')
    (dest / 'apk-source-sha.txt').write_text(sha + '\n')
    with files[0].open('rb') as f:
        (dest / 'apk-sha256.txt').write_text(hashlib.file_digest(f, 'sha256').hexdigest() + '\n')
    return files[0]


def tree(dest, name):
    xml = c.fresh_ui_xml()
    (dest / f'{name}.xml').write_text(xml)
    try:
        return [n for n in ET.fromstring(xml).iter('node') if n.get('package') == c.PKG]
    except ET.ParseError:
        return []


def suffix(n):
    return n.get('resource-id', '').rsplit('/', 1)[-1]


def tap_id(items, wanted):
    for n in items:
        if suffix(n) == wanted:
            match = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', ''))
            if match:
                x1, y1, x2, y2 = map(int, match.groups())
                if x2 > x1 and y2 > y1:
                    result = c.adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))
                    return result.returncode == 0
    return False


def persisted_result(route, apk, dest):
    c.adb('uninstall', c.PKG)  # clear app data and signatures between historical APKs
    install = c.adb('install', str(apk))
    (dest / 'install.txt').write_text((install.stdout or '') + (install.stderr or ''))
    if install.returncode or 'Success' not in (install.stdout or ''):
        return EMPTY, 'APK install failed'
    c.adb('logcat', '-b', 'all', '-c')
    c.shell(f'appops set {c.PKG} GET_USAGE_STATS allow')
    c.shell(f'appops set {c.PKG} SCHEDULE_EXACT_ALARM allow')
    c.shell(f'pm grant {c.PKG} android.permission.READ_PHONE_STATE')
    c.shell(f'pm grant {c.PKG} android.permission.POST_NOTIFICATIONS')
    try:
        if not c.open_app():
            return EMPTY, 'normal launcher did not reach the app'
        if not c.in_app() and not c.walk_onboarding(max_steps=5):
            return EMPTY, 'onboarding did not reach the bottom bar'
        c.dismiss_sheets()
        nodes = tree(dest, 'before')
        if route == 'setup':
            if not tap_id(nodes, 'bottom_menu_setup'):
                return EMPTY, 'Setup tab unavailable'
            time.sleep(2)
            nodes = tree(dest, 'after-setup')
            if not any(suffix(n) == 'bottom_menu_setup' and n.get('selected') == 'true' for n in nodes):
                return EMPTY, 'Setup tab selection not confirmed'
        if any(suffix(n) == TARGET and n.get('selected') == 'true' for n in nodes):
            return EMPTY, 'App usage already selected before tap'
        since = c.shell("date '+%m-%d %H:%M:%S.000'").strip()
        if not since or not tap_id(nodes, TARGET):
            return EMPTY, 'App usage tab missing or tap failed'
        time.sleep(5)
        picked = tree(dest, 'after')
        log = c.adb('logcat', '-d', '-T', since)
        trace = log.stdout or ''
        (dest / 'after-tap.txt').write_text(trace)
        if log.returncode:
            return EMPTY, 'post-tap log unavailable'
        match = MARKER.search(trace)
        if match:
            return 'GOOD', match.group(0).strip()
        crash = c.adb('logcat', '-b', 'crash', '-d', '-T', since).stdout or ''
        selected = any(suffix(n) == TARGET and n.get('selected') == 'true' for n in picked)
        titled = any((n.get('text') or n.get('content-desc') or '').strip().casefold() == 'app usage'
                     and ('toolbar' in suffix(n) or 'appbar' in suffix(n)) for n in picked)
        callback_crash = 'AppDataUsageFragment.onDataLoaded' in crash
        if selected or titled or callback_crash:
            return 'BAD', 'no onCreateView after verified App usage selection' if not callback_crash else 'no onCreateView; onDataLoaded crashed after tap'
        return EMPTY, 'tap sent but App usage selection not confirmed'
    finally:
        crash = c.adb('logcat', '-b', 'crash', '-d').stdout or ''
        (dest / 'crash.txt').write_text(crash)
        for line in crash.splitlines()[:5]:
            print('crash:', line, flush=True)
        (dest / 'events.txt').write_text(c.adb('logcat', '-b', 'events', '-d').stdout or '')
        (dest / 'full.txt').write_text(c.adb('logcat', '-d').stdout or '')


def main():
    os.environ['CAPTURE_BASELINE_APP_USAGE'] = '1'
    OUT.mkdir(parents=True, exist_ok=True)
    ordered = [GOOD, *git('rev-list', '--reverse', '--ancestry-path', f'{GOOD}..{BAD}').splitlines()]
    assert len(ordered) == len(set(ordered)) and ordered[-1] == BAD and FIRST in ordered
    assert git('rev-list', '--count', '--merges', f'{GOOD}..{BAD}') == '0', 'range must be linear'
    c.wait_ready()
    c.prepare_emulator()
    c.shell('cmd uimode night no')
    results = {}
    with tempfile.TemporaryDirectory(prefix='app-usage-bisect-') as d:
        checkout = Path(d) / 'source'
        git('worktree', 'add', '--detach', str(checkout), GOOD)

        def test(i, route):
            sha = ordered[i]
            key = (route, i)
            if key not in results:
                print(f'Testing {sha} ({route})', flush=True)
                dest = OUT / f'{sha[:7]}-{route}'
                dest.mkdir()
                try:
                    apk = built_apk(sha, checkout, dest)
                    results[key] = persisted_result(route, apk, dest)
                except (RuntimeError, OSError, subprocess.SubprocessError) as e:
                    results[key] = EMPTY, str(e)
                print(sha, route, *results[key], flush=True)
                with (OUT / 'bisect-progress.tsv').open('a') as progress:
                    progress.write('\t'.join((sha, route, *results[key])) + '\n')
            return results[key][0]

        try:
            route = 'direct'
            first = ordered.index(FIRST)
            last = len(ordered)-1
            test(first, route)  # requested first probe, before checking both controls
            lo, hi = 0, last
            controls = test(lo, route), test(hi, route)
            if controls != ('GOOD', 'BAD'):
                route = 'setup'
                test(first, route)
                controls = test(lo, route), test(hi, route)
            if controls != ('GOOD', 'BAD'):
                verdict = 'INCONCLUSIVE: same-path endpoint controls did not reproduce GOOD and BAD'
            else:
                pivot = test(first, route)
                if pivot == 'GOOD':
                    lo = first
                elif pivot == 'BAD':
                    hi = first
                while hi-lo > 1:
                    mid = (lo+hi)//2
                    candidates = sorted(range(lo+1, hi), key=lambda i: abs(i-mid))
                    candidate = next((i for i in candidates if results.get((route, i), (None,))[0] != EMPTY), None)
                    if candidate is None:
                        break
                    observed = test(candidate, route)
                    if observed == 'GOOD':
                        lo = candidate
                    elif observed == 'BAD':
                        hi = candidate
                verdict = (f'First BAD: {ordered[hi]} (previous GOOD: {ordered[lo]}, route: {route})'
                           if hi-lo == 1 else f'INCONCLUSIVE: between GOOD {ordered[lo]} and BAD {ordered[hi]}, route: {route}')
        finally:
            git('worktree', 'remove', '--force', str(checkout))
    lines = ['SHA\tRoute\tResult\tEvidence']
    for (route, i), (result, reason) in sorted(results.items(), key=lambda item: (item[0][1], item[0][0])):
        lines.append(f'{ordered[i]}\t{route}\t{result}\t{reason}')
    lines += ['', verdict]
    summary = '\n'.join(lines) + '\n'
    (OUT / 'bisect-summary.txt').write_text(summary)
    print(summary, flush=True)
    if os.environ.get('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'], 'a') as f:
            f.write('```text\n' + summary + '```\n')
    return int(not verdict.startswith('First BAD:'))


if __name__ == '__main__':
    raise SystemExit(main())
