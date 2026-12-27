"""A pretend second player on this PC, so one phone can be tested in a real duel.

    python scripts/pc_bot.py [seconds] [bot shoots this many ms after the bell, or 0 = never]

Start a duel on the phone first. The PC must be on the same Wi-Fi, or use the USB cable:
    adb forward tcp:5047 tcp:<port the app listens on>, then add 5047 as a third argument.
A fourth argument, like RUSTY, makes the bot open the picker, turn it there and press Play.
"""
import json
import socket
import sys
import threading
import time

LIMIT = float(sys.argv[1]) if len(sys.argv) > 1 else 40
SHOOT_MS = int(sys.argv[2]) if len(sys.argv) > 2 else 1500
ME = "pcbot"
t0 = time.perf_counter()
now = lambda: int(time.perf_counter() * 1000)
say = lambda *a: print(f"{time.perf_counter() - t0:6.2f}s", *a, flush=True)

USB = int(sys.argv[3]) if len(sys.argv) > 3 else 0
ear = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
ear.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
ear.bind(("", 47474))
ear.settimeout(8)
while not USB:
    data, addr = ear.recvfrom(1024)
    m = json.loads(data)
    if m.get("app") == "phone-duel-1":
        break
if USB:
    addr, m = ("127.0.0.1", 0), {"port": USB, "name": "phone over USB"}
say("found", m["name"], "at", addr[0], "port", m["port"])
s = socket.create_connection((addr[0], m["port"]), 5)
s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
lock = threading.Lock()
offset, best, trips, rnd = 0, 10**9, [], 0


def send(**k):
    with lock:
        s.sendall((json.dumps(k) + "\n").encode())


def pinger():
    while time.perf_counter() - t0 < LIMIT:
        send(k="ping", id=ME, t=now())
        time.sleep(0.06 if len(trips) < 20 else 2)


def later(host_t, f):
    threading.Timer(max(0, (host_t - offset - now()) / 1000), f).start()


MODES = ["STANDOFF", "QUICK", "FAKE", "RUSTY", "EYE", "NOON"]
PICK = sys.argv[4] if len(sys.argv) > 4 else None


def pick():
    """What a finger on a guest's phone would send."""
    goal, r = MODES.index(PICK), rnd
    for i in range(1, 11):
        send(k="ask", what="turn", id=ME, round=r, turn=goal * i / 10, moving=i < 10, spun=False, touch=1)
        time.sleep(0.07)
    time.sleep(1.6)
    send(k="ask", what="play", id=ME, round=r, mode=PICK)


reported = set()


def result(r, what, ms=0):
    if r == rnd and r not in reported:
        reported.add(r)
        say("bot reports", what, ms)
        curve = [v for at in range(-100, max(ms, 200), 50) for v in (at, -80 if at < ms * 0.5 else 3)]
        send(k="result", id=ME, round=r, what=what, ms=ms, side=4.0, up=3.0, curve=curve)


send(k="hello", id=ME, name="PC Bot")
threading.Thread(target=pinger, daemon=True).start()
s.settimeout(1)
buf = b""
while time.perf_counter() - t0 < LIMIT:
    try:
        d = s.recv(65536)
    except socket.timeout:
        continue
    if not d:
        say("host closed the connection")
        break
    buf += d
    *lines, buf = buf.split(b"\n")
    for m in map(json.loads, lines):
        k = m["k"]
        if k == "pong":
            back = now()
            trips.append(back - m["t"])
            if trips[-1] < best:
                best, offset = trips[-1], m["host"] - (m["t"] + back) // 2
            continue
        if k != "menu" or not m["moving"]:
            say(k, str({a: b for a, b in m.items() if a not in ("k", "results", "players")})[:150])
        rnd = m.get("round", rnd)
        if k == "end":
            say("RESULT", ", ".join(f"{r['id'] == ME and 'bot' or 'phone'} {r['what']} {r['ms']}" for r in m["results"]), "| won by", {"": "nobody", ME: "bot"}.get(m["winner"], "phone"), "| over", m["over"])
        if k == "lobby" and PICK and len(m["players"]) > 1:
            send(k="ask", what="open", id=ME, round=rnd, turn=0)
        elif k == "menu" and PICK and not m["by"]:
            threading.Thread(target=pick, daemon=True).start()
        if k == "round":
            send(k="ready", id=ME, round=rnd)
        elif k == "go" and SHOOT_MS:
            later(m["bell"] + SHOOT_MS, lambda r=rnd: result(r, "SHOT", SHOOT_MS))
        elif k == "first":
            result(rnd, "LATE")
if trips:
    q = sorted(trips)
    say(f"round trip ms: best {q[0]}, median {q[len(q) // 2]}, worst {q[-1]}, from {len(q)} pings")
s.close()
