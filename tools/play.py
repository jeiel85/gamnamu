"""Catches persimmons by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
While a round runs the screen changes all the time, and a screen-reader dump (uiautomator) waits for a quiet second that never comes.
So a running round is read from what the debug build writes to the log (tag "gamnamu": "field x0 y0 x1 y1" (where the field is on the screen), "go",
"sec 42 503" once a second (seconds left, the basket's place in tenths of a hundredth of the field), "catch 1 12 4" (kind, score, row), "row 17", "sting 10",
"miss 0 3" (kind, the magpie's share), "over 57 41 9 2 17" (score, caught, left to the magpie, burrs, longest row), "again", "held", "goes"),
and the screen itself only where it stands still: before the start, while time waits to be sent on, behind the rules, after the end.
A touch takes the emulator about half a second, too slow to catch by sight: the script drags the basket to and fro and counts what the log says fell in.
"""
import queue, re, subprocess, sys, threading, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.gamnamu.debug"
OUT.mkdir(parents=True, exist_ok=True)
HAPPENED = ("go", "sec", "catch", "row", "sting", "miss", "over", "again", "held", "goes")
HINT, ON, RULES = "누른 채 좌우로 끌면", "누르면 이어서 가요", "감나무에서 감이"

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true") if PKG.endswith(".debug") else ""

class Log:
    """What the debug build says as it happens, each word with the moment it arrived here."""
    def __init__(self):
        subprocess.run(["adb", "logcat", "-c"], check=False, timeout=60)
        self.p = subprocess.Popen(["adb", "logcat", "-v", "raw", "-s", "gamnamu:D"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        self.q = queue.Queue(); self.all = []; self.box = None
        threading.Thread(target=self.read, daemon=True).start()
    def read(self):
        for line in self.p.stdout: self.q.put((time.time(), line.decode("utf-8", "replace").split()))
    def take(self, wait=0.0):
        """Takes in what was said since the last call; waits up to `wait` seconds for the first of it."""
        got = []
        try:
            got.append(self.q.get(timeout=wait) if wait > 0 else self.q.get_nowait())
            while True: got.append(self.q.get_nowait())
        except queue.Empty: pass
        for t, w in got:
            if not w: continue
            if w[0] == "field" and len(w) == 5: self.box = tuple(int(v) for v in w[1:])
            elif w[0] in HAPPENED: self.all.append((t, w))
    def said(self, word, since=0.0, until=None): self.take(); return [w for t, w in self.all if w[0] == word and t >= since and (until is None or t < until)]
    def wait(self, word, seconds, since):
        """The first time `word` is said after the moment `since`, waited for up to some seconds from now; None if it is not said."""
        end = time.time() + seconds
        while True:
            x = self.said(word, since)
            if x or time.time() >= end: return x[0] if x else None
            self.take(.3)

def screen(tries=4):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the orchard: it is told to wait. A screen that could not be read is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if m and tries: x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1); return screen(tries - 1)
    if "<node" not in xml and tries: time.sleep(.3); return screen(tries - 1)
    return xml
def tap(p, rest=.15): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(rest)
def check(ok, what, seconds=8):
    """ok may be a function: it is then asked again for a few seconds."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.4); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok:
        shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print("on the screen:", says(xml)[:30], "| saved:", saved(), "| the log's last words:", [" ".join(w) for t, w in log.all[-25:]], flush=True)
        raise SystemExit(what)
def nodes(xml):
    out = []
    for n in re.findall(r"<node [^>]*>", xml):
        words = re.search(r'content-desc="([^"]+)"', n) or re.search(r'text="([^"]+)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if words and b: out.append((words[1], tuple(int(v) for v in b.groups())))
    return out
def says(xml=None): return [w for w, b in nodes(xml or screen())]
def middle(b): return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
def find(words, xml=None, starts=False):
    b = next((b for w, b in nodes(xml or screen()) if (w.startswith(words) if starts else w == words)), None)
    return middle(b) if b else None
def named(words, xml=None, starts=False): return find(words, xml, starts) is not None
def grove(xml=None):
    """The orchard as a still screen tells it: the score, the seconds left, and which panel is up. None while it cannot be read."""
    xml = xml or screen(); g = {"xml": xml, "score": None, "secs": None, "panel": None}
    for w in says(xml):
        if x := re.fullmatch(r"점수 (\d+)", w): g["score"] = int(x[1])
        elif x := re.fullmatch(r"남은 시간 (\d+)초", w): g["secs"] = int(x[1])
        elif re.fullmatch(r"까치밥 \d+개", w): g["panel"] = "end"
        elif w.startswith(RULES): g["panel"] = "rules"
    return g if g["score"] is not None else None
def saved():
    """What is written down (the debug build only): the best score, rounds played to the end, the longest row."""
    b = re.search(r'name="best">1;(\d+);(\d+);(\d+)<', save()); return tuple(int(v) for v in b.groups()) if b else None
def start(fresh=False):
    """Opens the game, `fresh` with nothing written down at all (the debug build only). Gives the orchard as it came up."""
    sh("input keyevent 3"); time.sleep(.6); sh(f"am force-stop {PKG}")
    if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.gamnamu.ui.MainActivity --ei seed 7"); began = time.time(); g = grove()
    while not g:
        if time.time() - began > 40: check(False, "the orchard came up")
        time.sleep(1); g = grove()
    return g
def px(across):
    """A place across the field, in hundredths of it, as a place on the screen (at the height of the basket)."""
    b = log.box; return (b[0] + across * (b[2] - b[0]) / 100, b[1] + .7 * (b[3] - b[1]))
def drag(a, b, seconds=1.2):
    """Drags a finger across the field (the call returns when it is lifted)."""
    (x0, y0), (x1, y1) = px(a), px(b); sh(f"input swipe {int(x0)} {int(y0)} {int(x1)} {int(y1)} {int(seconds * 1000)}")
def baskets(since): return [int(w[2]) for w in log.said("sec", since)]

adb("install", "-r", DEBUG); log = Log(); WIDE, HIGH = (int(v) for v in re.search(r"(\d+)x(\d+)", sh("wm size")).groups())
g = start(fresh=True); shot("1-start"); log.take()
check(g["score"] == 0 and g["secs"] == 60 and g["panel"] is None and named(HINT, g["xml"], starts=True), "a new round waits: no points, a minute left")
check(log.box is not None and saved() is None, f"the field is told where it is ({log.box}), and nothing is written down yet")
HELP = find("놀이 방법", g["xml"])
tap(HELP); check(lambda: (grove() or {}).get("panel") == "rules", "the rules open"); shot("2-rules"); sh("input keyevent 4"); check(lambda: (lambda s: s is not None and s["panel"] is None and named(HINT, s["xml"], starts=True))(grove()), "back closes them")
tap(find("소리 끄기")); check(lambda: named("소리 켜기"), "the sound can be turned off"); g = start(); check(named("소리 켜기", g["xml"]), "and stays off"); tap(find("소리 켜기")); check(lambda: named("소리 끄기"), "and on again")
time.sleep(2); check(not log.said("go") and not log.said("sec"), "nothing runs before the first press")

# Off: the basket follows a finger dragged to the left, then to the right.
t0 = time.time(); drag(50, 8, 1.6); check(log.wait("go", 3, t0) is not None, "a press sets the round off"); time.sleep(1.1)
check(lambda: any(b < 300 for b in baskets(t0)), f"dragged to the left the basket went left (tenths, the middle is 500)")
t1 = time.time(); drag(10, 92, 1.8); time.sleep(1.1); check(lambda: any(b > 700 for b in baskets(t1)), f"dragged to the right it went right")
shot("3-playing")

# Out of sight time stands still, and it waits to be sent on when the orchard is back.
home = time.time(); sh("input keyevent 3"); away = time.time(); time.sleep(5); sh(f"am start -W -n {PKG}/com.jeiel85.gamnamu.ui.MainActivity"); time.sleep(2.5)
log.take(); during = [w for t, w in log.all if w[0] in ("sec", "catch", "miss", "sting", "over") and t > away + 1.5]; check(not during and log.said("held", home), f"nothing runs while the orchard is out of sight, nor when it is back ({during[:3]})")
g = grove(); shot("4-waiting"); check(g is not None and g["panel"] is None and named(ON, g["xml"]), "it waits where it was")
before = g["secs"]; time.sleep(2); check(lambda: (grove() or {}).get("secs") == before, "the clock stands while it waits")
t = time.time(); tap(px(50)); check(log.wait("goes", 4, t) is not None, "a press sends it on")
t = time.time(); tap(HELP); check(log.wait("held", 6, t) is not None, "opening the rules holds it"); check(lambda: (grove() or {}).get("panel") == "rules", "the rules open in the middle of a round"); opened = time.time(); time.sleep(3)
log.take(); check(not [w for a, w in log.all if w[0] == "sec" and a > opened + 1.2], "nothing runs behind the rules"); sh("input keyevent 4"); check(lambda: (lambda s: s is not None and s["panel"] is None and named(ON, s["xml"]))(grove()), "and it waits when they are closed")
t = time.time(); tap(px(50)); check(log.wait("goes", 4, t) is not None, "a press sends it on again")

# To and fro until the minute is over: what fell in, what the magpie got and what pricked is counted as it was told on the way.
n = 0
while not log.said("over", t0) and time.time() - t0 < 200: a = (20, 50, 80, 35, 65)[n % 5]; b = (50, 80, 35, 65, 20)[n % 5]; drag(a, b, 1.0); n += 1
over = log.wait("over", 5, t0); check(over is not None, f"the minute is over: {over}"); score, caught, share, stung, longest = (int(v) for v in over[1:])
catches = log.said("catch", t0); soft = sum(1 for w in catches if w[1] == "1"); rows = len(log.said("row", t0))
check(len(catches) == caught and len(log.said("miss", t0)) == share and len(log.said("sting", t0)) == stung and caught + share >= 55, f"{caught} caught, {share} left to the magpie, {stung} burrs: as they were told on the way")
# (How many a blind to-and-fro catches is not known before it has been run once: at least something must have fallen in.)
check(caught >= 1, f"something was caught: {caught}")
check(score <= caught + 2 * soft + 5 * rows and score >= caught + 2 * soft + 5 * rows - 2 * stung and longest <= caught, f"{score} points for {caught} fruits ({soft} soft), {rows} rows of ten and {stung} burrs")
secs = [int(w[1]) for w in log.said("sec", t0)]; check(secs == sorted(secs, reverse=True) and len(set(secs)) >= 55 and secs[-1] <= 1, f"the seconds were counted down: {secs[:3]} … {secs[-3:]}")
check(lambda: (grove() or {}).get("panel") == "end", "the end panel comes up"); g = grove(); shot("5-end")
check(named(f"{score}점", g["xml"]) and g["score"] == score and g["secs"] == 0 and named(f"받은 감 {caught}개 (홍시 {soft}개)", g["xml"]) and named(f"까치밥 {share}개", g["xml"]) and named(f"밤송이 {stung}번", g["xml"]) and named(f"가장 길게 이어 받은 감 {longest}개", g["xml"]) and named(f"최고 {score}점", g["xml"]) and not named("새 기록", g["xml"]), "the panel says how the round went; a first round beats nothing")
check(lambda: saved() == (score, 1, longest), f"written down")
# A press beside the panel does nothing any more.
t = time.time(); tap(px(15)); time.sleep(1.5); check(not [w for w in HAPPENED if w != "again" and log.said(w, t)] and (grove() or {}).get("panel") == "end", "after the end a press on the field does nothing")
t = time.time(); tap(find("다시 하기", g["xml"])); check(log.wait("again", 5, t) is not None, "again"); g = grove()
check(g is not None and g["panel"] is None and g["score"] == 0 and g["secs"] == 60 and named(HINT, g["xml"], starts=True) and named(f"최고 {score}", g["xml"]), "a new round waits, the best stays at the top")

# Other shapes of screen: opened anew in each, the field is whole on the screen and a new round waits.
def whole(what, wide, high):
    log.take(); log.box = None; g = start(); log.take(); b = log.box
    shot(what.replace(" ", "-")); check(b is not None and b[0] >= 0 and b[1] >= 0 and b[2] <= wide and b[3] <= high and b[2] - b[0] >= wide * .3 and g["panel"] is None and named(HINT, g["xml"], starts=True), f"{what}: the field is on the screen ({b}) and a round waits")
sh("wm size 720x1280; wm density 320"); time.sleep(2); whole("a small phone", 720, 1280)
sh("wm size reset; wm density reset; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); whole("on its side", HIGH, WIDE)
sh("settings put system user_rotation 0"); time.sleep(3); sh("settings put system font_scale 1.3"); time.sleep(2); whole("large letters", WIDE, HIGH)
sh("settings put system font_scale 1.0"); time.sleep(1); start(); log.take(); BOX = log.box

# The release build says nothing to the log: a round is set off, let run for a while, and held by the rules to read its clock.
adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.gamnamu"
g = start(); check(g["score"] == 0 and g["secs"] == 60 and named(HINT, g["xml"], starts=True), "the release build opens on a new round")
log.box = BOX; t = time.time(); drag(50, 20, 1.2); time.sleep(4); check(not [w for w in HAPPENED if log.said(w, t)], "the release build writes nothing to the log"); tap(find("놀이 방법", g["xml"])); check(lambda: (grove() or {}).get("panel") == "rules", "the release build's rules open in a round"); g = grove(); shot("9-release")
check(g["secs"] <= 56, f"the release build's clock runs: {g['secs']} seconds left")
# (Only this app's crashes: another app of the emulator may well have crashed meanwhile.)
crashes = adb("logcat", "-b", "crash", "-d"); bad = [l for l in crashes.splitlines() if "com.jeiel85.gamnamu" in l]
check(not bad, f"nothing crashed: {bad[:3]}")
print("all good", flush=True)
