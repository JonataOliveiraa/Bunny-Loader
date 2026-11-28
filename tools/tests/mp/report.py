import json
import sys
from pathlib import Path

OUT = Path(__file__).resolve().parents[1] / "out" / "mp"
FIELDS = ("checks", "pass", "fail", "skip")


def stamp_of(name):
    parts = name.rsplit("-", 2)
    return "-".join(parts[-2:]) if len(parts) == 3 else ""


def latest_runs(since=""):
    runs = {}
    for suite_dir in sorted(OUT.iterdir()):
        if not suite_dir.is_dir() or suite_dir.name.startswith("diag"):
            continue
        stamp = stamp_of(suite_dir.name)
        if stamp < since:
            continue
        for run_dir in suite_dir.iterdir():
            result = run_dir / "result.json"
            if not result.is_file():
                continue
            try:
                data = json.loads(result.read_text(encoding="utf-8"))
            except ValueError:
                continue
            name = run_dir.name
            retry = name.endswith("-retry")
            key = name[:-6] if retry else name
            order = (stamp, retry)
            if key not in runs or runs[key][0] < order:
                runs[key] = (order, suite_dir.name, data, retry)
    return runs


def main():
    since = sys.argv[1] if len(sys.argv) > 1 else ""
    runs = latest_runs(since)
    total = dict.fromkeys(FIELDS, 0)
    print("| Run | Suite | Status | Checks | Pass | Fail | Skip |")
    print("|---|---|---|---|---|---|---|")
    for key in sorted(runs):
        _, suite, data, retry = runs[key]
        row = [data.get(k, 0) if isinstance(data.get(k, 0), int) else 0 for k in FIELDS]
        for k, v in zip(FIELDS, row):
            total[k] += v
        status = data.get("status", "?") + (" (2nd try)" if retry else "")
        print(f"| {key} | {suite.rsplit('-', 2)[0]} | {status} | {row[0]} | {row[1]} | {row[2]} | {row[3]} |")
    print(f"| total | | | {total['checks']} | {total['pass']} | {total['fail']} | {total['skip']} |")


if __name__ == "__main__":
    main()
