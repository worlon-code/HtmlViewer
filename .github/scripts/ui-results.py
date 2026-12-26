"""Turns the raw output of `am instrument -r` into a Markdown table."""
import re
import sys

raw = open(sys.argv[1], encoding="utf-8", errors="replace").read()
rows = []
status, key = {}, None
for line in raw.splitlines():
    m = re.match(r"INSTRUMENTATION_STATUS: (\w+)=(.*)", line)
    if m:
        key = m.group(1)
        status[key] = m.group(2)
        continue
    m = re.match(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
    if m:
        code = int(m.group(1))
        if code != 1 and "test" in status:
            rows.append((status.get("class", "").split(".")[-1], status["test"], code,
                         status.get("stack", "")))
        status, key = {}, None
        continue
    if key:
        status[key] += "\n" + line

names = {0: "pass", -1: "FAIL (error)", -2: "FAIL", -3: "ignored", -4: "skipped"}
good = sum(1 for r in rows if r[2] == 0)
bad = [r for r in rows if r[2] in (-1, -2)]
finished = re.search(r"INSTRUMENTATION_CODE: -1", raw) is not None

with open(sys.argv[2], "w", encoding="utf-8") as f:
    f.write(f"## UI tests: {good} passed, {len(bad)} failed, {len(rows)} run\n\n")
    if not finished:
        f.write("**The run stopped before the end.**\n\n")
    f.write("| Screen | Test | Result | Reason |\n|---|---|---|---|\n")
    for cls, test, code, stack in rows:
        # The first lines say what was missing and what was on the screen instead.
        said = stack.strip().split("\n\tat ")[0]
        reason = " ".join(said.split())[:700].replace("|", "\\|")
        f.write(f"| {cls} | {test.replace('_', ' ')} | {names.get(code, code)} | {reason} |\n")
sys.exit(1 if bad or not finished or not rows else 0)
