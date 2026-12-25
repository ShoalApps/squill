#!/usr/bin/env python3
"""
Uses the app the way a person would, on an emulator, starting from an old version with notes in it.
It runs on the very file that will be released, because shrinking can break an app that passes every other test.
Usage: python3 ci/phone_test.py OLD.apk NEW.apk
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = "io.github.shoalapps.squill"
VAULT = f"/data/data/{PKG}/files/vault"
SHOTS = Path("shots")
SHOTS.mkdir(exist_ok=True)


def adb(*args, timeout=90, check=False):
    r = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout, errors="replace")
    if check and r.returncode:
        raise SystemExit(f"adb {' '.join(args)} failed: {r.stdout}{r.stderr}")
    return r.stdout + r.stderr


def shell(command, **kw):
    return adb("shell", command, **kw)


def shot(name):
    n = len(list(SHOTS.glob("*.png"))) + 1
    with open(SHOTS / f"{n:02d}_{name}.png", "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=60)


def nodes():
    """Everything on the screen, as (text, description, class, (left, top, right, bottom))."""
    for _ in range(4):
        shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        try:
            root = ET.fromstring(shell("cat /sdcard/ui.xml"))
        except ET.ParseError:
            time.sleep(1)
            continue
        return [(n.get("text", ""), n.get("content-desc", ""), n.get("class", ""), tuple(map(int, re.findall(r"\d+", n.get("bounds", "[0,0][0,0]"))))) for n in root.iter("node")]
    return []


def match(label, starts, screen=None):
    same = (lambda s: s.startswith(label)) if starts else (lambda s: s == label)
    return [n for n in screen or nodes() if same(n[0]) or same(n[1])]


def find(label, starts=False, wait=20):
    end = time.time() + wait
    while True:
        screen = nodes()
        # A busy emulator makes other apps, such as its home screen, ask whether to wait for them.
        stuck = [t for t, _, _, _ in screen if t.endswith("isn't responding")]
        if stuck and not stuck[0].startswith(("CuttleNotes", "Squill")):
            left, top, right, bottom = next(b for t, _, _, b in screen if t == "Wait")
            shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
            time.sleep(3)
            end += 10
            continue
        found = match(label, starts, screen)
        if found:
            return found[0]
        if time.time() > end:
            shot("missing")
            on_screen = " | ".join(t or d for t, d, _, _ in nodes() if t or d)
            raise SystemExit(f'Expected "{label}" but the screen has: {on_screen}\n{crashes()}')
        time.sleep(1)


def tap(label, starts=False):
    left, top, right, bottom = find(label, starts)[3]
    shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
    time.sleep(1.2)


def type_text(words):
    shell("input text '" + words.replace(" ", "%s") + "'")
    time.sleep(1)


def hold(label, starts=False):
    left, top, right, bottom = find(label, starts)[3]
    x, y = (left + right) // 2, (top + bottom) // 2
    shell(f"input swipe {x} {y} {x} {y} 1000")
    time.sleep(1.2)


def graph_links():
    return int(re.search(r"and (\d+) links", find("Graph of", starts=True)[1]).group(1))


def hide_keyboard():
    # Back leaves the screen instead when there's no keyboard to hide.
    if "mInputShown=true" in shell("dumpsys input_method"):
        shell("input keyevent BACK")
        time.sleep(1.2)


def drag(label):
    left, top, right, bottom = find(label, starts=True)[3]
    w, h = right - left, bottom - top
    shell(f"input swipe {left + w // 4} {top + h // 3} {left + 3 * w // 4} {top + h // 2} 600")
    time.sleep(1.5)


def scroll_to(label):
    for _ in range(12):
        if match(label, False):
            return
        shell("input swipe 500 1500 500 800 300")
        time.sleep(1)
    find(label, wait=1)


def launch():
    shell(f"am start -W -n {PKG}/.MainActivity")
    time.sleep(3)


def restart():
    time.sleep(2)
    shell(f"am force-stop {PKG}")
    launch()


def read(name):
    return shell(f"cat '{VAULT}/{name}'")


def files():
    return shell(f"ls {VAULT}").split("\n")


def crashes():
    log = adb("logcat", "-d", "-b", "crash,main", "-v", "brief", timeout=120)
    lines = log.splitlines()
    out = []
    for i, line in enumerate(lines):
        if "FATAL EXCEPTION" in line and any(PKG in l for l in lines[i:i + 3]):
            out += lines[i:i + 60]
        elif re.search(r"(NoSuchMethodError|NoSuchFieldError|ClassNotFoundException|NoClassDefFoundError|SerializationException|UnsatisfiedLinkError)", line):
            out.append(line)
    return "\n".join(out)


def crashed():
    log = adb("logcat", "-d", "-b", "crash", "-v", "brief", timeout=120)
    return PKG in log


def done(what):
    shot(re.sub(r"\W+", "_", what.lower()))
    if crashed():
        raise SystemExit(f"The app crashed during: {what}\n{crashes()}")
    print(f"ok  {what}", flush=True)


def expect(condition, what):
    if not condition:
        shot("wrong")
        # Said in words too, as the log is quicker to reach than the pictures.
        screen = [n[0] or n[1] for n in nodes() if n[0] or n[1]]
        kept = shell(f"find /data/data/{PKG}/files -type f")
        raise SystemExit(f"Not true: {what}\nOn the screen: {screen}\nFiles: {kept}\n{crashes()}")


def main():
    old, new = sys.argv[1:]
    adb("root")
    time.sleep(3)
    adb("wait-for-device", timeout=120)
    adb("logcat", "-c")
    shell("settings put secure show_ime_with_hard_keyboard 0")

    # The old version, with something of every kind in it.
    adb("install", old, check=True)
    shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    launch()
    tap("Skip")
    tap("New note")
    tap("Note text")
    type_text("written in the old version")
    tap("Back")
    # The first save can take a moment on a busy emulator.
    end = time.time() + 20
    while "written in the old version" not in read("Untitled.md") and time.time() < end:
        time.sleep(1)
    expect("written in the old version" in read("Untitled.md"), "the old version saved the note")
    find("Untitled")
    for kind, canvas in (("New drawing", "Drawing canvas"), ("New painting", "Painting canvas")):
        tap("New checklist, drawing, painting or presentation")
        tap(kind)
        drag(canvas)
        time.sleep(2)
        tap("Back")
    tap("Reminders")
    tap("Jot down")
    tap("Reminder")
    type_text("from the old version")
    tap("Save")
    find("from the old version")
    time.sleep(2)
    before = {f: shell(f"md5sum '{VAULT}/{f}'") for f in files() if f.endswith((".md", ".svg", ".ora"))}
    expect(len(before) >= 5, f"the old version saved its files, got {sorted(before)}")
    done("old version filled in")

    # Updated in place, as a phone does it.
    adb("install", "-r", new, check=True)
    launch()
    find("Notes")
    tap("Notes")
    find("Untitled")
    after = {f: shell(f"md5sum '{VAULT}/{f}'") for f in before}
    expect(before == after, "updating leaves every file exactly as it was")
    tap("Untitled")
    find("written in the old version", starts=True)
    done("old note opens after the update")
    tap("Back")
    tap("Reminders")
    find("from the old version")
    done("old reminder is still there")
    tap("Notes")
    for label, canvas in (("Drawing", "Drawing canvas with 1"), ("Painting", "Painting canvas")):
        scroll_to(label)
        # The heading above the card is plural, so this is the card.
        tap(label)
        find(canvas, starts=True)
        done(f"old {label.lower()} opens after the update")
        tap("Back")

    # Making and changing things in the new version.
    restart()
    tap("New")
    tap("New note")
    tap("Note text")
    type_text("- [ ] milk")
    tap("Back")
    find("milk")
    tap("milk")
    find("1 of 1 done")
    expect("- [x] milk" in "".join(read(f) for f in files() if f.startswith("Untitled")), "ticking the card changes the file")
    restart()
    find("1 of 1 done")
    done("new note saves, ticks and reopens")

    tap("New")
    tap("New drawing")
    drag("Drawing canvas")
    find("Drawing canvas with 1", starts=True)
    done("drawing with ink")
    tap("Back")
    tap("New")
    tap("New painting")
    drag("Painting canvas")
    done("painting")
    tap("Back")
    tap("New")
    tap("New presentation")
    tap("Present")
    done("presenting slides")
    restart()
    expect(any(f.endswith(".deck") for f in files()), "the presentation was saved")
    expect(sum(f.endswith(".svg") for f in files()) == 2, "both drawings were saved")
    expect(sum(f.endswith(".ora") for f in files()) == 2, "both paintings were saved")

    # The locked vault: its own keys, encryption and saved format.
    tap("More")
    tap("Locked notes")
    tap("Password")
    type_text("correct horse")
    tap("Password again")
    type_text("correct horse")
    hide_keyboard()
    tap("Create locked vault")
    tap("New locked note")
    tap("Name")
    type_text("Secret")
    tap("Locked note text")
    type_text("only for me")
    hide_keyboard()
    tap("Back")
    find("Secret")
    restart()
    tap("More")
    tap("Locked notes")
    tap("Password")
    type_text("correct horse")
    hide_keyboard()
    tap("Unlock")
    find("Secret")
    done("locked note opens again with its password")

    # The graph, search and the outside of the app.
    restart()
    tap("Search")
    type_text("old version")
    find("Untitled")
    done("search")
    restart()
    tap("Graph")
    done("graph")
    links = graph_links()
    expect(links > 0, "the notes the app starts with are linked")
    left, top, right, bottom = find("Graph of", starts=True)[3]
    tap("Cut links")
    # Away from the sides, where a swipe means Back.
    # Where the notes settle isn't known here, so the cutter goes across and down until it catches a tentacle.
    cuts = [(left + 150, y, right - 150, y) for y in range(top + 200, bottom - 100, 150)] + [(x, top + 40, x, bottom - 40) for x in range(left + 150, right - 100, 150)]
    for cut in cuts:
        shell("input swipe %d %d %d %d 500" % cut)
        time.sleep(1.5)
        if graph_links() < links:
            break
    expect(graph_links() < links, "swiping across a tentacle cuts a link")
    shot("cut")
    tap("Undo")
    time.sleep(1.5)
    expect(graph_links() == links, "undo puts the link back")
    done("cutting links in the graph")

    restart()
    tap("Notes")
    kept = sorted(files())
    hold("Untitled")
    find("1 selected")
    tap("Select all")
    time.sleep(1)
    many = int(find("Stop selecting") and [n[0] for n in nodes() if n[0].endswith(" selected")][0].split()[0])
    expect(many > 5, f"everything is selected, got {many}")
    shot("selected")
    tap("Delete")
    find(f"{many} items moved to the trash")
    expect(not any(f.endswith((".md", ".svg", ".ora", ".deck")) for f in files()), "everything selected was deleted")
    tap("Undo")
    find("Untitled")
    time.sleep(1.5)
    expect(sorted(files()) == kept, "undo brings everything back")
    done("selecting, deleting and undoing")

    tap("Reminders")
    tap("Jot down")
    tap("Reminder")
    type_text("kettle in 2 minutes")
    # Neither the suggestion nor the keyboard is dealt with first: the time in the words counts, and Save is in reach.
    find("Will ring", starts=True)
    tap("Save")
    find("kettle")
    shell("input keyevent HOME")
    end = time.time() + 180
    while "kettle" not in shell("dumpsys notification --noredact"):
        expect(time.time() < end, "the reminder rings within three minutes")
        time.sleep(5)
    shell("cmd statusbar expand-notifications")
    time.sleep(2)
    done("reminder rings")
    shell("cmd statusbar collapse")

    launch()
    tap("Settings")
    scroll_to("Add widget to home screen")
    tap("Add widget to home screen")
    time.sleep(2)
    shot("widget_offer")
    tap("Add to home screen", starts=True) if match("Add to home screen", True) else tap("Add", starts=False)
    time.sleep(6)
    shell("input keyevent HOME")
    time.sleep(3)
    hosted = shell("dumpsys appwidget")
    expect(re.search(rf"id=\d+[\s\S]{{0,400}}{re.escape(PKG)}", hosted.split("Hosts:")[0].split("Widgets:")[-1]) is not None, "the widget is on the home screen")
    for _ in range(5):
        if match("CuttleNotes", False) and match("Jot down", False):
            break
        shell("input swipe 900 1200 150 1200 250")
        time.sleep(2)
    find("Jot down", wait=20)
    done("widget draws itself")
    print("Everything passed")


if __name__ == "__main__":
    main()
