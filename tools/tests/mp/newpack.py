import json, sys, uuid
from pathlib import Path
here = Path(__file__).parent
name, ident, title = sys.argv[1], sys.argv[2], sys.argv[3]
d = here / name / "src"
d.mkdir(parents=True, exist_ok=True)
m = here / name / "manifest.json"
if not m.exists():
    m.write_text(json.dumps({"uid": str(uuid.uuid4()), "id": ident, "name": f"Test: {title}", "version": "1.0.0", "author": "test",
        "category": "Utilidade", "summary": title, "description": "Multiplayer test pack built on tools/tests/mp/kit; run by tools/tests/mp/mp.py.",
        "updated": "2026-11-27", "blVersion": 3, "gameVersion": [301720, 301720], "dependencies": []}, indent=2) + "\n", encoding="utf-8")
(d / f"{ident}.csproj").write_text((here / "csproj.template").read_text(encoding="utf-8"), encoding="utf-8")
print(json.loads(m.read_text())["uid"])
