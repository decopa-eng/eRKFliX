#!/usr/bin/env python3
"""The player's controls from a uiautomator dump: which are there, enabled, and where to tap.

ui.py <serial> [filter ...]    one line per node with an id, a description or a text:
                               enabled, centre x,y, id, description, text; with filters,
                               only the nodes that match one of them (one dump for all);
                               when none matches, tap the video to show the controls and look again
ui.py <serial> tap <filter>    tap the first node whose id, description or text contains <filter>;
                               when none is on screen, tap the video once to show the controls
                               and look again
ui.py <serial> scrub <file.png> drag along the seek bar for four seconds and take a screenshot
                               halfway: the trickplay preview should be in it (look at it)
ui.py <serial> seekbar <0..1>  tap the seek bar at that fraction of its length (shows the
                               controls first when needed)

The filter is a case-insensitive substring. Python 3, standard library only; needs `adb` on the
PATH. Controls that hide themselves are not in the dump: tap the video first (`input tap` away
from the centre, where the spinner and play button sit), then dump within a few seconds.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


def adb(serial, *args):
    return subprocess.run(
        ["adb", "-s", serial, *args], capture_output=True, check=True
    ).stdout


def nodes(serial):
    # exec-out keeps the XML off the device's storage and out of Git Bash's path rewriting.
    # While video plays, uiautomator often gives up waiting for an idle screen and prints no XML
    # at all: try again, and pause the player (`input keyevent 127`) when it keeps failing.
    for attempt in range(4):
        raw = adb(serial, "exec-out", "uiautomator", "dump", "/dev/tty")
        text = raw.decode("utf-8", "replace")
        if "<?xml" in text:
            break
    else:
        sys.exit("uiautomator gave no dump four times: pause the player and try again")
    text = text[text.find("<?xml") : text.rfind(">") + 1]
    for node in ET.fromstring(text).iter("node"):
        rid = node.get("resource-id", "").split(":id/")[-1]
        desc, label = node.get("content-desc", ""), node.get("text", "")
        if not (rid or desc or label):
            continue
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds", "[0,0][0,0]")))
        yield {
            "enabled": node.get("enabled") == "true",
            "x": (x1 + x2) // 2,
            "left": x1,
            "right": x2,
            "top": y1,
            "bottom": y2,
            "y": (y1 + y2) // 2,
            "id": rid,
            "desc": desc,
            "text": label,
        }


def show_controls(serial, found):
    """Tap the video at 85 % across and 40 % down: away from the play button and the spinner in
    the middle, the transport row, the seek bar, and the top edge, where a tap is taken as the
    start of a gesture and shows nothing."""
    view = next((n for n in found if n["id"] == "player_view"), None)
    # The view says what a tap does: "Hide player controls" means they are up already.
    if view is None or "hide" in view["desc"].lower():
        return
    # From the view's bounds, so the tap stays inside it in a split-screen pane too.
    x = view["left"] + (view["right"] - view["left"]) * 85 // 100
    y = view["top"] + (view["bottom"] - view["top"]) * 40 // 100
    adb(serial, "shell", "input", "tap", str(x), str(y))
    time.sleep(1)  # the controls fade in


def find_bar(serial):
    for attempt in range(2):
        found = list(nodes(serial))
        bar = next((n for n in found if n["id"] == "exo_progress"), None)
        if bar:
            return bar
        if attempt == 0:
            show_controls(serial, found)
    sys.exit("no seek bar on screen")


def matches(node, needle):
    needle = needle.lower()
    return any(needle in node[k].lower() for k in ("id", "desc", "text"))


def main():
    sys.stdout.reconfigure(encoding="utf-8")  # the Windows console code page mangles "·"
    args = sys.argv[1:]
    if not args or args[0] in ("-h", "--help"):
        sys.exit(__doc__)
    serial = args.pop(0)
    if args and args[0] == "scrub":
        if len(args) < 2:
            sys.exit(__doc__)
        bar = find_bar(serial)
        y, x1 = bar["y"], bar["left"] + (bar["right"] - bar["left"]) // 5
        x2 = bar["left"] + (bar["right"] - bar["left"]) * 7 // 10
        adb(serial, "shell", f"input swipe {x1} {y} {x2} {y} 4000 & sleep 2.5; screencap -p /sdcard/pv-scrub.png; wait")
        with open(args[1], "wb") as out:
            out.write(adb(serial, "exec-out", "cat", "/sdcard/pv-scrub.png"))
        adb(serial, "shell", "rm", "/sdcard/pv-scrub.png")
        print(f"screenshot mid-scrub in {args[1]}: is there a preview above the seek bar?")
        return
    if args and args[0] == "seekbar":
        if len(args) < 2:
            sys.exit(__doc__)
        fraction = float(args[1])
        bar = find_bar(serial)
        # The right edge is outside the bar's bounds: keep 1.0 a pixel inside.
        x = bar["left"] + int((bar["right"] - 1 - bar["left"]) * min(max(fraction, 0.0), 1.0))
        adb(serial, "shell", "input", "tap", str(x), str(bar["y"]))
        print(f"tapped the seek bar at {fraction:.0%} ({x},{bar['y']})")
        return
    if args and args[0] == "tap":
        if len(args) < 2:
            sys.exit(__doc__)
        for attempt in range(2):
            found = list(nodes(serial))
            for node in found:
                if matches(node, args[1]):
                    adb(serial, "shell", "input", "tap", str(node["x"]), str(node["y"]))
                    print(f"tapped {node['id'] or node['desc'] or node['text']} at {node['x']},{node['y']}")
                    return
            if attempt == 0:
                show_controls(serial, found)
        sys.exit(f"nothing matches {args[1]!r} on screen")
    found = list(nodes(serial))
    if args and not any(matches(n, a) for n in found for a in args):
        show_controls(serial, found)
        found = list(nodes(serial))
    for node in found:
        if args and not any(matches(node, needle) for needle in args):
            continue
        state = "on " if node["enabled"] else "OFF"
        print(f"{state} {node['x']:>5},{node['y']:<5} {node['id']:<28} {node['desc']:<28} {node['text']}")


if __name__ == "__main__":
    main()
