import os
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[3]
TEST = Path(__file__).resolve().parent
NATIVE = ROOT / "app/src/main/cpp"
OUT = ROOT / "build" / "texture-validation" / "native-test"
OUT.parent.mkdir(parents=True, exist_ok=True)
subprocess.run([
    os.environ.get("CXX", "g++"), "-std=c++20", "-Wall", "-Wextra", "-Werror",
    "-pthread", "-I", str(TEST / "host"), "-I", str(NATIVE),
    str(TEST / "native.cpp"), *sorted(str(path) for path in (TEST / "host").glob("*.cpp")),
    str(NATIVE / "content/textures/TexturePacks.cpp"), str(NATIVE / "content/textures/MinimapFrame.cpp"),
    "-o", str(OUT),
], check=True)
subprocess.run([str(OUT)], check=True)
