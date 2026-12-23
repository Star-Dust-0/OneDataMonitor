#!/usr/bin/env python3
"""Captures the README screenshots of OneDataMonitor on an Android emulator.

Every file in evidence/ is an adb screencap of the app running on the emulator;
nothing is drawn, mocked or retouched. Put this file at tools/screenshots/capture.py
on the branch, next to .github/workflows/screenshots.yml, and push the branch.
"""
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.onedatamonitor.app"
LAUNCH = f"{PKG}/com.drnoob.datamonitor.ui.activities.SetupActivity"
APK = os.environ.get("APK_PATH", "app-debug.apk")
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "evidence")
os.makedirs(OUT, exist_ok=True)

DEFAULT_LAUNCHER = "com.google.android.apps.nexuslauncher"
LAUNCHER = DEFAULT_LAUNCHER
MODE = "light"


def adb(*args, text=True):
    decoding = {"encoding": "utf-8", "errors": "replace"} if text else {}
    return subprocess.run(("adb",) + args, capture_output=True, text=text, check=False, **decoding)


def shell(cmd):
    return adb("shell", cmd).stdout or ""


def tap(x, y, pause=1.4):
    shell(f"input tap {int(x)} {int(y)}")
    time.sleep(pause)


def long_press(x, y, ms=1200):
    shell(f"input swipe {int(x)} {int(y)} {int(x)} {int(y)} {ms}")
    time.sleep(1.5)


def drag(x1, y1, x2, y2, ms=1200):
    shell(f"input swipe {int(x1)} {int(y1)} {int(x2)} {int(y2)} {ms}")
    time.sleep(1.5)


def size():
    m = re.search(r"(\d+)x(\d+)", shell("wm size"))
    return (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)


def dump_crash_log(tag="startup"):
    """Writes the crash buffer to evidence/logcat-crash-<tag>.txt, and returns whether it was empty."""
    data = (subprocess.run(("adb", "logcat", "-b", "crash", "-d"), capture_output=True, check=False).stdout or b"").decode("utf-8", "replace")
    path = os.path.join(OUT, f"logcat-crash-{tag}.txt")
    with open(path, "w") as f:
        f.write(data)
    print("crash log", tag, len(data), "bytes", flush=True)
    for line in data.splitlines()[:5]:
        print(f"  crash {tag}: {line}", flush=True)
    return data.strip()


SEEN_CRASHES = set()


def report_app_crashes(tag):
    """Save the raw theme log; return whether this app crashed in the current buffer."""
    data = dump_crash_log(tag)
    for block in re.split(r"(?m)^.*FATAL EXCEPTION:.*$", data)[1:]:
        if not re.search(rf"Process: {re.escape(PKG)}, PID: \d+", block):
            continue
        lines = [line.split("AndroidRuntime:", 1)[1].strip()
                 for line in block.splitlines() if "AndroidRuntime:" in line]
        lines = [line for line in lines if line]
        error = next((line for line in lines if not line.startswith(("Process:", "at "))),
                     "Unknown exception: see saved crash log")
        frame = next((line[3:] for line in lines if line.startswith("at com.drnoob.datamonitor.")),
                     next((line[3:] for line in lines if line.startswith("at ")), "unknown frame"))
        if block not in SEEN_CRASHES:
            SEEN_CRASHES.add(block)
            print(f"the app crashed: {error} at {frame}", file=sys.stderr, flush=True)
            print(f"::warning::App crashed during {tag}; see the screenshot artifact", flush=True)
    return bool(re.search(rf"Process: {re.escape(PKG)}, PID: \d+", data))


def dump_full_log(tag="startup"):
    # Logcat is not guaranteed to be valid UTF-8; decode with replacement so the
    # dump never dies on a stray byte.
    data = (subprocess.run(("adb", "logcat", "-d"), capture_output=True, check=False).stdout or b"").decode("utf-8", "replace")
    path = os.path.join(OUT, f"logcat-full-{tag}.txt")
    with open(path, "w") as f:
        f.write(data)
    print("full log", tag, len(data), "bytes", flush=True)


# Lines worth pulling out of the full log when a screen comes out empty: a failing
# inflate, a fragment that never attached, or a resource/theme error says which.
INTERESTING = re.compile(
    r"(inflate|Inflate|Fragment|fragment|ViewRoot|Choreographer|Resources\$NotFound|theme|Theme|"
    r"AndroidRuntime|E/|W/|Exception)")


def dump_warnings(tag):
    src = os.path.join(OUT, f"logcat-full-{tag}.txt")
    if not os.path.exists(src):
        return
    with open(src, errors="replace") as f:
        lines = [line for line in f if INTERESTING.search(line)]
    with open(os.path.join(OUT, f"logcat-view-warnings-{tag}.txt"), "w") as f:
        f.writelines(lines)
    print("view/inflate warnings", tag, len(lines), "lines", flush=True)


def fresh_ui_xml():
    # uiautomator can fail during activity recreation without overwriting the last dump.
    # Delete the previous dump first so stale App usage/Home labels can't validate a frame.
    result = adb("shell", "rm -f /sdcard/ui.xml && uiautomator dump /sdcard/ui.xml")
    if result.returncode or "dumped to" not in (result.stdout or ""):
        return ""
    return adb("exec-out", "cat", "/sdcard/ui.xml").stdout or ""


def visible_ui_content():
    try:
        return [node for node in ET.fromstring(fresh_ui_xml()).iter("node")
                if node.get("package") == PKG and node.get("bounds") not in (None, "[0,0][0,0]")]
    except ET.ParseError:
        return []


def app_usage_body_ready():
    ids = {node.get("resource-id", "").rsplit("/", 1)[-1] for node in visible_ui_content()}
    return {"current_session_total", "filter_app_usage"}.issubset(ids)


def chart_body_ready():
    if "MainActivity" not in focus_line() or PKG not in focus_line():
        return False
    labels = {node.get("text", "").strip().casefold() for node in visible_ui_content()}
    return {"mon", "sun"}.issubset(labels) and any("week" in label and "overview" in label for label in labels)


def dump_ui(tag):
    """Saves the uiautomator tree of the frame just captured as evidence/ui-<tag>.xml,
    plus a readable list of its labels, so an empty screenshot can be told apart from a
    screen whose text is merely invisible (wrong colours)."""
    xml = fresh_ui_xml()
    with open(os.path.join(OUT, f"ui-{tag}.xml"), "w") as f:
        f.write(xml)
    labels = []
    try:
        for node in ET.fromstring(xml).iter("node"):
            label = ((node.get("text") or "") + " " + (node.get("content-desc") or "")).strip()
            if label:
                labels.append(label)
    except ET.ParseError:
        pass
    with open(os.path.join(OUT, f"ui-{tag}.txt"), "w") as f:
        f.write(f"package={focused_package()}\n")
        f.write(f"focus={focus_line()}\n")
        f.write(f"labels={len(labels)}\n")
        for label in labels:
            f.write(label + "\n")
    print("ui dump", tag, len(labels), "labels", flush=True)


def activity_top(tag):
    """The activity/fragment state behind the frame, for a screen that came out empty."""
    data = shell("dumpsys activity top | head -80")
    with open(os.path.join(OUT, f"activity-top-{tag}.txt"), "w") as f:
        f.write(data)
    print("activity top", tag, len(data), "bytes", flush=True)


def component_package(line):
    match = re.search(r"([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)/[A-Za-z0-9_.$]+", line)
    return match.group(1) if match else ""


def choose_focus(windows, resumed=""):
    # dumpsys can report one mCurrentFocus per display. The first line can be the
    # background launcher on a different display even when the app is visibly resumed.
    focuses = [line.strip() for line in windows.splitlines() if "mCurrentFocus" in line]
    anr = next((line for line in focuses if "Application Not Responding:" in line), "")
    if anr:
        return anr
    visible = [line for line in focuses if component_package(line)]
    if len(visible) > 1 and resumed:
        current = component_package(resumed)
        match = next((line for line in reversed(visible) if component_package(line) == current), "")
        if match:
            return match
    return visible[-1] if visible else (focuses[-1] if focuses else "")


def focus_line():
    windows = shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -12")
    resumed = (shell("dumpsys activity activities | grep -m1 'topResumedActivity'")
               if windows.count("mCurrentFocus") > 1 else "")
    return choose_focus(windows, resumed)


def focused_package():
    """Package with a real foreground window; a resumed record alone is not proof."""
    return component_package(focus_line())


def shot_screen(name):
    """A screen of our own app: if it slipped behind the launcher, bring it back first.

    A dark-mode pass once captured the launcher for every screen; the frame is evidence of
    nothing if it does not show the app."""
    if focused_package() != PKG:
        print("app not in front before", name, "- reopening", flush=True)
        open_app()
        time.sleep(1.5)
    return shot(name)


def shot(name):
    """Saves <name>.png, tagged with the theme in use and, when the frame is not our app,
    with the foreground package, so a frame is never labelled as a screen it does not show."""
    dismiss_sheets()
    name = f"{name}-{MODE}"
    pkg = focused_package()
    if pkg and pkg != PKG:
        name = f"{name}--{pkg.split('.')[-1]}"
    path = os.path.join(OUT, f"{name}.png")
    data = subprocess.run(("adb", "exec-out", "screencap", "-p"), capture_output=True, check=False).stdout
    with open(path, "wb") as f:
        f.write(data)
    print("captured", name, len(data), "bytes", flush=True)
    # Every frame carries its own UI tree: if the picture is empty, the tree says whether
    # the screen has text that is invisible or no content at all.
    dump_ui(name)
    return path


def nodes():
    """Every visible node with a label and its centre, from a uiautomator dump."""
    xml = fresh_ui_xml()
    found = []
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return found
    for node in root.iter("node"):
        label = (node.get("text") or "") + " " + (node.get("content-desc") or "")
        bounds = node.get("bounds") or ""
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", bounds)
        if not m or not label.strip():
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        found.append((label.strip().lower(), (x1 + x2) // 2, (y1 + y2) // 2))
    return found


def norm(text):
    return re.sub(r"[\s\u00d7x]+", "", text.lower())


def find_norm(fragment):
    want = norm(fragment)
    for label, x, y in nodes():
        if want in norm(label):
            return x, y
    return None


def find(fragment):
    for label, x, y in nodes():
        if fragment.lower() in label:
            return x, y
    return None


def bottom_bar_rect():
    """The bottom navigation bar's on-screen rect, read from the uiautomator dump."""
    xml = fresh_ui_xml()
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None
    for node in root.iter("node"):
        if (node.get("resource-id") or "").endswith("bottomNavigationView"):
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
            if m:
                return tuple(int(v) for v in m.groups())
    return None


def tap_bottom_tab(index, count=4, pause=2.6):
    """Taps the index-th slot of the real bar, measured from its bounds.

    A fixed fraction of the screen height misses the bar entirely: on the Pixel 6 profile
    0.885 of the height lands above it, on the page, which is how four different tabs used
    to produce the same screenshot."""
    rect = bottom_bar_rect()
    if not rect:
        return False
    x1, y1, x2, y2 = rect
    tap(x1 + (x2 - x1) * (index + 0.5) / count, (y1 + y2) / 2.0, pause)
    return True


def tap_label(fragment, pause=1.6):
    hit = find(fragment)
    if hit:
        tap(hit[0], hit[1], pause)
        return True
    return False


def node_rect(pred):
    """The bounds of the first node whose text or content-desc satisfies pred.

    The overflow button has no text of its own, so a label search cannot find it; its
    content-desc ("More options") can."""
    xml = fresh_ui_xml()
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None
    for node in root.iter("node"):
        label = ((node.get("text") or "") + " " + (node.get("content-desc") or "")).strip().lower()
        if label and pred(label):
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
            if m:
                return tuple(int(v) for v in m.groups())
    return None


def tap_rect(rect, pause=1.8):
    if not rect:
        return False
    x1, y1, x2, y2 = rect
    tap((x1 + x2) / 2.0, (y1 + y2) / 2.0, pause)
    return True


def top_right_button():
    """The app bar's overflow button: the topmost clickable node in the right-hand strip.

    It carries no text and no content-desc on this app, so a label search never found it and
    a fixed corner tap landed too high above it."""
    xml = fresh_ui_xml()
    w, h = size()
    best = None
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None
    for node in root.iter("node"):
        if node.get("clickable") != "true":
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = (int(v) for v in m.groups())
        if x1 > w * 0.75 and y2 < h * 0.35 and (y2 - y1) < h * 0.15:
            if best is None or y1 < best[1]:
                best = (x1, y1, x2, y2)
    return best


def open_overflow():
    """Opens the top bar's overflow menu, where Settings now lives.

    Tapping the text "settings" never worked once Settings moved into the menu: the bar has
    no such label, so the whole settings branch was skipped without a word."""
    rect = node_rect(lambda l: "more options" in l or "overflow" in l) or top_right_button()
    if tap_rect(rect, 2.2):
        return True
    print("no clickable node in the top-right strip, tapping there anyway", flush=True)
    w, h = size()
    tap(w - 70, h * 0.22, 2.2)
    return True


def note_missing(what):
    print("NOT IN THE TREE:", what, flush=True)


def dismiss_dialogs():
    """Closes system permission dialogs without leaving the app."""
    for _ in range(3):
        if tap_label("allow", 1.6):
            continue
        if tap_label("ok", 1.0):
            continue
        if tap_label("cancel", 1.2):
            continue
        break


def dismiss_sheets():
    """Closes a bottom sheet that is covering the app.

    The battery-optimisation sheet opens on launch and has no button of its own - only a drag
    handle - so it sat over the content in every frame and swallowed the taps on the bottom bar,
    which is why four tabs produced one picture."""
    for _ in range(3):
        items = nodes()
        labels = [label for label, _, _ in items]
        battery = any(label in ("battery optimisation", "battery optimization") for label in labels)
        battery_cancel = next(((x, y) for label, x, y in items if label == "cancel"), None)
        if battery and battery_cancel:
            print("closing the emulator battery optimisation sheet with Cancel", flush=True)
            tap(*battery_cancel, pause=1.2)
            continue
        if not any("drag handle" in label for label in labels):
            return True
        print("a sheet is covering the app, closing it", flush=True)
        shell("input keyevent KEYCODE_BACK")
        time.sleep(1.5)
    return False


def in_app():
    """True when the app's own bottom bar is on screen, i.e. onboarding is behind us."""
    if (os.environ.get("CAPTURE_BASELINE_APP_USAGE") == "1"
            and focused_package() == PKG and bottom_bar_rect()):
        return True
    labels = [l for l, _, _ in nodes()]
    return any("diagnostic" in l for l in labels) and any("home" in l for l in labels)


def wait_ready():
    """A pass that starts while the image is still booting captures a blank window."""
    adb("wait-for-device")
    for _ in range(90):
        if shell("getprop sys.boot_completed").strip().startswith("1"):
            break
        time.sleep(2)
    shell("input keyevent 224")   # wake
    shell("wm dismiss-keyguard")
    time.sleep(2)
    print("booted, focus", focus_line(), flush=True)


def prepare_emulator():
    # The emulator is disposable. Log unsupported commands rather than hiding failures.
    for cmd in ("am kill-all", "pm trim-caches 4096M"):
        result = adb("shell", cmd)
        print("emulator preparation:", cmd, result.returncode, result.stdout, result.stderr, flush=True)


def suppress_background_anrs():
    for scope in ("global", "secure"):
        result = adb("shell", f"settings put {scope} anr_show_background 0")
        if result.returncode:
            print("anr notification setting unavailable:", scope, result.stderr, flush=True)


def startup_trace(point):
    focused = shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -8").strip()
    resumed = shell("dumpsys activity activities | grep -E 'ResumedActivity|topResumedActivity' | head -5").strip()
    print(f"startup {MODE} {point}:\n{focused or '(no focused window)'}\n"
          f"{resumed or '(no resumed activity)'}", flush=True)
    return focused


def open_app(tries=3):
    if PKG in focus_line() and "MainActivity" in focus_line():
        return True
    consecutive_anr = 0
    for attempt in range(1, tries + 1):
        suppress_background_anrs()
        anr_seen = False
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        start = adb("shell", f"am start -n {LAUNCH}")
        print("normal launch", attempt, start.returncode, start.stdout.strip(), start.stderr.strip(), flush=True)
        for elapsed in range(11):
            windows = shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | head -8").strip()
            focuses = [line for line in windows.splitlines() if "mCurrentFocus" in line]
            print(f"startup {MODE} attempt {attempt} +{elapsed}s: {windows}", flush=True)
            launcher_anr = next((entry for entry in focuses if re.search(
                r"Application Not Responding: (com\.google\.android\.apps\.nexuslauncher|com\.android\.launcher3)\b",
                entry)), None)
            if launcher_anr and not anr_seen:
                anr_seen = True
                package = re.search(r"Application Not Responding: (\S+?)[} ]", launcher_anr).group(1)
                close = next(((x, y) for label, x, y in nodes() if label == "close app"), None)
                if close:
                    print("closing ANR for the emulator launcher, not OneDataMonitor", flush=True)
                    tap(*close, pause=1.0)
                result = adb("shell", "am", "force-stop", package)
                print("emulator launcher ANR force-stop:", package, result.returncode, result.stderr, flush=True)
            elif not launcher_anr and any(f"{PKG}/" in focus for focus in focuses):
                startup_trace(f"attempt {attempt} app in foreground")
                return True
            elif any("permissioncontroller" in focus for focus in focuses):
                dismiss_dialogs()
            if elapsed < 10:
                time.sleep(1)
        startup_trace(f"attempt {attempt} timed out")
        consecutive_anr = consecutive_anr + 1 if anr_seen else 0
        if consecutive_anr >= 2:
            with open(os.path.join(OUT, f"emulator-anr-persistent-{MODE}.txt"), "w") as f:
                f.write("Launcher ANR blocked two consecutive launch attempts; fresh boot needed.\n")
            print("launcher ANR persisted for two attempts; stop this pass as inconclusive", flush=True)
            return False
    return False


def go_home():
    shell("input keyevent KEYCODE_HOME")
    time.sleep(2)


def resolve_launcher():
    """The HOME app on this image, which is not the same package on every emulator."""
    global LAUNCHER
    out = shell("cmd package resolve-activity --brief -a android.intent.action.MAIN "
                "-c android.intent.category.HOME")
    for line in out.splitlines():
        line = line.strip()
        if "/" in line and not line.startswith("priority") and " " not in line:
            LAUNCHER = line.split("/")[0]
    print("launcher", LAUNCHER, flush=True)
    return LAUNCHER


def reset_launcher():
    """Puts the home screen back to its default layout, so each widget stands alone."""
    shell(f"pm clear {LAUNCHER}")
    time.sleep(3)
    shell("input keyevent KEYCODE_HOME")
    time.sleep(2)


# The app opens the sheets that normally need an event - a finished download, a seeded
# history - when it is started with oneui_preview in a debug build.
PREVIEWS = (
    ("download_server", "screen-server-download"),
    ("upload_server", "screen-server-upload"),
    ("data_warning_trigger", "screen-data-warning-trigger-preview"),
    ("history_seed", "screen-history-seed"),
)


ALL_WIDGETS = (
    ('all-2x1-bar', 'data plan bar (2×1)'),
    ('all-2x2-bar', 'data plan bar (2×2)'),
    ('all-4x1-bar', 'data plan bar (4×1)'),
    ('all-4x2-chart', 'data plan & chart (4×2)'),
    ('all-2x1-numbers', 'data numbers (2×1)'),
    ('all-2x2-numbers', 'data numbers (2×2)'),
    ('all-4x1-numbers', 'data numbers (4×1)'),
    ('all-4x2-overview', 'data overview (4×2)'),
)


def preview_pass(only=None):
    """Captures the sheets that no plain walk through the app can reach."""
    for extra, name in PREVIEWS:
        if only and extra not in only:
            continue
        shell(f"am force-stop {PKG}")
        time.sleep(1.2)
        shell(f"am start -n {LAUNCH} --es oneui_preview {extra}")
        time.sleep(5)
        dismiss_dialogs()
        shot_screen(name)
        if extra == "history_seed":
            # select everything, then delete, to reach the confirmation sheet
            if tap_label("select all", 2.2):
                if tap_label("delete", 2.6) or tap_label("remove", 2.6):
                    shot_screen("screen-delete-confirm")
                else:
                    note_missing("the delete action after select all")
            else:
                note_missing("select all on the seeded history")
        shell("input keyevent KEYCODE_BACK")
        time.sleep(1.2)


def sheet_cells():
    """Day cells of the open One UI date sheet, read from the sheet's grid only.

    Out-of-bounds days get no click listener, so uiautomator marks them not clickable:
    that is the structural proof of which days the sheet offers."""
    try:
        root = ET.fromstring(fresh_ui_xml())
    except ET.ParseError:
        return []
    grid = None
    for node in root.iter('node'):
        if node.get('resource-id', '').endswith('/date_sheet_grid'):
            m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get('bounds', ''))
            if m:
                grid = tuple(map(int, m.groups()))
                break
    if not grid:
        return []
    cells = []
    for node in root.iter('node'):
        text = (node.get('text') or '').strip()
        if not text.isdigit():
            continue
        m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get('bounds', ''))
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if not (grid[0] <= x1 and x2 <= grid[2] and grid[1] <= y1 and y2 <= grid[3]):
            continue
        cells.append((int(text), (x1, y1, x2, y2), node.get('clickable')))
    cells.sort(key=lambda c: (c[1][1], c[1][0]))
    return cells


def frame(name):
    """Screenshots a frame without dismissing the sheet we are photographing."""
    n = raw_frame(name)
    dump_ui(n)
    return n


def capture_date_sheet(prefix, picks=()):
    """Shoots the open date sheet, reports which days it enables, then taps the given days."""
    frame(prefix)
    cells = sheet_cells()
    enabled = [d for d, _, c in cells if c == 'true']
    disabled = [d for d, _, c in cells if c != 'true']
    print(prefix, 'cells:', len(cells), 'enabled:', enabled, 'disabled:', disabled, flush=True)
    for day in picks:
        hit = next((r for d, r, c in cells if d == day and c == 'true'), None)
        if not hit:
            note_missing(f'day {day} enabled inside the sheet grid')
            continue
        tap_rect(hit, .9)
        cells = sheet_cells()
    return cells


def capture_server_sheet(kind):
    """Opens one diagnostics server sheet and shows its custom URL field."""
    if not tap_label(kind + ' server', 2.0):
        note_missing('the ' + kind + ' server row')
        return
    frame('screen-server-' + kind + '-sheet')
    if os.environ.get('CAPTURE_E72_FIELDS') == '1':
        probe_nodes('server-sheet-' + kind, 'screen-server-' + kind + '-sheet', (
            ('sheet-title', lambda nd: (nd.get('text') or '').strip().lower() == kind + ' server'),
            ('drag-handle', lambda nd: 'drag handle' in (nd.get('content-desc') or '').lower()),
            ('url-field', lambda nd: (nd.get('text') or '').startswith('Enter complete')),
        ))
    if not tap_label('custom server', 1.5):
        note_missing('the Custom server option in the ' + kind + ' sheet')
    frame('screen-server-' + kind + '-custom')
    shell('input keyevent KEYCODE_BACK')
    time.sleep(1.2)


def capture_server_sheets():
    """The diagnostics screen's two server sheets, with their custom URL boxes."""
    shell(f"am force-stop {PKG}")
    time.sleep(1.2)
    shell(f"am start -n {LAUNCH} --es oneui_preview download_server")
    time.sleep(5)
    dismiss_dialogs()
    shot('screen-network-diagnostics')
    capture_server_sheet('download')
    capture_server_sheet('upload')


def capture_app_limit_flow():
    """Adds one app limit so the grey delete bar can be photographed.

    The bar only exists while a limit row is selected, so this is a chain of taps; every
    step that cannot be reached is reported instead of raised."""
    try:
        add = package_row('menu_add_app')
        if not add or not tap_rect(add[0], 1.2):
            note_missing('the add action on App data limit')
            return
        frame('screen-app-limit-add-sheet')
        picked = False
        picker_row = package_row('app_picker')
        if picker_row:
            picked = tap_rect(picker_row[0], 1.2)
        if not picked:
            text = exact_label('Select an app')
            picked = bool(text and tap(*text, pause=1.2))
        if not picked:
            note_missing('the app picker row inside the add sheet')
            return
        frame('screen-app-limit-picker')
        row = None
        for _ in range(8):
            row = package_row('app_name')
            if row:
                break
            time.sleep(.8)
        if not row or not tap_rect(row[0], 1.2):
            note_missing('an app row in the picker')
            return
        field = package_row('data_limit')
        if field and tap_rect(field[0], .8):
            shell('input keyevent KEYCODE_MOVE_END ' + ' '.join(['KEYCODE_DEL'] * 6))
            shell('input text 1')
            system_back()
        shot('screen-app-limit-filled')
        ok = package_row('ok')
        if not ok or not tap_rect(ok[0], 1.8):
            note_missing('the OK action in the add sheet')
            return
        shot('screen-app-limit-list')
        first = package_row('app_name')
        if not first:
            note_missing('the new limit row')
            return
        long_press((first[0][0] + first[0][2]) // 2, (first[0][1] + first[0][3]) // 2, 900)
        shot('screen-app-limit-selected')
        print('Delete bar present:', package_row('delete'), flush=True)
    except Exception as exc:
        print('App limit flow failed:', repr(exc), flush=True)


def capture_custom_session():
    """The custom session screen, its date row and the One UI range sheet behind it."""
    shot('screen-custom-session')
    labels = [label for label, _, _ in nodes()]
    print('Custom session labels:', labels, flush=True)
    print('Reset action present:', any('reset' in label.lower() for label in labels), flush=True)
    row = package_row('date_selection_view')
    print('Custom session date row:', row, flush=True)
    if not row or not tap_rect(row[0], 1.8):
        note_missing('the custom session date row')
        return
    capture_date_sheet('screen-custom-session-date-sheet', picks=(10, 20))
    if not tap_label('ok', 1.6):
        note_missing('the sheet OK on the custom session range')
    shot('screen-custom-session-range')
    apply_row = package_row('apply_filter')
    print('Apply action:', apply_row, flush=True)
    if apply_row and tap_rect(apply_row[0], 2.0):
        shot('screen-custom-session-applied')
    else:
        note_missing('the Apply action')


def capture_plan_dates():
    """The data plan screen's Start/End date rows and the sheet behind them.

    Best effort: this one is a chain of taps, so a miss is reported rather than raised."""
    try:
        w, h = size()
        if not ensure_main_screen():
            note_missing('the app before the data plan date rows')
            return
        dismiss_sheets()
        dismiss_dialogs()
        plan = None
        for attempt in (1, 2, 3):
            if not tap_bottom_tab(1):
                time.sleep(1.5)
                continue
            plan = wait_for_row('Add data plan', w, h) or wait_for_row('Edit data plan', w, h, 2)
            if plan:
                break
            print('data plan attempt', attempt, 'labels:', [l for l, _, _ in nodes()], flush=True)
        if not plan or not tap(*plan, pause=2):
            note_missing('the data plan entry')
            return
        custom = package_row('custom_reset')
        if custom:
            tap_rect(custom[0], .7)
        shot('screen-plan-date-rows')
        # A plan needs an amount before it can be saved; set it without changing the dates.
        field = package_row('data_limit')
        if field and tap_rect(field[0], .8):
            shell('input keyevent KEYCODE_MOVE_END ' + ' '.join(['KEYCODE_DEL'] * 12))
            shell('input text 5')
            system_back()
            gb = exact_label('GB')
            if gb:
                tap(*gb, pause=.5)
        shot('screen-plan-amount-set')
        start = package_row('custom_start_date')
        print('Start date row:', start, flush=True)
        if not start or not tap_rect(start[0], 1.8):
            note_missing('the Start date row')
            return
        capture_date_sheet('screen-plan-start-date-sheet', picks=(10,))
        if not tap_label('ok', 1.6):
            note_missing('the sheet OK on the start date')
        shot('screen-plan-start-date-set')
        end = package_row('custom_end_date')
        if not end or not tap_rect(end[0], 1.8):
            note_missing('the End date row')
            return
        capture_date_sheet('screen-plan-end-date-sheet', picks=(20,))
        if not tap_label('ok', 1.6):
            note_missing('the sheet OK on the end date')
        shot('screen-plan-end-date-set')
        save = package_row('menu_save') or package_row('toolbar_save')
        if not save or not tap_rect(save[0], 2.5):
            note_missing('the plan Save action')
            return
        shot('screen-plan-dates-saved')
        # Reopen the screen: the dates have to come back from the saved plan.
        if tap_bottom_tab(1):
            again = wait_for_row('Edit data plan', w, h, 3) or wait_for_row('Add data plan', w, h, 2)
            if again:
                tap(*again, pause=2)
                shot('screen-plan-dates-reopened')
            else:
                note_missing('the data plan entry on reopen')
    except Exception as exc:
        print('Plan date capture failed:', repr(exc), flush=True)


def permission_pass():
    """The notification permission sheet only appears while the permission is not granted, and
    the walk grants it at install time, so it is revoked first."""
    shell(f"pm revoke {PKG} android.permission.POST_NOTIFICATIONS")
    shell(f"am force-stop {PKG}")
    time.sleep(1.2)
    shell(f"am start -n {LAUNCH}")
    time.sleep(5)
    labels = " ".join(label for label, _, _ in nodes())
    if "notification" in labels or "allow" in labels:
        shot_screen("screen-notification-permission")
    else:
        note_missing("the notification permission sheet (the app did not ask again)")
    shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")


def walk_onboarding(max_steps=8):
    """Gets past the first-launch setup screens so the app's own screens are reachable."""
    for i in range(1, max_steps + 1):
        if in_app():
            print("reached the app after", i - 1, "onboarding steps", flush=True)
            return True
        if "nexuslauncher" in focus_line() or "launcher3" in focus_line():
            startup_trace("onboarding stopped on launcher")
            return False
        dismiss_dialogs()
        dismiss_sheets()   # a sheet over the setup screens swallows every tap
        if tap_label("continue", 2.0) or tap_label("next", 2.0) or tap_label("grant", 2.0) \
                or tap_label("allow", 2.0) or tap_label("skip", 1.6) or tap_label("done", 1.6):
            continue
        w, h = size()
        tap(w * 0.5, h * 0.86, 2.0)
    return in_app()


def battery_sheet_pass():
    """Checks the battery-optimisation sheet on a cleared install: it must show its rows, close
    on BACK, and not come back on the next launch."""
    print("battery sheet: clearing app data", flush=True)
    shell(f"pm clear {PKG}")
    time.sleep(2)
    shell(f"am start -W -n {LAUNCH}")
    time.sleep(6)
    # A cleared install opens the setup screens first; the battery sheet belongs to the app's own
    # screens, so walk past them before looking for it.
    walk_onboarding()
    time.sleep(2)
    shot("screen-battery-sheet")   # shot(), not shot_screen(): that one would close it first
    labels = [label for label, _, _ in nodes()]
    print("battery sheet labels:", len(labels), flush=True)
    shell("input keyevent KEYCODE_BACK")
    time.sleep(2.5)
    had_sheet = any("drag handle" in label for label in labels)
    if not had_sheet:
        note_missing("the battery sheet after a cleared install (no drag handle in the tree)")
    after = [label for label, _, _ in nodes()]
    if had_sheet and any("drag handle" in label for label in after):
        note_missing("BACK did not close the battery sheet")
    else:
        print("BACK closed the battery sheet", flush=True)
    shell(f"am force-stop {PKG}")
    time.sleep(1.2)
    shell(f"am start -W -n {LAUNCH}")
    time.sleep(6)
    again = [label for label, _, _ in nodes()]
    if any("drag handle" in label for label in again):
        note_missing("the battery sheet came back on the second launch")
    else:
        print("the battery sheet did not come back", flush=True)
    shot_screen("screen-after-battery-sheet")


def baseline_app_usage_pass(w, h):
    """Capture only the old App usage tab, using its actual bottom-bar item bounds."""
    log_only = os.environ.get("CAPTURE_BASELINE_LOG_ONLY") == "1"
    result_path = os.path.join(OUT, f"bisect-result-{MODE}.txt")
    if log_only:
        with open(result_path, "w") as result:
            result.write("INCONCLUSIVE: App usage tap not attempted\n")

    def missing(reason):
        note_missing(reason)
        if not log_only:
            shot("baseline-navigation-missing")

    bar = bottom_bar_rect()
    if focused_package() != PKG or not bar:
        missing("baseline App usage (app bottom navigation not reached)")
        return
    x1, y1, x2, y2 = bar
    nav_labels = [(label, x, y) for label, x, y in nodes() if x1 <= x <= x2 and y1 <= y <= y2]
    print("baseline bottom bar:", " | ".join(label for label, _, _ in nav_labels), flush=True)
    app_labels = {"app usage", "app data usage"}
    app_labels |= {f"{label} {label}" for label in app_labels}
    direct = [(x, y) for label, x, y in nav_labels if label in app_labels]
    more = [(x, y) for label, x, y in nav_labels
            if label in {"more", "more more", "more options", "more options more options"}]
    if direct:
        selected = max(direct, key=lambda point: point[1])
    elif more:
        tap(*max(more, key=lambda point: point[1]), pause=2.0)
        choices = [(x, y) for label, x, y in nodes() if label in app_labels]
        if not choices:
            missing("baseline App usage (not found in bottom-bar More menu)")
            return
        print("baseline App usage selected from bottom-bar More", flush=True)
        selected = max(choices, key=lambda point: point[1])
    else:
        missing("baseline App usage (no identified tab or bottom-bar More target)")
        return
    since = shell("date '+%m-%d %H:%M:%S.000'").strip()
    touch = adb("shell", f"input tap {selected[0]} {selected[1]}")
    print("baseline App usage tap:", selected, "exit:", touch.returncode, flush=True)
    time.sleep(6 if log_only else 3)
    if log_only:
        capture = adb("logcat", "-d", "-T", since)
        post_tap = capture.stdout or ""
        with open(os.path.join(OUT, f"bisect-after-tap-{MODE}.txt"), "w") as log:
            log.write(post_tap)
        lines = [line for line in post_tap.splitlines()
                 if re.search(r"AppDataUsageFragment:\s+onCreateView:\s+(true|false)\s*$", line)]
        status = ("INCONCLUSIVE: tap or log capture failed" if touch.returncode or capture.returncode
                  else "GOOD" if lines else "BAD")
        with open(result_path, "w") as result:
            result.write(status + "\n")
        print(f"baseline {MODE} App usage onCreateView: {status}", flush=True)
        for line in lines:
            print(line, flush=True)
        return
    dismiss_dialogs()
    texts = [label for label, _, _ in nodes()]
    print("baseline App usage first texts:", " | ".join(texts[:15]), flush=True)
    if focused_package() == PKG:
        app_usage_only = (os.environ.get("CAPTURE_APP_USAGE_ONLY") == "1"
                          or os.environ.get("CAPTURE_TITLES") == "1")
        if (app_usage_only or os.environ.get("CAPTURE_COMBINED") == "1") and not app_usage_body_ready():
            note_missing("App usage content (no current total and filter in a fresh app UI tree)")
            shot("app-usage-content-missing")
            return
        shot("screen-app-usage")
        print("first scroll gesture: inside App usage, after the expanded frame", flush=True)
        shell(f"input swipe {int(w * 0.5)} {int(h * 0.64)} {int(w * 0.5)} {int(h * 0.37)} 450")
        time.sleep(2)
        if focused_package() == PKG:
            shot("screen-app-usage-scrolled")
            if app_usage_only:
                time.sleep(3)
                if app_usage_body_ready():
                    shot("screen-app-usage-settled")
    else:
        note_missing("baseline App usage (app left foreground after opening the tab)")


def home_ready():
    # Check actual Home content, not just tab labels. An overlay can hide or rename the bar.
    return focused_package() == PKG and bool(find_norm("mobile data"))


def scroll_home(w, h):
    for _ in range(2):
        shell(f"input swipe {int(w * 0.5)} {int(h * 0.78)} {int(w * 0.5)} {int(h * 0.30)} 450")
        time.sleep(1.5)


def exact_label(text):
    want = text.lower()
    return next(((x, y) for label, x, y in nodes() if label == want), None)


def wait_for_row(label, w, h, attempts=8):
    for _ in range(attempts):
        hit = exact_label(label)
        if hit:
            return hit
        shell(f"input swipe {w//2} {int(h*.79)} {w//2} {int(h*.35)} 500")
        time.sleep(.9)
    return exact_label(label)


def capture_fragment(name, title, require_fab=False, require_toolbar_add=False):
    dismiss_sheets()
    if not exact_label(title) or focused_package() != PKG:
        print(f"{name}: wrong foreground or title", nodes(), flush=True)
        shot(f"{name}-not-reached")
        return False
    if require_toolbar_add:
        print(name, 'top add action:', package_row('menu_add_app'), 'old FAB:', package_row('add_app_fab'), flush=True)
        if not package_row('menu_add_app') or package_row('add_app_fab'):
            shot(f"{name}-new-action-unverified")
            return False
    if require_fab:
        try:
            root = ET.fromstring(fresh_ui_xml())
            fab = next(n for n in root.iter('node') if n.get('resource-id','').endswith('/add_app_fab'))
            print('Actual FAB:', fab.get('text'), fab.get('bounds'), flush=True)
        except (ET.ParseError, StopIteration):
            shot(f"{name}-fab-missing")
            return False
    shot(name)
    return True


def package_row(test_id):
    try:
        for node in ET.fromstring(fresh_ui_xml()).iter('node'):
            if node.get('resource-id', '').endswith('/' + test_id):
                m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get('bounds', ''))
                if m:
                    return tuple(map(int, m.groups())), node.get('text', '')
    except ET.ParseError:
        pass
    return None


def tap_up():
    hit = node_rect(lambda label: label in ('navigate up', 'back', 'close'))
    if not hit:
        bar = package_row('toolbarlayout_main_toolbar')
        if bar:
            x1,y1,x2,y2 = bar[0]
            for node in visible_ui_content():
                if node.get('clickable') != 'true' or not node.get('class','').endswith(('Button','ImageView')):
                    continue
                bx1,by1,bx2,by2 = map(int,re.findall(r'\d+',node.get('bounds','')))
                if x1 <= bx1 < bx2 <= x1+(x2-x1)*.22 and y1 <= by1 < by2 <= y2:
                    hit = bx1,by1,bx2,by2
                    print('Toolbar button identified by upper-left bounds:', node.attrib, flush=True)
                    break
    if hit:
        tap_rect(hit)
        return True
    print('No identified toolbar back control; not counting system BACK as a toolbar pass', flush=True)
    return False


def system_back():
    shell('input keyevent KEYCODE_BACK')
    time.sleep(1.5)


def verify_container_chrome(w, h):
    open_overflow()
    if tap_rect(node_rect(lambda label: label == 'settings')):
        capture_fragment('screen-settings', 'Settings')
        if os.environ.get('CAPTURE_E46') == '1':
            updates = wait_for_row('App updates', w, h, 3)
            if updates:
                tap(*updates, pause=2.2)
                if 'UpdatesActivity' in focus_line():
                    shot('screen-updates-oneui-bar')
                    if not tap_up():
                        system_back()
                else:
                    shot('updates-activity-not-reached')
        if tap_up() and home_ready():
            shot('screen-settings-toolbar-back-home')
        else:
            shot('screen-settings-toolbar-back-unverified')
            if not home_ready():
                system_back()
    else:
        shot('settings-menu-not-reached')
        system_back()
    if home_ready():
        open_overflow()
        if tap_rect(node_rect(lambda label: label == 'about')):
            capture_fragment('screen-about', 'About')
            system_back()
        else:
            shot('about-menu-not-reached')
            system_back()
    if tap_bottom_tab(3):
        history = package_row('history')
        if tap_rect(history[0] if history else node_rect(lambda label: label == 'history')):
            capture_fragment('screen-diagnostics-history', 'Diagnostics History')
            system_back()
        else:
            shot('diagnostics-history-row-not-reached')
    if not home_ready():
        tap_bottom_tab(0)


def check_exclude_selection(w, h, toolbar_add=False):
    row = package_row('app_name')
    if not row:
        fab = package_row('menu_add_app' if toolbar_add else 'add_app_fab')
        if fab and tap_rect(fab[0], 4.5):
            if 'AppPickerActivity' in focus_line() and package_row('search_edit_text'):
                shot('screen-app-picker-oneui-bar')
            picked = package_row('app_name')
            if not picked:
                if tap_label('show system apps', 2) or (open_overflow() and tap_label('show system apps', 2)):
                    picked = package_row('app_name')
                    if picked and 'AppPickerActivity' in focus_line() and package_row('search_edit_text'):
                        shot('screen-app-picker-system-list-oneui-bar')
            if picked:
                print('Adding one app on this test emulator via the normal app picker:', picked[1], flush=True)
                tap_rect(picked[0], 2.5)
                row = package_row('app_name')
    if not row:
        shot('exclude-selection-precondition-missing')
        return
    x1,y1,x2,y2 = row[0]
    long_press((x1+x2)//2, (y1+y2)//2, 900)
    time.sleep(1.5)
    print('Exclude after long press:', nodes(), 'add:', package_row('menu_add_app'), 'delete:', package_row('menu_delete'), 'select all:', package_row('menu_select_all'), flush=True)
    shot('screen-exclude-selection')
    if tap_up() and exact_label('Exclude apps'):
        shot('screen-exclude-after-toolbar-close')
    else:
        shot('exclude-toolbar-close-unverified')


def subpage_pass(w, h, toolbar_add=False):
    chrome = toolbar_add or os.environ.get('CAPTURE_SUBPAGE_CHROME') == '1'
    if chrome:
        verify_container_chrome(w, h)
    if not tap_bottom_tab(1) or not exact_label('Setup'):
        shot('setup-not-reached')
        return
    print('Setup tab reached through bottom navigation', flush=True)
    alert = wait_for_row('App data usage alert', w, h)
    if alert:
        print('Path: Setup > Monitor data usage > App data usage alert', flush=True)
        tap(*alert, pause=2)
        capture_fragment('screen-app-data-limit', 'App data limit', require_fab=not toolbar_add, require_toolbar_add=toolbar_add)
        shell('input keyevent KEYCODE_BACK')
        time.sleep(1.5)
    else:
        print('Setup > Monitor data usage: App data usage alert row not present after scrolling', flush=True)
    exclude = wait_for_row('Exclude apps', w, h)
    if not exclude:
        shot('exclude-row-not-reached')
    else:
        shot('route-setup-exclude-apps')
        print('Path: Setup > General > Exclude apps', flush=True)
        tap(*exclude, pause=2)
        if capture_fragment('screen-exclude-apps', 'Exclude apps', require_fab=not toolbar_add, require_toolbar_add=toolbar_add) and chrome:
            check_exclude_selection(w, h, toolbar_add=toolbar_add)
        system_back()
    if not alert:
        print('App data limit not reachable through the user-visible menu in this APK', flush=True)


def raw_frame(name):
    # Unlike shot(), this does not dismiss the very sheet we want to photograph.
    name = f"{name}-{MODE}"
    data = adb('exec-out', 'screencap', '-p', text=False).stdout
    with open(os.path.join(OUT, name + '.png'), 'wb') as f:
        f.write(data)
    return name


def change_plan(w, h, amount, unit='GB'):
    if not tap_bottom_tab(1):
        shot(f'plan-setup-not-reached-{amount}')
        return False
    plan = wait_for_row('Add data plan', w, h) or wait_for_row('Edit data plan', w, h, 2)
    if not plan:
        shot(f'plan-entry-not-reached-{amount}')
        return False
    tap(*plan, pause=2)
    if package_row('data_reset') and package_row('custom_reset'):
        shot(f'screen-data-plan-reset-rows-{amount}')
        custom = package_row('custom_reset')
        if custom and tap_rect(custom[0], .5):
            shot(f'screen-data-plan-custom-reset-{amount}')
        monthly = package_row('monthly')
        if monthly:
            tap_rect(monthly[0], .5)
    field = package_row('data_limit')
    if not field or not tap_rect(field[0], .8):
        shot(f'plan-input-not-reached-{amount}')
        return False
    shell('input keyevent KEYCODE_MOVE_END ' + ' '.join(['KEYCODE_DEL'] * 12))
    shell(f'input text {amount}')
    system_back()
    unit_label = exact_label(unit)
    if unit_label:
        tap(*unit_label, pause=.5)
    monthly = exact_label('Monthly')
    if monthly:
        tap(*monthly, pause=.5)
    shot(f'plan-value-{amount}')
    save = package_row('menu_save') or package_row('toolbar_save')
    print('Plan Save toolbar target:', save, flush=True)
    if not save or not tap_rect(save[0], 2.5) or package_row('data_limit'):
        shot(f'plan-save-unverified-{amount}')
        return False
    return True


def grab_widget_host_evidence(stamp, start_pids, key=""):
    key = key + "-" if key else ""
    final_pids = shell(f'pidof {LAUNCHER}').split()
    pids = sorted({p for p in start_pids + final_pids if p.isdecimal()})
    with open(os.path.join(OUT, key+'launcher-capture-meta.txt'),'w') as f:
        f.write(f'launcher={LAUNCHER}\nstart={stamp}\npre-drag-pids={start_pids}\npost-drag-pids={final_pids}\n')
        f.write(shell('getprop ro.build.fingerprint'))
    with open(os.path.join(OUT, key+'android-appwidget-after-placement.txt'),'w') as f:
        f.write(shell('dumpsys appwidget'))
    print('Launcher process IDs',pids,'at anchor',stamp,flush=True)
    for pid in pids:
        r=adb('logcat','-b','all',f'--pid={pid}','-d','-T',stamp,text=False)
        data=r.stdout or b''
        with open(os.path.join(OUT,f'{key}launcher-{pid}-all-lines.log'),'wb') as f:
            f.write(data)
        with open(os.path.join(OUT,f'{key}launcher-{pid}-first-200-lines.txt'),'w',encoding='utf-8') as f:
            f.write(''.join(data.decode('utf-8','replace').splitlines(keepends=True)[:200]))
        print('Unfiltered launcher log:',pid,'exit:',r.returncode,'lines:',len(data.splitlines()),flush=True)
        if r.returncode:
            print((r.stderr or b'').decode('utf-8','replace'),flush=True)
    # Keep a complete process-agnostic window for framework errors emitted by system_server.
    all_logs = adb('logcat','-b','all','-d','-T',stamp,text=False)
    with open(os.path.join(OUT,key+'widget-placement-all-processes.log'),'wb') as f:
        f.write(all_logs.stdout or b'')


def open_widget_picker(w, h, tries=8):
    """Opens the launcher's widget picker, retrying: after a placement the launcher can be left
    in edit mode, where the long press does not bring the picker up at all."""
    spots = (.60, .48, .33, .72, .40, .55, .66, .45)
    for attempt in range(tries):
        system_back()
        time.sleep(.7)
        go_home()
        time.sleep(1.2)
        long_press(w * .5, h * spots[attempt % len(spots)], 1300)
        if tap_label('widgets', 2.2) or tap_label('widgets', 1.4):
            print('widget picker opened on attempt', attempt + 1, flush=True)
            return True
        print('widget picker did not open on attempt', attempt + 1, flush=True)
        time.sleep(.6)
    return False


def widget_inventory_and_update(w, h, diagnostic=False, widget_label=None, key="", set_test_plan=True, inventory_all=False):
    labels = ('data plan bar (2×1)', 'data plan bar (2×2)', 'data plan bar (4×1)',
              'data plan & chart (4×2)', 'data numbers (2×1)', 'data numbers (2×2)',
              'data numbers (4×1)', 'data overview (4×2)')
    state = shell('dumpsys appwidget')
    with open(os.path.join(OUT, 'android-appwidget-providers.txt'), 'w') as f:
        f.write(state)
    found = sorted(set(re.findall(rf'{re.escape(PKG)}/[\w.]+', state)))
    print('AppWidget registered component IDs:', found, flush=True)
    if set_test_plan and not change_plan(w, h, 5):
        print('Initial plan did not save; still checking the launcher picker', flush=True)
    resolve_launcher()
    go_home()
    picker_stamp = shell("date '+%m-%d %H:%M:%S.000'").strip() if diagnostic else ""
    picker_pids = shell(f"pidof {LAUNCHER}").split() if diagnostic else []
    wanted_label = widget_label or labels[3]
    if not open_widget_picker(w, h):
        shot('widget-picker-not-reached')
        return
    group = wait_for_row('OneDataMonitor', w, h)
    if not group:
        shot('widget-app-group-not-reached')
        return
    if group[1] > h*.78:
        shell(f'input swipe {w//2} {int(h*.75)} {w//2} {int(h*.54)} 450')
        time.sleep(.8)
        group = exact_label('OneDataMonitor') or group
    tap(*group, pause=2)
    seen = set()
    for k in range(10):
        entries = nodes()
        print('Picker labels:', [(v,x,y) for v,x,y in entries if any(norm(v)==norm(l) for l in labels)], flush=True)
        new = {l for l in labels if any(norm(v)==norm(l) for v,_,_ in entries)}
        if k == 0 or new - seen:
            shot(f'{key+"-" if key else ""}widget-picker-inventory-{k+1}')
        seen.update(new)
        if len(seen) == 8 and inventory_all:
            shell(f'input swipe {w//2} {int(h*.78)} {w//2} {int(h*.48)} 450')
            time.sleep(1)
            shot(f'{key}-widget-picker-inventory-tail')
            break
        if len(seen) == 8 or (widget_label and wanted_label in seen and not inventory_all):
            break
        shell(f'input swipe {w//2} {int(h*.82)} {w//2} {int(h*.37)} 450')
        time.sleep(1)
    if widget_label and wanted_label not in seen:
        # One sweep back up: the list scrolls past a short label quickly, and a second pass from
        # the bottom is cheaper than losing the placement.
        for _ in range(10):
            shell(f'input swipe {w//2} {int(h*.37)} {w//2} {int(h*.82)} 450')
            time.sleep(.9)
            entries = nodes()
            new = {l for l in labels if any(norm(v) == norm(l) for v, _, _ in entries)}
            seen.update(new)
            if wanted_label in seen:
                print('found the label on the way back up:', wanted_label, flush=True)
                break
    print('Distinct expected picker labels visible:', len(seen), sorted(seen), flush=True)
    # Pick a preview that displays its plan limit, not a 2x1 widget that only displays totals.
    host = None
    for _ in range(10):
        try:
            r = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            break
        for wanted in ((wanted_label,) if diagnostic else (labels[1], labels[3], labels[7], labels[5], labels[2])):
            for node in r.iter('node'):
                if not node.get('class','').endswith('LauncherAppWidgetHostView') or norm(node.get('content-desc','')) != norm(wanted):
                    continue
                x1,y1,x2,y2 = map(int,re.findall(r'\d+',node.get('bounds','')))
                if y2-y1 > h*(.16 if wanted in (labels[1],labels[3],labels[7],labels[5]) else .10) and h*.20 < (y1+y2)/2 < h*.83:
                    host, text = node, wanted
                    break
            if host is not None:
                break
        if host is not None:
            break
        if diagnostic:
            # The prior replay found the target clipped at the bottom. An upward finger
            # movement brings later entries into view; reverse only if clipped at the top.
            target = next((n for n in r.iter('node') if n.get('class','').endswith('LauncherAppWidgetHostView')
                           and norm(n.get('content-desc','')) == norm(wanted_label)), None)
            if target is not None:
                a,b,c,d = map(int,re.findall(r'\d+',target.get('bounds','')))
                print('4x2 target not fully in view:',(a,b,c,d),flush=True)
            else:
                b,d = h,h
            if d < h*.46:
                shell(f'input swipe {w//2} {int(h*.43)} {w//2} {int(h*.73)} 450')
            else:
                shell(f'input swipe {w//2} {int(h*.78)} {w//2} {int(h*.47)} 450')
        else:
            shell(f'input swipe {w//2} {int(h*.38)} {w//2} {int(h*.79)} 450')
        time.sleep(1)
    if host is None:
        shot((key+'-' if key else '')+'widget-placement-preview-not-reached')
        if diagnostic:
            grab_widget_host_evidence(picker_stamp,picker_pids, key+'-picker' if key else 'picker')
        return
    x1,y1,x2,y2 = map(int,re.findall(r'\d+',host.get('bounds','')))
    print('Dragging launcher widget preview',text,(x1,y1,x2,y2),flush=True)
    start_pids = shell(f'pidof {LAUNCHER}').split() if diagnostic else []
    stamp = shell("date '+%m-%d %H:%M:%S.000'").strip() if diagnostic else ''
    shell(f'input draganddrop {(x1+x2)//2} {(y1+y2)//2} {w//2} {int(h*.30)} 3000')
    time.sleep(3)
    cfg = package_row('btn_apply_widget')
    if focused_package() == PKG and cfg:
        tap_rect(cfg[0], 2)
    go_home()
    tap(w*.48, h*.77, .8)
    bound_before = shell('dumpsys appwidget')
    with open(os.path.join(OUT, 'android-appwidget-bound-before.txt'), 'w') as f:
        f.write(bound_before)
    shot((key+'-' if key else '')+'widget-plan-before')
    print('Widget before plan edit:', nodes(), flush=True)
    if diagnostic:
        grab_widget_host_evidence(stamp,start_pids,key)
        grab_widget_host_evidence(picker_stamp,picker_pids,key+'-picker' if key else 'picker')
        return
    if open_app() and change_plan(w, h, 11):
        go_home()
        time.sleep(3)
        shot('widget-plan-after')
        print('Widget after plan edit:', nodes(), flush=True)
    else:
        shot('widget-plan-edit-not-reached')


def diagnostics_selection_preview():
    r = adb('shell', f'am start -S -W -n {LAUNCH} --es oneui_preview history_seed')
    print('History selection debug seed:',r.returncode,r.stdout,r.stderr,flush=True)
    time.sleep(3)
    row = package_row('history_date')
    if not row or not exact_label('Diagnostics History'):
        shot('history-selection-precondition-missing')
        return
    shot('screen-diagnostics-history-seeded')
    x1,y1,x2,y2 = row[0]
    long_press((x1+x2)//2,(y1+y2)//2, 900)
    print('Diagnostics History selection: delete',package_row('menu_delete'),'select all',package_row('menu_select_all'),flush=True)
    shot('screen-diagnostics-history-selection')
    if tap_up() and exact_label('Diagnostics History'):
        shot('screen-diagnostics-history-after-toolbar-close')
    if exact_label('Diagnostics History'):
        system_back()


def capture_widget_toast():
    r = adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity')
    print('Widget customization launch:',r.returncode,r.stdout,r.stderr,flush=True)
    time.sleep(1)
    btn = package_row('btn_apply_widget')
    if not btn:
        ww,hh = size()
        for _ in range(3):
            shell(f'input swipe {ww//2} {int(hh*.82)} {ww//2} {int(hh*.40)} 450')
            time.sleep(.4)
            btn = package_row('btn_apply_widget')
            if btn:
                break
    if not btn:
        shot('widget-toast-apply-not-reached')
        return
    shot('screen-widget-customization-before-apply')
    if tap_rect(btn[0],.12):
        # Transient toasts can disappear before uiautomator becomes idle. Capture pixels first.
        for i in range(1,6):
            raw_frame(f'widget-apply-toast-{i}')
            time.sleep(.12)
        with open(os.path.join(OUT,f'widget-toast-log-{MODE}.txt'),'w') as f:
            f.write(shell('dumpsys notification')[-18000:])


def preference_switch(text):
    try:
        r = ET.fromstring(fresh_ui_xml())
    except ET.ParseError:
        return None
    parents = {kid:n for n in r.iter('node') for kid in n}
    title = next((n for n in r.iter('node') if n.get('text','').casefold() == text.casefold()), None)
    while title is not None:
        switches = [n for n in title.iter('node') if n.get('checkable')=='true']
        if len(switches)==1:
            n = switches[0]
            rect = tuple(map(int,re.findall(r'\d+',n.get('bounds',''))))
            return rect, n.get('checked') == 'true', n.get('enabled') == 'true'
        if len(switches)>1:
            break
        title=parents.get(title)
    return None


def set_preference_switch(text, wanted, w, h):
    hit = wait_for_row(text,w,h,4)
    if not hit:
        for _ in range(4):
            shell(f'input swipe {w//2} {int(h*.31)} {w//2} {int(h*.79)} 500')
            time.sleep(.7)
            if exact_label(text):
                break
    state = preference_switch(text)
    print('Notification switch before action:', text, state, flush=True)
    if not state:
        return False
    if state[1] != wanted:
        if not state[2] or not tap_rect(state[0], 1.5):
            return False
    after = preference_switch(text)
    print('Notification switch after action:', text, after, flush=True)
    return bool(after and after[1] == wanted)


def snapshot_radio_sheet(name, group):
    if not package_row(group):
        shot(f'{name}-sheet-not-reached')
        return False
    n = raw_frame(name)
    dump_ui(n)
    try:
        root = ET.parse(os.path.join(OUT,f'ui-{n}.xml'))
        rows = [x for x in root.iter('node') if x.get('resource-id','').split('/')[-1].startswith(('interval_', 'icon_'))]
        print(name, [(x.get('resource-id'),x.get('checked'),x.get('selected'), x.get('bounds')) for x in rows], flush=True)
    except (ET.ParseError,FileNotFoundError):
        pass
    return True


def open_radio_preference(label, w, h):
    row = wait_for_row(label,w,h,5)
    if row:
        tap(*row,pause=1.5)
        return True
    return False


def set_then_reopen_radio(label, group, target, stem, w, h):
    if not open_radio_preference(label,w,h) or not snapshot_radio_sheet(stem+'-before',group):
        return
    row = package_row(target)
    if row and tap_rect(row[0],.6):
        ok = package_row('ok')
        if ok and tap_rect(ok[0],1.3) and open_radio_preference(label,w,h):
            snapshot_radio_sheet(stem+'-reopened',group)
    if package_row(group):
        system_back()


def e47_radio_pass(w,h):
    if not tap_bottom_tab(0) or not tap_bottom_tab(1):
        return
    set_then_reopen_radio('Widget refresh interval','refresh_interval_group','interval_5_min' if MODE == 'light' else 'interval_10_min',
                         'screen-widget-refresh-radio',w,h)
    # Both individual notifications need to be on before their combined mode is available.
    if tap_bottom_tab(0) and tap_bottom_tab(1):
        set_preference_switch('Set up notifications',True,w,h)
        set_preference_switch('Live network speed',True,w,h)
    combine = 'Combine notifications'
    notif = 'Refresh interval for notifications'
    if set_preference_switch(combine,True,w,h):
        set_then_reopen_radio('Combined notification icon','combined_notification_icon_group',
                             'icon_data_usage_percent' if MODE == 'light' else 'icon_network_speed','screen-combined-notification-icon-radio',w,h)
        if tap_bottom_tab(0) and tap_bottom_tab(1) and open_radio_preference(notif,w,h):
            snapshot_radio_sheet('screen-notification-interval-combined-on','refresh_interval_group')
            system_back()
    else:
        shot('combined-mode-not-verified')
    if set_preference_switch(combine,False,w,h):
        if tap_bottom_tab(0) and tap_bottom_tab(1) and open_radio_preference(notif,w,h):
            snapshot_radio_sheet('screen-notification-interval-combined-off','refresh_interval_group')
            system_back()


def e44_surfaces(w, h, final=False):
    if final:
        subpage_pass(w, h, toolbar_add=True)
        if in_app():
            e47_radio_pass(w,h)
        diagnostics_selection_preview()
        if not in_app():
            open_app()
        if MODE == 'dark':
            change_plan(w,h,13)
    if tap_bottom_tab(2) and app_usage_body_ready():
        shot('screen-app-usage-progress')
        filt = package_row('filter_app_usage')
        if filt and tap_rect(filt[0], 1.3) and package_row('session_custom'):
            n = raw_frame('screen-app-usage-filter')
            dump_ui(n)
            custom = package_row('session_custom')
            if custom and tap_rect(custom[0], 1.5):
                apply_btn = package_row('apply_filter')
                if apply_btn:
                    shot('screen-custom-session')
                    reset = package_row('menu_reset')
                    print('Custom session Reset toolbar target:',reset,flush=True)
                    if reset and tap_rect(reset[0],.7):
                        shot('screen-custom-session-after-reset')
                    tap_rect(apply_btn[0], .30)
                    n = raw_frame('screen-snackbar-invalid-session')
                    dump_ui(n)
                system_back()
        else:
            shot('app-usage-filter-not-reached')
    else:
        shot('app-usage-body-not-reached')
    if final and (home_ready() or tap_bottom_tab(0)) and home_ready():
        shot('screen-home-hero-progress')
    if MODE == 'light':
        if not in_app():
            shell(f'am force-stop {PKG}')
            open_app()
        widget_inventory_and_update(w, h)
    if final:
        capture_widget_toast()
        capture_crash_report()
    # Use the actual installed app code from a separately signed test harness. This is not
    # a claim that either hidden screen is reachable from menus in the current build.
    test_hidden_surfaces(('wall','limit','contributors') if final else ('wall',))


def test_hidden_surfaces(pages):
    if not os.path.exists('surface-preview.apk'):
        print('The signed diagnostic test APK is missing',flush=True)
        return
    install = adb('install', '-r', 'surface-preview.apk')
    print('CI preview instrumentation install:', install.returncode, install.stdout, flush=True)
    if install.returncode == 0:
        for page in pages:
            run_hidden_surface(page)


def capture_limit_picker():
    add = package_row('menu_add_app')
    if not add or not tap_rect(add[0],.8) or not package_row('data_type_switcher'):
        dump_ui(raw_frame('app-limit-add-sheet-not-reached'))
        return
    dump_ui(raw_frame('screen-app-limit-mb-gb-diagnostic'))
    if os.environ.get('CAPTURE_E72_FIELDS') == '1':
        probe_nodes('limit-add-sheet', 'screen-app-limit-mb-gb-diagnostic', (
            ('data-limit-field', lambda nd: (nd.get('resource-id') or '').endswith('/data_limit')),
            ('unit-switcher', lambda nd: (nd.get('resource-id') or '').endswith('/data_type_switcher')),
        ))
    picker = package_row('app_picker')
    text = exact_label('Select an app')
    clicked = False
    if text:
        tap(*text,pause=.9)
        clicked = True
    elif picker:
        clicked = tap_rect(picker[0], .9)
    if clicked:
        for _ in range(4):
            if package_row('app_type_switcher'):
                dump_ui(raw_frame('screen-app-limit-app-picker-user-diagnostic'))
                if os.environ.get('CAPTURE_E72_FIELDS') == '1':
                    probe_nodes('app-picker-user', 'screen-app-limit-app-picker-user-diagnostic', (
                        ('search-box', lambda nd: (nd.get('resource-id') or '').endswith('/search_app')),
                        ('user-tab', lambda nd: (nd.get('text') or '').strip() == 'User apps'),
                        ('system-tab', lambda nd: (nd.get('text') or '').strip() == 'System apps'),
                    ))
                target = exact_label('System apps')
                if target:
                    tap(*target,pause=.75)
                    dump_ui(raw_frame('screen-app-limit-app-picker-system-diagnostic'))
                    if os.environ.get('CAPTURE_E72_FIELDS') == '1':
                        probe_nodes('app-picker-system', 'screen-app-limit-app-picker-system-diagnostic', (
                            ('system-tab', lambda nd: (nd.get('text') or '').strip() == 'System apps'),
                            ('user-tab', lambda nd: (nd.get('text') or '').strip() == 'User apps'),
                        ))
                    return
                dump_ui(raw_frame('app-limit-system-tab-not-reached'))
                return
            time.sleep(.6)
    dump_ui(raw_frame('app-limit-picker-not-reached'))


def run_hidden_surface(page):
    log = os.path.join(OUT, f'{page}-instrumentation-{MODE}.txt')
    with open(log, 'wb') as output:
        proc = subprocess.Popen(('adb','shell','am','instrument','-w','-e','page',page,
            'com.onedatamonitor.capture/.SurfacePreview'), stdout=output, stderr=subprocess.STDOUT)
        try:
            for _ in range(7):
                time.sleep(1)
                if page == 'custom_session' and 'ContainerActivity' in focus_line() and package_row('date_selection_view'):
                    capture_custom_session()
                    break
                if page == 'donate' and 'ContainerActivity' in focus_line() and exact_label('Donate'):
                    shot('screen-donate')
                    break
                if page == 'wall' and 'WallOfThanksActivity' in focus_line():
                    has_row = bool(package_row('donate'))
                    if has_row:
                        shot('screen-wall-of-thanks-donate-diagnostic')
                    if os.environ.get('CAPTURE_E72_FIELDS') == '1':
                        # The skeleton rows are the point of this pass: shoot them early and
                        # again after two seconds, before a timeout replaces them.
                        frame('screen-wall-of-thanks-skeleton')
                        time.sleep(2.0)
                        frame('screen-wall-of-thanks-skeleton-later')
                    if has_row or os.environ.get('CAPTURE_E72_FIELDS') == '1':
                        break
                if page == 'contributors' and 'ContainerActivity' in focus_line() and exact_label('App Contributors'):
                    shot('screen-app-contributors-oneui-bar-diagnostic')
                    w,h = size()
                    for i in range(2):
                        shell(f'input swipe {w//2} {int(h*.83)} {w//2} {int(h*.36)} 500')
                        time.sleep(1.2)
                        shot(f'screen-app-contributors-scrolled-{i+1}-diagnostic')
                    break
                if page == 'limit' and 'ContainerActivity' in focus_line() and exact_label('App data limit'):
                    if capture_fragment('screen-app-data-limit-diagnostic','App data limit',require_toolbar_add=True):
                        capture_app_limit_flow()
                        capture_limit_picker()
                        if os.environ.get('CAPTURE_E72_FIELDS') == '1':
                            undo_sheet_flow()
                    break
                if proc.poll() is not None:
                    break
            else:
                shot(f'{page}-preview-not-reached')
        finally:
            shell(f'am force-stop {PKG}')
            try:
                proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                proc.terminate()
                proc.wait(timeout=5)


def capture_setup_wizard():
    if 'SetupActivity' not in focus_line() or bottom_bar_rect():
        shot('setup-wizard-first-step-not-reached')
        return
    shot('screen-setup-wizard-first-step')
    welcome = package_row('next')
    for label in ('Continue','Next','Get started','Start'):
        hit = exact_label(label)
        if not hit and welcome and label == 'Next':
            x1,y1,x2,y2 = welcome[0]
            hit = ((x1+x2)//2,(y1+y2)//2)
        if hit:
            tap(*hit,pause=1.2)
            if 'SetupActivity' in focus_line() and bottom_bar_rect() is None:
                shot('screen-setup-wizard-second-step')
                if tap_up():
                    shot('screen-setup-wizard-after-up')
            return


def capture_crash_report():
    # Opens the report preview with inert diagnostic text. Never taps a sharing control.
    r = adb('shell',f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity --es datamonitor.crashReport CI_preview')
    print('Crash Report diagnostic launch:',r.returncode,r.stdout,r.stderr,flush=True)
    time.sleep(1.5)
    if 'CrashReportActivity' in focus_line():
        shot('screen-crash-report-oneui-bar-diagnostic')
        row = package_row('device_info_logs_row')
        if row and tap_rect(row[0],.6):
            shot('screen-crash-report-checkbox-first-tap-diagnostic')
            if os.environ.get('CAPTURE_E72_FIELDS') == '1':
                probe_nodes('crash-report', 'screen-crash-report-checkbox-first-tap-diagnostic', (
                    ('checkbox-checked', lambda nd: nd.get('checkable') == 'true' and nd.get('checked') == 'true'),
                ))
            row = package_row('device_info_logs_row')
            if row and tap_rect(row[0],.6):
                shot('screen-crash-report-checkbox-second-tap-diagnostic')
        system_back()


def probe_nodes(name, frame_name, preds):
    """Records where the views a colour measurement needs actually are on screen.

    The colour itself is read from the PNG afterwards, so a probe is only the rectangle to
    read plus what the view says about itself; nothing here guesses a colour."""
    try:
        root = ET.fromstring(fresh_ui_xml())
    except ET.ParseError:
        print('probe', name, 'no ui dump', flush=True)
        return []
    found = []
    for label, pred in preds:
        for node in root.iter('node'):
            try:
                if not pred(node):
                    continue
            except Exception:
                continue
            m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get('bounds', ''))
            if not m:
                continue
            found.append({'probe': label,
                          'frame': frame_name if frame_name.endswith('-' + MODE) else f'{frame_name}-{MODE}',
                          'bounds': list(map(int, m.groups())),
                          'text': node.get('text', ''),
                          'desc': node.get('content-desc', ''),
                          'resource': node.get('resource-id', ''),
                          'class': node.get('class', ''),
                          'checked': node.get('checked'),
                          'clickable': node.get('clickable')})
    path = os.path.join(OUT, f'probes-{MODE}.jsonl')
    with open(path, 'a') as f:
        for item in found:
            f.write(json.dumps(item) + '\n')
    print('probes', name, found, flush=True)
    return found


def capture_toast(name):
    """A frame and the two system dumps that name a toast, taken while it is still up."""
    time.sleep(.4)
    frame('screen-toast-' + name)
    with open(os.path.join(OUT, f'toast-{name}-{MODE}.txt'), 'w') as f:
        f.write('===== dumpsys window windows\n')
        f.write(shell('dumpsys window windows'))
        f.write('\n===== dumpsys notification --noredact\n')
        f.write(shell('dumpsys notification --noredact'))
    print('toast probe taken for', name, flush=True)


def plan_save_toast(w, h):
    """SetupFragment's toast: Save on the data plan screen fires "Data plan saved"."""
    if not ensure_main_screen():
        return
    if not tap_bottom_tab(1):
        note_missing('the plan tab before the toast')
        return
    plan = wait_for_row('Add data plan', w, h) or wait_for_row('Edit data plan', w, h, 2)
    if not plan or not tap(*plan, pause=2):
        note_missing('the data plan entry before the toast')
        return
    field = package_row('data_limit')
    if field and tap_rect(field[0], .8):
        shell('input keyevent KEYCODE_MOVE_END ' + ' '.join(['KEYCODE_DEL'] * 12))
        shell('input text 5')
        system_back()
        gb = exact_label('GB')
        if gb:
            tap(*gb, pause=.5)
    save = package_row('menu_save') or package_row('toolbar_save')
    if not save:
        note_missing('the Save action on the data plan screen')
        return
    tap_rect(save[0], 0)
    capture_toast('setup-plan-saved')


def undo_sheet_flow():
    """E73: the swipe Undo sheet with both endings, witnessed by the app's own prefs file.

    One swipe, then Undo: the row has to come back and stay saved. A second swipe, then the
    sheet swiped away: that is the old onDismissed path, so the removal has to commit."""
    log = []
    try:
        for _ in range(5):
            labels = [l for l, _, _ in nodes()]
            if 'app data limit' in labels and 'select an app' not in labels:
                break
            system_back()
            time.sleep(1.0)
        if not package_row('app_name') and not tap_up():
            note_missing('the app limit list before the swipe')
            return
        time.sleep(1.0)
        if package_row('delete'):
            row = package_row('app_name')
            if row:
                tap_rect(row[0], .9)
                time.sleep(.8)
        log.append(('delete bar visible before the swipe', bool(package_row('delete'))))
        log.append(('prefs file', shell(f'run-as {PKG} ls shared_prefs')))
        before = shell(f'run-as {PKG} cat shared_prefs/app_data_limit_prefs.xml')
        log.append(('prefs-before', before))
        rows_before = [l for l, _, _ in nodes()]
        log.append(('rows-before', rows_before))

        def swipe_row():
            row = package_row('app_name')
            if not row:
                note_missing('a limit row to swipe')
                return False
            x1, y1, x2, y2 = row[0]
            cy = (y1 + y2) // 2
            shell(f'input swipe {x1 + int((x2 - x1) * .85)} {cy} {x1 + int((x2 - x1) * .1)} {cy} 300')
            time.sleep(1.5)
            return True

        if not swipe_row():
            return
        n = frame('screen-undo-sheet')
        probe_nodes('undo-sheet', n, (
            ('undo-message', lambda nd: (nd.get('resource-id') or '').endswith('/undo_message')),
            ('undo-action', lambda nd: (nd.get('resource-id') or '').endswith('/undo_action')),
        ))
        log.append(('undo sheet labels', [l for l, _, _ in nodes()]))
        undo = package_row('undo_action')
        if not undo:
            note_missing('the Undo action in the swipe sheet')
            log.append(('undo action', 'not in the tree'))
        else:
            tap_rect(undo[0], 1.8)
            frame('screen-undo-restored')
            log.append(('prefs-after-undo', shell(f'run-as {PKG} cat shared_prefs/app_data_limit_prefs.xml')))
            log.append(('rows-after-undo', [l for l, _, _ in nodes()]))
        # Second swipe, this time the sheet is dismissed instead of undone.
        if swipe_row():
            frame('screen-undo-sheet-second')
            w, h = size()
            shell(f'input swipe {w // 2} {int(h * .70)} {w // 2} {int(h * .99)} 300')
            time.sleep(2.0)
            frame('screen-undo-committed')
            log.append(('prefs-after-dismiss', shell(f'run-as {PKG} cat shared_prefs/app_data_limit_prefs.xml')))
            log.append(('rows-after-dismiss', [l for l, _, _ in nodes()]))
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('Undo flow failed:', repr(exc), flush=True)
    finally:
        with open(os.path.join(OUT, f'undo-flow-{MODE}.txt'), 'w') as f:
            for tag, value in log:
                f.write('== %s\n%r\n\n' % (tag, value))
        print('undo flow written', flush=True)


def exclude_spinner_pass(w, h):
    """E77: the exclude-apps screen photographed while its app list is still loading.

    The load is short, so this takes frames with no pause between them and records whether a
    progress view is in the tree at that moment; a frame without the spinner is reported as such.
    The row lives on Home, not in Settings."""
    row = wait_for_row('Exclude apps', w, h)
    for _ in range(3):
        if row:
            break
        shell(f'input swipe {w // 2} {int(h * .70)} {w // 2} {int(h * .40)} 450')
        time.sleep(1)
        row = wait_for_row('Exclude apps', w, h, 2)
    if not row or not tap(*row, pause=0):
        note_missing('the exclude apps row on Home')
        return
    for i in range(5):
        n = frame(f'screen-exclude-apps-loading-{i}')
        probe_nodes(f'exclude-loading-{i}', n, (
            ('progress', lambda nd: 'ProgressBar' in (nd.get('class') or '')),
            ('row', lambda nd: (nd.get('resource-id') or '').endswith('/app_name')),
        ))
        time.sleep(.2)


def home_progress_pass(w, h):
    """E78: the progress bar in the Home card and in the App usage rows, in this theme.

    The track colour carries 45% alpha, so what it looks like depends on the surface under it:
    the frame is the evidence, and the probe records the bar's rectangle for measuring."""
    if not ensure_main_screen():
        note_missing('the app before the Home progress frames')
        return
    if not tap_bottom_tab(0):
        note_missing('the Home tab')
    time.sleep(1.8)
    n = raw_frame('screen-home-progress')
    dump_ui(n)
    probe_nodes('home-progress', n, (
        ('home-progress', lambda nd: 'ProgressBar' in (nd.get('class') or '')),
    ))
    if not tap_bottom_tab(2):
        note_missing('the App data usage tab')
        return
    time.sleep(2.5)
    n = raw_frame('screen-app-usage-progress')
    dump_ui(n)
    probe_nodes('app-usage-progress', n, (
        ('usage-progress', lambda nd: 'ProgressBar' in (nd.get('class') or '')),
    ))


def home_title_pass(w, h):
    """The Home large title, before and after a scroll, with the top-of-screen text bounds
    recorded so its left edge can be measured in dp instead of eyeballed."""
    if not ensure_main_screen():
        note_missing('the app before the Home title frames')
        return
    if not tap_bottom_tab(0):
        note_missing('the Home tab before the title frames')
    time.sleep(1.8)

    def top_text(nd):
        try:
            y1 = int(re.findall(r'\d+', nd.get('bounds', ''))[1])
        except Exception:
            return False
        return bool((nd.get('text') or '').strip()) and y1 < 700

    n = raw_frame('screen-home-title')
    dump_ui(n)
    probe_nodes('home-title', n, (('top-text', top_text),))
    shell(f'input swipe {w // 2} {int(h * .62)} {w // 2} {int(h * .34)} 400')
    time.sleep(1.5)
    n = raw_frame('screen-home-title-scrolled')
    dump_ui(n)
    probe_nodes('home-title-scrolled', n, (('top-text', top_text),))
    shell(f'input swipe {w // 2} {int(h * .34)} {w // 2} {int(h * .72)} 400')
    time.sleep(1.2)


def record_widget_card(key, frame_name):
    """Records the widget's own rectangle on Home, from the launcher's host view, so the card
    can be cropped out of the frame instead of shipping a whole screenshot."""
    try:
        root = ET.fromstring(fresh_ui_xml())
    except ET.ParseError:
        print('no ui dump for', frame_name, flush=True)
        return
    density = 2.625
    m = re.search(r'Physical density:\s*(\d+)', shell('wm density'))
    if m:
        density = int(m.group(1)) / 160.0
    for n in root.iter('node'):
        if not n.get('class', '').endswith('LauncherAppWidgetHostView'):
            continue
        b = re.findall(r'\d+', n.get('bounds', ''))
        if len(b) != 4:
            continue
        x1, y1, x2, y2 = map(int, b)
        entry = {'key': key, 'frame': frame_name, 'label': n.get('content-desc', ''),
                 'bounds': [x1, y1, x2, y2], 'density': density,
                 'width_dp': round((x2 - x1) / density, 1),
                 'height_dp': round((y2 - y1) / density, 1)}
        with open(os.path.join(OUT, f'widget-cards-{MODE}.jsonl'), 'a') as f:
            f.write(json.dumps(entry) + '\n')
        print('widget card', entry, flush=True)
        return
    print('no widget host view in', frame_name, flush=True)


def widget_fill_pass(w, h):
    """E101: the light widget palette, with the progress bar actually filled.

    The bar is mobile-used / plan, so the usual 5 GB plan leaves it at 0% and the fill colour
    cannot be measured. The plan is set small enough that the usage this emulator already has
    fills it: 0.05 MB first, and 1 MB if the field refuses the fraction."""
    if not open_app():
        note_missing('the app before the widget fill pass')
        return
    for amount in ('0.05', '1'):
        if not change_plan(w, h, amount, unit='MB'):
            note_missing(f'the {amount} MB plan')
            return
        reset_launcher()
        widget_inventory_and_update(w, h, diagnostic=True,
                                    widget_label='data plan & chart (4\u00d72)',
                                    key='fill-4x2-chart', set_test_plan=False)
        record_widget_card('fill-4x2-chart', f'fill-4x2-chart-widget-plan-before-{MODE}')
        percent = [l for l, _, _ in nodes() if l.strip().endswith('%')]
        print('widget percent after the', amount, 'MB plan:', percent, flush=True)
        with open(os.path.join(OUT, f'widget-fill-{MODE}.txt'), 'a') as f:
            f.write(f'plan={amount} MB percent={percent}\n')
        if percent and percent[0].strip() not in ('0%',):
            return


def widget_gallery_pass(w, h):
    """Every widget provider once, on Home alone, in this theme, with its own rectangle recorded."""
    if open_app():
        change_plan(w, h, 5)
    for key, label in ALL_WIDGETS:
        reset_launcher()
        widget_inventory_and_update(w, h, diagnostic=True, widget_label=label, key=key, set_test_plan=False)
        frame_name = f'{key}-widget-plan-before-{MODE}'
        record_widget_card(key, frame_name)


def links_pass(w, h):
    """E87: the About screen's links. The URL that actually opens is read from logcat, because
    the label can say one thing and the intent another."""
    open_overflow()
    if not tap_label('settings', 2.6):
        note_missing('the settings row before About')
        return
    if not (tap_label('about', 2.6) or tap_label('about the app', 2.4)):
        note_missing('the About row in settings')
        return
    shot_screen('screen-about')
    labels = [l for l, _, _ in nodes()]
    print('About labels:', labels, flush=True)
    row = None
    for want in ('github', 'repository', 'source code', 'source'):
        row = exact_label(want)
        if row:
            break
    if not row:
        note_missing('the repository row on About')
        return
    shell('logcat -c')
    tap(*row, pause=3)
    time.sleep(1.5)
    with open(os.path.join(OUT, f'about-link-intents-{MODE}.txt'), 'w') as f:
        f.write('===== focus after the tap\n')
        f.write(focus_line())
        f.write('\n===== VIEW intents in logcat\n')
        f.write(shell('logcat -d | grep -iE "android.intent.action.VIEW|START u0" | tail -40'))
    shot_screen('screen-about-after-repo-tap')
    system_back()
    time.sleep(1)


def wall_skeleton_pass():
    """The Wall of Thanks with the network cut, so the placeholder rows stay up.

    The skeleton only exists while the donor list cannot load, so the network is taken away
    first, the page opened, and the network put back afterwards."""
    shell('cmd connectivity airplane-mode enable')
    shell('settings put global airplane_mode_on 1')
    shell('svc wifi disable')
    shell('svc data disable')
    time.sleep(3)
    with open(os.path.join(OUT, f'network-off-{MODE}.txt'), 'w') as f:
        f.write(shell('settings get global airplane_mode_on'))
        f.write(shell('dumpsys connectivity | head -30'))
        f.write(shell('dumpsys wifi | head -15'))
    try:
        test_hidden_surfaces(('wall',))
    finally:
        shell('cmd connectivity airplane-mode disable')
        shell('settings put global airplane_mode_on 0')
        shell('svc wifi enable')
        shell('svc data enable')
        time.sleep(3)
        with open(os.path.join(OUT, f'network-back-{MODE}.txt'), 'w') as f:
            f.write(shell('settings get global airplane_mode_on'))


def e72_fields_pass(w, h):
    """E72/E72b/E73: the accent, the two One UI fields, the toast behaviour and the probes
    their colours are measured from afterwards."""
    with open(os.path.join(OUT, f'uimode-{MODE}.txt'), 'w') as f:
        f.write(shell('cmd uimode night'))
        f.write(shell('dumpsys uimode'))
    with open(os.path.join(OUT, f'display-{MODE}.txt'), 'w') as f:
        f.write(shell('wm size'))
        f.write(shell('wm density'))
    # 1. The settings list with a switch in the ON state: that track is the accent.
    if goto_home_tab(w, h):
        open_overflow()
        if tap_label('settings', 2.6):
            for label in ('save results', 'disable haptics'):
                if set_preference_switch(label, True, w, h):
                    print('switch on:', label, flush=True)
                    break
                note_missing('the %s switch' % label)
            n = raw_frame('screen-settings-switch-on')
            dump_ui(n)
            probe_nodes('settings', n, (
                ('switch-on', lambda nd: nd.get('checkable') == 'true' and nd.get('checked') == 'true'),
                ('row-title', lambda nd: (nd.get('text') or '').strip().casefold() in ('save results', 'disable haptics')),
            ))
            shot_screen('screen-settings')
        else:
            note_missing('the settings row in the overflow menu')
    # 2. The exclude screen's loading frames, reached from Home where the row actually is.
    if goto_home_tab(w, h):
        exclude_spinner_pass(w, h)
    # 3. SetupFragment's toast, the Home progress bars and the Home title.
    if goto_home_tab(w, h):
        plan_save_toast(w, h)
        home_progress_pass(w, h)
        home_title_pass(w, h)
    # 3. The two restyled fields, the picker's selected pill, and the swipe Undo sheet.
    test_hidden_surfaces(('limit',))
    capture_crash_report()
    capture_server_sheets()
    test_hidden_surfaces(('custom_session',))
    # 4. The Wall of Thanks screen with the network cut (it shows the error state, not a skeleton).
    wall_skeleton_pass()
    # 5. Last, because the repo row hands the screen to the browser and everything after it
    #    would be looking at Chrome: the About link, and the contributors list.
    if goto_home_tab(w, h):
        links_pass(w, h)
    test_hidden_surfaces(('contributors',))


def ensure_main_screen():
    """Gets to the app's own tabbed screens.

    A plain launch does land on MainActivity with the bottom bar - the diagnostic pass proved it -
    so a miss here means the app was left in a sub-screen or a sheet, not that onboarding is
    unfinished. The recovery is therefore the same relaunch goto_home_tab uses, and a failure
    leaves a frame behind instead of only a line in the log."""
    if in_app() and bottom_bar_rect():
        return True
    grant_setup_permissions()
    shell(f'am force-stop {PKG}')
    time.sleep(1.2)
    if not open_app():
        shot('main-screen-not-reached')
        note_missing('the app after a relaunch')
        return False
    time.sleep(2)
    if not in_app() or not bottom_bar_rect():
        walk_onboarding()
        time.sleep(1.5)
    ok = bool(in_app() and bottom_bar_rect())
    if not ok:
        shot('main-screen-not-reached')
        note_missing('the app main screen after the setup steps')
    return ok


def grant_setup_permissions():
    """The first-launch wizard gates the tabbed screens on two permissions and the battery
    whitelist; without them the app opens on the wizard every time and no bottom bar exists."""
    shell(f'appops set {PKG} GET_USAGE_STATS allow')
    shell(f'pm grant {PKG} android.permission.READ_PHONE_STATE')
    shell(f'dumpsys deviceidle whitelist +{PKG}')
    time.sleep(.6)


def goto_home_tab(w, h):
    """Relaunches the app and lands on its Home tab.

    Back presses out of a sub-screen were leaving the app in a state with no bottom bar, which
    silently skipped the plan, the toast and the Home frames in the previous field run."""
    grant_setup_permissions()
    shell(f'am force-stop {PKG}')
    time.sleep(1.2)
    if not open_app():
        note_missing('the app after a relaunch')
        return False
    if not in_app() or not bottom_bar_rect():
        walk_onboarding()
    if not tap_bottom_tab(0):
        note_missing('the Home tab after a relaunch')
        return False
    time.sleep(1.5)
    return True


def exclude_pass(w, h):
    """The Exclude apps selection bar and its confirm sheet.

    Delete only exists in selection mode with something in the list, so an app is added first:
    Setup -> Exclude apps -> + -> pick an app -> long-press the row -> Delete."""
    shell(f'am force-stop {PKG}')
    time.sleep(1.0)
    go_home()
    if not open_app():
        note_missing('the app before the exclude pass')
        return
    time.sleep(1.5)
    if not tap_bottom_tab(1):
        note_missing('the setup tab for the exclude pass')
        return
    time.sleep(1.2)
    row = wait_for_row('Exclude apps', w, h, 12)
    if not row or not tap(*row, pause=2.6):
        note_missing('the Exclude apps row')
        return
    time.sleep(1.6)
    print('exclude page labels:', [l for l, _, _ in nodes()], flush=True)
    shot_screen('screen-exclude-page')
    # + in the app bar, then the app picker.
    added = False
    for want in ('add application', 'add', '+'):
        hit = exact_label(want)
        if hit:
            tap(*hit, pause=2.0)
            added = True
            break
    if not added:
        row = package_row('add_app') or package_row('menu_add')
        if row:
            tap_rect(row[0], 2.0)
            added = True
    if not added:
        note_missing('the add button on the Exclude apps page')
        return
    time.sleep(1.6)
    print('picker labels:', [l for l, _, _ in nodes()], flush=True)
    picked = False
    for want in ('chrome', 'gmail', 'youtube', 'photos', 'maps'):
        hit = exact_label(want)
        if hit:
            tap(*hit, pause=1.8)
            picked = True
            break
    if not picked:
        note_missing('an app in the exclude picker')
        return
    time.sleep(1.6)
    print('after picking:', [l for l, _, _ in nodes()], flush=True)
    long_press(w * .5, h * .32)
    time.sleep(1.4)
    labels = [l for l, _, _ in nodes()]
    print('selection mode labels:', labels, flush=True)
    if not any('delete' in l for l in labels):
        note_missing('selection mode with a Delete action')
        return
    frame('screen-exclude-selection')
    hit = exact_label('delete')
    if hit:
        tap(*hit, pause=1.8)
        labels = [l for l, _, _ in nodes()]
        print('after Delete:', labels, flush=True)
        if any('cancel' in l for l in labels):
            frame('screen-exclude-delete-sheet')
        else:
            note_missing('the confirm sheet after Delete')
    else:
        note_missing('the Delete action')


def final_pass(w, h):
    """E128 captures plus the two screens the smoke pass did not reach.

    The delete confirmation sheet is reached from App usage, by opening a row, because Settings
    has no 'exclude' row any more."""
    log = []
    go_home()
    if not open_app():
        note_missing('the app before the final pass')
        return
    time.sleep(1.5)
    shot_screen('screen-final2-home')

    open_overflow()
    if tap_label('settings', 2.6):
        time.sleep(1.0)
        shot_screen('screen-final2-settings')
    else:
        note_missing('the settings row for the final pass')

    # A force-stop before the tab phases: the Settings container otherwise stays in front and
    # there is no bottom bar to tap.
    shell(f'am force-stop {PKG}')
    time.sleep(1.0)
    go_home()
    open_app()
    time.sleep(1.5)
    if tap_bottom_tab(1):
        time.sleep(1.2)
        row = wait_for_row('Add data plan', w, h) or wait_for_row('Edit data plan', w, h, 2)
        if row:
            tap(*row, pause=2.0)
            shot_screen('screen-final2-plan')
        else:
            note_missing('the data plan row for the final pass')
    else:
        note_missing('the setup tab for the final pass')

    # App usage -> open a row -> whatever confirm sheet it raises.
    shell(f'am force-stop {PKG}')
    time.sleep(1.0)
    go_home()
    open_app()
    time.sleep(1.5)
    if tap_bottom_tab(2):
        time.sleep(1.6)
        log.append(('app usage labels', [l for l, _, _ in nodes()]))
        row = None
        for want in ('system apps', 'user apps'):
            hit = exact_label(want)
            if hit:
                row = hit
                break
        if row:
            tap(*row, pause=2.0)
            log.append(('after opening a row', [l for l, _, _ in nodes()]))
            labels = [l for l, _, _ in nodes()]
            if any('delete' in l for l in labels) or any('cancel' in l for l in labels):
                frame('screen-final2-delete-sheet')
            else:
                note_missing('a confirm sheet from the App usage row')
        else:
            note_missing('an App usage row to open')
    else:
        note_missing('the App usage tab for the sheet')
    with open(os.path.join(OUT, f'final-pass-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))

    # The widget configuration page.
    reset_launcher()
    widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                key='final2-widget', set_test_plan=False)
    bound = []
    pending = None
    for line in shell('dumpsys appwidget').splitlines():
        m = re.match(r'\s*\[\d+\] id=(\d+)', line)
        if m:
            pending = m.group(1)
            continue
        if pending and 'provider=' in line:
            if 'onedatamonitor' in line.lower():
                bound.append(pending)
            pending = None
    if bound:
        adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                    f'--ei appWidgetId {bound[-1]}')
        time.sleep(2.5)
        shot_screen('screen-final2-widget-config')
    else:
        note_missing('a bound widget id for the final pass')
    print('final pass done', flush=True)


def read_app_prefs(name='user_prefs'):
    """The app's own preferences file, read as the app's uid (the debug build allows run-as)."""
    return adb('shell', 'run-as', PKG, 'cat', f'shared_prefs/{name}.xml').stdout or ''


def write_app_prefs(text, name='user_prefs'):
    """Puts a preferences file back as the app's uid, the way the app itself writes it."""
    cmd = f"run-as {PKG} sh -c 'cat > /data/data/{PKG}/shared_prefs/{name}.xml'"
    return subprocess.run(('adb', 'shell', cmd), input=text.encode('utf-8'),
                          capture_output=True, check=False)


def e130_pass(w, h):
    """E130/E131: the page inset is now one 10dp token, so the pages whose layout files changed
    are opened, recorded and captured in both themes.

    Every phase is independent: a screen that cannot be reached is reported and the rest of the
    run still happens, so one miss never costs the whole capture set."""
    report = []

    def labels():
        return [l for l, _, _ in nodes()]

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.0)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def record(name, note=''):
        crash = report_app_crashes(f'e130-{name}')
        current = labels()
        report.append((name, focus_line().strip()[:140], len(current), current[:10], bool(crash), note))
        print('e130', name, 'labels', len(current), 'crash', bool(crash), flush=True)

    def step(name, action):
        try:
            note = action() or ''
        except Exception as exc:
            report.append((name, 'EXCEPTION', 0, [repr(exc)], False, ''))
            print('e130', name, 'exception', repr(exc), flush=True)
            return
        record(name, note)

    def home():
        if not restart():
            note_missing('the app before the Home frame')
        shot_screen('screen-e130-home')

    def settings():
        if not restart():
            note_missing('the app before the Settings frame')
            return 'not reached'
        open_overflow()
        time.sleep(1.0)
        if not tap_label('settings', 2.6):
            note_missing('the Settings row in the overflow menu')
            return 'not reached'
        time.sleep(1.2)
        shot_screen('screen-e130-settings')

    def limit_list():
        """Setup -> App data usage alert: the app data limit page, then one limit so the card
        carries a row instead of an empty surface."""
        if not restart():
            note_missing('the app before the app data limit page')
            return 'not reached'
        if not tap_bottom_tab(1):
            note_missing('the Setup tab for the app data limit page')
            return 'not reached'
        time.sleep(1.2)
        row = wait_for_row('App data usage alert', w, h, 10)
        if not row:
            note_missing('the App data usage alert row on the Setup tab')
            return 'not reached'
        tap(*row, pause=2.2)
        time.sleep(1.6)
        shot_screen('screen-e130-limit-list')
        print('limit list labels:', labels(), flush=True)
        add = package_row('menu_add_app')
        if not add:
            note_missing('the add action on the app data limit page')
            return 'list page only'
        tap_rect(add[0], 1.4)
        time.sleep(1.4)
        target = exact_label('select an app')
        if target:
            tap(*target, pause=1.8)
        else:
            picker_row = package_row('app_picker')
            if not picker_row:
                note_missing('the app picker row in the add sheet')
                return 'list page only'
            tap_rect(picker_row[0], 1.8)
        for _ in range(8):
            if package_row('app_name'):
                break
            time.sleep(.8)
        frame('screen-e130-limit-picker')
        picked = package_row('app_name')
        if not picked or not tap_rect(picked[0], 1.4):
            note_missing('an app row in the limit picker')
            return 'list page only'
        time.sleep(1.2)
        field = package_row('data_limit')
        if field and tap_rect(field[0], .9):
            shell('input keyevent KEYCODE_MOVE_END ' + ' '.join(['KEYCODE_DEL'] * 6))
            shell('input text 1')
            system_back()
        ok = package_row('ok')
        if not ok or not tap_rect(ok[0], 2.0):
            note_missing('the OK action in the add sheet')
            return 'list page only'
        time.sleep(1.6)
        shot_screen('screen-e130-limit-list-row')
        print('limit list with a row:', labels(), flush=True)

    def exclude_flow():
        """Setup -> Exclude apps -> + -> pick an app -> long-press the row -> Delete.

        Delete only exists in selection mode with an app in the list, and the confirm sheet the
        parent wants is whatever that Delete raises."""
        if not restart():
            note_missing('the app before the Exclude apps page')
            return 'not reached'
        if not tap_bottom_tab(1):
            note_missing('the Setup tab for the Exclude apps page')
            return 'not reached'
        time.sleep(1.2)
        row = wait_for_row('Exclude apps', w, h, 12)
        if not row:
            note_missing('the Exclude apps row on the Setup tab')
            return 'not reached'
        tap(*row, pause=2.4)
        time.sleep(1.6)
        shot_screen('screen-exclude-page')
        print('exclude page labels:', labels(), flush=True)
        add = package_row('menu_add_app')
        if not add:
            note_missing('the add action on the Exclude apps page')
            return 'page only'
        tap_rect(add[0], 1.6)
        for _ in range(10):
            if package_row('app_name') or exact_label('user apps'):
                break
            time.sleep(.8)
        frame('screen-e130-app-picker')
        print('app picker labels:', labels(), flush=True)
        picked = False
        for want in ('chrome', 'gmail', 'youtube', 'photos', 'maps', 'camera'):
            hit = exact_label(want)
            if hit:
                tap(*hit, pause=2.0)
                picked = True
                break
        if not picked:
            first = package_row('app_name')
            if first:
                picked = tap_rect(first[0], 2.0)
        if not picked:
            note_missing('an app row in the app picker')
            return 'page only'
        time.sleep(2.0)
        print('after picking:', labels(), flush=True)
        target = package_row('app_name')
        if not target:
            note_missing('the excluded app row to long-press')
            return 'page only'
        x1, y1, x2, y2 = target[0]
        long_press((x1 + x2) // 2, (y1 + y2) // 2, 1200)
        time.sleep(1.6)
        current = labels()
        print('selection mode labels:', current, flush=True)
        if not any('delete' in l for l in current):
            note_missing('selection mode with a Delete action')
            return 'page only'
        frame('screen-exclude-selection')
        hit = exact_label('delete')
        if not hit:
            note_missing('the Delete action in selection mode')
            return 'page and selection mode'
        tap(*hit, pause=2.0)
        current = labels()
        print('after Delete:', current, flush=True)
        if any('cancel' in l for l in current) or any('remove selected' in l for l in current):
            frame('screen-exclude-delete-sheet')
        else:
            note_missing('the confirm sheet after Delete')
            return 'page and selection mode'

    def wizard():
        """The first-run screens: the welcome page, the battery step and the two permission
        steps. SetupActivity sends MainActivity to the front whenever usage access is granted,
        so the access is withdrawn for this phase and put back at the end of it."""
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        original = read_app_prefs()
        if 'is_setup_complete' not in original:
            note_missing('the setup-complete preference (run-as could not read user_prefs.xml)')
            return 'not reached'
        edited = re.sub(r'(<boolean name="is_setup_complete" value=")true(")',
                        r'\1false\2', original)
        if edited == original:
            print('e130 wizard: is_setup_complete was not true; leaving the prefs as they are',
                  flush=True)
        write_app_prefs(edited)

        def restore():
            write_app_prefs(original)
            shell(f'appops set {PKG} GET_USAGE_STATS allow')
            shell(f'am force-stop {PKG}')
            time.sleep(1.0)
            back = open_app()
            time.sleep(1.8)
            print('e130 wizard restored:', back, focus_line().strip(),
                  bool(bottom_bar_rect()), flush=True)

        shell(f'appops set {PKG} GET_USAGE_STATS ignore')
        shell(f'am force-stop {PKG}')
        time.sleep(1.0)
        adb('shell', f'am start -W -n {LAUNCH}')
        time.sleep(3.0)
        print('welcome focus:', focus_line().strip(), flush=True)
        if 'SetupActivity' not in focus_line():
            note_missing('the first-run wizard (SetupActivity did not stay in front)')
            restore()
            return 'not reached'
        frame('screen-e130-welcome')
        if tap_label('get started', 2.4):
            time.sleep(1.6)
            frame('screen-e130-battery-optimisation')
        else:
            note_missing('the Get started action on the welcome screen')
        for value, name in ((180, 'usage'), (181, 'phone')):
            adb('shell', f'am force-stop {PKG}')
            time.sleep(1.0)
            adb('shell', f'am start -W -n {LAUNCH} --ei SETUP_VALUE {value}')
            time.sleep(2.6)
            print(f'permission {name} focus:', focus_line().strip(), flush=True)
            if 'SetupActivity' in focus_line():
                frame(f'screen-e130-permission-{name}')
            else:
                note_missing(f'the {name} permission step')
        restore()

    step('home', home)
    step('settings', settings)
    step('limit-list', limit_list)
    step('exclude', exclude_flow)
    step('wizard', wizard)

    with open(os.path.join(OUT, f'e130-report-{MODE}.txt'), 'w') as f:
        for name, focus, count, first, crash, note in report:
            f.write('== %s\nfocus: %s\nlabels: %d %r\ncrash: %s\nnote: %s\n\n'
                    % (name, focus, count, first, crash, note))
    print('e130 pass done', flush=True)


def divider_pass(w, h):
    """E132/E133: the preference rows draw their own dividers now, and the Home card's three
    dividers moved to 70dp.

    Every preference screen is photographed in both themes and its view tree dumped, so a divider
    that starts in the wrong place is a measured number and not an impression."""
    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.0)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def tree(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        print('view hierarchy written:', name, MODE, flush=True)

    def scroll(down, times, w, h):
        start, end = (int(h * .75), int(h * .35)) if down else (int(h * .30), int(h * .70))
        for _ in range(times):
            shell(f'input swipe {w // 2} {start} {w // 2} {end} 300')
            time.sleep(.6)

    # Settings, top and bottom: the rows the dividers are for.
    if not restart():
        note_missing('the app before the Settings dividers')
        return
    open_overflow()
    time.sleep(.9)
    if not tap_label('settings', 2.6):
        note_missing('the settings row in the overflow menu')
    else:
        time.sleep(1.2)
        shot_screen('screen-divider-settings')
        tree('divider-settings')
        scroll(True, 3, w, h)
        shot_screen('screen-divider-settings-bottom')
        tree('divider-settings-bottom')
        scroll(False, 3, w, h)
        # About is the second preference screen: a section header and a card there show whether
        # the divider rule holds away from Settings.
        if tap_label('about', 2.6) or tap_label('about the app', 2.4):
            time.sleep(1.2)
            shot_screen('screen-divider-about')
            tree('divider-about')
        else:
            note_missing('the About row in Settings')

    # The Setup tab: preference categories, the case where a header must carry no divider.
    if not restart():
        note_missing('the app before the Setup tab dividers')
        return
    if not tap_bottom_tab(1):
        note_missing('the Setup tab for the divider check')
        return
    time.sleep(1.6)
    scroll(False, 3, w, h)
    shot_screen('screen-divider-setup-top')
    tree('divider-setup-top')
    scroll(True, 4, w, h)
    shot_screen('screen-divider-setup-bottom')
    tree('divider-setup-bottom')

    # The Home card: its three dividers.
    if not restart():
        note_missing('the app before the Home card dividers')
        return
    shot_screen('screen-divider-home')
    tree('divider-home')
    print('divider pass done', flush=True)


def sheet_gap():
    """The gap between a sheet's top edge and its first row, in dp, read from the UI tree.

    Absolute bounds, so the number is the distance on screen and not an offset inside a parent."""
    density = 420
    path = os.path.join(OUT, f'display-{MODE}.txt')
    if os.path.exists(path):
        m = re.search(r'Physical density:\s*(\d+)', open(path, errors='replace').read())
        if m:
            density = int(m.group(1))
    scale = 160.0 / density
    rows = {}
    try:
        root = ET.fromstring(fresh_ui_xml())
    except ET.ParseError:
        return {'error': 'no ui dump'}
    for node in root.iter('node'):
        rid = (node.get('resource-id') or '').split('/')[-1]
        m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get('bounds') or '')
        if not m or not rid:
            continue
        rows.setdefault(rid, tuple(map(int, m.groups())))
    sheet = rows.get('design_bottom_sheet') or rows.get('sheet_root')
    title = rows.get('confirm_title')
    if not sheet or not title:
        return {'sheet': sheet, 'title': title, 'gap': 'not measured'}
    gap_px = title[1] - sheet[1]
    body = rows.get('confirm_body')
    footer = rows.get('footer')
    return {'sheet_bounds': sheet, 'title_bounds': title,
            'gap_px': gap_px, 'gap_dp': round(gap_px * scale, 1),
            'title_top_from_screen_dp': round(title[1] * scale, 1),
            'sheet_height_dp': round((sheet[3] - sheet[1]) * scale, 1),
            'body_bounds': body, 'footer_bounds': footer,
            'title_to_body_dp': round((body[1] - title[3]) * scale, 1) if body else None}


def e134_pass(w, h):
    """E134: the confirm sheet has to open, and every other sheet and dialog is tapped through.

    A sheet that opens is recorded with the labels it shows; a sheet that crashes is recorded with
    the exception from the crash buffer, verbatim. Each phase is independent."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e134', tag, current, flush=True)
        return current

    def crash(tag):
        hit = report_app_crashes(tag)
        if hit:
            log.append((tag + ' crash', 'see logcat-crash-' + tag + '.txt'))
        return hit

    def find_row(label, w, h, tries=16):
        """A slow drag per step: a fast fling jumps past the row it is looking for."""
        for _ in range(tries):
            hit = exact_label(label)
            if hit:
                return hit
            shell(f'input swipe {w // 2} {int(h * .62)} {w // 2} {int(h * .40)} 900')
            time.sleep(.8)
        return exact_label(label)

    def setup_tab():
        if not tap_bottom_tab(1):
            return False
        time.sleep(1.4)
        return True

    # 1. A data plan first: the "App data usage alert" row is hidden until a plan exists.
    if change_plan(w, h, '5'):
        note('plan', 'a 5 GB plan was saved')
    else:
        note('plan', 'the data plan could not be set')

    # 2. The plan page's own sheets: the reset-counter sheet and the date sheet.
    try:
        if not restart() or not setup_tab():
            note('plan page', 'the Setup tab was not reached')
        else:
            plan = find_row('Edit data plan', w, h, 10) or find_row('Add data plan', w, h, 4)
            if not plan:
                note('plan page', 'no data plan row on the Setup tab')
            else:
                tap(*plan, pause=2.2)
                time.sleep(1.2)
                shot_screen('screen-e134-plan-page')
                reset = package_row('data_reset')
                if reset and tap_rect(reset[0], 1.8):
                    frame('screen-e134-reset-sheet')
                    note('reset sheet')
                    picked = exact_label('monthly') or exact_label('daily') or exact_label('custom')
                    if picked:
                        tap(*picked, pause=1.6)
                        current = note('reset sheet after picking an option')
                        if any('reset counter' in l for l in current):
                            note('reset sheet', 'still open after tapping the option; closing it')
                            system_back()
                            time.sleep(1.0)
                    else:
                        note('reset sheet', 'no option row inside the reset sheet')
                        system_back()
                        time.sleep(1.0)
                else:
                    note('reset sheet', 'no reset row on the plan page')
                start = package_row('custom_start_date')
                if start and tap_rect(start[0], 2.0):
                    capture_date_sheet('screen-e134-date-sheet', picks=(10,))
                    note('date sheet')
                    if tap_label('ok', 1.8):
                        note('date sheet after OK')
                    else:
                        note('date sheet', 'no OK action inside the date sheet')
                else:
                    note('date sheet', 'no start date row on the plan page')
                system_back()
                time.sleep(1.2)
    except Exception as exc:
        log.append(('plan page exception', repr(exc)))
        print('e134 plan page exception', repr(exc), flush=True)

    # 3. The app data limit list with a plan set, one limit added, and the swipe Undo sheet.
    #    The "App data usage alert" preference is app:isPreferenceVisible="false" in
    #    setup_preference.xml, so the list is opened the way the app opens it: ContainerActivity
    #    with the app data limit fragment id.
    try:
        if not restart():
            note('limit list', 'the app was not reached')
        else:
            adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.ContainerActivity '
                        '--ei GENERAL_FRAGMENT_ID 170')
            time.sleep(2.4)
            note('limit list focus', focus_line().strip()[:120])
            if True:
                shot_screen('screen-e134-limit-list')
                note('limit list')
                add = package_row('menu_add_app')
                if not add:
                    note('limit add sheet', 'no add action on the app data limit page')
                else:
                    tap_rect(add[0], 1.6)
                    time.sleep(1.4)
                    target = exact_label('select an app')
                    if target:
                        tap(*target, pause=1.8)
                    else:
                        picker_row = package_row('app_picker')
                        if picker_row:
                            tap_rect(picker_row[0], 1.8)
                    for _ in range(8):
                        if package_row('app_name'):
                            break
                        time.sleep(.8)
                    frame('screen-e134-limit-picker')
                    note('limit picker sheet')
                    picked = package_row('app_name')
                    if picked and tap_rect(picked[0], 1.4):
                        time.sleep(1.2)
                        field = package_row('data_limit')
                        if field and tap_rect(field[0], .9):
                            shell('input keyevent KEYCODE_MOVE_END ' + ' '.join(['KEYCODE_DEL'] * 6))
                            shell('input text 1')
                            system_back()
                        ok = package_row('ok')
                        if ok and tap_rect(ok[0], 2.0):
                            time.sleep(1.6)
                            shot_screen('screen-e134-limit-list-row')
                            note('limit list with a row')
                            # The swipe Undo sheet.
                            row2 = package_row('app_name')
                            if row2:
                                x1, y1, x2, y2 = row2[0]
                                cy = (y1 + y2) // 2
                                shell(f'input swipe {x1 + int((x2 - x1) * .85)} {cy} '
                                      f'{x1 + int((x2 - x1) * .1)} {cy} 300')
                                time.sleep(1.8)
                                frame('screen-e134-undo-sheet')
                                note('undo sheet')
                                undo = package_row('undo_action')
                                if undo and tap_rect(undo[0], 1.8):
                                    note('undo sheet after tapping Undo')
                                else:
                                    note('undo sheet', 'no Undo action inside the sheet')
                            else:
                                note('undo sheet', 'no limit row to swipe')
                        else:
                            note('limit add sheet', 'no OK action in the add sheet')
                    else:
                        note('limit picker sheet', 'no app row in the picker')
    except Exception as exc:
        log.append(('limit list exception', repr(exc)))
        print('e134 limit list exception', repr(exc), flush=True)

    # 4. Exclude apps: the picker, selection mode, and the confirm sheet behind Delete.
    try:
        if not restart() or not setup_tab():
            note('exclude', 'the Setup tab was not reached')
        else:
            row = find_row('Exclude apps', w, h)
            if not row:
                note('exclude', 'the Exclude apps row was not found')
            else:
                tap(*row, pause=2.4)
                time.sleep(1.6)
                shot_screen('screen-e134-exclude-page')
                add = package_row('menu_add_app')
                if not add:
                    note('exclude', 'no add action on the Exclude apps page')
                else:
                    tap_rect(add[0], 1.8)
                    for _ in range(10):
                        if package_row('app_name') or exact_label('user apps'):
                            break
                        time.sleep(.8)
                    frame('screen-e134-app-picker')
                    note('app picker')
                    picked = False
                    for want in ('chrome', 'gmail', 'youtube', 'photos', 'maps', 'camera'):
                        hit = exact_label(want)
                        if hit:
                            tap(*hit, pause=2.0)
                            picked = True
                            break
                    if not picked:
                        first = package_row('app_name')
                        if first:
                            picked = tap_rect(first[0], 2.0)
                    if not picked:
                        note('app picker', 'no app row was tapped')
                    else:
                        time.sleep(2.0)
                        target = package_row('app_name')
                        if not target:
                            note('selection', 'no excluded row to long-press')
                        else:
                            x1, y1, x2, y2 = target[0]
                            long_press((x1 + x2) // 2, (y1 + y2) // 2, 1200)
                            time.sleep(1.6)
                            current = note('selection mode')
                            if not any('delete' in l for l in current):
                                note('selection', 'no Delete action in selection mode')
                            else:
                                frame('screen-e134-selection')
                                hit = exact_label('delete')
                                if not hit:
                                    note('selection', 'the Delete action could not be tapped')
                                else:
                                    tap(*hit, pause=2.4)
                                    # The sheet slides up; a frame taken on the tap catches it
                                    # half way and the gap would be measured on the animation.
                                    time.sleep(2.0)
                                    frame('screen-e134-confirm-sheet')
                                    # The first row's top gap, from the view tree: the drag handle
                                    # used to sit here at zero height, so this number says whether
                                    # removing it moved the content.
                                    with open(os.path.join(OUT, f'confirm-sheet-view-hierarchy-{MODE}.txt'), 'w') as f:
                                        f.write(shell('dumpsys activity top'))
                                    note('confirm sheet top gap', sheet_gap())
                                    current = note('confirm sheet')
                                    crashed = crash('e134-confirm')
                                    if any('remove selected' in l for l in current):
                                        cancel = exact_label('cancel')
                                        if cancel:
                                            tap(*cancel, pause=1.6)
                                            note('confirm sheet after Cancel')
                                        else:
                                            note('confirm sheet', 'no Cancel action in the sheet')
                                    elif crashed or 'crashreportactivity' in focus_line().lower():
                                        note('confirm sheet', 'the app crashed instead of opening it')
                                    else:
                                        note('confirm sheet', 'the sheet did not open')
    except Exception as exc:
        log.append(('exclude exception', repr(exc)))
        print('e134 exclude exception', repr(exc), flush=True)

    # 5. The overflow menu and the About page behind it.
    try:
        if not restart():
            note('overflow', 'the app was not reached')
        else:
            open_overflow()
            time.sleep(1.0)
            frame('screen-e134-overflow')
            current = note('overflow menu')
            if any('settings' in l for l in current):
                tap_label('settings', 2.6)
                time.sleep(1.2)
                shot_screen('screen-e134-settings')
                if tap_label('about', 2.6) or tap_label('about the app', 2.4):
                    time.sleep(1.2)
                    shot_screen('screen-e134-about')
                    note('about page')
                else:
                    note('about page', 'no About row in Settings')
            else:
                note('overflow menu', 'no Settings row in the menu')
    except Exception as exc:
        log.append(('overflow exception', repr(exc)))
        print('e134 overflow exception', repr(exc), flush=True)

    # 6. The phone-state permission step: on API 34 the wizard never walks to it, so the extra is
    #    the only route. Whatever it shows is recorded as it is.
    try:
        shell(f'appops set {PKG} GET_USAGE_STATS ignore')
        for value, name in ((181, 'phone'),):
            shell(f'am force-stop {PKG}')
            time.sleep(2.0)
            adb('shell', f'am start -W -n {LAUNCH} --ei SETUP_VALUE {value}')
            time.sleep(2.8)
            print('permission', name, 'focus:', focus_line().strip(), flush=True)
            frame(f'screen-e134-permission-{name}')
            note(f'permission {name}')
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        if open_app():
            time.sleep(1.8)
            note('restored', [focus_line().strip()[:80], bool(bottom_bar_rect())])
    except Exception as exc:
        log.append(('permission exception', repr(exc)))
        print('e134 permission exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e134-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e134 pass done', flush=True)


def e140_pass(w, h):
    """E139/E140: divider starts, one app bar on the two sub-pages, the back behaviour, the Home
    scroll clearance under the bar, and the bar itself.

    Each phase is independent and every screen is recorded with the labels and the focus it
    actually had, so a phase that cannot be reached is reported rather than assumed."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e140', tag, current, flush=True)
        return current

    def bars():
        """Every toolbar in the tree, with its bounds: one app bar means one entry."""
        found = []
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return found
        for node in root.iter('node'):
            rid = node.get('resource-id') or ''
            cls = node.get('class') or ''
            if rid.endswith('toolbarlayout_main_toolbar') or cls.endswith('SemToolbar'):
                found.append((rid.split('/')[-1] or cls.split('.')[-1], node.get('bounds')))
        return found

    def arrow():
        """The back control's bounds, so its colour can be sampled from the frame."""
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return None
        for node in root.iter('node'):
            desc = (node.get('content-desc') or '').lower()
            if desc in ('navigate up', 'back', 'navigate back'):
                return node.get('bounds')
        return None

    def subpage(name, open_it):
        if not restart():
            note(name, 'the app was not reached')
            return
        open_it()
        time.sleep(1.8)
        frame(f'screen-e140-{name}')
        note(f'{name} bars', bars())
        note(f'{name} arrow', arrow())
        note(f'{name} focus', focus_line().strip()[:120])

    def open_plan():
        if tap_bottom_tab(1):
            time.sleep(1.2)
            row = wait_for_row('Edit data plan', w, h, 6) or wait_for_row('Add data plan', w, h, 4)
            if row:
                tap(*row, pause=2.2)
            else:
                note('plan row', 'no data plan row on the Setup tab')
        else:
            note('plan row', 'the Setup tab was not reached')

    def open_custom_session():
        """The route the app itself uses: App usage tab -> the Filter control -> the filter
        sheet -> the "Add custom session" chip, which launches ContainerActivity with 0x0136."""
        if not tap_bottom_tab(2):
            note('custom session', 'the App usage tab was not reached')
            return
        time.sleep(2.0)
        if not tap_label('filter', 2.2):
            note('custom session', 'no Filter control on the App usage screen')
            return
        time.sleep(1.8)
        frame('screen-e140-filter-sheet')
        note('filter sheet labels')
        chip = package_row('session_custom')
        if chip:
            print('custom session chip:', chip, flush=True)
            tap_rect(chip[0], 2.6)
            return
        hit = exact_label('add custom session')
        if hit:
            tap(*hit, pause=2.6)
            return
        note('custom session', 'no Add custom session chip in the filter sheet')

    # 1. The two sub-pages: one app bar each, and the back arrow's colour.
    subpage('plan', open_plan)
    subpage('custom-session', open_custom_session)
    if 'containercustomsession' not in focus_line().lower().replace('.', ''):
        with open(os.path.join(OUT, f'custom-session-logcat-{MODE}.txt'), 'w') as f:
            f.write(shell('logcat -d -t 400'))
        note('custom session logcat', 'saved custom-session-logcat-%s.txt' % MODE)

    # 2. Back behaviour, done rather than read: App usage -> back -> back.
    try:
        if not restart():
            note('back', 'the app was not reached')
        else:
            if not tap_bottom_tab(2):
                note('back', 'the App usage tab was not reached')
            else:
                time.sleep(1.8)
                note('back before', [focus_line().strip()[:110], bool(bottom_bar_rect())])
                shell('input keyevent KEYCODE_BACK')
                time.sleep(1.8)
                note('back once', [focus_line().strip()[:110], bool(bottom_bar_rect()), labels()[:6]])
                frame('screen-e140-back-once')
                shell('input keyevent KEYCODE_BACK')
                time.sleep(1.8)
                pid = shell(f'pidof {PKG}').strip()
                note('back twice', [focus_line().strip()[:110], f'pidof {PKG}={pid or "(none)"}'])
                frame('screen-e140-back-twice')
    except Exception as exc:
        log.append(('back exception', repr(exc)))
        print('e140 back exception', repr(exc), flush=True)

    # 3. Home scrolled to the bottom, and the bar over it.
    try:
        if not restart():
            note('home bottom', 'the app was not reached')
        else:
            if not tap_bottom_tab(0):
                note('home bottom', 'the Home tab was not reached')
            else:
                time.sleep(1.6)
                for _ in range(5):
                    shell(f'input swipe {w // 2} {int(h * .80)} {w // 2} {int(h * .28)} 400')
                    time.sleep(.7)
                time.sleep(1.2)
                frame('screen-e140-home-bottom')
                note('home bottom labels', labels()[-10:])
                bar = bottom_bar_rect()
                note('home bottom bar rect', [bar, [round(v * 160 / 420, 1) for v in bar] if bar else None])
    except Exception as exc:
        log.append(('home exception', repr(exc)))
        print('e140 home exception', repr(exc), flush=True)

    # 4. Settings, About and the Setup tab: the divider start against the row text start.
    for name, opener in (('settings', lambda: (open_overflow(), time.sleep(.8), tap_label('settings', 2.6))),
                         ('about', lambda: (open_overflow(), time.sleep(.8), tap_label('settings', 2.6),
                                            time.sleep(1.0), tap_label('about', 2.6)))):
        if not restart():
            note(name, 'the app was not reached')
            continue
        opener()
        time.sleep(1.4)
        shot_screen(f'screen-e140-{name}')
        note(f'{name} labels', labels()[:6])
    if restart():
        if tap_bottom_tab(1):
            time.sleep(1.4)
            for _ in range(4):
                shell(f'input swipe {w // 2} {int(h * .75)} {w // 2} {int(h * .35)} 350')
                time.sleep(.6)
            shot_screen('screen-e140-setup-bottom')
            note('setup bottom labels', labels()[:6])
        else:
            note('setup', 'the Setup tab was not reached')
    else:
        note('setup', 'the app was not reached')

    with open(os.path.join(OUT, f'e140-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e140 pass done', flush=True)


def e186_sheets(w, h):
    """E186: the eight sheet cards that stopped filling the sheet.

    The question for each is not a number: does it still show all its rows, is the footer against
    the bottom of the card with no dead strip, and did any row get cut. So each one is framed and
    its hierarchy dumped, and the judgement is made on those afterwards."""
    log = []

    # The path matters as much as the row: the server cards live in Settings -> Server, not on the
    # Diagnostics tab, which is why a pass that only tapped tabs never found them.
    SHEETS = [
        ('filter', 'appusage', 'filter'),
        ('widget-refresh', 'setup', 'widget refresh interval'),
        ('notification-refresh', 'setup', 'refresh interval for notifications'),
        ('data-warning', 'setup', 'data warning trigger'),
        ('combined-icon', 'setup', 'combined notification icon'),
        ('download-server', 'server', 'download server'),
        ('upload-server', 'server', 'upload server'),
    ]

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e186', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        with open(os.path.join(OUT, f'ui-{name}-{MODE}.xml'), 'w') as f:
            f.write(fresh_ui_xml())

    def settled(name, delay=1.8):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def find_scrolled(fragment, tries=10):
        # Setup and Diagnostics both run past one screen, and a long swipe can carry a row past the
        # top between two dumps. The steps are shorter than the screen for that reason.
        if find(fragment):
            return True
        for _ in range(tries):
            shell(f'input swipe {int(w * .5)} {int(h * .62)} {int(w * .5)} {int(h * .40)} 320')
            time.sleep(1.0)
            if find(fragment):
                return True
        return False

    def tap_scrolled(fragment, pause=3.0, tries=10):
        if find_scrolled(fragment, tries):
            # A row found near the bottom of the screen sits under the navigation bar, so the tap
            # lands on Home instead. Nudge the page until the row is clear of it.
            for _ in range(3):
                hit = find(fragment)
                if not hit or hit[1] < int(h * 0.84):
                    break
                shell(f'input swipe {int(w * .5)} {int(h * .70)} {int(w * .5)} {int(h * .55)} 320')
                time.sleep(1.0)
            hit = find(fragment)
            if hit:
                tap(hit[0], hit[1], pause)
                return True
        return False

    # A tab tap is not proof of a page. Each tab is proven by a row that exists only on it, before
    # anything on that page is touched, and a card is only framed when the dump actually holds a
    # sheet.
    PAGE_PROOF = {1: 'widget refresh interval', 2: 'filter', 3: 'run diagnostics'}

    def prove_tab(tab):
        for _ in range(3):
            if not restart() or not tap_bottom_tab(tab):
                continue
            time.sleep(2.8)
            if find(PAGE_PROOF.get(tab, '')):
                return True
        note(f'tab {tab}', f'the page was never proven: {labels()[:10]}')
        return False

    def goto(kind):
        """Walks to a page and proves it by a row that exists only there."""
        if kind in ('setup', 'appusage'):
            return prove_tab(1 if kind == 'setup' else 2)
        if not prove_tab(1):
            return False
        if not (open_overflow() and tap_label('settings', 3.0)):
            note('settings', f'the overflow menu did not reach Settings: {labels()[:10]}')
            return False
        time.sleep(2.8)
        if not find('language'):
            note('settings', f'Settings was not proven: {labels()[:12]}')
            return False
        if kind == 'settings':
            return True
        if not tap_scrolled('server', 3.0):
            note('server row', f'no Server row in Settings: {labels()[:12]}')
            return False
        time.sleep(2.8)
        if not find('download server'):
            note('server page', f'the Server page was not proven: {labels()[:12]}')
            return False
        return True

    for name, kind, row in SHEETS:
        try:
            if not goto(kind):
                continue
            if not tap_scrolled(row, 3.0):
                note(f'{name} row', f'no row for {row!r}: {labels()[:12]}')
                continue
            # A sheet can take longer than one sleep to appear, and two cards were reported as not
            # opening while their page was still settling.
            for _ in range(8):
                time.sleep(1.0)
                if sheet_visible():
                    break
            if sheet_visible():
                settled(f'screen-e186-{name}')
            else:
                note(f'{name} sheet', f'the sheet did not open: {labels()[:12]}')
            shell('input keyevent KEYCODE_BACK')
            time.sleep(1.6)
        except Exception as exc:
            log.append((f'{name} exception', repr(exc)))
            print('e186 exception', name, repr(exc), flush=True)

    # D. The app data limit sheet, opened through its fragment directly. Its preference is declared
    # invisible in the preference tree, so there is no row that reaches it: this frame proves the
    # card and its footer, not the way in, and the report says so in the same breath.
    try:
        reached_by_row = False
        if goto('setup') and tap_scrolled('app data limit', 3.0):
            time.sleep(3.0)
            reached_by_row = 'app data limit' in ' '.join(labels()).lower()
            note('app data limit page reached by its row', reached_by_row)
        if not reached_by_row:
            # The row was invisible before E191. The fragment cannot be launched from adb because
            # ContainerActivity is exported false, so this path is only a fallback.
            shell(f'am force-stop {PKG}')
            time.sleep(1.0)
            shell(f'am start -n {PKG}/com.drnoob.datamonitor.ui.activities.ContainerActivity '
                  f'--ei GENERAL_FRAGMENT_ID 170')
            time.sleep(3.2)
            note('app data limit fragment', focused_activity())
        opened = False
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            root = None
        if root is not None:
            for node in root.iter('node'):
                desc = (node.get('content-desc') or '').lower()
                text = (node.get('text') or '').lower()
                if 'add' not in desc and 'add' not in text:
                    continue
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if not m:
                    continue
                x1, y1, x2, y2 = map(int, m.groups())
                if y2 > int(h * 0.30):
                    continue
                tap((x1 + x2) // 2, (y1 + y2) // 2, 3.0)
                opened = True
                break
        if opened and sheet_visible():
            settled('screen-e186-app-data-limit-direct')
            note('app data limit entry point',
                 'reached through its own row in Settings, which E191 made visible'
                 if reached_by_row else
                 'opened by launching AppDataLimitFragment directly: this frame proves the card, '
                 'not the way in')
            # Whether the feature works, not what it looks like: pick an app, set a limit, save,
            # then read the value back and see whether anything is listening for it.
            try:
                if tap_resource('app_picker', 3.0):
                    time.sleep(2.6)
                    hit = find('onedatamonitor')
                    if hit:
                        tap(hit[0], hit[1], 3.0)
                        time.sleep(2.4)
                    note('app chosen', labels()[:12])
                if tap_resource('data_limit', 1.6):
                    shell('input text 1')
                    time.sleep(1.0)
                    tap(int(w * .5), int(h * .18), 1.0)
                    time.sleep(0.8)
                if tap_resource('ok', 3.0):
                    time.sleep(3.0)
                    note('after saving a per-app limit', labels()[:12])
                prefs = shell(f'run-as {PKG} cat shared_prefs/app_data_limit_prefs.xml')
                with open(os.path.join(OUT, f'app-data-limit-prefs-{MODE}.txt'), 'w') as f:
                    f.write(prefs)
                note('per-app limit preferences', prefs[:600])
                services = shell(f'dumpsys activity services {PKG}')
                with open(os.path.join(OUT, f'app-data-limit-services-{MODE}.txt'), 'w') as f:
                    f.write(services)
                note('AppDataUsageMonitor running', 'AppDataUsageMonitor' in services)
                note('logcat on the monitor',
                     [l for l in shell('logcat -d -t 400').splitlines()
                      if 'AppDataUsageMonitor' in l or 'AppDataMonitor' in l
                      or 'Unable to start service' in l][-6:])
            except Exception as exc:
                log.append(('app data limit behaviour exception', repr(exc)))
                print('e186 app limit exception', repr(exc), flush=True)
        else:
            note('app data limit direct', f'the sheet did not open: {labels()[:12]}')
    except Exception as exc:
        log.append(('app data limit direct exception', repr(exc)))
        print('e186 direct exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e186-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e186 pass done', flush=True)



def focused_activity():
    """The activity the system says is resumed. A frame is only worth taking after this names it."""
    out = shell('dumpsys activity activities')
    for line in out.splitlines():
        if 'mResumedActivity' in line or 'topResumedActivity' in line:
            return line.strip()
    return 'no resumed activity line in dumpsys activity activities'


def sheet_visible():
    """A dialog sheet lives in the uiautomator dump and not in dumpsys activity top."""
    return 'design_bottom_sheet' in fresh_ui_xml()


def tap_resource(suffix, pause=3.0):
    """Tap a node by the tail of its resource id, which survives a label change."""
    try:
        root = ET.fromstring(fresh_ui_xml())
    except ET.ParseError:
        return False
    for node in root.iter('node'):
        if (node.get('resource-id') or '').endswith('/' + suffix):
            m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
            if m:
                x1, y1, x2, y2 = map(int, m.groups())
                tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                return True
    return False


def tap_desc(fragment, pause=3.0):
    """Tap a node by its content description, which is where a toolbar action's title lives."""
    try:
        root = ET.fromstring(fresh_ui_xml())
    except ET.ParseError:
        return False
    for node in root.iter('node'):
        if fragment.lower() in (node.get('content-desc') or '').lower():
            m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
            if m:
                x1, y1, x2, y2 = map(int, m.groups())
                tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                return True
    return False


def e190_app_limit(w, h):
    """E190: whether the per-app data limit works end to end, and what its alert says.

    The order is the point: the row is framed where a person meets it, then a real limit is set
    through the sheet, then the value is read back out of app_data_limit_prefs, then the service is
    looked for in dumpsys, then the app's usage is left to cross the limit and the shade is read.
    A limit of 0.01 MB on an app that has already used data crosses on the first tick, which is why
    the pass does not have to generate traffic to make it fire."""
    log = []
    LIMIT_PREFS = 'shared_prefs/app_data_limit_prefs.xml'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e190', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        with open(os.path.join(OUT, f'ui-{name}-{MODE}.xml'), 'w') as f:
            f.write(fresh_ui_xml())

    def settled(name, delay=1.6):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def setup_page():
        for _ in range(3):
            if not restart() or not tap_bottom_tab(1):
                continue
            time.sleep(2.8)
            if find('widget refresh interval'):
                return True
        note('setup page', f'Setup was never reached: {labels()[:12]}')
        return False

    def find_scrolled(fragment, tries=10):
        if find(fragment):
            return True
        for _ in range(tries):
            shell(f'input swipe {int(w * .5)} {int(h * .62)} {int(w * .5)} {int(h * .40)} 320')
            time.sleep(1.0)
            if find(fragment):
                return True
        return False

    def limit_prefs():
        out = shell(f'run-as {PKG} cat {LIMIT_PREFS}')
        with open(os.path.join(OUT, f'app-data-limit-prefs-{MODE}.txt'), 'w') as f:
            f.write(out)
        return out

    def notifications():
        out = shell('dumpsys notification --noredact')
        with open(os.path.join(OUT, f'notifications-e190-{MODE}.txt'), 'w') as f:
            f.write(out)
        keep = []
        for block in out.split('NotificationRecord'):
            if PKG in block:
                for line in block.splitlines():
                    s = line.strip()
                    if s.startswith('android.title=') or s.startswith('android.text='):
                        keep.append(s)
        return keep

    def service_running():
        services = shell(f'dumpsys activity services {PKG}')
        with open(os.path.join(OUT, f'app-data-limit-services-{MODE}.txt'), 'w') as f:
            f.write(services)
        return 'AppDataUsageMonitor' in services

    def set_limit(app, limit):
        """Adds one app to the list with the given limit, through the sheet."""
        if not tap_desc('add application', 3.2):
            note(f'{app} add action', f'no Add application action: {labels()[:12]}')
            return False
        time.sleep(2.8)
        if not tap_resource('app_picker', 3.0):
            note(f'{app} app picker', f'no app picker in the sheet: {labels()[:12]}')
            return False
        time.sleep(2.6)
        chosen = False
        # The picker has a search field, and typing the name is the only way that does not depend on
        # which tab the app is on or where in a long list it sits.
        if tap_desc('search apps here', 1.8) or find('search apps'):
            shell(f'input text {app}')
            time.sleep(2.0)
        for attempt in range(3):
            # find() first: the list item's text is what the dump carries, and a content-desc on the
            # row is not guaranteed. The last run's own labels ended with 'files' while the pass was
            # asking for a description it never had.
            hit = find(app)
            if hit:
                tap(hit[0], hit[1], 3.0)
                chosen = True
                break
            if tap_desc(app, 3.0):
                chosen = True
                break
            if attempt == 0 and tap_desc('system apps', 2.6):
                time.sleep(2.2)
                continue
            for _ in range(3):
                shell(f'input swipe {int(w * .5)} {int(h * .75)} {int(w * .5)} {int(h * .35)} 300')
                time.sleep(1.0)
                if find(app):
                    break
        if not chosen:
            note(f'{app} choice', f'{app} was not in the picker: {labels()[:16]}')
            return False
        time.sleep(2.6)
        if not tap_resource('data_limit', 1.6):
            note(f'{app} limit field', f'no limit field: {labels()[:12]}')
            return False
        shell(f'input text {limit}')
        time.sleep(1.0)
        # BACK closes the keyboard while the sheet is open; tapping elsewhere can dismiss the sheet
        # itself, which is how the first attempt lost its OK button.
        shell('input keyevent 4')
        time.sleep(1.2)
        if not sheet_visible():
            note(f'{app} sheet', f'the sheet was gone after typing: {labels()[:12]}')
            return False
        if not tap_resource('ok', 3.0):
            note(f'{app} ok', f'no OK on the sheet: {labels()[:14]}')
            return False
        time.sleep(3.0)
        note(f'{app} saved', labels()[:14])
        return True

    # A. The row where a person meets it, framed before it is touched.
    try:
        if setup_page():
            if find_scrolled('app data limit', 10):
                settled('screen-e190-app-data-limit-row', 1.0)
                hit = find('app data limit')
                if hit:
                    tap(hit[0], hit[1], 3.2)
                    time.sleep(2.8)
                    note('app data limit page', labels()[:14])
            else:
                note('app data limit row', f'the row is not on Setup: {labels()[:14]}')
    except Exception as exc:
        log.append(('row exception', repr(exc)))
        print('e190 row exception', repr(exc), flush=True)

    # B. One real app, one limit, read back.
    try:
        first = 'onedatamonitor'
        # A limit of 0 crosses on the first tick even for an app with no usage at all: the check
        # is totalDataUsed >= dataLimit, and a fresh install measures 0.0. A limit of 0.01 never
        # crosses on this emulator, which is what the first attempt reported: 'onReceive: 0.0 0.01'.
        if set_limit(first, '0'):
            prefs = limit_prefs()
            note('stored limit for ' + first, prefs[:700])
            note('AppDataUsageMonitor running', service_running())
            # The fragment starts the service from onCreateView and only when its static list is
            # already populated, so the first save cannot start it. Leaving and re-entering the
            # fragment is the shortest way to find out whether that is the whole gap.
            shell('input keyevent 4')
            time.sleep(2.0)
            if find('app data limit'):
                hit = find('app data limit')
                tap(hit[0], hit[1], 3.2)
                time.sleep(3.0)
                note('AppDataUsageMonitor running after re-entering the fragment', service_running())
                note('logcat on the monitor after re-entry',
                     [l for l in shell('logcat -d -t 800').splitlines()
                      if 'AppDataUsageMonitor' in l or 'startMonitorIfNeeded: started' in l][-6:])
                shell('input keyevent 4')
                time.sleep(1.6)
            note('notifications before crossing', notifications())
            # The monitor checks once a minute; two ticks leaves room for the first to be spent
            # registering the alarm.
            time.sleep(75)
            note('AppDataUsageMonitor running after a tick', service_running())
            note('notifications after crossing', notifications())
            note('logcat on the monitor',
                 [l for l in shell('logcat -d -t 800').splitlines()
                  if 'AppDataUsageMonitor' in l or 'AppDataMonitor' in l
                  or 'startMonitorIfNeeded: started' in l or 'onCreateView: started' in l][-8:])
            # If nothing arrives, these three say whether it was the alarm, the channel or the
            # post itself, which are three different bugs.
            shell(f'dumpsys alarm > {os.path.join(OUT, "alarms-" + MODE + ".txt")}')
            shell(f'dumpsys notification --noredact > {os.path.join(OUT, "notification-state-" + MODE + ".txt")}')
            note('alarm for the app monitor',
                 [l.strip() for l in shell('dumpsys alarm').splitlines()
                  if 'AppDataUsageMonitor' in l or 'AppDataMonitor' in l][-6:])
    except Exception as exc:
        log.append(('first app exception', repr(exc)))
        print('e190 first app exception', repr(exc), flush=True)

    # C. A second app, so the two alerts have to coexist rather than replace each other.
    try:
        # Files is a system app with no usage of its own, so a zero limit crosses for it too, and
        # it is on the System apps tab that the picker always has.
        second = 'files'
        if not find('add application'):
            if setup_page() and find_scrolled('app data limit', 10):
                hit = find('app data limit')
                tap(hit[0], hit[1], 3.2)
                time.sleep(3.0)
        if set_limit(second, '0'):
            time.sleep(75)
            note('notifications after the second crossing', notifications())
            prefs = limit_prefs()
            note('stored limits', prefs[:900])
    except Exception as exc:
        log.append(('second app exception', repr(exc)))
        print('e190 second app exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e190-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e190 pass done', flush=True)


def e185_sheet(w, h):
    """E185: the time picker sheet and a confirm sheet, framed and dumped for measurement.

    The footer is shared by twelve sheets, so a confirm sheet is in this pass on purpose: if the
    shared footer came out wrong, the frames and the tree show it here rather than on a screen
    nobody photographed. Nothing is measured in the pass; the frames and the hierarchies are the
    evidence and the numbers are read off them afterwards."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e185', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        with open(os.path.join(OUT, f'ui-{name}-{MODE}.xml'), 'w') as f:
            f.write(fresh_ui_xml())

    def settled(name, delay=1.8):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def contains_tap(fragment, pause=3.0):
        hit = find(fragment)
        if hit:
            tap(hit[0], hit[1], pause)
            return True
        return False

    def find_scrolled(fragment, tries=6):
        if find(fragment):
            return True
        for _ in range(tries):
            shell(f'input swipe {int(w * .5)} {int(h * .72)} {int(w * .5)} {int(h * .32)} 300')
            time.sleep(1.0)
            if find(fragment):
                return True
        return False

    def tap_scrolled(fragment, pause=3.0, tries=10):
        if find_scrolled(fragment, tries):
            # A row found near the bottom of the screen sits under the navigation bar, so the tap
            # lands on Home instead. Nudge the page until the row is clear of it.
            for _ in range(3):
                hit = find(fragment)
                if not hit or hit[1] < int(h * 0.84):
                    break
                shell(f'input swipe {int(w * .5)} {int(h * .70)} {int(w * .5)} {int(h * .55)} 320')
                time.sleep(1.0)
            hit = find(fragment)
            if hit:
                tap(hit[0], hit[1], pause)
                return True
        return False

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    # A. The time picker sheet.
    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and tap_bottom_tab(2):
            time.sleep(3.0)
            if contains_tap('filter', 3.2):
                time.sleep(3.0)
                if tap_scrolled('add custom session', 3.2):
                    time.sleep(3.0)
                    if contains_tap('add time', 3.0):
                        time.sleep(2.6)
                        if contains_tap('start time', 3.2):
                            time.sleep(3.0)
                            settled('screen-e185-time-picker-sheet')
                        else:
                            note('start time', f'no start time row: {labels()[:10]}')
                    else:
                        note('add time', f'no Add time row: {labels()[:10]}')
                else:
                    note('chip', f'no Add custom session chip: {labels()[:10]}')
            else:
                note('filter', 'no Filter action on the App usage page')
    except Exception as exc:
        log.append(('time picker exception', repr(exc)))
        print('e185 time picker exception', repr(exc), flush=True)

    # B. A confirm sheet: CrashReportActivity opens it from the device-info body, not from the
    # checkbox row next to it. The activity is proven by name before the tap, and the sheet is
    # proven present in the dump before anything is framed.
    try:
        if restart():
            shell(f'am start -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity')
            time.sleep(3.4)
            note('focused activity', focused_activity())
            if tap_resource('device_info_logs_content', 3.0):
                time.sleep(2.8)
                note('focused activity after the tap', focused_activity())
                if sheet_visible():
                    settled('screen-e185-confirm-sheet')
                else:
                    note('confirm sheet', f'the sheet did not open: {labels()[:12]}')
            else:
                note('device info body', f'no device info body: {labels()[:10]}')
    except Exception as exc:
        log.append(('confirm exception', repr(exc)))
        print('e185 confirm exception', repr(exc), flush=True)

    # C. A two-button sheet, because E188 must not have traded one defect for another: the divider
    # belongs between two buttons and has to still be drawn there.
    try:
        # Exclude apps is a Setup preference, not an App usage action: the fragment is opened from
        # that row, and the delete confirmation lives in its selection mode.
        if restart() and tap_bottom_tab(1):
            time.sleep(2.8)
            if find('widget refresh interval') or find('app data limit'):
                if tap_scrolled('exclude apps', 8):
                    time.sleep(3.0)
                    if contains_tap('add application', 2.8):
                        time.sleep(2.6)
                        if contains_tap('onedatamonitor', 3.0):
                            time.sleep(2.2)
                            row = find('onedatamonitor')
                            if row:
                                long_press(row[0], row[1], 1100)
                                time.sleep(2.0)
                                if contains_tap('delete', 2.6):
                                    time.sleep(2.4)
                                    if sheet_visible():
                                        settled('screen-e185-two-button-sheet', 1.6)
                                    else:
                                        note('two button sheet', f'the sheet did not open: {labels()[:12]}')
                                else:
                                    note('delete', f'no Delete action: {labels()[:10]}')
                        else:
                            note('exclude app', f'no app to select: {labels()[:12]}')
                    else:
                        note('add application', f'no Add application action: {labels()[:10]}')
                else:
                    note('exclude apps', f'no Exclude apps row: {labels()[:12]}')
            else:
                note('setup page', f'Setup was not proven before the exclude apps row: {labels()[:10]}')
    except Exception as exc:
        log.append(('two button exception', repr(exc)))
        print('e185 two button exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e185-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e185 pass done', flush=True)



def e184_locale(w, h):
    """E184: whether the chosen locale reaches the widget and the notification, not just the screen.

    The screen switch is the control, it already worked. The test is the widget's text before and
    after, read out of the hierarchy with no force-stop and no cold start, and whatever the
    notification shade holds for this package, read with dumpsys rather than off a frame."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e184', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def settled(name, delay=1.6):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def notifications():
        out = shell('dumpsys notification --noredact')
        keep = [l.strip() for l in out.splitlines()
                if PKG in l or 'android.title' in l or 'android.text' in l]
        with open(os.path.join(OUT, f'notifications-{MODE}.txt'), 'w') as f:
            f.write(out)
        return keep[:20]

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def contains_tap(fragment, pause=3.0):
        hit = find(fragment)
        if hit:
            tap(hit[0], hit[1], pause)
            return True
        return False

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    def widget_text():
        # The widget lives on the launcher, not in the app, so its strings are read from the
        # launcher's own hierarchy: any label that is not a launcher label is the widget's.
        launcher = {'home', 'widgets', 'wallpapers', 'settings', 'search', 'all apps'}
        return [l for l in labels() if l and l.lower() not in launcher]

    def place_widget():
        resolve_launcher()
        reset_launcher()
        go_home()
        long_press(w * 0.5, h * 0.60)
        if not tap_label('widgets', 2.6):
            note('widgets sheet', f'it did not open: {labels()[:8]}')
            return False
        if not tap_label('onedatamonitor', 2.6):
            for _ in range(5):
                shell(f'input swipe {int(w*0.5)} {int(h*0.78)} {int(w*0.5)} {int(h*0.30)} 300')
                time.sleep(1.0)
                if tap_label('onedatamonitor', 2.6):
                    break
        time.sleep(1.6)
        hit = find_norm('data numbers (2\u00d71)')
        if not hit:
            for _ in range(4):
                shell(f'input swipe {int(w*0.85)} {int(h*0.45)} {int(w*0.15)} {int(h*0.45)} 400')
                time.sleep(1.0)
                hit = find_norm('data numbers (2\u00d71)')
                if hit:
                    break
        if not hit:
            note('widget preview', f'the 2x1 numbers preview was not found: {labels()[:10]}')
            return False
        long_press(hit[0], hit[1], 1400)
        shell(f'input swipe {hit[0]} {hit[1]} {int(w*0.5)} {int(h*0.30)} 2200')
        time.sleep(3.0)
        return True

    # The widget may simply not be placeable on this launcher image. That is a fact about the
    # image, not a failure of the mechanism, so it is recorded in one line and the notification
    # half runs regardless: a half-proven mechanism reported honestly beats a red run.
    placed = False
    try:
        placed = place_widget()
        if not placed:
            note('widget placement', 'the widget could not be placed on this launcher image, so the notification half carries the mechanism')
            with open(os.path.join(OUT, f'widget-not-placed-{MODE}.txt'), 'w') as f:
                f.write(repr(labels()[:14]))
    except Exception as exc:
        log.append(('placement exception', repr(exc)))
        print('e184 placement exception', repr(exc), flush=True)

    try:
        if placed:
            time.sleep(2.0)
            note('widget text before', widget_text())
            settled('screen-e184-widget-before', 1.4)
        note('notifications before', notifications())
        if restart() and tap_bottom_tab(1):
            time.sleep(2.0)
            if open_overflow() and tap_label('settings', 2.8):
                time.sleep(2.6)
                if contains_tap('language', 3.0):
                    time.sleep(2.8)
                    note('language page')
                    switched = None
                    for want in ('arabic', '\u0627\u0644\u0639\u0631\u0628\u064a\u0629', 'deutsch', 'fran\u00e7ais'):
                        if contains_tap(want, 4.0):
                            switched = want
                            break
                    note('language tapped', switched)
                    time.sleep(4.0)
                    note('after the switch')
                    settled('screen-e184-settings-after-switch', 1.8)
                    if placed:
                        # The widget is read again with no force-stop and no cold start.
                        go_home()
                        time.sleep(2.6)
                        note('widget text after', widget_text())
                        settled('screen-e184-widget-after', 1.4)
                    note('notifications after', notifications())
                else:
                    note('language', f'no language row in Settings: {labels()[:12]}')
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e184 exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e184-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e184 pass done', flush=True)



def e181_crash(w, h):
    """E181: whether the crash log row can actually be turned off, and whether the report follows.

    The proof is the output, not the frame. The pass reads each row's checked state out of the
    hierarchy, taps the crash log row, reads the state again, and then copies and reads what the
    clipboard actually holds. The row's own enabled flag is recorded too, because a disabled row
    never receives the tap and the listener behind it can never run."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e181', tag, current, flush=True)
        return current

    def dump(name):
        text = shell('dumpsys activity top')
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(text)
        return text

    def settled(name, delay=1.6):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def rows_state():
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return []
        out = []
        for node in root.iter('node'):
            rid = (node.get('resource-id') or '').split('/')[-1]
            if 'row' in rid or 'logs' in rid:
                out.append((rid, node.get('checkable'), node.get('checked'), node.get('clickable'),
                            node.get('enabled'), (node.get('text') or '')[:24]))
        return out

    def row_flags(tree):
        out = []
        for line in tree.splitlines():
            if 'crash_logs_row' in line or 'device_info_logs_row' in line:
                m = re.search(r'\{(?:[0-9a-f]+)\s+(\S{9})', line)
                out.append((line.split('#')[-1].strip()[:60], m.group(1) if m else '?'))
        return out

    def row_metrics(tree):
        # Absolute bounds for the two rows and their first text child, so they can be compared to
        # each other rather than to a spec: same height, same text inset, same mark position.
        VIEW = re.compile(r'^(\s*)(\S+)\{[0-9a-f]+ [^}]*?(-?\d+),(-?\d+)-(-?\d+),(-?\d+)')
        ID = re.compile(r'#[0-9a-f]+ (app:id/[A-Za-z0-9_]+)')
        stack = []
        rows = []
        for line in tree.split('\n'):
            m = VIEW.match(line)
            if not m:
                continue
            depth = len(m.group(1))
            l_, t_, r_, b_ = map(int, m.groups()[2:6])
            idm = ID.search(line)
            rid = idm.group(1).split('/')[-1] if idm else ''
            while stack and stack[-1][0] >= depth:
                stack.pop()
            ax, ay = (stack[-1][1], stack[-1][2]) if stack else (0, 0)
            stack.append((depth, ax + l_, ay + t_))
            rows.append((depth, m.group(2).split('.')[-1], rid, ax + l_, ay + t_, ax + r_, ay + b_))
        out = {}
        for name in ('crash_logs_row', 'device_info_logs_row'):
            for i, (d, cls, rid, x, y, r, b) in enumerate(rows):
                if rid == name:
                    child = None
                    for d2, cls2, rid2, x2, y2, r2, b2 in rows[i + 1:]:
                        if d2 <= d:
                            break
                        if cls2 == 'TextView':
                            child = (x2 - x, y2 - y, r2 - x2, b2 - y2)
                            break
                    out[name] = dict(height_px=b - y, text_inset_px=child)
                    break
        return out

    def find_scrolled(fragment, tries=6):
        if find(fragment):
            return True
        for _ in range(tries):
            shell(f'input swipe {int(w * .5)} {int(h * .72)} {int(w * .5)} {int(h * .32)} 300')
            time.sleep(1.0)
            if find(fragment):
                return True
        return False

    def tap_scrolled(fragment, pause=3.0, tries=10):
        if find_scrolled(fragment, tries):
            # A row found near the bottom of the screen sits under the navigation bar, so the tap
            # lands on Home instead. Nudge the page until the row is clear of it.
            for _ in range(3):
                hit = find(fragment)
                if not hit or hit[1] < int(h * 0.84):
                    break
                shell(f'input swipe {int(w * .5)} {int(h * .70)} {int(w * .5)} {int(h * .55)} 320')
                time.sleep(1.0)
            hit = find(fragment)
            if hit:
                tap(hit[0], hit[1], pause)
                return True
        return False

    def clipboard():
        for cmd in ('dumpsys clipboard', 'cmd clipboard get'):
            out = shell(cmd)
            if out.strip():
                with open(os.path.join(OUT, f'clipboard-{MODE}.txt'), 'w') as f:
                    f.write(out)
                return out
        return ''

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def contains_tap(fragment, pause=3.0):
        hit = find(fragment)
        if hit:
            tap(hit[0], hit[1], pause)
            return True
        return False

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    try:
        # The app only reaches this screen after a crash: CrashReporter starts CrashReportActivity
        # with the log as an extra and there is no Settings row for it. The pass starts the same
        # activity, which is what the crash path does, and says so in the report.
        if restart():
            shell(f'am start -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity')
            time.sleep(3.4)
            if True:
                    note('crash report launched directly: the app has no Settings row for it')
                    tree = dump('screen-e181-crash-report')
                    note('crash report page')
                    note('rows before', rows_state())
                    note('row flags', row_flags(tree))
                    note('row metrics px', row_metrics(tree))
                    settled('screen-e181-crash-report-before', 1.2)
                    before = rows_state()
                    if contains_tap('crash logs', 2.8):
                        time.sleep(2.2)
                        after = note('rows after tapping crash logs')
                        note('the crash log row toggled', before != after)
                        settled('screen-e181-crash-report-after-toggle', 1.2)
                    else:
                        note('crash logs row', 'the row was not tappable by label')
                    if exact_tap('copy logs', 3.0) or contains_tap('copy logs', 3.0):
                        time.sleep(2.6)
                        note('after copy')
                        clip = clipboard()
                        note('clipboard', clip[:600] if clip else 'the clipboard could not be read from adb')
                        note('clipboard has the device block', 'device' in clip.lower() if clip else None)
                        note('clipboard has crash logs', 'crash logs' in clip.lower() if clip else None)
                    else:
                        note('copy logs', f'no Copy logs button: {labels()[:10]}')
                    # Both rows off: the device row is the one that was enabled.
                    if contains_tap('device info', 2.8):
                        time.sleep(2.2)
                        note('rows after turning device info off')
                        if exact_tap('copy logs', 3.0) or contains_tap('copy logs', 3.0):
                            time.sleep(2.2)
                            note('after copy with both off')
                            clip2 = clipboard()
                            note('clipboard after both off', clip2[:400] if clip2 else 'unreadable')
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e181 exception', repr(exc), flush=True)

    # G. E182: the app picker's search glyph, framed from the same trip.
    try:
        if restart() and tap_bottom_tab(2):
            time.sleep(2.6)
            if contains_tap('filter', 3.0):
                time.sleep(2.4)
                if tap_scrolled('exclude apps', 3.0):
                    time.sleep(2.4)
                    if contains_tap('add application', 2.8):
                        time.sleep(2.8)
                        note('app picker')
                        settled('screen-e182-app-picker-search', 1.4)
                    else:
                        note('app picker', f'no Add application row: {labels()[:10]}')
    except Exception as exc:
        log.append(('app picker exception', repr(exc)))
        print('e181 app picker exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e181-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e181 pass done', flush=True)



def e177_dates(w, h):
    """E177 and E178: the reset sheets, the plan date sheets, the alert dialog, and the crash.

    The Setup reset row only opens a sheet once the plan carries a reset mode, and the plan page
    refuses to save while its amount field is empty: with no amount the mode is never written, the
    row falls to its default branch, and tapping it opens nothing. Three passes read that as a
    broken sheet. This one types an amount, taps the mode by its own resource id, and reads the
    stored mode back before it touches the row.

    The crash probe is last on purpose, because it kills the activity: the plan page's time row
    still casts the SESL wheel to the platform TimePicker, and SeslTimePicker extends FrameLayout,
    so the cast throws and the logcat from that moment is the evidence."""
    log = []
    PREFS = f'shared_prefs/{PKG}_preferences.xml'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e177', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        with open(os.path.join(OUT, f'ui-{name}-{MODE}.xml'), 'w') as f:
            f.write(fresh_ui_xml())

    def settled(name, delay=1.8):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def crash_buffer(tag):
        out = shell('logcat -d -b crash -t 300')
        if not out.strip():
            out = 'the crash buffer is empty: no entry for this window\n'
        with open(os.path.join(OUT, f'screen-e177-crash-{tag}-{MODE}.txt'), 'w') as f:
            f.write(out)
        hits = [l for l in out.splitlines() if 'FATAL' in l or 'ClassCastException' in l]
        note(f'crash buffer {tag}', hits[-6:] if hits else 'empty: no FATAL and no ClassCastException')

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    def contains_tap(fragment, pause=3.0):
        hit = find(fragment)
        if hit:
            tap(hit[0], hit[1], pause)
            return True
        return False

    def find_scrolled(fragment, tries=6):
        # The Setup page runs past one screen and the reset row sits below the fold.
        if find(fragment):
            return True
        for _ in range(tries):
            shell(f'input swipe {int(w * .5)} {int(h * .72)} {int(w * .5)} {int(h * .32)} 300')
            time.sleep(1.0)
            if find(fragment):
                return True
        return False

    def tap_scrolled(fragment, pause=3.0, tries=10):
        if find_scrolled(fragment, tries):
            # A row found near the bottom of the screen sits under the navigation bar, so the tap
            # lands on Home instead. Nudge the page until the row is clear of it.
            for _ in range(3):
                hit = find(fragment)
                if not hit or hit[1] < int(h * 0.84):
                    break
                shell(f'input swipe {int(w * .5)} {int(h * .70)} {int(w * .5)} {int(h * .55)} 320')
                time.sleep(1.0)
            hit = find(fragment)
            if hit:
                tap(hit[0], hit[1], pause)
                return True
        return False

    def prefs():
        return shell(f'run-as {PKG} cat {PREFS}')

    def pref_value(xml, key):
        # SharedPreferences writes a number as an element with a value attribute and a string as
        # element text: <string name="data_reset">monthly</string>. Reading only the first form is
        # how a saved plan came back as "absent" while the file plainly held it.
        m = re.search(r'<[a-z]+ name="%s" value="([^"]*)"' % re.escape(key), xml)
        if m:
            return m.group(1)
        m = re.search(r'<[a-z]+ name="%s">([^<]*)</[a-z]+>' % re.escape(key), xml)
        return m.group(1) if m else 'absent from the preferences file'

    def save_prefs(name, xml):
        with open(os.path.join(OUT, f'{name}-{MODE}.txt'), 'w') as f:
            f.write(xml)

    def plan_page():
        for attempt in (1, 2):
            if not setup_page():
                continue
            if tap_scrolled('add data plan', 3.0):
                time.sleep(2.6)
                current = note(f'plan page {attempt}')
                if any('data limit' in l.lower() or 'monthly' in l.lower() for l in current):
                    return True
            note(f'plan {attempt}', 'the data plan row did not open the page')
        return False

    def enter_limit():
        # Without a typed amount savePlan() sets an error and returns, so the reset mode is never
        # written and the Setup row opens nothing. This is the whole reason the sheets were never
        # photographed.
        if not tap_resource('data_limit', 1.6):
            note('amount field', f'no data limit field: {labels()[:12]}')
            return False
        shell('input text 5')
        time.sleep(1.0)
        tap(int(w * .5), int(h * .12), 1.0)
        time.sleep(0.8)
        note('amount typed', [l for l in labels() if l.strip() in ('5', '5.0')] or labels()[:12])
        return True

    def save_plan(tag):
        if exact_tap('save', 3.0) or contains_tap('save', 3.0):
            time.sleep(2.6)
            xml = prefs()
            save_prefs(f'prefs-after-{tag}', xml)
            return pref_value(xml, 'data_reset')
        note(f'{tag} save', f'no Save on the plan page: {labels()[:12]}')
        return 'not saved'

    def setup_page():
        # The tab tap is not always enough on its own, and a pass that assumed it had landed went on
        # to tap the Home page's add-data-plan row instead of Setup's. The page is proven by a row
        # that exists only on Setup.
        for _ in range(3):
            if not restart() or not tap_bottom_tab(1):
                continue
            time.sleep(2.6)
            current = note('setup page')
            if any('widget refresh interval' in l.lower() for l in current):
                return True
        note('setup page', f'Setup was never reached: {labels()[:12]}')
        return False

    # A. The daily reset time sheet, which is the crash E177 fixes.
    try:
        if plan_page() and enter_limit():
            if tap_resource('daily', 2.6):
                time.sleep(1.4)
                note('daily chosen', labels()[:14])
                note('stored data_reset', save_plan('daily-plan'))
            else:
                note('daily chip', f'no Daily chip on the plan page: {labels()[:14]}')
        if setup_page():
            if tap_scrolled('reset usage time', 3.0):
                time.sleep(2.8)
                current = note('after the reset row')
                if sheet_visible():
                    settled('screen-e177-daily-time-sheet', 1.6)
                else:
                    note('daily sheet', f'the sheet did not open: {current[:10]}')
                crash_buffer('daily-time-sheet')
            else:
                note('reset row', f'no reset time row on Setup: {labels()[:12]}')
    except Exception as exc:
        log.append(('daily exception', repr(exc)))
        print('e177 daily exception', repr(exc), flush=True)

    # C. The monthly reset sheet: January of this year, day 31, and the stored day.
    try:
        if plan_page() and enter_limit():
            if tap_resource('monthly', 2.6):
                time.sleep(1.4)
                note('monthly chosen', labels()[:14])
                note('stored data_reset monthly', save_plan('monthly-plan'))
            else:
                note('monthly chip', f'no Monthly chip on the plan page: {labels()[:14]}')
        if setup_page():
            if tap_scrolled('data usage reset date', 3.0):
                time.sleep(2.8)
                current = note('monthly sheet')
                if sheet_visible():
                    settled('screen-e177-monthly-sheet', 1.4)
                    note('month header present', [l for l in current if 'january' in l.lower() or '2026' in l])
                    # The grid's cells are described in full, "saturday, january 31, 2026", so an
                    # exact match on '31' finds nothing even though the day is drawn.
                    day31 = [l for l in current if 'january 31, 2026' in l]
                    note('day 31 present', day31[:2])
                    if day31 and contains_tap('january 31, 2026', 2.6):
                        time.sleep(1.4)
                        if exact_tap('ok', 3.0):
                            time.sleep(2.6)
                            note('after picking 31')
                            xml = prefs()
                            save_prefs('prefs-after-monthly', xml)
                            note('stored reset_date', pref_value(xml, 'reset_date'))
                        else:
                            note('monthly ok', 'no OK to tap')
                    else:
                        note('monthly day', 'day 31 was not tappable')
                else:
                    note('monthly sheet', f'the sheet did not open: {current[:10]}')
            else:
                note('reset row monthly', f'no reset date row on Setup: {labels()[:12]}')
    except Exception as exc:
        log.append(('monthly exception', repr(exc)))
        print('e177 monthly exception', repr(exc), flush=True)

    # D. The plan start and end date sheets, and the millis they store.
    try:
        if plan_page() and enter_limit():
            xml_before = prefs()
            save_prefs('prefs-before-plan-dates', xml_before)
            note('stored start before', pref_value(xml_before, 'custom_reset_date_start'))
            note('stored end before', pref_value(xml_before, 'custom_reset_date_end'))
            if tap_resource('custom_reset', 2.6):
                time.sleep(1.6)
                note('custom plan rows', labels()[:16])
                # The custom plan is refused unless its start is in the past and its end is in the
                # future, so both dates are set before Save. The cells are described in full,
                # "tuesday, december 1, 2026", so they are tapped by that description.
                month = shell('date +%B').strip().lower() or 'december'
                year = shell('date +%Y').strip() or '2026'
                last = '31' if month in ('january', 'march', 'may', 'july', 'august', 'october', 'december') else '30'
                for row_id, day, tag in (('custom_start_date', '1', 'start'),
                                         ('custom_end_date', last, 'end')):
                    if not tap_resource(row_id, 2.6):
                        note(f'{tag} date', f'no {tag} date row: {labels()[:16]}')
                        continue
                    time.sleep(2.6)
                    if not sheet_visible():
                        note(f'{tag} date sheet', f'the sheet did not open: {labels()[:12]}')
                        continue
                    settled(f'screen-e177-plan-{tag}-date-sheet', 1.4)
                    cell = [l for l in labels() if f'{month} {day}, {year}' in l]
                    note(f'{tag} date cell', cell[:2])
                    if cell and contains_tap(f'{month} {day}, {year}', 2.2):
                        time.sleep(1.2)
                        if exact_tap('ok', 3.0):
                            time.sleep(2.2)
                            note(f'after {tag} date ok', labels()[:16])
                        else:
                            note(f'{tag} ok', f'no OK on the {tag} date sheet')
                    else:
                        note(f'{tag} day', f'{month} {day}, {year} was not in the grid')
                note('stored data_reset custom', save_plan('plan-dates'))
                xml_after = prefs()
                save_prefs('prefs-after-plan-dates', xml_after)
                note('stored start after', pref_value(xml_after, 'custom_reset_date_start'))
                note('stored end after', pref_value(xml_after, 'custom_reset_date_end'))
            else:
                note('custom chip', f'no Custom chip on the plan page: {labels()[:14]}')
    except Exception as exc:
        log.append(('plan dates exception', repr(exc)))
        print('e177 plan dates exception', repr(exc), flush=True)

    # E. The alert dialog E178 restyles: Exclude apps, delete confirmation.
    try:
        if restart() and tap_bottom_tab(2):
            time.sleep(2.8)
            if contains_tap('filter', 3.0):
                time.sleep(2.6)
                if tap_scrolled('exclude apps', 3.0):
                    time.sleep(2.6)
                    if contains_tap('add application', 2.8):
                        time.sleep(2.6)
                        if contains_tap('onedatamonitor', 3.0):
                            time.sleep(2.2)
                            row = find('onedatamonitor')
                            if row:
                                long_press(row[0], row[1], 1100)
                                time.sleep(2.0)
                                note('exclude selection')
                                if contains_tap('delete', 2.6):
                                    time.sleep(2.4)
                                    settled('screen-e178-alert-dialog', 1.6)
                                else:
                                    note('delete', f'no Delete action: {labels()[:10]}')
                    else:
                        note('exclude', f'no Exclude apps row: {labels()[:12]}')
    except Exception as exc:
        log.append(('dialog exception', repr(exc)))
        print('e177 dialog exception', repr(exc), flush=True)

    # F. The crash report's two checked rows after E180: the mark, and the state after a click.
    try:
        def checked_states():
            try:
                root = ET.fromstring(fresh_ui_xml())
            except ET.ParseError:
                return []
            out = []
            for node in root.iter('node'):
                if (node.get('checkable') or '') == 'true' or (node.get('checked') or '') == 'true':
                    out.append(((node.get('text') or '')[:40], node.get('checkable'), node.get('checked'),
                                node.get('class', '').split('.')[-1]))
            return out

        if restart():
            shell(f'am start -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity')
            time.sleep(3.4)
            note('crash report launched directly: the app has no Settings row for it')
            note('focused activity', focused_activity())
            note('checked states before', checked_states())
            settled('screen-e180-crash-report-before', 1.4)
            if tap_resource('crash_logs_row', 2.6):
                time.sleep(2.4)
                note('checked states after', checked_states())
                settled('screen-e180-crash-report-after', 1.4)
            else:
                note('crash report row', f'no crash logs row: {labels()[:8]}')
    except Exception as exc:
        log.append(('crash report exception', repr(exc)))
        print('e177 crash report exception', repr(exc), flush=True)

    # B. The remaining crash: the plan page's own time row still casts to the platform TimePicker.
    try:
        if plan_page() and enter_limit():
            if tap_resource('custom_reset', 2.6):
                time.sleep(2.4)
                current = note('custom plan rows for the crash probe')
                if tap_resource('custom_start_time', 3.0):
                    time.sleep(3.0)
                    note('after the plan start time tap')
                    crash_buffer('plan-start-time')
                    settled('screen-e177-plan-start-time-crash', 1.0)
                else:
                    note('plan start time', f'no start time row: {current[:12]}')
            else:
                note('custom', 'no Custom chip on the plan page')
    except Exception as exc:
        log.append(('crash probe exception', repr(exc)))
        print('e177 crash probe exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e177-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e177 pass done', flush=True)


def e176_timepicker(w, h):
    """The time picker sheet after E176 swapped in the library's SESL wheel.

    Four things have to be proved and only the first is a frame: that the wheels draw, that setting
    a time lands on the page's own row, whether the wheels draw scrollbars, and that they follow
    the 12/24 hour setting. The 24-hour flag is read from DateFormat at fragment creation, so it is
    toggled at the device level and the page reopened, which is the only way a person can change it.

    The Add custom session chip lives on the App usage page behind the Filter sheet, not on Home.
    Every step records the labels it landed on, so a failure names the screen it stopped at."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e176', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def settled(name, delay=1.8):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    def contains_tap(fragment, pause=3.0):
        hit = find(fragment)
        if hit:
            tap(hit[0], hit[1], pause)
            return True
        return False

    def wheel_target():
        # The sheet is a dialog window, so dumpsys activity top does not carry it. uiautomator does,
        # and each wheel exposes its selected value as numberpicker_input: the leftmost one is the
        # hour wheel, which is the one a drag has to move.
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return None, None
        wheels = []
        title = None
        for node in root.iter('node'):
            rid = (node.get('resource-id') or '').split('/')[-1]
            m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
            if not m:
                continue
            x1, y1, x2, y2 = map(int, m.groups())
            if rid == 'numberpicker_input':
                wheels.append((x1, y1, x2, y2, (node.get('text') or '')))
            elif rid == 'title' and 'select' in (node.get('text') or '').lower():
                title = (x1, y1, x2, y2, (node.get('text') or ''))
        wheels.sort(key=lambda w: w[0])
        return (wheels[0] if wheels else None), title

    def open_custom_session():
        for attempt in (1, 2, 3):
            if not restart() or not tap_bottom_tab(2):
                note(f'app usage tab {attempt}', 'the tab was not tappable')
                continue
            time.sleep(3.4)
            note(f'app usage page {attempt}')
            if not contains_tap('filter', 3.2):
                note(f'filter {attempt}', 'no Filter action on the App usage page')
                continue
            time.sleep(3.4)
            sheet = note(f'filter sheet {attempt}')
            if not any('session' in l.lower() for l in sheet):
                shell(f'input swipe 540 1500 540 900 320')
                time.sleep(1.8)
                sheet = note(f'filter sheet scrolled {attempt}')
            if not contains_tap('add custom session', 3.2):
                note(f'chip {attempt}', 'the Add custom session chip was not in the sheet')
                continue
            time.sleep(3.0)
            page = note(f'custom session page {attempt}')
            if any('add custom session' in l.lower() for l in page) and any('navigate up' in l.lower() for l in page):
                return True
            note(f'custom session {attempt}', 'the chip did not open the page')
        return False

    def open_sheet():
        if not contains_tap('add time', 3.0):
            note('add time', 'the Add time row was not tappable')
            return False
        time.sleep(2.6)
        note('custom session expanded')
        if not contains_tap('start time', 3.2):
            note('start time', 'the start time row was not tappable')
            return False
        time.sleep(2.8)
        return True

    def set_device_24h(value):
        shell(f'settings put system time_12_24 {value}')
        time.sleep(1.2)
        note(f'device time_12_24 set to {value}', shell('settings get system time_12_24').strip())

    twelve = ''
    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        twelve = shell('settings get system time_12_24').strip()
        if twelve not in ('12', '24'):
            twelve = ''   # unset on this image: delete it again rather than writing 'null'
        if open_custom_session():
            if open_sheet():
                settled('screen-e176-time-picker')
                wheel, title = wheel_target()
                note('hour wheel px', list(wheel) if wheel else 'no numberpicker_input in the sheet')
                note('sheet title px', list(title) if title else 'no title in the sheet')
                if wheel:
                    x1, y1, x2, y2, value = wheel
                    cx = (x1 + x2) // 2
                    cy = (y1 + y2) // 2
                    note('hour wheel value before', value)
                    before = note('row before the drag')
                    shell(f'input swipe {cx} {cy + 90} {cx} {cy - 90} 420')
                    time.sleep(2.0)
                    settled('screen-e176-time-picker-after-drag', 1.2)
                    wheel2, _ = wheel_target()
                    note('hour wheel value after the drag', wheel2[4] if wheel2 else 'no wheel')
                    if exact_tap('ok', 3.2):
                        time.sleep(3.0)
                        after = note('row after ok')
                        settled('screen-e176-after-ok', 1.4)
                        note('the value landed on the row', after != before)
                        if exact_tap('save', 3.0):
                            time.sleep(3.0)
                            note('after save')
                            settled('screen-e176-confirm', 1.4)
                        else:
                            note('save', 'no Save action on the page')
                    else:
                        note('ok', f'the sheet had no OK to tap: {labels()[:10]}')
                else:
                    note('picker', 'the sheet opened without a SESL picker in the tree')
            # The 24-hour toggle: the flag is read at fragment creation, so the page is reopened.
            if MODE == 'light':
                set_device_24h('24')
                if open_custom_session():
                    if open_sheet():
                        settled('screen-e176-time-picker-24h')
                        note('24h sheet labels')
                        wheel24, title24 = wheel_target()
                        note('24h hour wheel px', list(wheel24) if wheel24 else 'no wheel')
                        note('24h sheet title px', list(title24) if title24 else 'no title')
                if twelve:
                    shell(f'settings put system time_12_24 {twelve}')
                else:
                    shell('settings delete system time_12_24')
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e176 exception', repr(exc), flush=True)
    finally:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        if twelve:
            shell(f'settings put system time_12_24 {twelve}')
        else:
            shell('settings delete system time_12_24')
        note('device time_12_24 restored', shell('settings get system time_12_24').strip())

    with open(os.path.join(OUT, f'e176-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e176 pass done', flush=True)


def e175_updates(w, h):
    """The Updates page after E175, light and dark.

    Reached the way a person reaches it: Settings, then the App updates row. The pass proves the
    page by the focused activity being UpdatesActivity, and records the labels and the view
    hierarchy so the insets can be measured from the tree rather than eyeballed off the frame."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e175', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def settled(name, delay=1.6):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(2.0)
            if open_overflow() and tap_label('settings', 2.8):
                time.sleep(2.6)
                if exact_tap('app updates', 3.2):
                    time.sleep(3.0)
                    note('updates page')
                    settled('screen-e175-updates', 1.6)
                    focus = focus_line()
                    note('focus', focus)
                    note('updates page reached', 'UpdatesActivity' in focus)
                else:
                    note('updates', f'the App updates row was not tappable: {labels()[:10]}')
            else:
                note('settings', f'the Settings row was not reached: {labels()[:8]}')
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e175 exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e175-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e175 pass done', flush=True)



def e169_pass(w, h):
    """E169, E170 and E171 in one round, in the order they matter.

    The bar's rendered height is read from the view hierarchy rather than trusted from the dimen,
    because the whole point of E169 is that the declared height is not what draws. The back path is
    the one that showed the format strings, so it is walked again and the labels are checked for a
    literal %1$s. The About page is recorded with its rows so the missing App updates row is visible
    next to Settings, which keeps its own."""
    log = []
    banner_text = 'usage access is off'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e169', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def settled(name, delay=1.6):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def density_scale():
        out = shell('wm density')
        m = re.search(r'Physical density: (\d+)', out)
        return (int(m.group(1)) / 160.0) if m else 0.0

    def bar_bounds():
        out = shell('dumpsys activity top')
        for line in out.splitlines():
            if 'OneUiNavBar' in line and 'bottomNavigationView' in line:
                m = re.search(r'(-?\d+),(-?\d+)-(-?\d+),(-?\d+)', line)
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    return (x1, y1, x2, y2), line.strip()
        return None, ''

    def measure_bar():
        bounds, line = bar_bounds()
        if not bounds:
            note('bar bounds', 'the bar was not in the view hierarchy')
            return None
        d = density_scale()
        x1, y1, x2, y2 = bounds
        height_dp = (y2 - y1) / d if d else 0
        note('bar bounds px', list(bounds))
        note('bar height dp', round(height_dp, 1))
        note('bar height is 63dp', abs(height_dp - 63) <= 0.6)
        note('bar width dp', round((x2 - x1) / d, 1) if d else 0)
        return bounds

    def crash_buffer(tag):
        out = shell('logcat -d -b crash -t 200')
        if not out.strip():
            out = 'the crash buffer is empty: no entry for this window\n'
        with open(os.path.join(OUT, f'screen-e169-crash-buffer-{tag}-{MODE}.txt'), 'w') as f:
            f.write(out)
        hits = [l for l in out.splitlines() if 'SecurityException' in l or 'FATAL' in l]
        note(f'crash buffer {tag}', hits[-5:] if hits else 'empty: no FATAL and no SecurityException')

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def on_home():
        for attempt in range(1, 4):
            if not tap_bottom_tab(0):
                time.sleep(1.5)
                continue
            time.sleep(2.4)
            current = labels()
            if any('today' in l for l in current) or any(banner_text in l for l in current):
                return True
        return False

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    def resume_via_recents():
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(0.9)
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(2.6)
        return PKG in focus_line()

    # A. The bar, on a clean Home with access granted.
    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and on_home():
            settled('screen-e169-home-bar', 1.8)
            measure_bar()
    except Exception as exc:
        log.append(('bar exception', repr(exc)))
        print('e169 bar exception', repr(exc), flush=True)

    # B. The back path that showed the format strings.
    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and on_home():
            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            resume_via_recents()
            if on_home() and any(banner_text in l for l in labels()):
                note('banner shown')
                if tap_bottom_tab(2):
                    time.sleep(2.8)
                    note('app usage revoked')
                    if tap_label('system apps', 2.6):
                        time.sleep(2.6)
                        note('system usage revoked')
                for step in (1, 2):
                    shell('input keyevent KEYCODE_BACK')
                    time.sleep(2.4)
                    note(f'back press {step}')
                settled('screen-e169-home-after-back', 1.8)
                current = labels()
                note('placeholder visible', any('%1$s' in l for l in current))
                note('dash visible', any('\u2014' in l for l in current))
                note('plan row labels',
                     [l for l in current if 'quota' in l.lower() or 'plan' in l.lower()
                      or 'remaining' in l.lower()])
                # The plan rows are the only ones of the 21 a person can reach, so they get their
                # own frame: scrolled down until the plan card is on screen, then recorded.
                for scroll in (1, 2):
                    shell('input swipe 540 1700 540 900 320')
                    time.sleep(1.6)
                    current = labels()
                    if any('quota' in l.lower() or 'remaining' in l.lower() for l in current):
                        break
                settled('screen-e169-plan-row', 1.2)
                note('plan row has format string', any('%1$s' in l for l in labels()))
            else:
                note('banner', f'the banner was not on Home: {labels()[:8]}')
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
    except Exception as exc:
        log.append(('back exception', repr(exc)))
        print('e169 back exception', repr(exc), flush=True)

    # C. Settings keeps its App updates row, About no longer has one.
    try:
        if MODE == 'light':
            if restart() and tap_bottom_tab(1):
                time.sleep(2.0)
                if open_overflow() and tap_label('settings', 2.8):
                    time.sleep(2.8)
                    current = note('settings page')
                    note('settings has app updates row',
                         any(l.strip().lower() == 'app updates' for l in current))
                    settled('screen-e169-settings', 1.2)
                    if exact_tap('about', 3.0):
                        time.sleep(3.0)
                        current = note('about page')
                        note('about has app updates row',
                             any(l.strip().lower() == 'app updates' for l in current))
                        settled('screen-e169-about', 1.4)
                        crash_buffer('after-about')
                    else:
                        note('about', f'the About row was not tappable: {current[:10]}')
                else:
                    note('settings', f'the Settings row was not reached: {labels()[:8]}')
    except Exception as exc:
        log.append(('about exception', repr(exc)))
        print('e169 about exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e169-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e169 pass done', flush=True)



def e165_about(w, h):
    """The About row's replacement: the Settings page carries an App updates row, and its tap has
    to land on the update page itself rather than on a page that merely looks like it.

    The row is checked by its exact label and the old About row is recorded next to it, because
    both exist and the point is which one opens the update page. The tap is proved by the focused
    activity being UpdatesActivity, not by a title that happens to match."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e165', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def crash_buffer(tag):
        out = shell('logcat -d -b crash -t 200')
        if not out.strip():
            out = 'the crash buffer is empty: no entry for this window\n'
        with open(os.path.join(OUT, f'screen-e165-crash-buffer-{tag}-{MODE}.txt'), 'w') as f:
            f.write(out)
        hits = [l for l in out.splitlines() if 'SecurityException' in l or 'FATAL' in l]
        note(f'crash buffer {tag}', hits[-5:] if hits else 'empty: no FATAL and no SecurityException')

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(2.0)
            if open_overflow() and tap_label('settings', 2.8):
                time.sleep(2.8)
                current = note('settings page')
                frame('screen-e165-settings')
                dump('screen-e165-settings')
                has_row = any(l.strip().lower() == 'app updates' for l in current)
                note('app updates row present', has_row)
                note('about row present', any(l.strip().lower() == 'about' for l in current))
                if has_row and exact_tap('app updates', 3.2):
                    time.sleep(3.0)
                    note('after app updates tap')
                    frame('screen-e165-app-updates')
                    dump('screen-e165-app-updates')
                    focus = focus_line()
                    note('focus', focus)
                    note('app updates page reached', 'UpdatesActivity' in focus)
                    crash_buffer('after-app-updates-tap')
                else:
                    note('app updates', f'the row was not tappable: {current[:10]}')
            else:
                note('settings', f'the Settings row was not reached: {labels()[:8]}')
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e165 exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e165-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e165 pass done', flush=True)



def e164_pass(w, h):
    """The Grant access tap, reached by going back the way we came rather than forward.

    The banner, then App usage and System usage with the permission revoked, then back presses
    until the labels say Home, then the action itself. Every back press records the labels it
    landed on, so if back cannot get to Home that is reported as the navigation bug it would be
    rather than hidden as a capture failure."""
    log = []
    banner_text = 'usage access is off'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e164', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def crash_buffer(tag):
        out = shell('logcat -d -b crash -t 200')
        if not out.strip():
            out = 'the crash buffer is empty: no entry for this window\n'
        with open(os.path.join(OUT, f'screen-e164-crash-buffer-{tag}-{MODE}.txt'), 'w') as f:
            f.write(out)
        hits = [l for l in out.splitlines() if 'SecurityException' in l or 'FATAL' in l]
        note(f'crash buffer {tag}', hits[-5:] if hits else 'empty: no FATAL and no SecurityException')

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def is_home():
        current = labels()
        return any('today' in l for l in current) or any(banner_text in l for l in current)

    def on_home():
        for attempt in range(1, 4):
            if not tap_bottom_tab(0):
                time.sleep(1.5)
                continue
            time.sleep(2.4)
            if is_home():
                return True
        return False

    def exact_tap(word, pause=3.0):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            if (node.get('text') or '').strip().lower() == word.lower():
                m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                    return True
        return False

    def resume_via_recents():
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(0.9)
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(2.6)
        return PKG in focus_line()

    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and on_home():
            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            resume_via_recents()
            if on_home() and any(banner_text in l for l in labels()):
                frame('screen-e164-home-banner')
                dump('screen-e164-home-banner')
                note('banner shown')

                # The two usage screens, then back the way we came.
                if tap_bottom_tab(2):
                    time.sleep(2.8)
                    frame('screen-e164-app-usage-revoked')
                    dump('screen-e164-app-usage-revoked')
                    note('app usage revoked')
                    if tap_label('system apps', 2.6):
                        time.sleep(2.6)
                        frame('screen-e164-system-usage-revoked')
                        dump('screen-e164-system-usage-revoked')
                        note('system usage revoked')

                reached_home = is_home()
                for step in range(1, 6):
                    if reached_home:
                        break
                    shell('input keyevent KEYCODE_BACK')
                    time.sleep(2.2)
                    current = note(f'back press {step}')
                    reached_home = any('today' in l for l in current) or any(banner_text in l for l in current)
                note('back returned to Home', reached_home)
                if reached_home:
                    frame('screen-e164-home-after-back')
                    dump('screen-e164-home-after-back')
                    if exact_tap('grant access', 3.2):
                        time.sleep(2.6)
                        frame('screen-e164-grant-access-page')
                        dump('screen-e164-grant-access-page')
                        current = note('after grant access tap')
                        note('grant access reached the usage page',
                             any('usage access permission' in l or 'grant permission' in l for l in current))
                    else:
                        note('grant access', f'the action was not tappable: {labels()[:8]}')
                crash_buffer('after-grant-access')
            else:
                note('banner', f'the banner was not on Home: {labels()[:8]}')
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        note('access restored')
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e164 exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e164-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e164 pass done', flush=True)


def e163_pass(w, h):
    """The queue after the banner: the Grant access action, the About row and its tap, and the
    three sheets that were still unphotographed.

    The Grant access tap failed in e162_pass because the two usage screens came between the banner
    and the tap, and System usage has no bottom bar to come back with. Here the tap happens first,
    straight off the banner. The filter sheet is tapped by its exact label, because a substring tap
    hit the page and never the chip."""
    log = []
    banner_text = 'usage access is off'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e163', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def settled(name, delay=1.6):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def crash_buffer(tag):
        out = shell('logcat -d -b crash -t 200')
        if not out.strip():
            out = 'the crash buffer is empty: no entry for this window\n'
        with open(os.path.join(OUT, f'screen-e163-crash-buffer-{tag}-{MODE}.txt'), 'w') as f:
            f.write(out)
        hits = [l for l in out.splitlines() if 'SecurityException' in l or 'FATAL' in l or 'Exception' in l]
        note(f'crash buffer {tag}', hits[-6:] if hits else 'empty: no FATAL and no SecurityException')

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def on_home():
        for attempt in range(1, 4):
            if not tap_bottom_tab(0):
                time.sleep(1.5)
                continue
            time.sleep(2.4)
            current = labels()
            if any('today' in l for l in current) or any(banner_text in l for l in current):
                return True
        return False

    def exact_tap(word, pause=2.6):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            text = (node.get('text') or '').strip().lower()
            m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
            if text == word.lower() and m:
                x1, y1, x2, y2 = map(int, m.groups())
                tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                return True
        return False

    def resume_via_recents():
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(0.9)
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(2.6)
        return PKG in focus_line()

    # A. The Grant access action, tapped straight off the banner.
    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and on_home():
            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            resume_via_recents()
            if on_home() and any(banner_text in l for l in labels()):
                frame('screen-e163-home-banner')
                dump('screen-e163-home-banner')
                note('banner shown')
                if exact_tap('grant access', 3.2):
                    time.sleep(2.4)
                    frame('screen-e163-grant-access-page')
                    dump('screen-e163-grant-access-page')
                    current = note('after grant access tap')
                    note('grant access reached the usage page',
                         any('usage access permission' in l or 'grant permission' in l for l in current))
                else:
                    note('grant access', 'the action was not tappable')
            else:
                note('grant access', f'the banner was not on Home: {labels()[:8]}')
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
    except Exception as exc:
        log.append(('grant exception', repr(exc)))
        print('e163 grant exception', repr(exc), flush=True)

    # B. The About row and its tap into App updates.
    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(2.0)
            if open_overflow() and tap_label('settings', 2.8):
                time.sleep(2.6)
                if tap_label('about', 3.0):
                    time.sleep(2.4)
                    current = note('about page')
                    frame('screen-e163-about')
                    dump('screen-e163-about')
                    if any('app updates' in l for l in current):
                        if exact_tap('app updates', 3.0):
                            time.sleep(2.8)
                            frame('screen-e163-app-updates')
                            dump('screen-e163-app-updates')
                            note('app updates page')
                        else:
                            note('app updates', 'the row was not tappable by its exact label')
                    else:
                        note('app updates', f'no App updates row: {current[:10]}')
                else:
                    note('app updates', f'the About row was not reached: {labels()[:8]}')
    except Exception as exc:
        log.append(('about exception', repr(exc)))
        print('e163 about exception', repr(exc), flush=True)

    # C. The filter sheet, tapped by its exact label, and the Theme sheet.
    try:
        if MODE == 'light':
            for attempt in range(1, 4):
                if not restart() or not tap_bottom_tab(2):
                    continue
                time.sleep(2.8)
                if not exact_tap('filter', 3.0):
                    note('filter sheet', f'attempt {attempt}: no exact Filter label')
                    continue
                time.sleep(2.6)
                current = labels()
                if any('select session' in l for l in current):
                    settled('screen-e163-filter-sheet', 1.4)
                    break
                note('filter sheet', f'attempt {attempt}: the sheet did not open: {current[:8]}')
    except Exception as exc:
        log.append(('filter exception', repr(exc)))
        print('e163 filter exception', repr(exc), flush=True)

    try:
        if MODE == 'light':
            if restart() and tap_bottom_tab(1):
                time.sleep(2.0)
                if open_overflow() and tap_label('settings', 2.8):
                    time.sleep(2.6)
                    if tap_label('theme', 3.0):
                        time.sleep(2.6)
                        if any('follow system theme' in l for l in labels()):
                            settled('screen-e163-theme-sheet', 1.6)
                        else:
                            note('theme sheet', 'the sheet did not open')
                    else:
                        note('theme sheet', 'the Theme row was not reached')
    except Exception as exc:
        log.append(('theme exception', repr(exc)))
        print('e163 theme exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e163-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e163 pass done', flush=True)


def e162_pass(w, h):
    """E162: the three paths the banner decision rests on, each photographed and each verified.

    A cold start with no access must still land on the wizard. A revoke in the middle of a session
    must leave the app on Home with the banner and the last real numbers. A tap on Grant access
    must reach the usage-access page. The banner's height comes from the view hierarchy, so it is
    measured rather than quoted, and the crash buffer is read after the revoke."""
    log = []
    banner_text = 'usage access is off'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e162', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def crash_buffer(tag):
        out = shell('logcat -d -b crash -t 200')
        if not out.strip():
            out = 'the crash buffer is empty: no entry for this window\n'
        with open(os.path.join(OUT, f'screen-e162-crash-buffer-{tag}-{MODE}.txt'), 'w') as f:
            f.write(out)
        hits = [l for l in out.splitlines() if 'SecurityException' in l or 'FATAL' in l]
        note(f'crash buffer {tag}', hits[-5:] if hits else 'empty: no FATAL and no SecurityException')

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def on_home():
        for attempt in range(1, 4):
            if not tap_bottom_tab(0):
                time.sleep(1.5)
                continue
            time.sleep(2.4)
            current = labels()
            if any('today' in l for l in current) or any(banner_text in l for l in current):
                return True
            note('home tab', f'attempt {attempt}: {current[:6]}')
        return False

    def resume_via_recents():
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(0.9)
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(2.6)
        return PKG in focus_line()

    try:
        # 1. A cold start with no access: the wizard, not Home.
        shell(f'appops set {PKG} GET_USAGE_STATS ignore')
        time.sleep(1.0)
        if restart():
            time.sleep(2.0)
            frame('screen-e162-cold-start-no-access')
            dump('screen-e162-cold-start-no-access')
            current = note('cold start with no access')
            note('cold start landed on the wizard',
                 any('usage access permission' in l for l in current))

        # 2. Access granted: Home, and the banner absent.
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(1.0)
        if restart() and on_home():
            frame('screen-e162-home-granted')
            dump('screen-e162-home-granted')
            current = note('home granted')
            note('banner absent with access', not any(banner_text in l for l in current))

            # 3. Revoked mid-session: Home stays, the banner appears.
            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            note('resumed through recents', resume_via_recents())
            if on_home():
                frame('screen-e162-home-banner')
                dump('screen-e162-home-banner')
                current = note('home with banner')
                note('banner present', any(banner_text in l for l in current))
                note('grant action present', any('grant access' in l for l in current))
                crash_buffer('after-mid-session-revoke')

                # The two usage screens with the permission still revoked, which the wizard
                # redirect made unreachable until E162: with the redirect cold-start only the app
                # stays on Home, so these can finally be photographed.
                if tap_bottom_tab(2):
                    time.sleep(2.8)
                    frame('screen-e162-app-usage-revoked')
                    dump('screen-e162-app-usage-revoked')
                    note('app usage revoked')
                    if tap_label('system apps', 2.6):
                        time.sleep(2.6)
                        frame('screen-e162-system-usage-revoked')
                        dump('screen-e162-system-usage-revoked')
                        note('system usage revoked')
                    else:
                        note('system usage', f'the system apps chip was not found: {labels()[:8]}')
                    if tap_bottom_tab(0):
                        time.sleep(2.4)

                # 4. The Grant access action.
                if tap_label('grant access', 3.0):
                    time.sleep(2.4)
                    frame('screen-e162-grant-access-page')
                    dump('screen-e162-grant-access-page')
                    current = note('after grant access tap')
                    note('grant access reached the usage page',
                         any('usage access permission' in l or 'grant permission' in l for l in current))
                else:
                    note('grant access', 'the action was not tappable')
            else:
                note('home with banner', f'the app did not stay on Home: {labels()[:8]}')
        else:
            note('home', 'Home was not reached with access granted')
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.6)
        note('access restored')
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e162 exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e162-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e162 pass done', flush=True)


def e161_pass(w, h):
    """E160's background guards, which leave nothing on screen: the proof is logcat.

    With usage access revoked the app is left in the background long enough for its scheduled
    work to run, logcat is polled the whole time, and the collected window is written to evidence
    with a count of the guard lines and of any FATAL EXCEPTION for this package. If nothing fires
    in the window that is reported as well, because a quiet window is not proof either."""
    log = []
    banner_text = 'usage access has stopped'
    window_seconds = 330
    step = 30

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e161', tag, current, flush=True)
        return current

    def interesting(text):
        keep = []
        for line in text.splitlines():
            if PKG in line or 'drnoob' in line:
                if ('SecurityException' in line or 'FATAL' in line or 'usage access' in line.lower()
                        or 'permission' in line.lower() or 'QuotaAlert' in line or 'Rollover' in line
                        or 'Worker' in line or 'WorkManager' in line):
                    keep.append(line)
        return keep

    try:
        shell(f'appops set {PKG} GET_USAGE_STATS ignore')
        time.sleep(1.0)
        shell('logcat -c')
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        open_app()
        time.sleep(3.0)
        note('app started with access revoked', any(banner_text in l for l in labels()))
        go_home()
        time.sleep(1.0)

        collected = []
        for elapsed in range(0, window_seconds, step):
            time.sleep(step)
            chunk = interesting(shell('logcat -d -v time -t 400'))
            if chunk:
                collected.extend(chunk)
                print('e161 window', elapsed + step, 'lines', len(chunk), flush=True)

        text = '\n'.join(collected)
        with open(os.path.join(OUT, f'screen-e161-background-window-{MODE}.txt'), 'w') as f:
            f.write(text if text else 'no matching line in the window')
        guards = [l for l in collected if 'usage access' in l.lower() or 'permission' in l.lower()]
        fatals = [l for l in collected if 'FATAL' in l or 'SecurityException' in l]
        note('background window seconds', window_seconds)
        note('matching lines', len(collected))
        note('guard lines', len(guards))
        note('fatal or SecurityException lines', fatals[-6:] if fatals else 'none')
        note('first guard lines', guards[:6])
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e161 exception', repr(exc), flush=True)
    finally:
        try:
            shell(f'appops set {PKG} GET_USAGE_STATS allow')
            note('access restored')
        except Exception:
            pass

    with open(os.path.join(OUT, f'e161-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e161 pass done', flush=True)


def e160_pass(w, h):
    """E158 and E159: the frame that has been unphotographable all morning.

    Usage access is revoked while the app is running, the app is brought back through recents the
    way a person would, and the Home screen is photographed with the banner and the last real
    numbers. The crash buffer is read immediately after, so "no SecurityException on this path"
    is a fact from the log rather than an absence nobody checked. Then the two usage screens with
    the permission still revoked, each photographed rather than claimed."""
    log = []
    banner_text = 'usage access has stopped'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e160', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def crash_buffer(tag):
        out = shell('logcat -d -b crash -t 200')
        if not out.strip():
            # An empty crash buffer is the success case, so it gets a line rather than a zero-byte
            # file: a gate that asks for -s would otherwise fail on the good outcome.
            out = 'the crash buffer is empty: no entry for this window\n'
        with open(os.path.join(OUT, f'screen-e160-crash-buffer-{tag}-{MODE}.txt'), 'w') as f:
            f.write(out)
        hits = [l for l in out.splitlines() if 'SecurityException' in l or 'FATAL EXCEPTION' in l]
        note(f'crash buffer {tag}', hits[-6:] if hits else 'no FATAL EXCEPTION and no SecurityException')
        return hits

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.2)
        return ok

    def on_home():
        for attempt in range(1, 4):
            if not tap_bottom_tab(0):
                time.sleep(1.5)
                continue
            time.sleep(2.4)
            current = labels()
            if any('today' in l for l in current) or any(banner_text in l for l in current):
                return True
            note('home tab', f'attempt {attempt}: {current[:6]}')
        return False

    def resume_via_recents():
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(0.9)
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(2.6)
        return PKG in focus_line()

    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and on_home():
            frame('screen-e160-home-granted')
            dump('screen-e160-home-granted')
            note('home granted')

            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            note('resumed through recents', resume_via_recents())
            reached = on_home()
            note('home reached with access revoked', reached)
            frame('screen-e160-home-revoked')
            dump('screen-e160-home-revoked')
            current = note('home revoked')
            note('banner visible', any(banner_text in l for l in current))
            crash_buffer('after-revoke')

            # The two usage screens with the permission still revoked.
            if tap_bottom_tab(2):
                time.sleep(2.8)
                frame('screen-e160-app-usage-revoked')
                dump('screen-e160-app-usage-revoked')
                note('app usage revoked')
                if tap_label('system apps', 2.6):
                    time.sleep(2.6)
                    frame('screen-e160-system-usage-revoked')
                    dump('screen-e160-system-usage-revoked')
                    note('system usage revoked')
                else:
                    note('system usage', f'the system apps chip was not found: {labels()[:8]}')
            crash_buffer('after-usage-screens')
        else:
            note('home', 'the Home tab was not reached with access granted')
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.6)
        note('access restored')
    except Exception as exc:
        log.append(('exception', repr(exc)))
        print('e160 exception', repr(exc), flush=True)

    # The update check, which lands on the Crash report screen in every pass so far. The crash
    # buffer is read straight after the tap, so the exception is reported from the log.
    try:
        if MODE == 'light':
            if restart() and tap_bottom_tab(1):
                time.sleep(2.0)
                if open_overflow() and tap_label('settings', 2.8):
                    time.sleep(2.6)
                    if tap_label('about', 3.0):
                        time.sleep(2.4)
                        current = note('about page')
                        if any('check for updates' in l for l in current):
                            tap_label('check for updates', 2.2)
                            time.sleep(2.2)
                            frame('screen-e160-update-check')
                            dump('screen-e160-update-check')
                            note('update check screen')
                            crash_buffer('after-update-check')
                        else:
                            note('update check', f'not on the About page: {current[:8]}')
                    else:
                        note('update check', f'the About row was not reached: {labels()[:8]}')
                else:
                    note('update check', f'Settings was not reached: {labels()[:8]}')
    except Exception as exc:
        log.append(('update check exception', repr(exc)))
        print('e160 update check exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e160-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e160 pass done', flush=True)


def e158_pass(w, h):
    """The three sheets e157 could not photograph, each step verified before it is taken.

    Every tap that is supposed to open a page or a sheet is followed by a check that the labels
    actually changed to that screen, so a frame can never be filed as a sheet that never opened.
    Every sheet frame waits for the sheet to settle, because a frame taken during the slide-up
    shows the sheet lower than the dump taken a moment later."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e158', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def settled(name, delay=1.6):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.0)
        return ok

    def tap_contains(fragment, pause=2.4):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            label = ((node.get('text') or '') + ' ' + (node.get('content-desc') or '')).lower()
            m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
            if fragment.lower() in label and m:
                x1, y1, x2, y2 = map(int, m.groups())
                tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                return True
        return False

    def open_settings():
        if not restart() or not tap_bottom_tab(1):
            note('settings', 'the app or the bar was not reached')
            return False
        time.sleep(2.0)
        if not open_overflow():
            note('settings', f'the overflow was not found: {labels()[:8]}')
            return False
        time.sleep(1.0)
        if tap_label('settings', 2.8):
            time.sleep(2.6)
            return True
        note('settings', f'the Settings item was not in the overflow: {labels()[:10]}')
        return False

    # A. The filter sheet, with the sheet's own labels checked before the frame.
    try:
        if MODE == 'light':
            for attempt in range(1, 4):
                if not restart() or not tap_bottom_tab(2):
                    continue
                time.sleep(2.8)
                if not tap_label('filter', 3.0):
                    note('filter sheet', f'attempt {attempt}: no Filter control')
                    continue
                time.sleep(2.4)
                current = labels()
                if any('select session' in l for l in current):
                    settled('screen-e158-filter-sheet', 1.4)
                    break
                note('filter sheet', f'attempt {attempt}: the sheet did not open: {current[:8]}')
    except Exception as exc:
        log.append(('filter sheet exception', repr(exc)))
        print('e158 filter sheet exception', repr(exc), flush=True)

    # B. The Theme sheet.
    try:
        if MODE == 'light':
            if open_settings() and tap_label('theme', 3.0):
                time.sleep(2.4)
                current = labels()
                if any('follow system theme' in l for l in current):
                    settled('screen-e158-theme-sheet', 1.6)
                else:
                    note('theme sheet', f'the sheet did not open: {current[:8]}')
            else:
                note('theme sheet', f'the Theme row was not reached: {labels()[:10]}')
    except Exception as exc:
        log.append(('theme sheet exception', repr(exc)))
        print('e158 theme sheet exception', repr(exc), flush=True)

    # C. The update check sheet, with the About page confirmed before its row is tapped.
    try:
        if MODE == 'light':
            if open_settings():
                if tap_label('about', 3.0):
                    time.sleep(2.4)
                    current = note('about page')
                    if any('check for updates' in l for l in current):
                        if tap_label('check for updates', 2.0):
                            time.sleep(1.2)
                            settled('screen-e158-update-check-sheet', 1.0)
                        else:
                            note('update check', 'the Check for updates row was not tappable')
                    else:
                        note('update check', f'not on the About page: {current[:10]}')
                else:
                    note('update check', f'the About row was not reached: {labels()[:10]}')
    except Exception as exc:
        log.append(('update check exception', repr(exc)))
        print('e158 update check exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e158-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e158 pass done', flush=True)


def e157_pass(w, h):
    """The three measurements e153_pass could not reach, plus the minute wheel.

    The App theme and About rows are on the Settings page behind the bar's overflow, and the
    Theme row is titled "Theme", not "App theme": that is why the earlier pass looked in the
    wrong list. Every sheet frame here waits for the sheet to settle, because a frame taken
    during the slide-up shows the sheet lower than the view dump taken a moment later."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e157', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def settled(name, delay=1.4):
        time.sleep(delay)
        frame(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.0)
        return ok

    def find_row(fragment, tries=6, direction='down'):
        hit = wait_for_row(fragment, w, h, 2)
        if hit and tap(*hit, pause=2.8):
            return True
        for _ in range(tries):
            if direction == 'down':
                drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
            else:
                drag(w * 0.5, h * 0.28, w * 0.5, h * 0.80, 600)
            time.sleep(1.2)
            if tap_label(fragment, 2.8):
                return True
        return False

    def open_settings():
        if not restart() or not tap_bottom_tab(1):
            note('settings', 'the app or the bar was not reached')
            return False
        time.sleep(2.0)
        if not open_overflow():
            note('settings', f'the overflow was not found: {labels()[:8]}')
            return False
        time.sleep(1.0)
        if tap_label('settings', 2.8):
            time.sleep(2.4)
            return True
        note('settings', f'the Settings item was not in the overflow: {labels()[:10]}')
        return False

    # A. The filter sheet, settled, for its title's ink from the sheet edge.
    try:
        if MODE == 'light':
            if restart() and tap_bottom_tab(2):
                time.sleep(2.6)
                if tap_label('filter', 3.0):
                    settled('screen-e157-filter-sheet', 1.6)
                else:
                    note('filter sheet', 'the Filter control was not found')
    except Exception as exc:
        log.append(('filter sheet exception', repr(exc)))
        print('e157 filter sheet exception', repr(exc), flush=True)

    # B. The Theme sheet.
    try:
        if MODE == 'light':
            if open_settings():
                note('settings page')
                if find_row('theme', tries=6, direction='down'):
                    settled('screen-e157-theme-sheet', 1.6)
                else:
                    note('theme sheet', f'the Theme row was not reached: {labels()[:10]}')
    except Exception as exc:
        log.append(('theme sheet exception', repr(exc)))
        print('e157 theme sheet exception', repr(exc), flush=True)

    # C. The update check sheet, from About.
    try:
        if MODE == 'light':
            if open_settings():
                if find_row('about', tries=6, direction='down'):
                    time.sleep(1.8)
                    if tap_label('check for updates', 2.4):
                        settled('screen-e157-update-check-sheet', 1.2)
                    else:
                        note('update check', f'the row was not found: {labels()[:10]}')
                else:
                    note('update check', f'the About row was not reached: {labels()[:10]}')
    except Exception as exc:
        log.append(('update check exception', repr(exc)))
        print('e157 update check exception', repr(exc), flush=True)

    # D. The minute wheel, at the minute column's own centre from the dump (205dp, not 238dp).
    try:
        if MODE == 'light':
            for attempt in range(1, 3):
                if not restart() or not tap_bottom_tab(2):
                    continue
                time.sleep(2.6)
                if not tap_label('filter', 2.8):
                    continue
                time.sleep(2.2)
                if not tap_label('add custom session', 3.0):
                    continue
                time.sleep(2.2)
                if not tap_label('add time', 2.6):
                    continue
                time.sleep(2.2)
                if not tap_contains('start time', 3.0):
                    note('minute wheel', f'attempt {attempt}: the start time row was not tappable')
                    continue
                time.sleep(2.4)
                before = note('before minute wheel')
                drag(w * 0.50, h * 0.76, w * 0.50, h * 0.70, 500)
                time.sleep(1.8)
                settled('screen-e157-time-picker-minute-changed', 0.6)
                after = note('after minute wheel')
                note('minute moved', [before, after])
                break
    except Exception as exc:
        log.append(('minute wheel exception', repr(exc)))
        print('e157 minute wheel exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e157-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e157 pass done', flush=True)


def e156_pass(w, h):
    """E156 plus the last open item: the App picker's menu frame proving the sentence-case string
    on a build, and the Home banner reached the way a person reaches it.

    The banner refreshes in HomeFragment.onResume, so the pass revokes usage access, leaves the
    app and comes back through recents, which is the gesture that works for the unexported
    MainActivity. The app's own launcher entry is SetupActivity, which shows the wizard when
    access is missing, so a fresh launch cannot bring Home back."""
    log = []
    banner_text = 'usage access has stopped'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e156', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.0)
        return ok

    def exclude_page():
        if not restart() or not tap_bottom_tab(1):
            note('exclude', 'the app or the bar was not reached')
            return False
        time.sleep(1.8)
        hit = wait_for_row('Exclude apps', w, h, 3)
        if hit and tap(*hit, pause=2.6):
            return True
        for _ in range(4):
            drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
            time.sleep(1.2)
            if tap_label('exclude apps', 2.6):
                return True
        note('exclude', f'the Exclude apps row was not reached: {labels()[:8]}')
        return False

    def on_home():
        for attempt in range(1, 4):
            if not tap_bottom_tab(0):
                time.sleep(1.5)
                continue
            time.sleep(2.2)
            current = labels()
            if any('today' in l for l in current) or any(banner_text in l for l in current):
                return True
            note('home tab', f'attempt {attempt}: {current[:6]}')
        return False

    def resume_via_recents():
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(0.9)
        shell("input keyevent KEYCODE_APP_SWITCH")
        time.sleep(2.4)
        return PKG in focus_line()

    # 1. The App picker menu, for the sentence-case string on a build.
    try:
        if exclude_page():
            time.sleep(1.8)
            if tap_label('add application', 2.6):
                time.sleep(2.4)
                box = None
                try:
                    root = ET.fromstring(fresh_ui_xml())
                    for node in root.iter('node'):
                        desc = ((node.get('content-desc') or '') + ' ' + (node.get('text') or '')).lower()
                        if 'more options' in desc:
                            box = node.get('bounds')
                            break
                except ET.ParseError:
                    box = None
                note('overflow bounds', box)
                if box:
                    m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', box)
                    if m:
                        x1, y1, x2, y2 = map(int, m.groups())
                        tap((x1 + x2) // 2, (y1 + y2) // 2, 2.6)
                        time.sleep(2.0)
                        frame('screen-e156-app-picker-menu')
                        dump('screen-e156-app-picker-menu')
                        note('app picker menu')
                else:
                    note('overflow menu', 'the overflow button was not found')
            else:
                note('app picker', 'no add button on the Exclude apps page')
    except Exception as exc:
        log.append(('app picker exception', repr(exc)))
        print('e156 app picker exception', repr(exc), flush=True)

    # 2. The Home banner.
    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and on_home():
            frame('screen-e156-home-granted')
            dump('screen-e156-home-granted')
            note('home granted')
            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            note('resumed through recents', resume_via_recents())
            seen = False
            for attempt in range(1, 3):
                if on_home() and any(banner_text in l for l in labels()):
                    seen = True
                    break
                go_home()
                time.sleep(1.2)
                resume_via_recents()
            note('banner visible after revoke', seen)
            suffix = 'revoked' if seen else 'revoked-absent'
            frame(f'screen-e156-home-{suffix}')
            dump(f'screen-e156-home-{suffix}')
            note('home revoked')
            shell(f'appops set {PKG} GET_USAGE_STATS allow')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            resume_via_recents()
            if on_home():
                frame('screen-e156-home-restored')
                note('banner still visible after restore',
                     any(banner_text in l for l in labels()))
        else:
            note('home', 'the Home tab was not reached')
    except Exception as exc:
        log.append(('home exception', repr(exc)))
        print('e156 home exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e156-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e156 pass done', flush=True)


def e153_pass(w, h):
    """E153 and E154: the time picker as a OneUiSheet with its wheels working, the confirm
    sheet's new title inset, and one more titled sheet for the set.

    The wheels are exercised because OneUiSheet walks the view tree to hide drag handles, which
    is the one thing in the new path that touches the tree: a frame after changing the hour and
    one after changing the minute, with the picker's own labels recorded before and after."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e153', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.0)
        return ok

    def tap_contains(fragment, pause=2.4):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            label = ((node.get('text') or '') + ' ' + (node.get('content-desc') or '')).lower()
            m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
            if fragment.lower() in label and m:
                x1, y1, x2, y2 = map(int, m.groups())
                tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                return True
        return False

    def exclude_page():
        if not restart() or not tap_bottom_tab(1):
            note('exclude', 'the app or the bar was not reached')
            return False
        time.sleep(1.8)
        hit = wait_for_row('Exclude apps', w, h, 3)
        if hit and tap(*hit, pause=2.6):
            return True
        for _ in range(4):
            drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
            time.sleep(1.2)
            if tap_label('exclude apps', 2.6):
                return True
        note('exclude', f'the Exclude apps row was not reached: {labels()[:8]}')
        return False

    # 1. The time picker sheet, then the wheels.
    try:
        if MODE == 'light':
            for attempt in range(1, 3):
                if not restart() or not tap_bottom_tab(2):
                    continue
                time.sleep(2.6)
                if not tap_label('filter', 2.8):
                    continue
                time.sleep(2.2)
                if not tap_label('add custom session', 3.0):
                    continue
                time.sleep(2.2)
                if not tap_label('add time', 2.6):
                    note('time picker', f'attempt {attempt}: Add time was not tappable')
                    continue
                time.sleep(2.2)
                if not tap_contains('start time', 3.0):
                    note('time picker', f'attempt {attempt}: the start time row was not tappable')
                    continue
                time.sleep(2.4)
                frame('screen-e153-time-picker')
                dump('screen-e153-time-picker')
                before = note('time picker before')
                # The hour wheel, then the minute wheel.
                drag(w * 0.34, h * 0.76, w * 0.34, h * 0.70, 500)
                time.sleep(1.8)
                frame('screen-e153-time-picker-hour-changed')
                note('after hour wheel')
                drag(w * 0.58, h * 0.76, w * 0.58, h * 0.70, 500)
                time.sleep(1.8)
                frame('screen-e153-time-picker-minute-changed')
                after = note('after minute wheel')
                note('wheels moved', [before, after])
                break
    except Exception as exc:
        log.append(('time picker exception', repr(exc)))
        print('e153 time picker exception', repr(exc), flush=True)

    # 2. The confirm sheet's title, from the row the picker adds.
    try:
        if exclude_page():
            time.sleep(1.8)
            if tap_label('add application', 2.6):
                time.sleep(2.4)
                picked = False
                for want in ('onedatamonitor', 'com.onedatamonitor.app'):
                    h3 = exact_label(want)
                    if h3:
                        tap(*h3, pause=2.6)
                        picked = True
                        break
                if picked:
                    time.sleep(2.2)
                    row = exact_label('onedatamonitor') or exact_label('com.onedatamonitor.app')
                    if row:
                        long_press(row[0], row[1], 1100)
                        time.sleep(1.8)
                        current = note('exclude selection')
                        if any('delete' in l for l in current):
                            h4 = exact_label('delete')
                            if h4:
                                tap(*h4, pause=2.2)
                                time.sleep(1.8)
                                frame('screen-e153-confirm-sheet')
                                dump('screen-e153-confirm-sheet')
                                note('confirm sheet')
                            else:
                                note('confirm sheet', 'no Delete action')
                        else:
                            note('confirm sheet', 'no selection mode after the long press')
                    else:
                        note('confirm sheet', 'the added row was not found')
                else:
                    note('confirm sheet', 'no app row in the picker')
            else:
                note('confirm sheet', 'no add button on the Exclude apps page')
    except Exception as exc:
        log.append(('confirm sheet exception', repr(exc)))
        print('e153 confirm sheet exception', repr(exc), flush=True)

    # 3. One more titled sheet for the set: the App usage filter sheet.
    try:
        if MODE == 'light':
            if restart() and tap_bottom_tab(2):
                time.sleep(2.6)
                if tap_label('filter', 3.0):
                    time.sleep(2.4)
                    frame('screen-e153-filter-sheet')
                    dump('screen-e153-filter-sheet')
                    note('filter sheet')
                else:
                    note('filter sheet', 'the Filter control was not found')
    except Exception as exc:
        log.append(('filter sheet exception', repr(exc)))
        print('e153 filter sheet exception', repr(exc), flush=True)

    # 4. The App theme sheet: its title, and where the library's RadioItemView rows put their text.
    try:
        if MODE == 'light':
            if restart() and tap_bottom_tab(1):
                time.sleep(2.4)
                hit = wait_for_row('App theme', w, h, 3)
                if not hit:
                    for _ in range(4):
                        drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
                        time.sleep(1.2)
                        if tap_label('app theme', 2.6):
                            hit = True
                            break
                elif tap(*hit, pause=2.8):
                    hit = True
                if hit:
                    time.sleep(2.4)
                    frame('screen-e153-app-theme-sheet')
                    dump('screen-e153-app-theme-sheet')
                    note('app theme sheet')
                else:
                    note('app theme', f'the row was not reached: {labels()[:8]}')
    except Exception as exc:
        log.append(('app theme exception', repr(exc)))
        print('e153 app theme exception', repr(exc), flush=True)

    # 5. The update check sheet, which the About page opens and which runs its own check.
    try:
        if MODE == 'light':
            if restart() and tap_bottom_tab(1):
                time.sleep(2.4)
                hit = wait_for_row('About', w, h, 3)
                if not hit:
                    for _ in range(4):
                        drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
                        time.sleep(1.2)
                        if tap_label('about', 2.6):
                            hit = True
                            break
                elif tap(*hit, pause=2.8):
                    hit = True
                if hit:
                    time.sleep(2.2)
                    if tap_label('check for updates', 2.2):
                        time.sleep(1.4)
                        frame('screen-e153-update-check-sheet')
                        dump('screen-e153-update-check-sheet')
                        note('update check sheet')
                    else:
                        note('update check', f'the row was not found: {labels()[:10]}')
                else:
                    note('update check', f'the About row was not reached: {labels()[:8]}')
    except Exception as exc:
        log.append(('update check exception', repr(exc)))
        print('e153 update check exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e153-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e153 pass done', flush=True)


def e152_pass(w, h):
    """E152: the two frames the e151_pass run did not reach, on the same tree.

    Both sections are the sequence e149c proved on this emulator and are run first, before any
    other screen leaves state behind: the confirm sheet from the row the picker just added, and
    the App picker's overflow dots with a tap on the button that opens the panel."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e152', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.0)
        return ok

    def exclude_page():
        if not restart():
            note('exclude', 'the app did not come to the front')
            return False
        if not tap_bottom_tab(1):
            note('exclude', 'the bottom bar was not found')
            return False
        time.sleep(1.8)
        hit = wait_for_row('Exclude apps', w, h, 3)
        if hit and tap(*hit, pause=2.6):
            return True
        for _ in range(4):
            drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
            time.sleep(1.2)
            if tap_label('exclude apps', 2.6):
                return True
        note('exclude', f'the Exclude apps row was not reached: {labels()[:8]}')
        return False

    # 1. The confirm sheet, from the row the picker adds.
    try:
        if exclude_page():
            time.sleep(1.8)
            if tap_label('add application', 2.6):
                time.sleep(2.4)
                picked = False
                for want in ('onedatamonitor', 'com.onedatamonitor.app'):
                    h3 = exact_label(want)
                    if h3:
                        tap(*h3, pause=2.6)
                        picked = True
                        break
                if picked:
                    time.sleep(2.2)
                    row = exact_label('onedatamonitor') or exact_label('com.onedatamonitor.app')
                    if row:
                        long_press(row[0], row[1], 1100)
                        time.sleep(1.8)
                        current = note('exclude selection')
                        if any('delete' in l for l in current):
                            h4 = exact_label('delete')
                            if h4:
                                tap(*h4, pause=2.2)
                                time.sleep(1.8)
                                frame('screen-e152-confirm-sheet')
                                dump('screen-e152-confirm-sheet')
                                note('confirm sheet')
                            else:
                                note('confirm sheet', 'no Delete action')
                        else:
                            note('confirm sheet', 'no selection mode after the long press')
                    else:
                        note('confirm sheet', 'the added row was not found')
                else:
                    note('confirm sheet', 'no app row in the picker')
            else:
                note('confirm sheet', 'no add button on the Exclude apps page')
    except Exception as exc:
        log.append(('confirm sheet exception', repr(exc)))
        print('e152 confirm sheet exception', repr(exc), flush=True)

    # 2. The App picker's overflow: the dots, then the panel they open.
    try:
        if exclude_page():
            time.sleep(1.8)
            if tap_label('add application', 2.6):
                time.sleep(2.4)
                frame('screen-e152-app-picker')
                dump('screen-e152-app-picker')
                note('app picker')
                box = None
                try:
                    root = ET.fromstring(fresh_ui_xml())
                    for node in root.iter('node'):
                        desc = ((node.get('content-desc') or '') + ' ' + (node.get('text') or '')).lower()
                        if 'more options' in desc:
                            box = node.get('bounds')
                            break
                except ET.ParseError:
                    box = None
                note('overflow bounds', box)
                if box:
                    m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', box)
                    if m:
                        x1, y1, x2, y2 = map(int, m.groups())
                        tap((x1 + x2) // 2, (y1 + y2) // 2, 2.6)
                        time.sleep(2.0)
                        frame('screen-e152-app-picker-menu')
                        dump('screen-e152-app-picker-menu')
                        note('app picker menu')
                else:
                    note('overflow menu', 'the overflow button was not found')
            else:
                note('app picker', 'no add button on the Exclude apps page')
    except Exception as exc:
        log.append(('app picker exception', repr(exc)))
        print('e152 app picker exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e152-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e152 pass done', flush=True)


def e151_pass(w, h):
    """E151: the confirm sheet's dead band and the App picker's overflow dots, plus the two
    reference measurements the parent asked for.

    (a) the Add time row and its down chevron, collapsed and expanded, which E150 could not be
    measured on before this merge; (b) the confirm sheet in both themes, so the band below the
    buttons can be measured rather than subtracted; (c) the App usage filter sheet, which shares
    the footer and has real content, to show the footer change did not break it; (d) the App
    picker's overflow dots and the menu panel they open; (e) the library's own time picker sheet,
    the only honest reference for a sheet title's inset."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e151', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def capture(name):
        shot_screen(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.0)
        return ok

    def tap_contains(fragment, pause=2.4):
        """Taps the first node whose text or description contains the fragment."""
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return False
        for node in root.iter('node'):
            label = ((node.get('text') or '') + ' ' + (node.get('content-desc') or '')).lower()
            m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
            if fragment.lower() in label and m:
                x1, y1, x2, y2 = map(int, m.groups())
                tap((x1 + x2) // 2, (y1 + y2) // 2, pause)
                return True
        return False

    def bounds_of(fragment):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return None
        for node in root.iter('node'):
            label = ((node.get('text') or '') + ' ' + (node.get('content-desc') or '')).lower()
            if fragment.lower() in label:
                return node.get('bounds')
        return None

    def open_exclude_page():
        if not restart() or not tap_bottom_tab(1):
            return False
        time.sleep(1.8)
        hit = wait_for_row('Exclude apps', w, h, 3)
        if not hit:
            for _ in range(4):
                drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
                time.sleep(1.2)
                if tap_label('exclude apps', 2.6):
                    return True
            return False
        return tap(*hit, pause=2.6)

    def open_custom_session():
        for attempt in range(1, 4):
            if not restart() or not tap_bottom_tab(2):
                continue
            time.sleep(2.6)
            if not tap_label('filter', 2.8):
                continue
            time.sleep(2.2)
            if tap_label('add custom session', 3.0):
                time.sleep(2.2)
                if 'add custom session' in ' '.join(labels()).lower():
                    return True
            note('custom session', f'attempt {attempt}: the chip did not open the page')
        return False

    # (a) and (e): the custom session card, its chevrons, the expanded state and the library's
    # own time picker sheet, all from one visit.
    try:
        if MODE == 'light':
            if open_custom_session():
                frame('screen-e151-custom-session')
                capture('screen-e151-custom-session')
                if tap_label('add time', 2.8):
                    time.sleep(2.4)
                    frame('screen-e151-custom-session-expanded')
                    capture('screen-e151-custom-session-expanded')
                    if tap_contains('start time', 3.0):
                        time.sleep(2.2)
                        frame('screen-e151-time-picker-sheet')
                        capture('screen-e151-time-picker-sheet')
                        note('time picker focus', focus_line().strip()[:140])
                    else:
                        note('time picker', 'the start time row was not tappable')
                else:
                    note('custom session', 'the Add time row was not tappable')
            else:
                note('custom session', 'the page was not reached')
    except Exception as exc:
        log.append(('custom session exception', repr(exc)))
        print('e151 custom session exception', repr(exc), flush=True)

    # (c) the App usage filter sheet: the same footer over real content.
    try:
        if MODE == 'light':
            if restart() and tap_bottom_tab(2):
                time.sleep(2.6)
                if tap_label('filter', 3.0):
                    time.sleep(2.4)
                    frame('screen-e151-filter-sheet')
                    capture('screen-e151-filter-sheet')
                else:
                    note('filter sheet', 'the Filter control was not found')
    except Exception as exc:
        log.append(('filter sheet exception', repr(exc)))
        print('e151 filter sheet exception', repr(exc), flush=True)

    # (b) the confirm sheet, in both themes, reached from the row the picker just added.
    try:
        if open_exclude_page():
            time.sleep(1.8)
            if tap_label('add application', 2.6):
                time.sleep(2.4)
                picked = False
                for want in ('onedatamonitor', 'com.onedatamonitor.app'):
                    h3 = exact_label(want)
                    if h3:
                        tap(*h3, pause=2.6)
                        picked = True
                        break
                if picked:
                    time.sleep(2.2)
                    row = exact_label('onedatamonitor') or exact_label('com.onedatamonitor.app')
                    if row:
                        long_press(row[0], row[1], 1100)
                        time.sleep(1.8)
                        current = note('exclude selection')
                        if any('delete' in l for l in current):
                            h4 = exact_label('delete')
                            if h4:
                                tap(*h4, pause=2.2)
                                time.sleep(1.8)
                                frame('screen-e151-confirm-sheet')
                                capture('screen-e151-confirm-sheet')
                            else:
                                note('confirm sheet', 'no Delete action')
                        else:
                            note('confirm sheet', 'no selection mode after the long press')
                    else:
                        note('confirm sheet', 'the added row was not found')
                else:
                    note('confirm sheet', 'no app row in the picker')
            else:
                note('confirm sheet', 'no add button on the Exclude apps page')
        else:
            note('confirm sheet', 'the Exclude apps row was not reached')
    except Exception as exc:
        log.append(('confirm sheet exception', repr(exc)))
        print('e151 confirm sheet exception', repr(exc), flush=True)

    # (d) the App picker's overflow dots, and the panel they open.
    try:
        if open_exclude_page():
            time.sleep(1.8)
            if tap_label('add application', 2.6):
                time.sleep(2.4)
                frame('screen-e151-app-picker')
                capture('screen-e151-app-picker')
                note('overflow bounds', bounds_of('more options'))
                if tap_contains('more options', 2.6):
                    time.sleep(2.0)
                    frame('screen-e151-app-picker-menu')
                    capture('screen-e151-app-picker-menu')
                else:
                    note('overflow menu', 'the overflow button was not found')
            else:
                note('app picker', 'no add button on the Exclude apps page')
        else:
            note('app picker', 'the Exclude apps row was not reached')
    except Exception as exc:
        log.append(('app picker exception', repr(exc)))
        print('e151 app picker exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e151-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e151 pass done', flush=True)


def e150_pass(w, h):
    """E150: the Add time row's new down chevron, and the state it expands into.

    The row keeps its id and padding and only gains a label and an ImageView, so its height
    should be the 53.7dp it was; the chevron should sit the same 16dp from the card's end edge
    as the Select date chevron and carry the same glyph rotated. The expanded frame is captured
    because the row is GONE once it expands, and what replaces it has to be seen."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e150', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.0)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    def open_custom_session():
        for attempt in range(1, 4):
            if not restart() or not tap_bottom_tab(2):
                continue
            time.sleep(2.6)
            if not tap_label('filter', 2.8):
                note('custom session', f'attempt {attempt}: no Filter control')
                continue
            time.sleep(2.2)
            if tap_label('add custom session', 3.0):
                time.sleep(2.2)
                if 'add custom session' in ' '.join(labels()).lower():
                    return True
            note('custom session', f'attempt {attempt}: the chip did not open the page')
        return False

    # 1. The collapsed card with both rows, then the same screen expanded.
    try:
        if open_custom_session():
            frame('screen-e150-custom-session')
            capture('screen-e150-custom-session')
            if tap_label('add time', 2.8):
                time.sleep(2.4)
                frame('screen-e150-custom-session-expanded')
                capture('screen-e150-custom-session-expanded')
                note('expanded labels')
            else:
                note('expanded', 'the Add time row was not tappable')
        else:
            note('custom session', 'the page was not reached')
    except Exception as exc:
        log.append(('custom session exception', repr(exc)))
        print('e150 custom session exception', repr(exc), flush=True)

    # 2. The Home banner, reached the way a person reaches it: revoke in Settings, then come back
    # to the task that is still running. The app's launcher entry is SetupActivity, which shows the
    # wizard when access is missing, so a fresh launch cannot bring Home back to the foreground.
    try:
        banner_text = 'usage access has stopped'

        def resume_via_recents():
            shell("input keyevent KEYCODE_APP_SWITCH")
            time.sleep(0.9)
            shell("input keyevent KEYCODE_APP_SWITCH")
            time.sleep(2.4)
            return PKG in focus_line()

        def on_home():
            for attempt in range(1, 4):
                if not tap_bottom_tab(0):
                    time.sleep(1.5)
                    continue
                time.sleep(2.2)
                current = labels()
                if any('today' in l for l in current) or any(banner_text in l for l in current):
                    return True
                note('home tab', f'attempt {attempt}: {current[:6]}')
            return False

        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and on_home():
            frame('screen-e150-home-granted')
            with open(os.path.join(OUT, f'screen-e150-home-granted-view-hierarchy-{MODE}.txt'), 'w') as f:
                f.write(shell('dumpsys activity top'))
            note('home granted')
            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            resumed = resume_via_recents()
            note('resumed through recents', resumed)
            seen = False
            for attempt in range(1, 3):
                if on_home() and any(banner_text in l for l in labels()):
                    seen = True
                    break
                go_home()
                time.sleep(1.2)
                resume_via_recents()
            note('banner visible after revoke', seen)
            suffix = 'revoked' if seen else 'revoked-absent'
            frame(f'screen-e150-home-{suffix}')
            with open(os.path.join(OUT, f'screen-e150-home-{suffix}-view-hierarchy-{MODE}.txt'), 'w') as f:
                f.write(shell('dumpsys activity top'))
            note('home revoked')
            shell(f'appops set {PKG} GET_USAGE_STATS allow')
            time.sleep(1.2)
            go_home()
            time.sleep(1.4)
            resume_via_recents()
            if on_home():
                frame('screen-e150-home-restored')
                note('banner still visible after restore',
                     any(banner_text in l for l in labels()))
        else:
            note('home', 'the Home tab was not reached')
    except Exception as exc:
        log.append(('home exception', repr(exc)))
        print('e150 home exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e150-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e150 pass done', flush=True)


def e149c_pass(w, h):
    """E149c: the two things the E149b pass could not settle, plus the two the parent asked for.

    The Home banner refreshes in HomeFragment.onResume, so the pass revokes usage access, takes
    the app out of the foreground and brings it back the way a person does, then taps Home and
    looks for the banner's own text. The delete sheet is reached by long-pressing the row the
    picker just added, at the row's real bounds rather than a fixed fraction of the screen.
    Also the App picker's arrow with a tap on it, and the battery page through the app's own
    confirm sheet, which needs battery optimisation enabled, so the run takes the package off
    the device-idle whitelist first and puts it back afterwards."""
    log = []
    banner_text = 'usage access has stopped'

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e149c', tag, current, flush=True)
        return current

    def dump(name):
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))

    def capture(name):
        shot_screen(name)
        dump(name)
        note(name)

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(2.0)
        return ok

    def home_tab():
        """Lands on Home and proves it, because a tab tap that misses leaves the last page up."""
        for attempt in range(1, 4):
            if not tap_bottom_tab(0):
                time.sleep(1.5)
                continue
            time.sleep(2.2)
            current = labels()
            if any('today' in l for l in current) or any(banner_text in l for l in current):
                return True
            note('home tab', f'attempt {attempt}: {current[:6]}')
        return False

    def back_to_foreground():
        """What a person does in Settings: leave the app, come back, which runs onResume."""
        go_home()
        time.sleep(1.6)
        ok = open_app()
        time.sleep(2.6)
        return ok

    def banner_visible():
        for attempt in range(1, 4):
            current = labels()
            if any(banner_text in l for l in current):
                return True
            if not home_tab():
                return False
            current = labels()
            if any(banner_text in l for l in current):
                return True
            back_to_foreground()
        return False

    # 1. The Home banner: access on, then revoked with a real foreground round trip, then restored.
    try:
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(0.8)
        if restart() and home_tab():
            frame('screen-e149c-home-granted')
            dump('screen-e149c-home-granted')
            note('home granted')
            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            time.sleep(1.2)
            back_to_foreground()
            seen = banner_visible()
            note('banner visible after revoke', seen)
            if seen:
                frame('screen-e149c-home-revoked')
                dump('screen-e149c-home-revoked')
                note('home revoked')
            else:
                frame('screen-e149c-home-revoked-absent')
                dump('screen-e149c-home-revoked-absent')
                note('home revoked', 'the banner text never appeared')
            shell(f'appops set {PKG} GET_USAGE_STATS allow')
            time.sleep(1.2)
            back_to_foreground()
            if home_tab():
                time.sleep(1.6)
                frame('screen-e149c-home-restored')
                note('home restored', labels())
                note('banner still visible after restore',
                     any(banner_text in l for l in labels()))
        else:
            note('home', 'the Home tab was not reached')
    except Exception as exc:
        log.append(('home exception', repr(exc)))
        print('e149c home exception', repr(exc), flush=True)

    # 2. Exclude apps: the picker and its arrow, then the delete sheet from the row it added.
    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(1.8)
            hit = wait_for_row('Exclude apps', w, h, 3)
            if not hit:
                for _ in range(4):
                    drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
                    time.sleep(1.2)
                    if tap_label('exclude apps', 2.6):
                        hit = True
                        break
            elif tap(*hit, pause=2.6):
                hit = True
            if hit:
                time.sleep(1.8)
                added = False
                for want in ('add application', 'add', '+'):
                    h2 = exact_label(want)
                    if h2:
                        tap(*h2, pause=2.4)
                        added = True
                        break
                if added:
                    time.sleep(2.2)
                    picked = False
                    for want in ('onedatamonitor', 'com.onedatamonitor.app'):
                        h3 = exact_label(want)
                        if h3:
                            tap(*h3, pause=2.6)
                            picked = True
                            break
                    if picked:
                        time.sleep(2.2)
                        note('exclude after pick')
                        # The picker's own arrow, then a tap on it.
                        try:
                            root = ET.fromstring(fresh_ui_xml())
                            arrow = None
                            for node in root.iter('node'):
                                desc = (node.get('content-desc') or '').lower()
                                if desc in ('navigate up', 'back', 'navigate back'):
                                    arrow = node.get('bounds')
                                    break
                        except ET.ParseError:
                            arrow = None
                        if arrow:
                            note('picker arrow bounds', arrow)
                        # Long press the row at its own bounds, which is what starts selection.
                        row = exact_label('onedatamonitor') or exact_label('com.onedatamonitor.app')
                        if row:
                            long_press(row[0], row[1], 1100)
                            time.sleep(1.8)
                            current = note('exclude selection')
                            if any('delete' in l for l in current):
                                h4 = exact_label('delete')
                                if h4:
                                    tap(*h4, pause=2.2)
                                    time.sleep(1.8)
                                    frame('screen-e149c-confirm-sheet')
                                    dump('screen-e149c-confirm-sheet')
                                    note('confirm sheet')
                                    note('confirm sheet focus', focus_line().strip()[:140])
                                else:
                                    note('confirm sheet', 'no Delete action')
                            else:
                                note('confirm sheet', 'no selection mode after the long press')
                        else:
                            note('confirm sheet', 'the added row was not found')
                    else:
                        note('confirm sheet', 'no app row in the picker')
                else:
                    note('exclude', 'no add button on the Exclude apps page')
            else:
                note('exclude', 'the Exclude apps row was not reached')
    except Exception as exc:
        log.append(('exclude exception', repr(exc)))
        print('e149c exclude exception', repr(exc), flush=True)

    # 3. The App picker on its own: its arrow, and where a tap on that arrow lands.
    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(1.8)
            hit = wait_for_row('Exclude apps', w, h, 3)
            if not hit:
                for _ in range(4):
                    drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
                    time.sleep(1.2)
                    if tap_label('exclude apps', 2.6):
                        hit = True
                        break
            elif tap(*hit, pause=2.6):
                hit = True
            if hit:
                time.sleep(1.8)
                if tap_label('add application', 2.6):
                    time.sleep(2.4)
                    frame('screen-e149c-app-picker')
                    dump('screen-e149c-app-picker')
                    before = note('app picker')
                    try:
                        root = ET.fromstring(fresh_ui_xml())
                        box = None
                        for node in root.iter('node'):
                            desc = (node.get('content-desc') or '').lower()
                            if desc in ('navigate up', 'back', 'navigate back'):
                                box = node.get('bounds')
                                break
                    except ET.ParseError:
                        box = None
                    note('app picker arrow bounds', box)
                    if box:
                        m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', box)
                        if m:
                            x1, y1, x2, y2 = map(int, m.groups())
                            tap((x1 + x2) // 2, (y1 + y2) // 2, 2.8)
                    time.sleep(2.0)
                    frame('screen-e149c-app-picker-after-back')
                    note('app picker after back tap', [before, focus_line().strip()[:140], labels()])
                else:
                    note('app picker', 'no add button on the Exclude apps page')
            else:
                note('app picker', 'the Exclude apps row was not reached')
    except Exception as exc:
        log.append(('picker exception', repr(exc)))
        print('e149c picker exception', repr(exc), flush=True)

    # 4. The battery optimisation page through MainActivity's own confirm sheet.
    try:
        if MODE == 'light':
            before = shell('dumpsys deviceidle whitelist')
            note('whitelist before', before.strip()[-300:])
            was_whitelisted = f'user,{PKG}' in before
            note('was whitelisted before the pass', was_whitelisted)
            shell(f'dumpsys deviceidle whitelist -{PKG}')
            time.sleep(1.0)
            note('whitelist after removal', shell('dumpsys deviceidle whitelist').strip()[-300:])
            if restart():
                time.sleep(3.0)
                frame('screen-e149c-battery-sheet')
                dump('screen-e149c-battery-sheet')
                current = note('battery sheet')
                if any('turn off battery optimisation' in l for l in current):
                    if tap_label('turn off battery optimisation', 2.8):
                        time.sleep(2.6)
                        capture('screen-e149c-battery')
                    else:
                        note('battery', 'the sheet option did not open the page')
                else:
                    note('battery', 'no battery sheet on launch')
            if was_whitelisted:
                shell(f'dumpsys deviceidle whitelist +{PKG}')
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            note('whitelist restored', shell('dumpsys deviceidle whitelist').strip()[-300:])
    except Exception as exc:
        log.append(('battery exception', repr(exc)))
        print('e149c battery exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e149c-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e149c pass done', flush=True)


def e149b_pass(w, h):
    """E149b: the two things the E149 pass could not settle — the Home banner, which only refreshes
    in onResume and therefore needs a tab round trip after the permission changes, and the delete
    sheet, whose picker lists only this app so the tap target is the app itself.

    Also retries the custom session page, whose chip tap missed in the last run."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e149b', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    def round_trip():
        """Leaves Home and comes back, which is what runs onResume and therefore the banner."""
        tap_bottom_tab(2)
        time.sleep(1.6)
        tap_bottom_tab(0)
        time.sleep(2.6)

    # 1. The Home banner: access on, then revoked with a tab round trip, then restored the same way.
    try:
        if MODE == 'light':
            shell(f'appops set {PKG} GET_USAGE_STATS allow')
            time.sleep(0.8)
            if restart() and tap_bottom_tab(0):
                time.sleep(2.4)
                frame('screen-e149b-home-granted')
                note('home granted')
                shell(f'appops set {PKG} GET_USAGE_STATS ignore')
                time.sleep(1.0)
                round_trip()
                frame('screen-e149b-home-revoked')
                with open(os.path.join(OUT, f'screen-e149b-home-revoked-view-hierarchy-{MODE}.txt'), 'w') as f:
                    f.write(shell('dumpsys activity top'))
                note('home revoked')
                shell(f'appops set {PKG} GET_USAGE_STATS allow')
                time.sleep(1.0)
                round_trip()
                frame('screen-e149b-home-restored')
                note('home restored')
            else:
                note('home', 'the Home tab was not reached')
    except Exception as exc:
        log.append(('home exception', repr(exc)))
        print('e149b home exception', repr(exc), flush=True)

    # 2. Exclude apps, the picker (only this app is listed), and the delete sheet.
    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(1.8)
            hit = wait_for_row('Exclude apps', w, h, 3)
            if not hit:
                for _ in range(4):
                    drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
                    time.sleep(1.2)
                    if tap_label('exclude apps', 2.6):
                        hit = True
                        break
            elif tap(*hit, pause=2.6):
                hit = True
            if hit:
                time.sleep(1.8)
                added = False
                for want in ('add application', 'add', '+'):
                    h2 = exact_label(want)
                    if h2:
                        tap(*h2, pause=2.2)
                        added = True
                        break
                if added:
                    time.sleep(1.8)
                    picked = False
                    for want in ('onedatamonitor', 'com.onedatamonitor.app'):
                        h3 = exact_label(want)
                        if h3:
                            tap(*h3, pause=2.2)
                            picked = True
                            break
                    if picked:
                        time.sleep(1.8)
                        note('exclude after pick')
                        long_press(w * .5, h * .32)
                        time.sleep(1.6)
                        current = note('exclude selection')
                        if any('delete' in l for l in current):
                            h4 = exact_label('delete')
                            if h4:
                                tap(*h4, pause=2.0)
                                time.sleep(1.6)
                                frame('screen-e149b-confirm-sheet')
                                with open(os.path.join(OUT, f'screen-e149b-confirm-sheet-view-hierarchy-{MODE}.txt'), 'w') as f:
                                    f.write(shell('dumpsys activity top'))
                                note('confirm sheet')
                                note('confirm sheet focus', focus_line().strip()[:140])
                            else:
                                note('confirm sheet', 'no Delete action')
                        else:
                            note('confirm sheet', 'no selection mode after the long press')
                    else:
                        note('confirm sheet', 'no app row in the picker')
                else:
                    note('exclude', 'no add button on the Exclude apps page')
            else:
                note('exclude', 'the Exclude apps row was not reached')
    except Exception as exc:
        log.append(('exclude exception', repr(exc)))
        print('e149b exclude exception', repr(exc), flush=True)

    # 3. The custom session page, retried.
    try:
        if MODE == 'light':
            for attempt in range(1, 4):
                if not restart() or not tap_bottom_tab(2):
                    break
                time.sleep(2.6)
                if not tap_label('filter', 2.8):
                    note('custom session', f'attempt {attempt}: no Filter control')
                    continue
                time.sleep(2.2)
                if tap_label('add custom session', 3.0):
                    time.sleep(2.2)
                    if 'add custom session' in ' '.join(labels()).lower():
                        capture('screen-e149b-custom-session')
                        break
                    note('custom session', f'attempt {attempt}: chip tap did not open the page')
                else:
                    note('custom session', f'attempt {attempt}: no Add custom session chip')
    except Exception as exc:
        log.append(('custom session exception', repr(exc)))
        print('e149b custom session exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e149b-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e149b pass done', flush=True)


def e149_pass(w, h):
    """E149 (bundle 7): the custom session card and its divider, the widget preview colours and a
    placed widget that must not have migrated, the Home banner with usage access off and its
    control with access on, the Exclude apps delete sheet, the battery wizard page, and one
    E148 page re-shot after ContainerActivity lost its own back-button line."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e149', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    # 1. Add custom session: one card, and the divider's inset from the card edge.
    try:
        reached = False
        if restart() and tap_bottom_tab(2):
            time.sleep(2.4)
            if tap_label('filter', 2.6):
                time.sleep(2.0)
                if tap_label('add custom session', 3.0):
                    time.sleep(2.0)
                    if 'add custom session' in ' '.join(labels()).lower():
                        capture('screen-e149-custom-session')
                        reached = True
        if not reached:
            note('custom session', 'the chip route did not open the page')
    except Exception as exc:
        log.append(('custom session exception', repr(exc)))
        print('e149 custom session exception', repr(exc), flush=True)

    # 2. The widget preview, in both themes, plus the placed widget itself.
    try:
        bound = []
        for attempt in range(1, 3):
            reset_launcher()
            widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                        key=f'e149-widget-{MODE}', set_test_plan=False)
            bound = []
            pending = None
            for line in shell('dumpsys appwidget').splitlines():
                m = re.match(r'\s*\[\d+\] id=(\d+)', line)
                if m:
                    pending = m.group(1)
                    continue
                if pending and 'provider=' in line:
                    if 'onedatamonitor' in line.lower():
                        bound.append(pending)
                    pending = None
            if bound:
                break
        frame('screen-e149-widget-placed')
        if bound:
            adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                        f'--ei appWidgetId {bound[-1]}')
            time.sleep(2.8)
            capture('screen-e149-widget-config')
        else:
            note('widget config', 'no bound widget id')
    except Exception as exc:
        log.append(('widget exception', repr(exc)))
        print('e149 widget exception', repr(exc), flush=True)

    # 3. Home with usage access revoked (the banner) and with it granted (the control).
    try:
        if MODE == 'light':
            shell(f'appops set {PKG} GET_USAGE_STATS allow')
            time.sleep(0.8)
            if restart() and tap_bottom_tab(0):
                time.sleep(3.0)
                frame('screen-e149-home-granted')
                note('home granted')
                shell(f'appops set {PKG} GET_USAGE_STATS ignore')
                time.sleep(4.0)
                frame('screen-e149-home-revoked')
                with open(os.path.join(OUT, f'screen-e149-home-revoked-view-hierarchy-{MODE}.txt'), 'w') as f:
                    f.write(shell('dumpsys activity top'))
                note('home revoked')
                shell(f'appops set {PKG} GET_USAGE_STATS allow')
                time.sleep(3.0)
                frame('screen-e149-home-restored')
                note('home restored')
            else:
                note('home', 'the Home tab was not reached')
    except Exception as exc:
        log.append(('home exception', repr(exc)))
        print('e149 home exception', repr(exc), flush=True)

    # 4. Exclude apps from its own row, then the picker and the delete sheet.
    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(1.8)
            hit = wait_for_row('Exclude apps', w, h, 3)
            if not hit:
                for _ in range(4):
                    drag(w * 0.5, h * 0.80, w * 0.5, h * 0.28, 600)
                    time.sleep(1.2)
                    if tap_label('exclude apps', 2.6):
                        hit = True
                        break
            elif tap(*hit, pause=2.6):
                hit = True
            if hit:
                time.sleep(1.8)
                capture('screen-e149-exclude')
                added = False
                for want in ('add application', 'add', '+'):
                    h2 = exact_label(want)
                    if h2:
                        tap(*h2, pause=2.2)
                        added = True
                        break
                if added:
                    time.sleep(1.8)
                    capture('screen-e149-app-picker')
                    picked = False
                    for want in ('chrome', 'gmail', 'youtube', 'photos', 'maps'):
                        h3 = exact_label(want)
                        if h3:
                            tap(*h3, pause=2.0)
                            picked = True
                            break
                    if picked:
                        time.sleep(1.8)
                        long_press(w * .5, h * .32)
                        time.sleep(1.6)
                        current = note('exclude selection')
                        if any('delete' in l for l in current):
                            h4 = exact_label('delete')
                            if h4:
                                tap(*h4, pause=2.0)
                                time.sleep(1.6)
                                frame('screen-e149-confirm-sheet')
                                with open(os.path.join(OUT, f'screen-e149-confirm-sheet-view-hierarchy-{MODE}.txt'), 'w') as f:
                                    f.write(shell('dumpsys activity top'))
                                note('confirm sheet')
                            else:
                                note('confirm sheet', 'no Delete action')
                        else:
                            note('confirm sheet', 'no selection mode')
                    else:
                        note('confirm sheet', 'no app in the picker')
                else:
                    note('exclude', 'no add button on the Exclude apps page')
            else:
                note('exclude', 'the Exclude apps row was not reached')
    except Exception as exc:
        log.append(('exclude exception', repr(exc)))
        print('e149 exclude exception', repr(exc), flush=True)

    # 5. The battery wizard page, and 6. one E148 page after the merge.
    try:
        if MODE == 'light':
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            original = read_app_prefs()
            if 'is_setup_complete' in original:
                edited = re.sub(r'(<boolean name="is_setup_complete" value=")true(")', r'\1false\2', original)
                write_app_prefs(edited)
                back = read_app_prefs()
                note('battery prefs', 'value="false"' in back)
                shell(f'am force-stop {PKG}')
                time.sleep(2.0)
                adb('shell', f'am start -W -n {LAUNCH}')
                time.sleep(3.2)
                note('battery wizard focus', focus_line().strip()[:140])
                if tap_label('get started', 3.0):
                    time.sleep(2.4)
                    capture('screen-e149-battery')
                else:
                    note('battery', 'Get started was not found')
                write_app_prefs(original)
                shell(f'am force-stop {PKG}')
                time.sleep(1.2)
            else:
                note('battery', 'run-as could not read user_prefs.xml')
            adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity '
                        f'--es datamonitor.crashReport "capture probe"')
            time.sleep(2.6)
            capture('screen-e149-crash-report')
    except Exception as exc:
        log.append(('battery/crash exception', repr(exc)))
        print('e149 battery/crash exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e149-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e149 pass done', flush=True)


def e146d_pass(w, h):
    """E146d: the phone-state permission page, which the wizard can only show while usage access is
    NOT granted, because SetupActivity.onStart hands over to MainActivity as soon as it is.

    So the two conditions are usage access denied and SETUP_VALUE 181, and the run records the
    appops state and the focus line around each attempt rather than trusting either."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e146d', tag, current, flush=True)
        return current

    def usage_state():
        out = shell(f'appops get {PKG} GET_USAGE_STATS').strip()
        return out[:120]

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    def try_phone(tag, extra_flags=''):
        shell(f'am force-stop {PKG}')
        time.sleep(1.6)
        note(f'{tag} usage before', usage_state())
        adb('shell', f'am start -W {extra_flags} -n {LAUNCH} --ei SETUP_VALUE 181')
        time.sleep(3.2)
        note(f'{tag} focus', focus_line().strip()[:140])
        frame(f'screen-e146d-{tag}')
        with open(os.path.join(OUT, f'screen-e146d-{tag}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(f'{tag} labels')

    try:
        # A: usage access denied, the extra delivered into a fresh task.
        shell(f'appops set {PKG} GET_USAGE_STATS ignore')
        time.sleep(1.0)
        try_phone('phone-newtask', '-f 0x10000000')
        # B: the same with no flags, as the control.
        try_phone('phone-plain')
        # C: usage access granted, which should hand over to MainActivity and proves the gate.
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        time.sleep(1.0)
        try_phone('phone-granted')
        # Leave the device as we found it.
        shell(f'appops set {PKG} GET_USAGE_STATS allow')
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
    except Exception as exc:
        log.append(('phone exception', repr(exc)))
        print('e146d phone exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e146d-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e146d pass done', flush=True)


def e146c_pass(w, h):
    """E146c: the Setup tab's own rows, which is the only way in. ContainerActivity is not
    startable from adb (the shell is refused), so Exclude apps, the app picker, the delete sheet
    and the battery page are opened by tapping the rows the app itself shows.

    Every attempt records the labels it actually saw, so a row that has moved or been renamed is
    reported rather than guessed at."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e146c', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    def setup_tab():
        if not restart():
            return False
        if not tap_bottom_tab(1):
            return False
        time.sleep(1.8)
        return True

    # 1. What the Setup tab actually offers, top and after scrolling to the bottom.
    try:
        if setup_tab():
            note('setup top')
            for _ in range(3):
                drag(w * 0.5, h * 0.78, w * 0.5, h * 0.30, 400)
                time.sleep(1.0)
            note('setup bottom')
            frame('screen-e146c-setup-bottom')
    except Exception as exc:
        log.append(('setup exception', repr(exc)))
        print('e146c setup exception', repr(exc), flush=True)

    # 2. Exclude apps, the picker and the delete sheet.
    try:
        if setup_tab():
            hit = wait_for_row('Exclude apps', w, h, 12)
            if not hit:
                for _ in range(3):
                    drag(w * 0.5, h * 0.78, w * 0.5, h * 0.30, 400)
                    time.sleep(1.0)
                    hit = wait_for_row('Exclude apps', w, h, 4)
                    if hit:
                        break
            if hit and tap(*hit, pause=2.6):
                time.sleep(1.6)
                capture('screen-e146c-exclude')
                added = False
                for want in ('add application', 'add', '+'):
                    h2 = exact_label(want)
                    if h2:
                        tap(*h2, pause=2.2)
                        added = True
                        break
                if not added:
                    r2 = package_row('add_app') or package_row('menu_add')
                    if r2:
                        tap_rect(r2[0], 2.2)
                        added = True
                if added:
                    time.sleep(1.8)
                    capture('screen-e146c-app-picker')
                    picked = False
                    for want in ('chrome', 'gmail', 'youtube', 'photos', 'maps'):
                        h3 = exact_label(want)
                        if h3:
                            tap(*h3, pause=2.0)
                            picked = True
                            break
                    if picked:
                        time.sleep(1.8)
                        long_press(w * .5, h * .32)
                        time.sleep(1.6)
                        current = note('exclude selection')
                        if any('delete' in l for l in current):
                            frame('screen-e146c-exclude-selection')
                            h4 = exact_label('delete')
                            if h4:
                                tap(*h4, pause=2.0)
                                time.sleep(1.6)
                                frame('screen-e146c-confirm-sheet')
                                with open(os.path.join(OUT, f'screen-e146c-confirm-sheet-view-hierarchy-{MODE}.txt'), 'w') as f:
                                    f.write(shell('dumpsys activity top'))
                                note('confirm sheet')
                                note('confirm sheet focus', focus_line().strip()[:140])
                            else:
                                note('confirm sheet', 'no Delete action')
                        else:
                            note('confirm sheet', 'no selection mode after the long press')
                    else:
                        note('confirm sheet', 'no app in the picker')
                else:
                    note('exclude', 'no add button on the Exclude apps page')
            else:
                note('exclude', 'no Exclude apps row on the Setup tab')
    except Exception as exc:
        log.append(('exclude exception', repr(exc)))
        print('e146c exclude exception', repr(exc), flush=True)

    # 3. The battery optimisation page from its own row.
    try:
        if MODE == 'light':
            if setup_tab():
                hit = wait_for_row('Battery optimisation', w, h, 10)
                if not hit:
                    for _ in range(3):
                        drag(w * 0.5, h * 0.78, w * 0.5, h * 0.30, 400)
                        time.sleep(1.0)
                        hit = wait_for_row('Battery optimisation', w, h, 4)
                        if hit:
                            break
                if hit and tap(*hit, pause=2.6):
                    time.sleep(2.0)
                    capture('screen-e146c-battery')
                else:
                    note('battery', 'no Battery optimisation row on the Setup tab')
    except Exception as exc:
        log.append(('battery exception', repr(exc)))
        print('e146c battery exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e146c-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e146c pass done', flush=True)


def e148_pass(w, h):
    """E148: the four toolbars whose back affordance the library was drawing itself, in both
    themes, plus a real tap on one of them so a tinted arrow that does not navigate cannot pass.

    Colour alone is not enough: the library may re-apply its own drawable after ours, which would
    keep the colour and lose the shape, so every frame is sampled for colour and for shape."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e148', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    def back(name):
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return None
        for node in root.iter('node'):
            desc = (node.get('content-desc') or '').lower()
            if desc in ('navigate up', 'back', 'navigate back'):
                return node.get('bounds')
        return None

    # 1. App updates, through Settings.
    try:
        if restart():
            open_overflow()
            time.sleep(1.0)
            if tap_label('settings', 2.6):
                time.sleep(1.2)
                if tap_label('app updates', 2.8):
                    time.sleep(2.0)
                    capture('screen-e148-updates')
                    note('updates back', back('updates'))
                else:
                    note('updates', 'no App updates row in Settings')
            else:
                note('settings', 'no Settings row in the overflow menu')
    except Exception as exc:
        log.append(('updates exception', repr(exc)))
        print('e148 updates exception', repr(exc), flush=True)

    # 2. Widget style & colors, which needs a placed widget.
    try:
        if MODE == 'light':
            bound = []
            for attempt in range(1, 3):
                reset_launcher()
                widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                            key='e148-widget', set_test_plan=False)
                bound = []
                pending = None
                for line in shell('dumpsys appwidget').splitlines():
                    m = re.match(r'\s*\[\d+\] id=(\d+)', line)
                    if m:
                        pending = m.group(1)
                        continue
                    if pending and 'provider=' in line:
                        if 'onedatamonitor' in line.lower():
                            bound.append(pending)
                        pending = None
                if bound:
                    break
            if bound:
                adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                            f'--ei appWidgetId {bound[-1]}')
                time.sleep(2.8)
                capture('screen-e148-widget-config')
                note('widget config back', back('widget config'))
            else:
                note('widget config', 'no bound widget id after two placements')
    except Exception as exc:
        log.append(('widget exception', repr(exc)))
        print('e148 widget exception', repr(exc), flush=True)

    # 3. Crash report, started the way the reporter starts it.
    try:
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity '
                    f'--es datamonitor.crashReport "capture probe"')
        time.sleep(2.6)
        capture('screen-e148-crash-report')
        note('crash report back', back('crash report'))
    except Exception as exc:
        log.append(('crash exception', repr(exc)))
        print('e148 crash exception', repr(exc), flush=True)

    # 4. App picker, through Exclude apps, and then a real tap on its arrow: the screen it lands on
    #    is recorded, so a tinted arrow that does nothing cannot pass as fixed.
    try:
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.ContainerActivity '
                    f'--ei GENERAL_FRAGMENT_ID 260')
        time.sleep(2.8)
        added = False
        for want in ('add application', 'add', '+'):
            hit = exact_label(want)
            if hit:
                tap(*hit, pause=2.2)
                added = True
                break
        if not added:
            r2 = package_row('add_app') or package_row('menu_add')
            if r2:
                tap_rect(r2[0], 2.2)
                added = True
        if added:
            time.sleep(1.8)
            capture('screen-e148-app-picker')
            note('app picker back', back('app picker'))
            if MODE == 'light':
                before = focus_line().strip()[:120]
                box = back('app picker')
                if box:
                    m = re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', box)
                    if m:
                        x1, y1, x2, y2 = map(int, m.groups())
                        tap((x1 + x2) // 2, (y1 + y2) // 2, 2.4)
                time.sleep(1.8)
                frame('screen-e148-app-picker-after-back')
                note('app picker back tap', [before, focus_line().strip()[:120], labels()])
        else:
            note('app picker', 'no add button on the Exclude apps page')
    except Exception as exc:
        log.append(('picker exception', repr(exc)))
        print('e148 picker exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e148-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e148 pass done', flush=True)


def e146b_pass(w, h):
    """E146b: the pages the E146 pass did not land — the Exclude apps page, its app picker, the
    delete confirmation sheet (light and dark) and the battery wizard page.

    Both pages are opened through the activity's own fragment ids, which is exactly how the app
    opens them, so a missing row or a wizard that skips a step cannot hide them."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e146b', tag, current, flush=True)
        return current

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    def open_fragment(fid, wait=2.8):
        shell(f'am force-stop {PKG}')
        time.sleep(1.4)
        adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.ContainerActivity '
                    f'--ei GENERAL_FRAGMENT_ID {fid}')
        time.sleep(wait)
        return focus_line().strip()[:140]

    # 1. The battery wizard page through its own fragment id, with the wizard as a fallback.
    try:
        if MODE == 'light':
            note('battery focus', open_fragment(230))
            if 'containeractivity' in focus_line().lower():
                capture('screen-e146b-battery')
            else:
                note('battery', 'ContainerActivity did not come up; trying the wizard')
                original = read_app_prefs()
                if 'is_setup_complete' not in original:
                    note('battery', 'run-as could not read user_prefs.xml')
                else:
                    edited = re.sub(r'(<boolean name="is_setup_complete" value=")true(")', r'\1false\2', original)
                    write_app_prefs(edited)
                    back = read_app_prefs()
                    note('battery prefs written', 'is_setup_complete="false"' in back.replace(' ', ''))
                    shell(f'am force-stop {PKG}')
                    time.sleep(2.0)
                    adb('shell', f'am start -W -n {LAUNCH}')
                    time.sleep(3.2)
                    note('battery wizard focus', focus_line().strip()[:140])
                    if tap_label('get started', 3.0):
                        time.sleep(2.4)
                        capture('screen-e146b-battery')
                    else:
                        note('battery', 'Get started was not found')
                    write_app_prefs(original)
                    shell(f'am force-stop {PKG}')
                    time.sleep(1.2)
    except Exception as exc:
        log.append(('battery exception', repr(exc)))
        print('e146b battery exception', repr(exc), flush=True)

    # 2. Exclude apps, the app picker and the confirmation sheet.
    try:
        note('exclude focus', open_fragment(260))
        time.sleep(1.2)
        capture('screen-e146b-exclude')
        added = False
        for want in ('add application', 'add', '+'):
            hit = exact_label(want)
            if hit:
                tap(*hit, pause=2.2)
                added = True
                break
        if not added:
            r2 = package_row('add_app') or package_row('menu_add')
            if r2:
                tap_rect(r2[0], 2.2)
                added = True
        if added:
            time.sleep(1.8)
            capture('screen-e146b-app-picker')
            picked = False
            for want in ('chrome', 'gmail', 'youtube', 'photos', 'maps'):
                hit = exact_label(want)
                if hit:
                    tap(*hit, pause=2.0)
                    picked = True
                    break
            if picked:
                time.sleep(1.8)
                long_press(w * .5, h * .32)
                time.sleep(1.6)
                current = note('exclude selection')
                if any('delete' in l for l in current):
                    frame('screen-e146b-exclude-selection')
                    hit = exact_label('delete')
                    if hit:
                        tap(*hit, pause=2.0)
                        time.sleep(1.6)
                        frame('screen-e146b-confirm-sheet')
                        with open(os.path.join(OUT, f'screen-e146b-confirm-sheet-view-hierarchy-{MODE}.txt'), 'w') as f:
                            f.write(shell('dumpsys activity top'))
                        note('confirm sheet')
                        note('confirm sheet focus', focus_line().strip()[:140])
                    else:
                        note('confirm sheet', 'no Delete action in selection mode')
                else:
                    note('confirm sheet', 'no selection mode after the long press')
            else:
                note('confirm sheet', 'no app in the picker')
        else:
            note('exclude', 'no add button on the Exclude apps page')
    except Exception as exc:
        log.append(('exclude exception', repr(exc)))
        print('e146b exclude exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e146b-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e146b pass done', flush=True)


def e146_pass(w, h):
    """E146/E147: every toolbar's back arrow in one table, the battery wizard rows, and the
    confirm sheet's geometry above the gesture inset.

    Each page is recorded with its frame and its view tree, so the arrow is measured from its own
    pixels inside its own back control and the sheet is measured from its real bounds."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e146', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    def back(name):
        """The toolbar back control's box on the page in front, so the glyph can be sampled."""
        try:
            root = ET.fromstring(fresh_ui_xml())
        except ET.ParseError:
            return None
        for node in root.iter('node'):
            desc = (node.get('content-desc') or '').lower()
            if desc in ('navigate up', 'back', 'navigate back'):
                return node.get('bounds')
        return None

    # 1. Settings, About and Updates, all behind the overflow menu.
    try:
        if restart():
            open_overflow()
            time.sleep(1.0)
            if tap_label('settings', 2.6):
                time.sleep(1.2)
                capture('screen-e146-settings')
                note('settings back', back('settings'))
                if tap_label('about', 2.6) or tap_label('about the app', 2.4):
                    time.sleep(1.2)
                    capture('screen-e146-about')
                    note('about back', back('about'))
                    shell('input keyevent KEYCODE_BACK')
                    time.sleep(1.6)
                if tap_label('app updates', 2.8) or tap_label('updates', 2.4):
                    time.sleep(2.0)
                    capture('screen-e146-updates')
                    note('updates back', back('updates'))
                else:
                    note('updates', 'no App updates row in Settings')
            else:
                note('settings', 'no Settings row in the overflow menu')
    except Exception as exc:
        log.append(('settings exception', repr(exc)))
        print('e146 settings exception', repr(exc), flush=True)

    # 2. Add data plan.
    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(1.4)
            row = wait_for_row('Edit data plan', w, h, 6) or wait_for_row('Add data plan', w, h, 4)
            if row:
                tap(*row, pause=2.2)
                capture('screen-e146-plan')
                note('plan back', back('plan'))
            else:
                note('plan', 'no data plan row on the Setup tab')
    except Exception as exc:
        log.append(('plan exception', repr(exc)))
        print('e146 plan exception', repr(exc), flush=True)

    # 3. Add custom session through the filter sheet chip, with the activity's own fragment id as
    #    the fallback.
    try:
        reached = False
        if restart() and tap_bottom_tab(2):
            time.sleep(2.4)
            if tap_label('filter', 2.6):
                time.sleep(2.0)
                if tap_label('add custom session', 3.0):
                    time.sleep(2.0)
                    if 'add custom session' in ' '.join(labels()).lower():
                        capture('screen-e146-custom-session')
                        note('custom session back', back('custom session'))
                        reached = True
        if not reached:
            adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.ContainerActivity '
                        f'--ei GENERAL_FRAGMENT_ID 310')
            time.sleep(2.6)
            capture('screen-e146-custom-session')
            note('custom session back', back('custom session'))
    except Exception as exc:
        log.append(('custom session exception', repr(exc)))
        print('e146 custom session exception', repr(exc), flush=True)

    # 4. Widget style & colors.
    try:
        if MODE == 'light':
            bound = []
            for attempt in range(1, 3):
                reset_launcher()
                widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                            key='e146-widget', set_test_plan=False)
                bound = []
                pending = None
                for line in shell('dumpsys appwidget').splitlines():
                    m = re.match(r'\s*\[\d+\] id=(\d+)', line)
                    if m:
                        pending = m.group(1)
                        continue
                    if pending and 'provider=' in line:
                        if 'onedatamonitor' in line.lower():
                            bound.append(pending)
                        pending = None
                if bound:
                    break
            if bound:
                adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                            f'--ei appWidgetId {bound[-1]}')
                time.sleep(2.8)
                capture('screen-e146-widget-config')
                note('widget config back', back('widget config'))
            else:
                note('widget config', 'no bound widget id after two placements')
    except Exception as exc:
        log.append(('widget exception', repr(exc)))
        print('e146 widget exception', repr(exc), flush=True)

    # 5. The Exclude apps page, its app picker, and the delete confirmation sheet.
    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(1.4)
            row = wait_for_row('Exclude apps', w, h, 12)
            if row and tap(*row, pause=2.6):
                time.sleep(1.6)
                capture('screen-e146-exclude')
                added = False
                for want in ('add application', 'add', '+'):
                    hit = exact_label(want)
                    if hit:
                        tap(*hit, pause=2.2)
                        added = True
                        break
                if not added:
                    r2 = package_row('add_app') or package_row('menu_add')
                    if r2:
                        tap_rect(r2[0], 2.2)
                        added = True
                if added:
                    time.sleep(1.8)
                    capture('screen-e146-app-picker')
                    note('app picker back', back('app picker'))
                    for want in ('chrome', 'gmail', 'youtube', 'photos', 'maps'):
                        hit = exact_label(want)
                        if hit:
                            tap(*hit, pause=2.0)
                            break
                    time.sleep(1.8)
                    long_press(w * .5, h * .32)
                    time.sleep(1.6)
                    if any('delete' in l for l in labels()):
                        frame('screen-e146-exclude-selection')
                        hit = exact_label('delete')
                        if hit:
                            tap(*hit, pause=2.0)
                            time.sleep(1.4)
                            frame('screen-e146-confirm-sheet')
                            with open(os.path.join(OUT, f'screen-e146-confirm-sheet-view-hierarchy-{MODE}.txt'), 'w') as f:
                                f.write(shell('dumpsys activity top'))
                            note('confirm sheet')
                            note('confirm sheet focus', focus_line().strip()[:140])
                        else:
                            note('confirm sheet', 'no Delete action')
                    else:
                        note('confirm sheet', 'no selection mode with Delete')
                else:
                    note('app picker', 'no add button on the Exclude apps page')
            else:
                note('exclude', 'the Exclude apps row was not reached')
    except Exception as exc:
        log.append(('exclude exception', repr(exc)))
        print('e146 exclude exception', repr(exc), flush=True)

    # 6. The battery wizard page and its two rows.
    try:
        if MODE == 'light':
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            original = read_app_prefs()
            if 'is_setup_complete' not in original:
                note('battery', 'run-as could not read user_prefs.xml')
            else:
                write_app_prefs(re.sub(r'(<boolean name="is_setup_complete" value=")true(")', r'\1false\2', original))
                shell(f'am force-stop {PKG}')
                time.sleep(2.0)
                adb('shell', f'am start -W -n {LAUNCH}')
                time.sleep(3.2)
                if tap_label('get started', 2.8):
                    time.sleep(2.2)
                    capture('screen-e146-battery')
                    note('battery back', back('battery'))
                else:
                    note('battery', 'Get started was not found')
                write_app_prefs(original)
                shell(f'am force-stop {PKG}')
                time.sleep(1.2)
    except Exception as exc:
        log.append(('battery exception', repr(exc)))
        print('e146 battery exception', repr(exc), flush=True)

    # 7. The crash report page, which is only ever opened by a crash, so it is started with the
    #    same extra the reporter uses.
    try:
        if MODE == 'light':
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity '
                        f'--es datamonitor.crashReport "capture probe"')
            time.sleep(2.6)
            capture('screen-e146-crash-report')
            note('crash report back', back('crash report'))
    except Exception as exc:
        log.append(('crash exception', repr(exc)))
        print('e146 crash exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e146-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e146 pass done', flush=True)


def e144c_pass(w, h):
    """E144c: the phone-state permission page. The wizard only shows that step while
    READ_PHONE_STATE is not granted, and on this emulator it is granted at install, which is why
    every earlier walk finished at Home instead. The permission is revoked here first, then the
    step is opened both through the app's own extra and by walking the wizard."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e144c', tag, current, flush=True)
        return current

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    try:
        if MODE == 'light':
            note('phone permission before', shell(f'dumpsys package {PKG} | grep -A2 READ_PHONE_STATE').strip()[:400])
            note('revoke', shell(f'pm revoke {PKG} android.permission.READ_PHONE_STATE').strip()[:200])
            note('phone permission after', shell(f'dumpsys package {PKG} | grep -A2 READ_PHONE_STATE').strip()[:400])
            shell(f'appops set {PKG} GET_USAGE_STATS allow')
            original = read_app_prefs()
            if 'is_setup_complete' not in original:
                note('wizard', 'run-as could not read user_prefs.xml')
            else:
                write_app_prefs(re.sub(r'(<boolean name="is_setup_complete" value=")true(")', r'\1false\2', original))
                # Route A: the app's own extra, with usage access already granted.
                shell(f'am force-stop {PKG}')
                time.sleep(1.6)
                adb('shell', f'am start -W -n {LAUNCH} --ei SETUP_VALUE 181')
                time.sleep(3.0)
                note('phone route A focus', focus_line().strip()[:140])
                frame('screen-e144c-phone-extra')
                with open(os.path.join(OUT, f'screen-e144c-phone-extra-view-hierarchy-{MODE}.txt'), 'w') as f:
                    f.write(shell('dumpsys activity top'))
                note('phone route A')
                # Route B: walk the wizard from the welcome page.
                shell(f'am force-stop {PKG}')
                time.sleep(1.6)
                adb('shell', f'am start -W -n {LAUNCH}')
                time.sleep(3.0)
                for step in range(1, 9):
                    current = note(f'wizard step {step}', [focus_line().strip()[:110]] + labels())
                    text = ' '.join(current).lower()
                    frame(f'screen-e144c-wizard-step{step}')
                    if 'usageaccesssettings' in text or 'com.android.settings' in text:
                        shell('input keyevent KEYCODE_BACK')
                        time.sleep(2.4)
                        shell(f'appops set {PKG} GET_USAGE_STATS allow')
                        time.sleep(0.6)
                        if tap_label('next', 2.6):
                            time.sleep(2.2)
                        continue
                    if 'get started' in text:
                        tap_label('get started', 2.6)
                        time.sleep(1.8)
                        continue
                    if 'grant permission' in text:
                        shell(f'appops set {PKG} GET_USAGE_STATS allow')
                        time.sleep(0.6)
                        tap_label('grant permission', 2.8)
                        time.sleep(2.6)
                        continue
                    if 'next' in text:
                        tap_label('next', 2.6)
                        time.sleep(2.0)
                        continue
                    break
                write_app_prefs(original)
                shell(f'pm grant {PKG} android.permission.READ_PHONE_STATE')
                shell(f'appops set {PKG} GET_USAGE_STATS allow')
                shell(f'am force-stop {PKG}')
                time.sleep(1.2)
    except Exception as exc:
        log.append(('phone exception', repr(exc)))
        print('e144c phone exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e144c-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e144c pass done', flush=True)


def e144b_pass(w, h):
    """E144b: the three pieces the E144 pass did not land — the custom session page in light, the
    widget config preview, and the first-run walk past the system Usage access screen to the
    phone-state page. Each has a retry and a fallback route, and every attempt records what was
    actually in front."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e144b', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    # 1. The custom session page in light: the chip tap is timing sensitive, so it is retried and
    #    then reached the way the chip itself launches it.
    try:
        if MODE == 'light':
            reached = False
            for attempt in range(1, 4):
                if not restart() or not tap_bottom_tab(2):
                    note('custom session', 'the App usage tab was not reached')
                    break
                time.sleep(2.4)
                if not tap_label('filter', 2.6):
                    note('custom session', f'attempt {attempt}: no Filter control')
                    continue
                time.sleep(2.0)
                if tap_label('add custom session', 3.0):
                    time.sleep(2.0)
                    if 'add custom session' in ' '.join(labels()).lower():
                        frame('screen-e144b-custom-session')
                        with open(os.path.join(OUT, f'screen-e144b-custom-session-view-hierarchy-{MODE}.txt'), 'w') as f:
                            f.write(shell('dumpsys activity top'))
                        note('custom session focus', focus_line().strip()[:140])
                        note('custom session')
                        reached = True
                        break
                    note('custom session', f'attempt {attempt}: chip tap did not open the page')
                else:
                    note('custom session', f'attempt {attempt}: no Add custom session chip')
            if not reached:
                adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.ContainerActivity '
                            f'--ei GENERAL_FRAGMENT_ID 310')
                time.sleep(2.6)
                frame('screen-e144b-custom-session')
                with open(os.path.join(OUT, f'screen-e144b-custom-session-view-hierarchy-{MODE}.txt'), 'w') as f:
                    f.write(shell('dumpsys activity top'))
                note('custom session fallback focus', focus_line().strip()[:140])
                note('custom session fallback')
    except Exception as exc:
        log.append(('custom session exception', repr(exc)))
        print('e144b custom session exception', repr(exc), flush=True)

    # 2. The widget config preview: a widget has to be placed first, and the placement is retried.
    try:
        if MODE == 'light':
            bound = []
            for attempt in range(1, 3):
                reset_launcher()
                widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                            key='e144b-widget', set_test_plan=False)
                bound = []
                pending = None
                for line in shell('dumpsys appwidget').splitlines():
                    m = re.match(r'\s*\[\d+\] id=(\d+)', line)
                    if m:
                        pending = m.group(1)
                        continue
                    if pending and 'provider=' in line:
                        if 'onedatamonitor' in line.lower():
                            bound.append(pending)
                        pending = None
                print('e144b widget attempt', attempt, 'bound ids', bound, flush=True)
                if bound:
                    break
            if bound:
                adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                            f'--ei appWidgetId {bound[-1]}')
                time.sleep(2.8)
                capture('screen-e144b-widget-config')
            else:
                note('widget config', 'no bound widget id after two placements')
    except Exception as exc:
        log.append(('widget exception', repr(exc)))
        print('e144b widget exception', repr(exc), flush=True)

    # 3. The first-run walk, carried past the system Usage access screen: the Grant tap opens
    #    com.android.settings, so BACK returns to the wizard and Next goes on to the phone step.
    try:
        if MODE == 'light':
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            original = read_app_prefs()
            if 'is_setup_complete' not in original:
                note('wizard', 'run-as could not read user_prefs.xml')
            else:
                write_app_prefs(re.sub(r'(<boolean name="is_setup_complete" value=")true(")', r'\1false\2', original))
                shell(f'appops set {PKG} GET_USAGE_STATS ignore')
                shell(f'am force-stop {PKG}')
                time.sleep(2.0)
                adb('shell', f'am start -W -n {LAUNCH}')
                time.sleep(3.2)
                for step in range(1, 11):
                    current = note(f'wizard step {step}', [focus_line().strip()[:110]] + labels())
                    text = ' '.join(current).lower()
                    frame(f'screen-e144b-wizard-step{step}')
                    if 'usageaccesssettings' in text or 'com.android.settings' in text:
                        shell('input keyevent KEYCODE_BACK')
                        time.sleep(2.4)
                        shell(f'appops set {PKG} GET_USAGE_STATS allow')
                        time.sleep(0.6)
                        if not tap_label('next', 2.6):
                            note(f'wizard step {step}', 'no Next after returning from the system screen')
                        time.sleep(2.2)
                        continue
                    if 'get started' in text:
                        tap_label('get started', 2.6)
                        time.sleep(1.8)
                        continue
                    if 'grant permission' in text:
                        shell(f'appops set {PKG} GET_USAGE_STATS allow')
                        time.sleep(0.6)
                        tap_label('grant permission', 2.8)
                        time.sleep(2.6)
                        continue
                    if 'next' in text:
                        tap_label('next', 2.6)
                        time.sleep(2.0)
                        continue
                    break
                write_app_prefs(original)
                shell(f'appops set {PKG} GET_USAGE_STATS allow')
                shell(f'am force-stop {PKG}')
                time.sleep(1.2)
    except Exception as exc:
        log.append(('wizard exception', repr(exc)))
        print('e144b wizard exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e144b-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e144b pass done', flush=True)


def e144_pass(w, h):
    """E144/E145 (capture only): the widget preview card after it was allowed to size to its
    content, the diagnostics card's padding after the margin came off, and the custom session
    chevrons next to a Settings row chevron in the same build, light and dark.

    The numbers are measured from the frames and the view trees afterwards; the preview card is
    also recorded with its own bounds so a card shorter than its 172dp minimum can be checked."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e144', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    # 1. Settings and About: the reference chevron on a real preference row.
    try:
        if restart():
            open_overflow()
            time.sleep(1.0)
            if tap_label('settings', 2.6):
                time.sleep(1.2)
                capture('screen-e144-settings')
                if tap_label('about', 2.6) or tap_label('about the app', 2.4):
                    time.sleep(1.2)
                    capture('screen-e144-about')
            else:
                note('settings', 'no Settings row in the overflow menu')
        else:
            note('settings', 'the app was not reached')
    except Exception as exc:
        log.append(('settings exception', repr(exc)))
        print('e144 settings exception', repr(exc), flush=True)

    # 2. The custom session page through the app's own route, so its chevrons can be compared
    #    with the Settings row in the same build.
    try:
        if restart() and tap_bottom_tab(2):
            time.sleep(2.0)
            if tap_label('filter', 2.2):
                time.sleep(1.8)
                if tap_label('add custom session', 2.6):
                    time.sleep(1.8)
                    frame('screen-e144-custom-session')
                    with open(os.path.join(OUT, f'screen-e144-custom-session-view-hierarchy-{MODE}.txt'), 'w') as f:
                        f.write(shell('dumpsys activity top'))
                    note('custom session focus', focus_line().strip()[:140])
                    note('custom session')
                else:
                    note('custom session', 'no Add custom session chip in the filter sheet')
            else:
                note('custom session', 'no Filter control on the App usage screen')
        else:
            note('custom session', 'the App usage tab was not reached')
    except Exception as exc:
        log.append(('custom session exception', repr(exc)))
        print('e144 custom session exception', repr(exc), flush=True)

    # 3. The widget config preview card, with its bounds in the tree so its height is measurable.
    try:
        if MODE == 'light':
            reset_launcher()
            widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                        key='e144-widget', set_test_plan=False)
            bound = []
            pending = None
            for line in shell('dumpsys appwidget').splitlines():
                m = re.match(r'\s*\[\d+\] id=(\d+)', line)
                if m:
                    pending = m.group(1)
                    continue
                if pending and 'provider=' in line:
                    if 'onedatamonitor' in line.lower():
                        bound.append(pending)
                    pending = None
            if bound:
                adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                            f'--ei appWidgetId {bound[-1]}')
                time.sleep(2.6)
                capture('screen-e144-widget-config')
            else:
                note('widget config', 'no bound widget id')
    except Exception as exc:
        log.append(('widget exception', repr(exc)))
        print('e144 widget exception', repr(exc), flush=True)

    # 4. The diagnostics card, whose top margin came off test_view.
    try:
        if restart() and tap_bottom_tab(3):
            time.sleep(2.0)
            capture('screen-e144-diagnostics')
        else:
            note('diagnostics', 'the Diagnostics tab was not reached')
    except Exception as exc:
        log.append(('diagnostics exception', repr(exc)))
        print('e144 diagnostics exception', repr(exc), flush=True)

    # 5. The first-run walk by taps, recorded step by step: welcome -> battery -> usage -> phone.
    #    Usage access is granted before any Grant tap so the activity does not fall back to the
    #    usage page, which is what kept the phone-state screen out of every earlier pass.
    try:
        if MODE == 'light':
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            original = read_app_prefs()
            if 'is_setup_complete' not in original:
                note('wizard', 'run-as could not read user_prefs.xml')
            else:
                write_app_prefs(re.sub(r'(<boolean name="is_setup_complete" value=")true(")', r'\1false\2', original))
                shell(f'appops set {PKG} GET_USAGE_STATS ignore')
                shell(f'am force-stop {PKG}')
                time.sleep(2.0)
                adb('shell', f'am start -W -n {LAUNCH}')
                time.sleep(3.2)
                for step in range(1, 7):
                    frame(f'screen-e144-wizard-step{step}')
                    with open(os.path.join(OUT, f'screen-e144-wizard-step{step}-view-hierarchy-{MODE}.txt'), 'w') as f:
                        f.write(shell('dumpsys activity top'))
                    current = note(f'wizard step {step}', [focus_line().strip()[:100]] + labels())
                    text = ' '.join(current).lower()
                    if 'setupactivity' not in text and 'onedatamonitor' not in text:
                        note(f'wizard step {step}', 'left the app')
                        break
                    if 'get started' in text:
                        tap_label('get started', 2.6)
                        continue
                    if 'grant permission' in text or 'allow' in text:
                        shell(f'appops set {PKG} GET_USAGE_STATS allow')
                        time.sleep(0.8)
                        if tap_label('grant permission', 2.6):
                            time.sleep(2.4)
                            continue
                    if 'next' in text:
                        tap_label('next', 2.6)
                        time.sleep(2.0)
                        continue
                    break
                write_app_prefs(original)
                shell(f'appops set {PKG} GET_USAGE_STATS allow')
                shell(f'am force-stop {PKG}')
                time.sleep(1.2)
    except Exception as exc:
        log.append(('wizard exception', repr(exc)))
        print('e144 wizard exception', repr(exc), flush=True)

    # 6. The Add data plan page, so all four back glyphs come from one build.
    try:
        if restart() and tap_bottom_tab(1):
            time.sleep(1.4)
            row = wait_for_row('Edit data plan', w, h, 6) or wait_for_row('Add data plan', w, h, 4)
            if row:
                tap(*row, pause=2.2)
                capture('screen-e144-plan')
            else:
                note('plan', 'no data plan row on the Setup tab')
        else:
            note('plan', 'the Setup tab was not reached')
    except Exception as exc:
        log.append(('plan exception', repr(exc)))
        print('e144 plan exception', repr(exc), flush=True)

    # 7. Home at the top and Home after a fling to the bottom: the same three numbers the parent
    #    compared across builds only mean something if both captures are in the same scroll state.
    try:
        if MODE == 'light' and restart() and tap_bottom_tab(0):
            time.sleep(3.0)
            capture('screen-e144-home-top')
            drag(w * 0.5, h * 0.75, w * 0.5, h * 0.25, 500)
            time.sleep(1.2)
            drag(w * 0.5, h * 0.75, w * 0.5, h * 0.25, 500)
            time.sleep(1.8)
            capture('screen-e144-home-scrolled')
        else:
            note('home scroll', 'the Home tab was not reached')
    except Exception as exc:
        log.append(('home scroll exception', repr(exc)))
        print('e144 home scroll exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e144-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e144 pass done', flush=True)


def e143b_pass(w, h):
    """E143b (capture only, same APK): the three screens the E143 pass never reached, plus the
    chevron colours on a Settings row and an About row.

    The wizard on this API level does not walk to the phone-state step by itself, and the
    usage-access page replaces it whenever usage access is missing, so the step is opened with
    the app's own SETUP_VALUE extra while usage access is granted. Every attempt records what
    was actually in front, so a screen that cannot be reached is reported, not assumed."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e143b', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    def grant_usage(state='allow'):
        shell(f'appops set {PKG} GET_USAGE_STATS {state}')
        time.sleep(0.6)

    # 1. Settings and About rows, for the chevron colour on a real preference row.
    try:
        if restart():
            open_overflow()
            time.sleep(1.0)
            if tap_label('settings', 2.6):
                time.sleep(1.2)
                capture('screen-e143b-settings')
                if tap_label('about', 2.6) or tap_label('about the app', 2.4):
                    time.sleep(1.2)
                    capture('screen-e143b-about')
                else:
                    note('about', 'no About row in Settings')
            else:
                note('settings', 'no Settings row in the overflow menu')
        else:
            note('settings', 'the app was not reached')
    except Exception as exc:
        log.append(('settings exception', repr(exc)))
        print('e143b settings exception', repr(exc), flush=True)

    # 2. The phone-state permission step. Usage access must be granted first: with it missing the
    #    activity puts the usage page in front no matter which extra it was started with.
    try:
        if MODE == 'light':
            grant_usage('allow')
            shell(f'am force-stop {PKG}')
            time.sleep(1.4)
            adb('shell', f'am start -W -n {LAUNCH} --ei SETUP_VALUE 181')
            time.sleep(3.0)
            print('e143b phone focus:', focus_line().strip(), flush=True)
            note('phone focus', focus_line().strip()[:140])
            frame('screen-e143b-permission-phone')
            with open(os.path.join(OUT, f'screen-e143b-permission-phone-view-hierarchy-{MODE}.txt'), 'w') as f:
                f.write(shell('dumpsys activity top'))
            note('phone page')
            # The wizard's own Next, if this page has one, so the step after it is recorded too.
            if tap_label('next', 2.4):
                time.sleep(1.6)
                frame('screen-e143b-permission-phone-next')
                note('phone next page')
                with open(os.path.join(OUT, f'screen-e143b-permission-phone-next-view-hierarchy-{MODE}.txt'), 'w') as f:
                    f.write(shell('dumpsys activity top'))
    except Exception as exc:
        log.append(('phone exception', repr(exc)))
        print('e143b phone exception', repr(exc), flush=True)

    # 3. The battery optimisation page, opened through the app's own fragment id.
    try:
        if MODE == 'light':
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.ContainerActivity '
                        f'--ei GENERAL_FRAGMENT_ID 230')
            time.sleep(2.8)
            print('e143b battery focus:', focus_line().strip(), flush=True)
            frame('screen-e143b-battery')
            with open(os.path.join(OUT, f'screen-e143b-battery-view-hierarchy-{MODE}.txt'), 'w') as f:
                f.write(shell('dumpsys activity top'))
            note('battery page')
    except Exception as exc:
        log.append(('battery exception', repr(exc)))
        print('e143b battery exception', repr(exc), flush=True)

    # 4. The Home error state, twice: a cold start with usage access revoked, and access revoked
    #    while Home is already in front. The second one is what the user would actually see.
    try:
        if MODE == 'light':
            grant_usage('ignore')
            if restart():
                time.sleep(3.0)
                frame('screen-e143b-home-error-cold')
                note('home error cold focus', focus_line().strip()[:140])
                note('home error cold labels')
            else:
                note('home error cold', 'the app did not come up with usage access revoked')
            grant_usage('allow')
            time.sleep(0.8)
            if restart() and tap_bottom_tab(0):
                time.sleep(3.0)
                note('home before revoke')
                grant_usage('ignore')
                time.sleep(4.5)
                frame('screen-e143b-home-revoked-live')
                note('home revoked live labels')
                if tap_bottom_tab(2):
                    time.sleep(2.0)
                if tap_bottom_tab(0):
                    time.sleep(3.5)
                    frame('screen-e143b-home-revoked-refresh')
                    note('home revoked after tab return')
            else:
                note('home live revoke', 'Home was not reached with usage access granted')
            grant_usage('allow')
            shell(f'am force-stop {PKG}')
            time.sleep(1.4)
            if restart() and tap_bottom_tab(0):
                time.sleep(3.0)
                frame('screen-e143b-home-after-restore')
                note('home after restore')
            else:
                note('home after restore', 'Home was not reached after restoring usage access')
    except Exception as exc:
        log.append(('home error exception', repr(exc)))
        print('e143b home error exception', repr(exc), flush=True)

    # 5. The wizard by taps alone, from a cleared setup flag: welcome -> usage -> phone -> battery.
    #    This is the route a person takes, and it says whether the wizard advances at all.
    try:
        if MODE == 'light':
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            original = read_app_prefs()
            if 'is_setup_complete' not in original:
                note('wizard', 'run-as could not read user_prefs.xml')
            else:
                write_app_prefs(re.sub(r'(<boolean name="is_setup_complete" value=")true(")', r'\1false\2', original))
                grant_usage('ignore')
                shell(f'am force-stop {PKG}')
                time.sleep(2.0)
                adb('shell', f'am start -W -n {LAUNCH}')
                time.sleep(3.2)
                frame('screen-e143b-wizard-welcome')
                note('wizard welcome')
                if tap_label('get started', 2.6):
                    time.sleep(2.0)
                    frame('screen-e143b-wizard-usage')
                    note('wizard usage')
                    grant_usage('allow')
                    time.sleep(1.0)
                    if tap_label('grant permission', 2.6):
                        time.sleep(2.4)
                        frame('screen-e143b-wizard-after-grant')
                        note('wizard after grant focus', focus_line().strip()[:140])
                        note('wizard after grant')
                        if tap_label('next', 2.4):
                            time.sleep(2.2)
                            frame('screen-e143b-wizard-next')
                            note('wizard next page')
                    else:
                        note('wizard after grant', 'no Grant permission control on the usage page')
                else:
                    note('wizard welcome', 'Get started was not found')
                write_app_prefs(original)
                grant_usage('allow')
                shell(f'am force-stop {PKG}')
                time.sleep(1.2)
    except Exception as exc:
        log.append(('wizard exception', repr(exc)))
        print('e143b wizard exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e143b-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e143b pass done', flush=True)


def e143_pass(w, h):
    """E143 (bundle 5): Home rows and their divider, App usage rows, the diagnostics card, the
    widget config page, the four first-run screens, and the Home error state for real.

    Every screen is captured with its UI dump and view tree; the numbers (text ink, divider x,
    control heights) are measured from the frames afterwards, not read from the layout."""
    log = []

    def labels():
        return [l for l, _, _ in nodes()]

    def note(tag, value=None):
        current = labels() if value is None else value
        log.append((tag, current))
        print('e143', tag, current, flush=True)
        return current

    def restart():
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        go_home()
        ok = open_app()
        time.sleep(1.8)
        return ok

    def capture(name):
        shot_screen(name)
        with open(os.path.join(OUT, f'{name}-view-hierarchy-{MODE}.txt'), 'w') as f:
            f.write(shell('dumpsys activity top'))
        note(name)

    # 1. Home: the row geometry, the in-card divider and the type scale.
    try:
        if restart() and tap_bottom_tab(0):
            time.sleep(1.8)
            capture('screen-e143-home')
        else:
            note('home', 'the Home tab was not reached')
    except Exception as exc:
        log.append(('home exception', repr(exc)))
        print('e143 home exception', repr(exc), flush=True)

    # 2. App usage: the row icon and the value text.
    try:
        if restart() and tap_bottom_tab(2):
            time.sleep(2.4)
            capture('screen-e143-app-usage')
        else:
            note('app usage', 'the App usage tab was not reached')
    except Exception as exc:
        log.append(('app usage exception', repr(exc)))
        print('e143 app usage exception', repr(exc), flush=True)

    # 3. Diagnostics: card padding, the Run button and the hint text.
    try:
        if restart() and tap_bottom_tab(3):
            time.sleep(2.0)
            capture('screen-e143-diagnostics')
        else:
            note('diagnostics', 'the Diagnostics tab was not reached')
    except Exception as exc:
        log.append(('diagnostics exception', repr(exc)))
        print('e143 diagnostics exception', repr(exc), flush=True)

    # 4. The widget config page: it needs a placed widget, so it is placed first (light only).
    try:
        if MODE == 'light':
            reset_launcher()
            widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                        key='e143-widget', set_test_plan=False)
            bound = []
            pending = None
            for line in shell('dumpsys appwidget').splitlines():
                m = re.match(r'\s*\[\d+\] id=(\d+)', line)
                if m:
                    pending = m.group(1)
                    continue
                if pending and 'provider=' in line:
                    if 'onedatamonitor' in line.lower():
                        bound.append(pending)
                    pending = None
            if bound:
                adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                            f'--ei appWidgetId {bound[-1]}')
                time.sleep(2.6)
                capture('screen-e143-widget-config')
            else:
                note('widget config', 'no bound widget id')
    except Exception as exc:
        log.append(('widget exception', repr(exc)))
        print('e143 widget exception', repr(exc), flush=True)

    # 5. The first-run screens (light only): welcome, battery, usage, phone state.
    try:
        if MODE == 'light':
            shell(f'am force-stop {PKG}')
            time.sleep(1.2)
            original = read_app_prefs()
            if 'is_setup_complete' not in original:
                note('wizard', 'run-as could not read user_prefs.xml')
            else:
                edited = re.sub(r'(<boolean name="is_setup_complete" value=")true(")', r'\1false\2', original)
                write_app_prefs(edited)
                shell(f'appops set {PKG} GET_USAGE_STATS ignore')
                for value, name in ((0, 'welcome'), (180, 'permission-usage'), (181, 'permission-phone')):
                    shell(f'am force-stop {PKG}')
                    time.sleep(2.0)
                    if value == 0:
                        adb('shell', f'am start -W -n {LAUNCH}')
                    else:
                        adb('shell', f'am start -W -n {LAUNCH} --ei SETUP_VALUE {value}')
                    time.sleep(3.0)
                    print('wizard', name, 'focus:', focus_line().strip(), flush=True)
                    if 'SetupActivity' in focus_line():
                        frame(f'screen-e143-{name}')
                        note(f'wizard {name}')
                    else:
                        note(f'wizard {name}', 'SetupActivity did not stay in front')
                # The battery step sits behind the welcome page's Get started.
                if tap_label('get started', 2.4):
                    time.sleep(1.6)
                    frame('screen-e143-battery')
                    note('wizard battery')
                else:
                    note('wizard battery', 'Get started was not found')
                write_app_prefs(original)
                shell(f'appops set {PKG} GET_USAGE_STATS allow')
                shell(f'am force-stop {PKG}')
                time.sleep(1.2)
    except Exception as exc:
        log.append(('wizard exception', repr(exc)))
        print('e143 wizard exception', repr(exc), flush=True)

    # 6. The Home error state for real: usage access revoked, then given back.
    try:
        if MODE == 'light':
            shell(f'appops set {PKG} GET_USAGE_STATS ignore')
            if restart() and tap_bottom_tab(0):
                time.sleep(3.5)
                frame('screen-e143-home-error')
                note('home error labels')
                shell(f'appops set {PKG} GET_USAGE_STATS allow')
                shell(f'am force-stop {PKG}')
                time.sleep(1.5)
                if restart() and tap_bottom_tab(0):
                    time.sleep(3.5)
                    frame('screen-e143-home-after-restore')
                    note('home after restore labels')
            else:
                note('home error', 'the Home tab was not reached with usage access revoked')
                shell(f'appops set {PKG} GET_USAGE_STATS allow')
    except Exception as exc:
        log.append(('home error exception', repr(exc)))
        print('e143 home error exception', repr(exc), flush=True)

    with open(os.path.join(OUT, f'e143-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('e143 pass done', flush=True)


def smoke_pass(w, h):
    """E128: the theme parent changed, so every screen is opened once and recorded before any
    capture: what is in front, how many labels it has, and whether the app logged a crash."""
    report = []
    if MODE != 'light':
        return

    def record(name):
        labels = [l for l, _, _ in nodes()]
        crash = report_app_crashes(f'smoke-{name}')
        report.append((name, focus_line().strip()[:120], len(labels), labels[:8], bool(crash)))
        print('smoke', name, 'labels', len(labels), 'crash', bool(crash), flush=True)

    def step(name, action):
        try:
            # A force-stop between steps: the Crash Report activity otherwise stays in the task
            # and every later "open the app" lands back on it.
            shell(f'am force-stop {PKG}')
            time.sleep(1.0)
            go_home()
            open_app()
            time.sleep(1.5)
            action()
        except Exception as exc:
            report.append((name, 'EXCEPTION', 0, [repr(exc)], False))
            print('smoke', name, 'exception', repr(exc), flush=True)
            return
        record(name)

    step('home', lambda: time.sleep(.8))
    step('setup', lambda: tap_bottom_tab(1))
    step('app-usage', lambda: tap_bottom_tab(2))
    step('diagnostics', lambda: tap_bottom_tab(3))
    step('overflow', lambda: (open_overflow(), time.sleep(1.0)))
    step('settings', lambda: (open_overflow(), time.sleep(.8), tap_label('settings', 2.6)))
    step('about', lambda: (open_overflow(), time.sleep(.8), tap_label('settings', 2.6),
                           time.sleep(1.0), tap_label('about', 2.6)))
    step('crash-report', lambda: (adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity '
                                                '--es datamonitor.crashReport CI_preview'), time.sleep(2.0)))
    step('add-data-plan', lambda: (tap_bottom_tab(1), time.sleep(1.2),
                                   tap(*wait_for_row('Add data plan', w, h)) if wait_for_row('Add data plan', w, h) else None,
                                   time.sleep(1.8)))
    step('app-limit-picker', lambda: (tap_bottom_tab(2), time.sleep(1.2),
                                      tap_label('app data limit', 2.0) or tap_label('data limit', 2.0),
                                      time.sleep(1.4),
                                      tap_label('add application', 2.0) or tap_label('add an application', 2.0),
                                      time.sleep(1.8)))
    step('exclude-delete-sheet', lambda: (open_overflow(), time.sleep(.8), tap_label('settings', 2.6),
                                          time.sleep(1.0), tap_label('exclude', 2.6), time.sleep(1.2),
                                          long_press(w * .5, h * .32), time.sleep(1.0),
                                          tap_label('delete', 2.4), time.sleep(1.6)))
    # The widget config page needs a placed widget, so it is last: placing one leaves the launcher.
    def widget_config():
        reset_launcher()
        widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                    key='smoke-widget', set_test_plan=False)
        bound = []
        pending = None
        for line in shell('dumpsys appwidget').splitlines():
            m = re.match(r'\s*\[\d+\] id=(\d+)', line)
            if m:
                pending = m.group(1)
                continue
            if pending and 'provider=' in line:
                if 'onedatamonitor' in line.lower():
                    bound.append(pending)
                pending = None
        if bound:
            adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                        f'--ei appWidgetId {bound[-1]}')
            time.sleep(2.5)
    step('widget-config', widget_config)

    with open(os.path.join(OUT, 'smoke-report.txt'), 'w') as f:
        for name, focus, count, labels, crash in report:
            f.write('== %s\nfocus=%s\nlabels=%d crash=%s\nfirst=%r\n\n'
                    % (name, focus, count, crash, labels))
    print('smoke report written', flush=True)


def bar_pass(w, h):
    """E125: the bottom bar with a non-Home tab selected, plus the bar's own rectangle so the
    frame can be cropped tight to it instead of shipping the whole screen."""
    go_home()
    if not open_app():
        note_missing('the app before the bar pass')
        return
    time.sleep(1.5)
    if not tap_bottom_tab(2):
        note_missing('the App usage tab for the bar pass')
        return
    time.sleep(1.8)
    rect = bottom_bar_rect()
    with open(os.path.join(OUT, f'bar-rect-{MODE}.txt'), 'w') as f:
        f.write('bar=%r\n' % (rect,))
        f.write('focus=%s\n' % focus_line())
    print('bar rect', MODE, rect, flush=True)
    shot_screen('screen-bar-app-usage')


def widget_page_pass(w, h):
    """The widget customization page, full screen, one frame per theme.

    The page is opened directly against a placed widget's id, so the frame is the page itself and
    not whatever the placement flow happened to leave on screen."""
    if not open_app():
        note_missing('the app before the widget page pass')
        return
    reset_launcher()
    widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                key='widget-page', set_test_plan=False)
    time.sleep(1.5)
    bound = []
    pending = None
    for line in shell('dumpsys appwidget').splitlines():
        m = re.match(r'\s*\[\d+\] id=(\d+)', line)
        if m:
            pending = m.group(1)
            continue
        if pending and 'provider=' in line:
            if 'onedatamonitor' in line.lower():
                bound.append(pending)
            pending = None
    if not bound:
        note_missing('a bound widget id for the customization page')
        return
    r = adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                    f'--ei appWidgetId {bound[-1]}')
    print('customization page launch:', r.returncode, flush=True)
    time.sleep(2.5)
    print('customization page labels:', [l for l, _, _ in nodes()], flush=True)
    shot_screen('screen-widget-page')


def widget_tap_pass(w, h):
    """E113: Refresh display must start no activity and move the widget's own content.

    The customization page now ends with the inline buttons, so the Actions rows sit below the
    fold: the page is scrolled to the bottom and every label is written down before the rows are
    looked for, so a wording mismatch is visible instead of guessed at."""
    log = []
    if MODE != 'light':
        return
    if not open_app():
        note_missing('the app before the tap test')
        return
    reset_launcher()
    widget_inventory_and_update(w, h, diagnostic=True, widget_label='data plan bar (2\u00d71)',
                                key='tap-refresh', set_test_plan=False)
    time.sleep(1.5)
    bound = []
    pending = None
    for line in shell('dumpsys appwidget').splitlines():
        m = re.match(r'\s*\[\d+\] id=(\d+)', line)
        if m:
            pending = m.group(1)
            continue
        if pending and 'provider=' in line:
            if 'onedatamonitor' in line.lower():
                bound.append(pending)
            pending = None
    log.append(('bound widget ids', bound))
    if not bound:
        note_missing('a bound widget id for the tap test')
        return
    widget_id = bound[-1]

    r = adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.WidgetCustomizationActivity '
                    f'--ei appWidgetId {widget_id}')
    log.append(('customization launch', (r.returncode, r.stdout.strip()[:200])))
    time.sleep(2.0)
    log.append(('labels as it opens', [l for l, _, _ in nodes()]))
    shot_screen('screen-tap-customization-top')
    for _ in range(4):
        shell(f'input swipe {int(w * .5)} {int(h * .72)} {int(w * .5)} {int(h * .30)} 300')
        time.sleep(.8)
    log.append(('labels at the bottom', [l for l, _, _ in nodes()]))
    shot_screen('screen-tap-customization-bottom')

    row = None
    for want in ('refresh display', 'refresh', 'open app'):
        row = exact_label(want)
        if row:
            log.append(('row tapped', want))
            break
    if row:
        tap(*row, pause=1.0)
    else:
        note_missing('the Refresh display row even after scrolling')
    apply_hit = None
    for want in ('apply', 'save'):
        apply_hit = exact_label(want)
        if apply_hit:
            log.append(('apply tapped', want))
            break
    if apply_hit:
        tap(*apply_hit, pause=2.0)
    else:
        note_missing('the Apply button on the customization page')
    log.append(('tap action prefs', shell(f'run-as {PKG} cat shared_prefs/onedatamonitor_update_prefs.xml | grep -i tap')))

    go_home()
    time.sleep(1.0)
    host = None
    try:
        root = ET.fromstring(fresh_ui_xml())
    except ET.ParseError:
        root = None
    if root is not None:
        for n in root.iter('node'):
            if n.get('class', '').endswith('LauncherAppWidgetHostView'):
                host = tuple(int(v) for v in re.findall(r'\d+', n.get('bounds', '')))
    log.append(('host bounds', host))
    if not host:
        note_missing('the widget on Home')
        return
    before = [l for l, _, _ in nodes()]
    log.append(('labels before the tap', before))
    x1, y1, x2, y2 = host
    shell('logcat -c')
    shell(f'input tap {(x1 + x2) // 2} {(y1 + y2) // 2}')
    time.sleep(3.5)
    after = [l for l, _, _ in nodes()]
    log.append(('labels after the tap', after))
    log.append(('labels changed', before != after))
    log.append(('resumed', shell('dumpsys activity activities | grep -E "topResumedActivity" | head -3')))
    log.append(('starts', shell('logcat -d | grep -E "START u0" | tail -10')))
    shot_screen('screen-tap-after-refresh')
    with open(os.path.join(OUT, 'widget-tap-test.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('widget tap test written', flush=True)


def plan_pass(w, h):
    """E118: the Add data plan page in dark, as it opens, with the keyboard up, and with the
    Monthly row pressed. Light has no part in this set."""
    if MODE != 'dark':
        return
    if not open_app():
        note_missing('the app before the plan pass')
        return
    if not tap_bottom_tab(1):
        note_missing('the setup tab for the plan pass')
        return
    plan = wait_for_row('Add data plan', w, h) or wait_for_row('Edit data plan', w, h, 2)
    if not plan:
        note_missing('the data plan row')
        return
    tap(*plan, pause=2.0)
    shot_screen('screen-plan-page')
    # uiautomator does not expose padding or the container classes, so the view tree is dumped
    # as well: it prints each view with its own measured bounds and padding.
    with open(os.path.join(OUT, f'plan-view-hierarchy-{MODE}.txt'), 'w') as f:
        f.write(shell('dumpsys activity top'))
    print('view hierarchy written for', MODE, flush=True)
    field = package_row('data_limit')
    if field and tap_rect(field[0], 1.4):
        time.sleep(1.2)
        frame('screen-plan-keyboard')
        system_back()
        time.sleep(1.0)
    else:
        note_missing('the amount field on the plan page')
    monthly = exact_label('Monthly')
    if monthly:
        tap(*monthly, pause=1.4)
        frame('screen-plan-monthly')
        # The ripple fades long before a tap-and-capture can catch it, so the finger is held
        # down with a raw motion event and the frame is taken while it is still down.
        x, y = monthly
        shell(f'input motionevent DOWN {x} {y}')
        time.sleep(0.6)
        frame('screen-plan-pressed')
        shell(f'input motionevent UP {x} {y}')
        time.sleep(0.6)
    else:
        note_missing('the Monthly row on the plan page')


def bottom_pass(w, h):
    """E107: the floating bottom bar. Home scrolled to the very bottom (the last card has to sit
    above the bar with no empty band under it), then the bar again with another tab selected so
    the capsule can be measured away from the Home tab."""
    go_home()
    if not open_app():
        note_missing('the app before the bottom pass')
        return
    time.sleep(1.5)
    # The scroll is measured against the frame, not guessed: drag until the content stops moving.
    previous = None
    for _ in range(6):
        before = fresh_ui_xml()
        shell(f'input swipe {int(w * .5)} {int(h * .80)} {int(w * .5)} {int(h * .25)} 300')
        time.sleep(1.0)
        if fresh_ui_xml() == before:
            break
        previous = before
    shot_screen('screen-bottom-home')
    if tap_bottom_tab(2):
        time.sleep(1.5)
        shot_screen('screen-bottom-bar-app-usage')
        tap_bottom_tab(0)
        time.sleep(1.0)
    # The toolbar popup menu, with the bar still under it.
    open_overflow()
    frame('screen-bottom-popup')
    shell('input keyevent KEYCODE_BACK')
    time.sleep(1.0)
    # About, for the header icon: the PNG is drawn at about 1.3x its own size.
    open_overflow()
    if tap_label('settings', 2.6):
        time.sleep(1.0)
        shot_screen('screen-bottom-settings')
        if tap_label('about', 2.6) or tap_label('about the app', 2.4):
            shot_screen('screen-bottom-about')
        else:
            note_missing('the About row in the bottom pass')
        shell('input keyevent KEYCODE_BACK')
        time.sleep(1.2)
        # One bottom sheet, left open so its own edges and the scrim behind it are in frame.
        if tap_label('network diagnostics', 2.6):
            time.sleep(1.2)
            if tap_label('download server', 2.4):
                time.sleep(1.6)
                frame('screen-bottom-sheet')
            else:
                note_missing('the download server row for the sheet')
        else:
            note_missing('the network diagnostics row for the sheet')
    else:
        note_missing('the settings row in the bottom pass')


def about_pass(w, h):
    """The About rebuild: light gets Settings, About, Contributors and Crash Report; dark gets
    About alone, which is the only screen the redesign changed in that theme."""
    go_home()
    if not open_app():
        note_missing('the app before the about pass')
        return
    open_overflow()
    if not tap_label('settings', 2.6):
        note_missing('the settings row in the overflow menu')
        return
    time.sleep(1.0)
    if MODE == 'light':
        shot_screen('screen-final-settings')
    if not (tap_label('about', 2.6) or tap_label('about the app', 2.4)):
        note_missing('the About row in settings')
        return
    shot_screen('screen-final-about')
    if MODE != 'light':
        return
    # Contributors is gone by the user's decision (it only showed the contributor photos, which
    # were deleted), so the pass goes straight to the Crash Report frame.
    r = adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity '
                    '--es datamonitor.crashReport CI_preview')
    print('about pass crash report launch:', r.returncode, flush=True)
    time.sleep(2.0)
    shot_screen('screen-final-crash-report')


def icon_check_pass(w, h):
    """E95: the settings-row icon fix. Exactly two screens per theme and nothing else.

    The parent measures these frames himself, so each one is a plain full-screen capture with
    its own UI dump, and the pass does nothing after the last one that could move the app."""
    go_home()
    if not open_app():
        note_missing('the app for the icon check')
        return
    open_overflow()
    if not tap_label('settings', 2.6):
        note_missing('the settings row in the overflow menu')
        return
    time.sleep(1.2)
    # The list has to sit at the very top: three drags downward put it there and leave it there.
    for _ in range(3):
        shell(f'input swipe {int(w * .5)} {int(h * .28)} {int(w * .5)} {int(h * .66)} 260')
        time.sleep(.6)
    shot_screen('screen-icons-settings')
    if MODE == 'light':
        # One screen that is neither Settings nor Crash Report: a library-level colour change
        # could move any preference page, so About is the control.
        if tap_label('about', 2.4):
            shot_screen('screen-icons-about')
            shell('input keyevent KEYCODE_BACK')
            time.sleep(1.2)
        else:
            note_missing('the About row for the icon check')
    r = adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.CrashReportActivity '
                    '--es datamonitor.crashReport CI_preview')
    print('icon check crash report launch:', r.returncode, r.stdout, flush=True)
    time.sleep(2.0)
    shot_screen('screen-icons-crash-report')


def enter_main(tries=2):
    """Open the tab screen itself rather than the setup wizard.

    A fresh install starts in SetupActivity, and the onboarding walk leaves the app on the setup
    screens; the passes below need the bottom bar, so they start MainActivity directly (which is
    also what marks setup as completed) and wait until the bar is really in the view tree."""
    for attempt in range(1, tries + 1):
        shell(f'am force-stop {PKG}')
        time.sleep(1.0)
        # MainActivity is not exported, so `am start` on it is refused; the launcher activity is
        # the only way in, and it routes to the tabs once setup is complete.
        opened = open_app()
        print('enter main', attempt, opened, flush=True)
        for _ in range(14):
            time.sleep(1.2)
            if bottom_bar_rect():
                return True
        print('enter main: the bar is not in the tree yet', flush=True)
    return False


def v130_system_usage(w, h):
    """v1.3.0: the standalone System Data Usage screen must carry neither the bar nor the fade.

    The screen is opened from a cold start with the intent extra MainActivity reads, so it is the
    screen itself and not something the previous pass left behind. The frame is the picture; the
    view tree is the proof, because a GONE view never reaches a uiautomator dump, so the two ids
    can only be absent from it when they are really hidden."""
    if not open_app():
        note_missing('the app before the System Data Usage pass')
        return
    # MainActivity is not exported, so a shell start is refused for the app's uid; on this
    # userdebug image adb root is allowed and the activity can then be started with the extra
    # that makes it open the standalone screen.
    root = adb('root')
    print('system usage: adb root', root.returncode, (root.stdout or '').strip(), flush=True)
    adb('wait-for-device')
    time.sleep(2.0)
    shell(f'am force-stop {PKG}')
    time.sleep(1.2)
    result = adb('shell', f'am start -W -n {PKG}/com.drnoob.datamonitor.ui.activities.MainActivity '
                          f'--ei data_usage_value {0x005A}')
    print('system usage launch:', result.returncode, result.stdout.strip(), flush=True)
    time.sleep(3.0)
    shot_screen('screen-v130-system-usage')
    ids = set()
    labels = []
    xml = fresh_ui_xml()
    try:
        for node in ET.fromstring(xml).iter('node'):
            ids.add((node.get('resource-id') or '').rsplit('/', 1)[-1])
            if (node.get('text') or '').strip():
                labels.append(node.get('text').strip())
    except ET.ParseError:
        print('system usage: the view tree did not parse', flush=True)
    bar = 'bottomNavigationView' in ids
    scrim = 'bottom_fade_scrim' in ids
    # A frame that never reached the screen would report both as hidden for the wrong reason.
    joined = ' | '.join((l or '').lower() for l in labels)
    on_screen = ('system data usage' in joined or 'tethering' in joined
                 or 'dynamic system updates' in joined)
    with open(os.path.join(OUT, f'v130-system-usage-{MODE}.txt'), 'w') as f:
        f.write('on_system_data_usage=%r\n' % on_screen)
        f.write('bar_in_tree=%r\n' % bar)
        f.write('scrim_in_tree=%r\n' % scrim)
        f.write('focus=%s\n' % focus_line())
        f.write('labels=%r\n' % labels[:20])
    print('v130 system usage: bar in tree', bar, 'scrim in tree', scrim, flush=True)


def v130_bar_rtl(w, h):
    """v1.3.0: the floating bar and the pages under it in Arabic.

    The language is switched the way a user switches it (Settings -> Language), because the app
    mirrors its layout from LocaleHelper's stored choice, not from the system locale. The tab
    centres are written to a file so the mirroring is a fact and not an impression: in RTL the
    first tab (Home) has to sit to the right of the last one."""
    if MODE != 'light':
        return
    log = []

    def note(tag, value):
        log.append((tag, value))
        print('v130 rtl', tag, value, flush=True)

    def labels():
        return [l for l, _, _ in nodes()]

    if not enter_main():
        note('app', 'the tab screen with the bar never came up')
        return
    time.sleep(1.5)
    if not tap_bottom_tab(1):
        note('setup tab', 'the bar had no tab to tap')
        return
    time.sleep(1.6)
    open_overflow()
    if not tap_label('settings', 2.8):
        note('settings row', labels()[:12])
        return
    time.sleep(2.4)
    if not tap_label('language', 3.0):
        note('language row', labels()[:12])
        return
    time.sleep(2.6)
    arabic = None
    for label, x, y in nodes():
        # The language list is written in the current language, so the row reads "arabic" here
        # and only becomes "العربية" once the app has switched.
        if re.search(r'[\u0600-\u06FF]', label or '') or (label or '').strip().lower() == 'arabic':
            arabic = (label, x, y)
            break
    note('arabic row', arabic)
    note('language page labels', labels()[:14])
    if not arabic:
        return
    tap(arabic[1], arabic[2], 4.0)
    time.sleep(3.0)
    shell(f'am force-stop {PKG}')
    time.sleep(1.5)
    if not open_app():
        note('app after the switch', 'it did not open')
        return
    time.sleep(2.5)
    note('labels after the switch', labels()[:14])
    shot_screen('screen-v130-rtl-home')
    # Home scrolled to the end: the last card has to come to rest above the pill.
    for _ in range(6):
        before = fresh_ui_xml()
        shell(f'input swipe {int(w * .5)} {int(h * .80)} {int(w * .5)} {int(h * .25)} 300')
        time.sleep(1.0)
        if fresh_ui_xml() == before:
            break
    shot_screen('screen-v130-rtl-home-bottom')
    positions = {}
    try:
        for node in ET.fromstring(fresh_ui_xml()).iter('node'):
            rid = (node.get('resource-id') or '').rsplit('/', 1)[-1]
            m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', node.get('bounds') or '')
            if rid.startswith('bottom_menu_') and m:
                x1, y1, x2, y2 = map(int, m.groups())
                positions[rid] = (x1 + x2) // 2
    except ET.ParseError:
        pass
    note('tab centres', positions)
    mirrored = None
    if 'bottom_menu_home' in positions and 'bottom_menu_network_diagnostics' in positions:
        mirrored = positions['bottom_menu_home'] > positions['bottom_menu_network_diagnostics']
    note('home tab right of the diagnostics tab', mirrored)
    note('bar rect', bottom_bar_rect())
    if tap_bottom_tab(2):
        time.sleep(1.8)
        shot_screen('screen-v130-rtl-app-usage')
    if tap_bottom_tab(1):
        time.sleep(1.8)
        for _ in range(6):
            before = fresh_ui_xml()
            shell(f'input swipe {int(w * .5)} {int(h * .75)} {int(w * .5)} {int(h * .30)} 300')
            time.sleep(1.0)
            if fresh_ui_xml() == before:
                break
        shot_screen('screen-v130-rtl-setup-bottom')
    with open(os.path.join(OUT, f'v130-rtl-report-{MODE}.txt'), 'w') as f:
        for tag, value in log:
            f.write('== %s\n%r\n\n' % (tag, value))
    print('v130 rtl pass done', flush=True)


def v130_tab_bottoms(w, h):
    """v1.3.0: the end of every tab's list has to come to rest above the floating bar.

    One frame per tab, taken after the content stops moving, so "the last card is not covered"
    is read off the picture instead of inferred from the padding value. The bar's rect is
    written next to each frame so it can be cropped to the pill."""
    if not enter_main():
        note_missing('the tab screen with the bar for the tab-bottoms pass')
        return
    time.sleep(1.5)
    for index, name in ((0, 'home'), (1, 'setup'), (2, 'app-usage'), (3, 'diagnostics')):
        if not tap_bottom_tab(index):
            note_missing(f'the {name} tab for the tab-bottoms pass')
            continue
        time.sleep(1.8)
        if index == 0:
            # The bar has to be in place before the page moves too, not only once it has been
            # scrolled: with the collapsing header expanded it used to sit below the window.
            shot_screen('screen-v130-top-home')
        for _ in range(8):
            before = fresh_ui_xml()
            shell(f'input swipe {int(w * .5)} {int(h * .78)} {int(w * .5)} {int(h * .28)} 280')
            time.sleep(1.0)
            if fresh_ui_xml() == before:
                break
        shot_screen(f'screen-v130-bottom-{name}')
        with open(os.path.join(OUT, f'v130-bottom-{name}-{MODE}.txt'), 'w') as f:
            f.write('bar=%r\n' % (bottom_bar_rect(),))
            f.write('focus=%s\n' % focus_line())


def v130_system_if_requested(w, h):
    """The standalone-screen pass, on every exit path that can end a run."""
    if os.environ.get('CAPTURE_V130_SYSTEM') == '1':
        v130_system_usage(w, h)


def capture_pass():
    print(adb("devices").stdout, flush=True)
    wait_ready()
    adb("install", "-r", APK)
    if os.environ.get('CAPTURE_E46') == '1':
        # Witness the actual first-run wizard before installing the test fixture's app ops.
        shell(f'pm clear {PKG}')
        shell(f'appops set {PKG} GET_USAGE_STATS default')
        if open_app():
            time.sleep(1.8)
            capture_setup_wizard()
    # The battery check clears the app data and walks onboarding again, which is a run of its
    # own: CAPTURE_BATTERY=0 keeps it out of a screens run.
    if MODE == "light" and os.environ.get("CAPTURE_BATTERY", "1") != "0":
        battery_sheet_pass()
    shell(f"appops set {PKG} GET_USAGE_STATS allow")
    shell(f"appops set {PKG} SCHEDULE_EXACT_ALARM allow")
    shell(f"pm grant {PKG} android.permission.READ_PHONE_STATE")
    shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    w, h = size()
    print("screen", w, h, flush=True)
    density = shell("wm density").strip()
    with open(os.path.join(OUT, f"display-{MODE}.txt"), "w") as f:
        f.write(f"size={w}x{h}\n{density}\n")
    print("display density", density, flush=True)

    # --- first launch -----------------------------------------------------
    # The walk runs before anything is captured: a run that starts on the setup screens
    # photographs onboarding and its "home" frame has three labels.
    if not open_app():
        report_app_crashes(f"startup-{MODE}")
        startup_trace("normal launch failed")
        note_missing(f"app in {MODE} foreground after 3 launch attempts")
        shot("home-precondition-missing")
        return
    if PKG in focus_line():
        dismiss_sheets()
    onboarding_done = walk_onboarding()
    if not onboarding_done:
        note_missing("the app's own screens (still on the setup screens after 8 steps)")
    open_app()
    if report_app_crashes(f"startup-{MODE}"):
        dump_full_log(f"startup-{MODE}")
        shot("crash-on-startup")
        # Retry once after preserving the first failure. Start the next theme even if this fails.
        adb("logcat", "-b", "crash", "-c")
        reopened = open_app()
        crashed_again = report_app_crashes(f"restart-{MODE}")
        if not reopened or crashed_again:
            note_missing(f"{MODE} screens (app did not stay open after restart)")
            return
    if os.environ.get("CAPTURE_BASELINE_APP_USAGE") == "1" or os.environ.get("CAPTURE_APP_USAGE_ONLY") == "1":
        if os.environ.get("CAPTURE_APP_USAGE_ONLY") == "1":
            print("App usage-only capture: no scroll on Home before opening the tab", flush=True)
        baseline_app_usage_pass(w, h)
        return
    if os.environ.get('CAPTURE_WIDGET_GALLERY') == '1':
        with open(os.path.join(OUT,f'uimode-{MODE}.txt'),'w') as f:
            f.write(shell('cmd uimode night'))
            f.write(shell('dumpsys uimode'))
        widget_gallery_pass(w, h)
        return
    if os.environ.get('CAPTURE_APP_STATE') == '1':
        # A diagnostic pass: what is actually on screen after a plain launch, in the app's own words.
        grant_setup_permissions()
        shell(f'am force-stop {PKG}')
        time.sleep(1.2)
        started = open_app()
        time.sleep(3)
        with open(os.path.join(OUT, f'app-state-{MODE}.txt'), 'w') as f:
            f.write('open_app: %r\n' % started)
            f.write('focus: %s\n' % focus_line())
            f.write('bottom bar rect: %r\n' % (bottom_bar_rect(),))
            f.write('in_app: %r\n' % in_app())
            f.write('labels: %r\n' % [l for l, _, _ in nodes()])
        shot('app-state-after-launch')
        walk_onboarding()
        time.sleep(2)
        with open(os.path.join(OUT, f'app-state-{MODE}.txt'), 'a') as f:
            f.write('\n--- after walk_onboarding\n')
            f.write('focus: %s\n' % focus_line())
            f.write('bottom bar rect: %r\n' % (bottom_bar_rect(),))
            f.write('labels: %r\n' % [l for l, _, _ in nodes()])
        shot('app-state-after-walk')
        return
    if os.environ.get('CAPTURE_WIDGETS_MISSING') == '1':
        with open(os.path.join(OUT,f'uimode-{MODE}.txt'),'w') as f:
            f.write(shell('cmd uimode night'))
            f.write(shell('dumpsys uimode'))
        if MODE == 'light':
            # Every widget once, on the tree that reworked the labels and the bar proportions.
            if open_app():
                change_plan(w,h,5)
            for key, label in ALL_WIDGETS:
                reset_launcher()
                widget_inventory_and_update(w,h,diagnostic=True,widget_label=label,key=key,set_test_plan=False)
            # Then the chart again with the plan in place, so its numbers are real.
            reset_launcher()
            widget_inventory_and_update(w,h,diagnostic=True,widget_label='data plan & chart (4\u00d72)',key='plan-chart-4x2',set_test_plan=False)
        else:
            # Dark: the two widgets the parent is judging, with the plan saved in the light pass.
            for key, label in (('dark-4x2-chart', 'data plan & chart (4\u00d72)'),
                               ('dark-2x2-numbers', 'data numbers (2\u00d72)')):
                reset_launcher()
                widget_inventory_and_update(w,h,diagnostic=True,widget_label=label,key=key,set_test_plan=False)
        return
    if os.environ.get('CAPTURE_E190_APP_LIMIT') == '1':
        e190_app_limit(w, h)
        return
    if os.environ.get('CAPTURE_E186_SHEETS') == '1':
        e186_sheets(w, h)
        return
    if os.environ.get('CAPTURE_E185_SHEET') == '1':
        e185_sheet(w, h)
        return
    if os.environ.get('CAPTURE_E184_LOCALE') == '1':
        e184_locale(w, h)
        return
    if os.environ.get('CAPTURE_E181_CRASH') == '1':
        e181_crash(w, h)
        return
    if os.environ.get('CAPTURE_E177_DATES') == '1':
        e177_dates(w, h)
        return
    if os.environ.get('CAPTURE_E176_TIMEPICKER') == '1':
        e176_timepicker(w, h)
        return
    if os.environ.get('CAPTURE_E175_UPDATES') == '1':
        e175_updates(w, h)
        return
    if os.environ.get('CAPTURE_E169_PASS') == '1':
        e169_pass(w, h)
        return
    if os.environ.get('CAPTURE_E165_ABOUT') == '1':
        e165_about(w, h)
        return
    if os.environ.get('CAPTURE_E164_PASS') == '1':
        e164_pass(w, h)
        return
    if os.environ.get('CAPTURE_E163_PASS') == '1':
        e163_pass(w, h)
        return
    if os.environ.get('CAPTURE_E162_PASS') == '1':
        e162_pass(w, h)
        return
    if os.environ.get('CAPTURE_E161_PASS') == '1':
        e161_pass(w, h)
        return
    if os.environ.get('CAPTURE_E160_PASS') == '1':
        e160_pass(w, h)
        return
    if os.environ.get('CAPTURE_E158_PASS') == '1':
        e158_pass(w, h)
        return
    if os.environ.get('CAPTURE_E157_PASS') == '1':
        e157_pass(w, h)
        return
    if os.environ.get('CAPTURE_E156_PASS') == '1':
        e156_pass(w, h)
        return
    if os.environ.get('CAPTURE_E153_PASS') == '1':
        e153_pass(w, h)
        return
    if os.environ.get('CAPTURE_E152_PASS') == '1':
        e152_pass(w, h)
        return
    if os.environ.get('CAPTURE_E151_PASS') == '1':
        e151_pass(w, h)
        return
    if os.environ.get('CAPTURE_E150_PASS') == '1':
        e150_pass(w, h)
        return
    if os.environ.get('CAPTURE_E149C_PASS') == '1':
        e149c_pass(w, h)
        return
    if os.environ.get('CAPTURE_E149B_PASS') == '1':
        e149b_pass(w, h)
        return
    if os.environ.get('CAPTURE_E149_PASS') == '1':
        e149_pass(w, h)
        return
    if os.environ.get('CAPTURE_E146D_PASS') == '1':
        e146d_pass(w, h)
        return
    if os.environ.get('CAPTURE_E146C_PASS') == '1':
        e146c_pass(w, h)
        return
    if os.environ.get('CAPTURE_E148_PASS') == '1':
        e148_pass(w, h)
        return
    if os.environ.get('CAPTURE_E146B_PASS') == '1':
        e146b_pass(w, h)
        return
    if os.environ.get('CAPTURE_E146_PASS') == '1':
        e146_pass(w, h)
        return
    if os.environ.get('CAPTURE_E144C_PASS') == '1':
        e144c_pass(w, h)
        return
    if os.environ.get('CAPTURE_E144B_PASS') == '1':
        e144b_pass(w, h)
        return
    if os.environ.get('CAPTURE_E144_PASS') == '1':
        e144_pass(w, h)
        return
    if os.environ.get('CAPTURE_E143B_PASS') == '1':
        e143b_pass(w, h)
        return
    if os.environ.get('CAPTURE_E143_PASS') == '1':
        e143_pass(w, h)
        return
    if os.environ.get('CAPTURE_E140_PASS') == '1':
        e140_pass(w, h)
        return
    if os.environ.get('CAPTURE_E134_PASS') == '1':
        e134_pass(w, h)
        return
    if os.environ.get('CAPTURE_DIVIDER_PASS') == '1':
        divider_pass(w, h)
        return
    if os.environ.get('CAPTURE_E130_PASS') == '1':
        e130_pass(w, h)
        return
    if os.environ.get('CAPTURE_EXCLUDE_PASS') == '1':
        exclude_pass(w, h)
        return
    if os.environ.get('CAPTURE_FINAL_PASS') == '1':
        final_pass(w, h)
        return
    if os.environ.get('CAPTURE_SMOKE') == '1':
        smoke_pass(w, h)
        return
    if os.environ.get('CAPTURE_BAR_PASS') == '1':
        bar_pass(w, h)
        return
    if os.environ.get('CAPTURE_WIDGET_PAGE') == '1':
        widget_page_pass(w, h)
        return
    if os.environ.get('CAPTURE_WIDGET_TAP') == '1':
        widget_tap_pass(w, h)
        return
    if os.environ.get('CAPTURE_PLAN_PASS') == '1':
        plan_pass(w, h)
        return
    if (os.environ.get('CAPTURE_BOTTOM_PASS') == '1'
            or os.environ.get('CAPTURE_V130_SYSTEM') == '1'
            or os.environ.get('CAPTURE_V130_RTL') == '1'
            or os.environ.get('CAPTURE_V130_TAB_BOTTOMS') == '1'):
        # The onboarding walk above can leave the setup wizard in front; these passes are about
        # the bar, which only exists on the tab screen.
        enter_main()
    if os.environ.get('CAPTURE_BOTTOM_PASS') == '1':
        bottom_pass(w, h)
    if os.environ.get('CAPTURE_V130_RTL') == '1':
        v130_bar_rtl(w, h)
    if os.environ.get('CAPTURE_V130_TAB_BOTTOMS') == '1':
        v130_tab_bottoms(w, h)
        return
    if os.environ.get('CAPTURE_ABOUT_PASS') == '1':
        about_pass(w, h)
        return
    if os.environ.get('CAPTURE_WIDGET_FILL') == '1':
        with open(os.path.join(OUT, f'uimode-{MODE}.txt'), 'w') as f:
            f.write(shell('cmd uimode night'))
        widget_fill_pass(w, h)
        return
    if os.environ.get('CAPTURE_ICON_CHECK') == '1':
        icon_check_pass(w, h)
        return
    if os.environ.get('CAPTURE_E72_FIELDS') == '1':
        e72_fields_pass(w, h)
        return
    if os.environ.get('CAPTURE_SHEETS_PASS') == '1':
        with open(os.path.join(OUT,f'uimode-{MODE}.txt'),'w') as f:
            f.write(shell('cmd uimode night'))
            f.write(shell('dumpsys uimode'))
        if MODE == 'light':
            capture_plan_dates()
        capture_server_sheets()
        test_hidden_surfaces(('custom_session',))
        return
    if os.environ.get('CAPTURE_ALL_WIDGETS') == '1':
        with open(os.path.join(OUT,f'uimode-{MODE}.txt'),'w') as f:
            f.write(shell('cmd uimode night'))
            f.write(shell('dumpsys uimode'))
        if MODE == 'light':
            # Every one of the eight widgets, placed on Home one at a time, no previews.
            for key, label in ALL_WIDGETS:
                reset_launcher()
                widget_inventory_and_update(w,h,diagnostic=True,widget_label=label,key=key,set_test_plan=False)
            # Then the chart widget again with a real 5 GB plan, so its numbers are not the
            # no-plan fallback.
            if open_app():
                change_plan(w,h,5)
            reset_launcher()
            widget_inventory_and_update(w,h,diagnostic=True,widget_label='data plan & chart (4×2)',key='plan-chart-4x2',set_test_plan=False)
        # The app data limit sheet, its flat app row and the delete bar.
        test_hidden_surfaces(('limit',))
        return
    if os.environ.get('CAPTURE_E68_FIELDS') == '1':
        with open(os.path.join(OUT,f'uimode-{MODE}.txt'),'w') as f:
            f.write(shell('cmd uimode night'))
            f.write(shell('dumpsys uimode'))
        if MODE == 'light':
            # E66's date sheet on the data plan screen, where the bounds actually dim days.
            capture_plan_dates()
        # The screens whose fields E68 changed, plus the Donate icon from E67.
        test_hidden_surfaces(('limit','custom_session','donate'))
        # The diagnostics server sheets open from a preference row, so they use the app's own
        # debug preview seeds.
        preview_pass(only=('download_server','upload_server'))
        return
    if os.environ.get('CAPTURE_E64_SCREENS') == '1':
        with open(os.path.join(OUT,f'uimode-{MODE}.txt'),'w') as f:
            f.write(shell('cmd uimode night'))
            f.write(shell('dumpsys uimode'))
        if MODE == 'light':
            # No plan is saved yet in this fresh install, so both 4x2 widgets are placed in
            # their no-plan state: the footer that used to repeat the cycle label must be gone.
            widget_inventory_and_update(w,h,diagnostic=True,widget_label='data overview (4×2)',key='noplan-overview-4x2',set_test_plan=False)
            reset_launcher()
            widget_inventory_and_update(w,h,diagnostic=True,widget_label='data plan & chart (4×2)',key='noplan-chart-4x2',set_test_plan=False)
            if open_app():
                change_plan(w,h,5)
            test_hidden_surfaces(('limit','contributors','wall'))
        else:
            test_hidden_surfaces(('wall','contributors'))
        return
    if os.environ.get('CAPTURE_WIDGET_FOLLOWUP') == '1':
        with open(os.path.join(OUT,f'uimode-{MODE}.txt'),'w') as f:
            f.write(shell('cmd uimode night'))
            f.write(shell('dumpsys uimode'))
        if MODE == 'light':
            # Save a 5 GB plan first, so the placed 4x2 shows the real plan footer instead of
            # the no-plan fallback, then place it on Home.
            widget_inventory_and_update(w,h,diagnostic=True,widget_label='data overview (4×2)',key='plan-overview-4x2',set_test_plan=True)
            test_hidden_surfaces(('donate',))
        else:
            # Same saved plan, dark theme: one 4x2 and one 4x1, each on its own Home.
            widget_inventory_and_update(w,h,diagnostic=True,widget_label='data overview (4×2)',key='dark-overview-4x2',set_test_plan=False)
            reset_launcher()
            widget_inventory_and_update(w,h,diagnostic=True,widget_label='data numbers (4×1)',key='dark-numbers-4x1',set_test_plan=False)
            test_hidden_surfaces(('donate',))
        return
    if os.environ.get('CAPTURE_WIDGET_DIAGNOSTIC') == '1':
        verify = os.environ.get('CAPTURE_WIDGET_VERIFY') == '1'
        replay = os.environ.get('CAPTURE_E59_WIDGET_REPLAY') == '1'
        if verify or replay:
            if MODE == 'light':
                widget_inventory_and_update(w,h,diagnostic=True,widget_label='data overview (4×2)',key='overview-4x2',set_test_plan=False,inventory_all=True)
                reset_launcher()
                widget_inventory_and_update(w,h,diagnostic=True,widget_label='data numbers (4×1)',key='numbers-4x1',set_test_plan=False)
            if verify:
                with open(os.path.join(OUT,f'uimode-{MODE}.txt'),'w') as f:
                    f.write(shell('cmd uimode night'))
                    f.write(shell('dumpsys uimode'))
                test_hidden_surfaces(('wall','contributors'))
        else:
            widget_inventory_and_update(w,h,diagnostic=True)
        return
    if os.environ.get('CAPTURE_POSTFIX') == '1':
        if MODE == 'light':
            widget_inventory_and_update(w,h,diagnostic=True)
        else:
            change_plan(w,h,13)
        test_hidden_surfaces(('wall', 'limit', 'contributors'))
        return
    if os.environ.get("CAPTURE_E44") == "1":
        e44_surfaces(w, h, final=os.environ.get("CAPTURE_E46") == "1")
        return
    if os.environ.get("CAPTURE_SUBPAGES") == "1":
        subpage_pass(w, h)
        return
    folded_home = os.environ.get("CAPTURE_FOLDED_HOME") == "1"
    combined = os.environ.get("CAPTURE_COMBINED") == "1"
    titles = os.environ.get("CAPTURE_TITLES") == "1"
    if folded_home or titles or os.environ.get("CAPTURE_CHART", "1") != "0":
        if not home_ready():
            print("Home not verified after startup; retrying the normal launcher once", flush=True)
            if open_app(tries=1) and not home_ready():
                walk_onboarding(max_steps=5)
        if not home_ready():
            note_missing(f"Home in {MODE} (could not verify the main screen after retry)")
            shot("home-precondition-missing")
            return
    shot_screen("screen-home")
    activity_top(f"home-{MODE}")
    if folded_home or (combined and MODE == "light"):
        if combined:
            # Fold first without sending the hero card all the way off the screen.
            shell(f"input swipe {int(w * 0.5)} {int(h * 0.68)} {int(w * 0.5)} {int(h * 0.56)} 500")
            time.sleep(1.5)
        else:
            scroll_home(w, h)
        if focused_package() == PKG and (find_norm("week's overview") or home_ready()):
            shot("screen-home-scrolled")
        else:
            note_missing("folded Home (app screen not verified after scroll)")
        if folded_home:
            return
        scroll_home(w, h)
        if focused_package() == PKG and (find_norm("week's overview") or home_ready()):
            shot("screen-home-scrolled-farther")
        else:
            note_missing("farther-scrolled Home (app screen not verified)")
    if combined or titles:
        # Capture the redesigned tab first, so a failed chart seed won't lose this evidence.
        baseline_app_usage_pass(w, h)
        if titles:
            # App usage was opened from an untouched Home, so its own bar starts expanded. Home's
            # expanded frame is already captured above; this goes back to Home and folds it to read
            # the same toolbar's collapsed title, which is the one App usage just showed.
            if not tap_bottom_tab(0, pause=3.0) or not home_ready():
                note_missing(f"folded Home in {MODE} (could not return to Home from App usage)")
            else:
                shell(f"input swipe {int(w * 0.5)} {int(h * 0.68)} {int(w * 0.5)} {int(h * 0.56)} 500")
                time.sleep(1.5)
                if focused_package() == PKG and (find_norm("week's overview") or home_ready()):
                    shot("screen-home-scrolled")
                else:
                    note_missing(f"folded Home in {MODE} (app screen not verified after scroll)")
            return
        if not home_ready() and (not tap_bottom_tab(0, pause=3.0) or not home_ready()):
            note_missing("chart (could not return to Home from App usage)")
            return

    # --- the home chart, fully in frame ----------------------------------
    # One run, one job: CAPTURE_CHART=0 leaves the chart out but keeps the tab walk.
    if os.environ.get("CAPTURE_CHART", "1") == "0":
        print("chart pass skipped: CAPTURE_CHART=0", flush=True)
    else:

        shell(f"input swipe {int(w * 0.5)} {int(h * 0.70)} {int(w * 0.5)} {int(h * 0.35)} 400")
        time.sleep(2.0)
        dismiss_sheets()
        shot_screen("screen-home-chart")

        # --- the same chart with seeded data ---------------------------------
        # Force-stop and launch together, then check whether MainActivity received the extra.
        seed_ts = shell("date '+%m-%d %H:%M:%S.000'").strip()
        print("chart seed launch at", seed_ts, flush=True)
        launch = adb("shell", f"am start -S -W -n {LAUNCH} "
                   "--es oneui_preview chart_seed")
        print("chart seed start:", launch.returncode, launch.stdout, launch.stderr, flush=True)
        time.sleep(5)
        # Don't take a seeded frame unless this launch was accepted and the extra reached MainActivity.
        def chart_log():
            full = adb("logcat", "-d", "-T", seed_ts).stdout or ""
            return "\n".join(line for line in full.splitlines()
                             if re.search(r"ChartSeed|MainActivityNav|NavOwner", line, re.IGNORECASE))

        seed_log = ""
        preview_values = []
        seed_values = []
        confirmed = False
        for _ in range(8 if launch.returncode == 0 else 1):
            seed_log = chart_log()
            preview_values = re.findall(r"MainActivityNav:\s+preview extra=(\S+)", seed_log)
            seed_values = re.findall(r"ChartSeed:\s+seed=(.*?)\s*$", seed_log, re.MULTILINE)
            confirmed = (launch.returncode == 0 and preview_values[-1:] == ["chart_seed"]
                         and seed_values[-1:] == ["14 values"])
            if confirmed:
                break
            time.sleep(1)
        if confirmed:
            dismiss_sheets()
            shell(f"input swipe {int(w * 0.5)} {int(h * 0.70)} {int(w * 0.5)} {int(h * 0.35)} 400")
            time.sleep(2)
            if chart_body_ready():
                shot("screen-home-chart-seeded")
            else:
                note_missing("seeded chart (fresh foreground UI tree lacks the weekly chart)")
                shot("chart-seeded-content-missing")
            seed_log = chart_log()
            shell(f"am start -S -W -n {LAUNCH} "
                  f"--es oneui_preview chart_seed_clear")
            time.sleep(2)
        else:
            note_missing(f"seeded chart (start exit={launch.returncode}, preview extra="
                         f"{preview_values[-1] if preview_values else 'not logged'}, "
                         f"ChartSeed={seed_values[-1] if seed_values else 'not logged'})")

        with open(os.path.join(OUT, f"logcat-chartseed-{MODE}.txt"), "w") as f:
            f.write(seed_log)
        print("chart seed log", MODE, len(seed_log), "bytes", flush=True)
        for line in seed_log.splitlines():
            if "ChartSeed" in line or "preview extra=" in line:
                print("  seed:", line, flush=True)

    # --- bottom navigation ------------------------------------------------
    # A chart run does not need the tab walk.
    if os.environ.get("CAPTURE_TABS", "1") == "0":
        print("tab walk skipped: CAPTURE_TABS=0", flush=True)
        v130_system_if_requested(w, h)
        dump_crash_log("end")
        dump_full_log(MODE)
        dump_warnings(MODE)
        activity_top(f"end-{MODE}")
        print("done", flush=True)
        return

    # (file name, bottom-bar label, text only that screen shows)
    tabs = [
        ("home", "home", "usage"),
        ("setup", "setup", "setup"),
        ("app-usage", "app usage", "filter"),
        ("diagnostics", "diagnostics", "current connection"),
    ]
    def screen_texts():
        return [label for label, _, _ in nodes() if len(label) > 2]

    for i, (name, label, marker) in enumerate(tabs):
        before = screen_texts()
        for attempt in range(3):
            # the label first, then the slot measured from the bar itself
            if attempt == 0 and tap_label(label, 2.6):
                pass
            else:
                tap_bottom_tab(i)
            time.sleep(3.0)   # the tab has to finish its transition before the dump
            dismiss_dialogs()
            after = screen_texts()
            # A tab that only changes the title leaves the same texts behind: compare the tree,
            # not the heading, or four different screens look like four captures of one.
            if after != before and (find_norm(marker) or attempt == 2):
                break
            print("the screen did not change after tapping", name,
                  "| marker", marker, "found:", bool(find_norm(marker)), file=sys.stderr, flush=True)
        texts = screen_texts()
        print("screen", name, "first texts:", " | ".join(texts[:5]), flush=True)
        shot_screen(f"screen-{name}")
        if name == "home" and focused_package() == PKG and find_norm("mobile data"):
            # Collapse the real app bar with a gesture in Home's scrolling content.
            for _ in range(2):
                shell(f"input swipe {int(w * 0.5)} {int(h * 0.78)} {int(w * 0.5)} {int(h * 0.30)} 450")
                time.sleep(1.5)
            if focused_package() == PKG:
                shot("screen-home-scrolled")
        if name == "app-usage":
            # the folded app bar and the list under it only show once the page is scrolled
            shell(f"input swipe {int(w * 0.5)} {int(h * 0.70)} {int(w * 0.5)} {int(h * 0.40)} 400")
            time.sleep(2.0)
            shot_screen("screen-app-usage-scrolled")

    # back to Setup, to prove the bar still navigates after a full round
    if tap_bottom_tab(1):
        time.sleep(3.0)
        texts = screen_texts()
        print("screen setup-again first texts:", " | ".join(texts[:5]), flush=True)
        shot_screen("screen-setup-again")

    # --- what the navigation actually did --------------------------------
    full = (subprocess.run(("adb", "logcat", "-d"), capture_output=True, check=False).stdout
            or b"").decode("utf-8", "replace")
    # Any tag the app logs under, not just one: a filter on a single tag hides the lines that
    # name the owner of a view.
    nav = "\n".join(line for line in full.splitlines()
                     if re.search(r"MainActivityNav|NavOwner|ChartSeed", line, re.IGNORECASE))
    with open(os.path.join(OUT, f"logcat-nav-{MODE}.txt"), "w") as f:
        f.write(nav)
    print("nav log", MODE, len(nav), "bytes", flush=True)
    for line in nav.splitlines()[:60]:
        print("  nav:", line, flush=True)

    # --- one app's detail sheet ------------------------------------------
    # On the app usage list, tap the first row that carries a usage figure, then check that the
    # tree actually changed: the old tap landed on the page and captured Diagnostics instead.
    if tap_label("app usage", 2.6):
        time.sleep(2.5)
        before = [label for label, _, _ in nodes()]
        row = None
        for label, x, y in nodes():
            if "mb" in label and len(label) < 40:
                row = (x, y)
                break
        if row:
            tap(row[0], row[1], 2.8)
        else:
            tap(w * 0.5, h * 0.34, 2.8)
        dismiss_dialogs()
        after = [label for label, _, _ in nodes()]
        if after != before:
            print("app detail first texts:", " | ".join(after[:5]), flush=True)
            shot_screen("screen-app-detail")
            shell("input keyevent KEYCODE_BACK")
            time.sleep(1.2)
        else:
            note_missing("the app detail sheet (the tap did not open anything)")

    # --- the diagnostics server sheet, the history and the delete sheet ---
    if tap_bottom_tab(3):
        if tap_label("server", 2.6):
            shot_screen("screen-diagnostics-server")
            shell("input keyevent KEYCODE_BACK")
            time.sleep(1.4)
        else:
            note_missing("a diagnostics server row")
        if tap_label("history", 2.6):
            # A fresh emulator has no history, which is itself the empty state worth seeing.
            shot_screen("screen-diagnostics-history")
            opened = False
            for label in ("delete", "remove", "clear", "clear history"):
                if tap_label(label, 2.6):
                    shot_screen("screen-delete-confirm")
                    shell("input keyevent KEYCODE_BACK")
                    time.sleep(1.4)
                    opened = True
                    break
            if not opened:
                note_missing("a delete action on the diagnostics history screen "
                             "(the history is probably empty on a fresh emulator)")
            shell("input keyevent KEYCODE_BACK")
            time.sleep(1.4)
        else:
            note_missing("the history row on the diagnostics screen")
        tap_bottom_tab(0)

    # --- settings, widget style, the slider, the theme sheet, updates ----
    # CAPTURE_SHEETS=0 keeps the run to the plain screens: the settings walk and the preview
    # restarts are what make it long, and they are worth a run of their own.
    if os.environ.get("CAPTURE_SHEETS", "1") == "0":
        print("settings walk and sheets skipped: CAPTURE_SHEETS=0", flush=True)
        dump_crash_log("end")
        dump_full_log(MODE)
        dump_warnings(MODE)
        activity_top(f"end-{MODE}")
        print("done", flush=True)
        return

    go_home()
    open_app()
    open_overflow()
    shot_screen("screen-overflow")
    if tap_label("settings", 2.6):
        shot_screen("screen-settings")
        if tap_label("widget style", 2.8):
            shot_screen("screen-widget-style")
            # the opacity slider sits below the first rows
            shell(f"input swipe {int(w * 0.5)} {int(h * 0.65)} {int(w * 0.5)} {int(h * 0.40)} 300")
            time.sleep(1.5)
            shot_screen("screen-widget-style-slider")
            if tap_label("theme", 2.6):
                shot_screen("screen-theme-sheet")
                shell("input keyevent KEYCODE_BACK")
                time.sleep(1.4)
            else:
                note_missing("the theme row on the widget style screen")
            shell("input keyevent KEYCODE_BACK")
            time.sleep(1.4)
        else:
            note_missing("the widget style row in settings")
        # --- the data warning slider and the exclude list's delete sheet --
        if tap_label("data warning", 2.6) or tap_label("data limit", 2.6):
            shot_screen("screen-data-warning")
            if tap_label("trigger", 2.6) or tap_label("set", 2.6):
                shot_screen("screen-data-warning-trigger")
                shell("input keyevent KEYCODE_BACK")
                time.sleep(1.2)
            else:
                note_missing("the data warning trigger row")
            shell("input keyevent KEYCODE_BACK")
            time.sleep(1.4)
        else:
            note_missing("the data warning row in settings")

        if tap_label("exclude", 2.6):
            shot_screen("screen-exclude-apps")
            if not tap_label("delete", 2.6):
                # selection mode usually needs a long press on a row first
                long_press(w * 0.5, h * 0.32)
                if not tap_label("delete", 2.6):
                    note_missing("the delete action in the exclude apps list")
            shot_screen("screen-exclude-delete")
            shell("input keyevent KEYCODE_BACK")
            time.sleep(1.4)
        else:
            note_missing("the exclude apps row in settings")

        if tap_label("updates", 2.6):
            shot_screen("screen-updates")
            shell("input keyevent KEYCODE_BACK")
            time.sleep(1.4)
        else:
            note_missing("the updates row in settings")
        shell("input keyevent KEYCODE_BACK")
        time.sleep(1.2)
    else:
        note_missing("the settings entry in the overflow menu")

    # --- the eight widgets, placed on the home screen --------------------
    # The widget phase is by far the slowest part (eight widgets, a launcher reset each time,
    # two themes) and it is not what a screens-and-sheets run is for. CAPTURE_WIDGETS=0 skips it.
    if os.environ.get("CAPTURE_WIDGETS", "1") == "0":
        print("widget phase skipped: CAPTURE_WIDGETS=0", flush=True)
        preview_pass()
        permission_pass()
        v130_system_if_requested(w, h)
        dump_crash_log("end")
        dump_full_log(MODE)
        dump_warnings(MODE)
        activity_top(f"end-{MODE}")
        print("done", flush=True)
        return

    resolve_launcher()
    widgets = [
        ("2x1-bar", "data plan bar (2\u00d71)"),
        ("2x2-bar", "data plan bar (2\u00d72)"),
        ("4x1-bar", "data plan bar (4\u00d71)"),
        ("4x2-bar", "data plan & chart (4\u00d72)"),
        ("2x1-numbers", "data numbers (2\u00d71)"),
        ("2x2-numbers", "data numbers (2\u00d72)"),
        ("4x1-numbers", "data numbers (4\u00d71)"),
        ("4x2-numbers", "data overview (4\u00d72)"),
    ]
    # widget text that only appears once the widget is really on the home screen
    placed_markers = ["mobile", "1.24 gb", "1.62 gb", "of 20 gb", "days left"]

    def widget_on_home():
        dump = " ".join(n[0] for n in nodes()).lower()
        return sum(1 for m in placed_markers if m in dump) >= 2

    for key, label in widgets:
        reset_launcher()
        go_home()
        # long press a band of the default home screen that holds no icon
        long_press(w * 0.5, h * 0.60)
        if not tap_label("widgets", 2.6):
            print("home-screen edit sheet did not open for", key, file=sys.stderr, flush=True)
            shot(f"widget-{key}--no-picker")
            continue
        if not tap_label("onedatamonitor", 2.6):
            for _ in range(5):
                shell(f"input swipe {int(w*0.5)} {int(h*0.78)} {int(w*0.5)} {int(h*0.30)} 300")
                time.sleep(1.0)
                if tap_label("onedatamonitor", 2.6):
                    break
        time.sleep(1.5)
        hit = find_norm(label)
        if not hit:
            for _ in range(3):
                shell(f"input swipe {int(w*0.5)} {int(h*0.75)} {int(w*0.5)} {int(h*0.40)} 300")
                time.sleep(1.0)
                hit = find_norm(label)
                if hit:
                    break
        if not hit:
            # Launcher3 puts one app's widgets in a horizontal strip
            for _ in range(4):
                shell(f"input swipe {int(w*0.85)} {int(h*0.45)} {int(w*0.15)} {int(h*0.45)} 400")
                time.sleep(1.0)
                hit = find_norm(label)
                if hit:
                    break
        if not hit:
            print("widget preview not found:", label, file=sys.stderr, flush=True)
            shot(f"widget-{key}--picker-preview-missing")
            shell("input keyevent KEYCODE_BACK")
            continue
        # the picker itself is evidence of the widget's new look even if the drag fails
        shot(f"picker-{key}")
        long_press(hit[0], hit[1], 1400)
        shell(f"input swipe {hit[0]} {hit[1]} {int(w*0.5)} {int(h*0.30)} 2200")
        time.sleep(3.0)
        shell("input keyevent KEYCODE_BACK")
        time.sleep(1.5)
        if widget_on_home():
            shot(f"home-widget-{key}")
        else:
            print("widget did not land on the home screen:", label, file=sys.stderr, flush=True)
            shot(f"home-widget-{key}--not-placed")

    preview_pass()
    permission_pass()

    # Last, because it leaves the app on the standalone screen: every other frame in this run
    # has already been taken by the time it opens.
    v130_system_if_requested(w, h)

    dump_crash_log("end")
    # The whole log of this theme, plus the lines that explain an empty screen.
    dump_full_log(MODE)
    dump_warnings(MODE)
    activity_top(f"end-{MODE}")
    print("done", flush=True)


def main():
    # One pass per theme: every screen is captured light and dark.
    wait_ready()
    prepare_emulator()
    themes = (("light", "no"), ("dark", "yes"))
    if ((os.environ.get("CAPTURE_WIDGET_DIAGNOSTIC") == "1" and os.environ.get("CAPTURE_WIDGET_VERIFY") != "1")
            or os.environ.get("CAPTURE_SUBPAGES_LIGHT_ONLY") == "1"
            or os.environ.get("CAPTURE_FOLDED_HOME") == "1"
            or (os.environ.get("CAPTURE_BASELINE_APP_USAGE") == "1"
                and os.environ.get("CAPTURE_BASELINE_LIGHT_ONLY") == "1")
            # The RTL pass leaves the app in Arabic, so it is a run of its own and stops at light.
            or os.environ.get("CAPTURE_V130_RTL") == "1"):
        themes = themes[:1]
    for mode, night in themes:
        globals()["MODE"] = mode
        # Don't let a previous activity or pending UI callback survive the theme flip.
        shell(f"am force-stop {PKG}")
        adb("logcat", "-b", "all", "-c")
        shell(f"cmd uimode night {night}")
        time.sleep(4)
        print("theme", mode, flush=True)
        try:
            capture_pass()
        finally:
            report_app_crashes(f"end-{MODE}")
            dump_full_log(f"end-{MODE}")
            if (os.environ.get("CAPTURE_COMBINED") == "1"
                    or os.environ.get("CAPTURE_APP_USAGE_ONLY") == "1"):
                # Preserve the original unfiltered dump, including events/system/crash buffers.
                raw = adb("logcat", "-b", "all", "-d", text=False)
                data = raw.stdout or b""
                full = data.decode("utf-8", "replace")
                with open(os.path.join(OUT, f"logcat-all-buffers-{MODE}.raw.log"), "wb") as f:
                    f.write(data)
                with open(os.path.join(OUT, f"logcat-all-buffers-{MODE}.txt"), "w", encoding="utf-8") as f:
                    f.write(full)
                print(f"all buffers {MODE}: exit={raw.returncode}, bytes={len(data)}", flush=True)
                nav = re.compile(r"AppDataUsageFragment|MainActivityNav|FragmentManager|InflateException|AndroidRuntime")
                nav_lines = [line for line in full.splitlines(keepends=True) if nav.search(line)]
                chart_lines = [line for line in full.splitlines(keepends=True) if "ChartSeed" in line]
                for name, lines in (("nav-diagnostics", nav_lines), ("chartseed-all", chart_lines)):
                    with open(os.path.join(OUT, f"logcat-{name}-{MODE}.txt"), "w") as f:
                        f.writelines(lines)
                    print(f"{name} {MODE}: {len(lines)} lines", flush=True)
                    for line in lines:
                        print(line.rstrip(), flush=True)
                counts = len(re.findall(r"MainActivityNav:\s+preview extra=chart_seed\s*$", full, re.MULTILINE))
                print(f"chart_seed preview observations {MODE}: {counts}", flush=True)
            lifecycle = adb("logcat", "-b", "events", "-d").stdout or ""
            with open(os.path.join(OUT, f"logcat-events-{MODE}.txt"), "w") as f:
                f.write(lifecycle)


if __name__ == "__main__":
    main()
