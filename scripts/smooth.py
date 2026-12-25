"""Frame times from a saved `dumpsys gfxinfo`, one line."""
import re, sys
name = sys.argv[1]; t = open(f"runs/smooth/{name}.txt", encoding="utf-8", errors="ignore").read()
g = lambda p: (re.search(p, t) or [0, "?"])[1]
print(f"{name:8} frames", g(r"Total frames rendered: (\d+)"), "| ms per frame: half under", g(r"50th percentile: (\d+)"), ", 90% under", g(r"90th percentile: (\d+)"), ", 99% under", g(r"99th percentile: (\d+)"),
      "| graphics chip half", g(r"50th gpu percentile: (\d+)"), ", 90%", g(r"90th gpu percentile: (\d+)"), "| late", g(r"Janky frames: (\d+ \([^)]*\))"))
