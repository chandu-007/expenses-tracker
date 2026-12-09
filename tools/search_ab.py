#!/usr/bin/env python3
"""Search A/B on the 100,000-entry dataset: cold-started app, tap the Search tab, type a query, read the Startup marks of that process.
usage: search_ab.py BASE_APK FINAL_APK [rounds=3] [per_round=8] [--tab X,Y] [--taps X,Y;X,Y...] [--final-taps X,Y;X,Y...] [--query TEXT]
  --tab         where the Activity tab is on this device (default 407,2175: read it from a screenshot when the screen differs)
  --via         a tab tapped first (Reports, e.g. 751,2160): Home's own bar opens Activity without the "search: tapped" mark (only the bar of the other tabs marks it),
                so with no --via every run lacks it and is dropped
  --taps        taps made in BOTH builds after the tab opens and before typing (Slice 144: both open on this month's list without the cursor, so the box is tapped first)
  --final-taps  taps made in the FINAL build only, after the tab opens and before typing: e.g. the dates chip and "All time" (Slice 142: Activity opens on this
                month, the base build on everything), so that both builds run the same query
Reports, per build: tab-to-composed (the page's first frame), tab-to-results (a list the page opens on, before anything is typed; none when it opens on the
start page) and typed-to-results (the last character typed to the first results after it)."""
import argparse, os, re, statistics, subprocess, sys, time

ADB = os.path.expanduser("~/Library/Android/sdk/platform-tools/adb")
PKG = "app.expenses"; ACT = PKG + "/.MainActivity"

def adb(*a, check=True):
    r = subprocess.run([ADB, *a], capture_output=True, text=True)
    if check and r.returncode != 0: sys.exit(f"adb {a} failed: {r.stderr}")
    return r.stdout

def pid():
    o = adb("shell", "pidof", PKG, check=False).strip().split()
    return o[0] if o else None

def marks(p):
    out = []
    for line in adb("logcat", "-d", "-v", "threadtime", "-s", "Startup:I").splitlines():
        parts = line.split()
        if len(parts) > 6 and parts[2] == p:
            m = re.search(r"Startup\s*: (.+?) \+(\d+)ms", line)
            if m: out.append((m.group(1), int(m.group(2))))
    return out

def one(query, tab, taps, via=None):
    adb("shell", "am", "force-stop", PKG); time.sleep(1.2)
    adb("shell", "am", "start", "-n", ACT); time.sleep(3.5)
    p = pid()
    if via: adb("shell", "input", "tap", *via); time.sleep(3.0)   # another tab first, so that the tap on Activity is marked
    adb("shell", "input", "tap", *tab); time.sleep(2.0)   # the Search tab
    for x, y in taps: adb("shell", "input", "tap", x, y); time.sleep(1.5)
    # a space must be sent as %s: "input text Merchant 17" through the device's shell types "Merchant" alone (every earlier A/B timed the search for "Merchant")
    adb("shell", "input", "text", query.replace(" ", "%s")); time.sleep(2.5)
    m = marks(p)
    tapped = next((t for n, t in m if n == "search: tapped"), None)
    composed = next((t for n, t in m if n == "search: composed"), None)
    inputs = [t for n, t in m if n == "search: input"]
    results = [t for n, t in m if n == "search: results"]
    if tapped is None or composed is None or not inputs or not results: return None
    first_in = inputs[0]
    last_in = inputs[-1]
    opened = [t for t in results if t < first_in]
    after = [t for t in results if t >= last_in]
    return composed - tapped, (opened[0] - tapped) if opened else None, (after[0] - last_in) if after else None

def med(xs): return f"{statistics.median(xs):.0f} ms (range {min(xs)}-{max(xs)}, n={len(xs)})" if xs else "none"

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("base"); ap.add_argument("final")
    ap.add_argument("rounds", nargs="?", type=int, default=3); ap.add_argument("per", nargs="?", type=int, default=8)
    ap.add_argument("--tab", default="407,2175"); ap.add_argument("--via", default=""); ap.add_argument("--taps", default=""); ap.add_argument("--final-taps", default=""); ap.add_argument("--query", default="Merchant 17")
    a = ap.parse_args()
    tab = a.tab.split(",")
    via = a.via.split(",") if a.via else None
    final_taps = [t.split(",") for t in a.final_taps.split(";") if t]
    both_taps = [t.split(",") for t in a.taps.split(";") if t]
    res = {"base": ([], [], []), "final": ([], [], [])}
    loads = []
    print("device:", adb("shell", "getprop", "ro.product.model").strip(), "| Android", adb("shell", "getprop", "ro.build.version.release").strip(), "| query", repr(a.query), "| final taps", final_taps, "| taps", both_taps)
    for r in range(a.rounds):
        for name, apk in (("base", a.base), ("final", a.final)) if r % 2 == 0 else (("final", a.final), ("base", a.base)):
            adb("install", "-r", "-d", apk); time.sleep(2)
            taps = (final_taps if name == "final" else []) + both_taps
            for _ in range(2): one(a.query, tab, taps, via)   # dropped: first runs after an install are cold in other ways
            l0 = os.getloadavg()[0]
            got = 0
            for _ in range(a.per * 2):
                if got >= a.per: break
                v = one(a.query, tab, taps, via)
                if v and v[2] is not None:
                    res[name][0].append(v[0]); res[name][2].append(v[2])
                    if v[1] is not None: res[name][1].append(v[1])
                    got += 1
            loads.append((r, name, l0, os.getloadavg()[0]))
            print(f"round {r+1} {name}: open {res[name][0][-got:]}  opened-on-results {res[name][1][-got:]}  search {res[name][2][-got:]}  load {l0:.1f}->{os.getloadavg()[0]:.1f}", flush=True)
    for name in ("base", "final"):
        o, opened, s = res[name]
        print(f"{name}: tab-to-composed median {med(o)}; tab-to-results {med(opened)}; typed-to-results median {med(s)}")
    print("host load (1-min) per phase:", [(r + 1, n, round(a, 1), round(b, 1)) for r, n, a, b in loads])

main()
