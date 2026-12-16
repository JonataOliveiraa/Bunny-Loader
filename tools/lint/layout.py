import argparse
import os
import re
import subprocess
import sys
from collections import defaultdict

CODE_EXTENSIONS = {"cs", "kt", "java", "c", "cc", "cpp", "h", "hpp", "py", "js", "mjs", "ts", "sh"}
TYPE_NAMED_EXTENSIONS = {"cs", "kt", "java"}
SECOND_EXTENSIONS = {"g", "Designer", "d", "min", "test", "spec"}

ROOT_FILES = {
    ".gitattributes",
    ".gitignore",
    "README.md",
    "LICENSE.md",
    "CONTRIBUTING.md",
    "SECURITY.md",
    "PRIVACY.md",
    "THIRD_PARTY_NOTICES.md",
    "build.gradle.kts",
    "settings.gradle.kts",
    "gradle.properties",
    "gradlew",
    "gradlew.bat",
    "global.json",
}

SECRET_NAMES = [
    re.compile(r"\.(jks|keystore|p12|pfx|pem|key)$", re.I),
    re.compile(r"^keystore.*\.properties$", re.I),
    re.compile(r"^local\.properties$", re.I),
    re.compile(r"(token|webhook|secret|credential|password).*\.(txt|json|env)$", re.I),
    re.compile(r"^\.env(\..+)?$", re.I),
    re.compile(r"^id_(rsa|ed25519|ecdsa)$"),
]

SECRET_CONTENT = [
    ("GitHub token", r"(ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{36}"),
    ("GitHub token", r"github_pat_[A-Za-z0-9_]{40,}"),
    ("Discord webhook", r"discord(app)?\.com/api/webhooks/[0-9]{17,20}/[A-Za-z0-9_-]{60,}"),
    ("private key", r"-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    ("AWS key", r"AKIA[0-9A-Z]{16}"),
]


def git(*args):
    result = subprocess.run(["git", *args], capture_output=True)
    if result.returncode != 0:
        sys.exit("layout: git %s failed: %s" % (" ".join(args), result.stderr.decode(errors="replace").strip()))
    return result.stdout.decode("utf-8", errors="replace")


def tracked_files():
    return [p for p in git("ls-files", "-z").split("\0") if p]


def staged_files():
    out = git("diff", "--cached", "--name-status", "-z", "-M", "--diff-filter=ACR").split("\0")
    paths = []
    i = 0
    while i < len(out) - 1:
        status = out[i]
        if status.startswith(("R", "C")):
            paths.append(out[i + 2])
            i += 3
        else:
            paths.append(out[i + 1])
            i += 2
    return paths


def split_name(path):
    name = path.rsplit("/", 1)[-1]
    parts = name.split(".")
    if len(parts) < 3 or not parts[0] or parts[-1] not in CODE_EXTENSIONS:
        return None
    middle = parts[1:-1]
    if any(part in SECOND_EXTENSIONS for part in middle):
        return None
    return parts[0], middle, parts[-1]


def check_split_files(paths, all_paths):
    stems = defaultdict(int)
    for path in all_paths:
        directory, _, name = path.rpartition("/")
        parts = name.split(".")
        if len(parts) >= 2 and parts[-1] in CODE_EXTENSIONS:
            stems[(directory, parts[0], parts[-1])] += 1
    problems = []
    for path in paths:
        split = split_name(path)
        if not split:
            continue
        stem, middle, extension = split
        directory = path.rpartition("/")[0]
        if "TML" in middle or stems[(directory, stem, extension)] > 1:
            problems.append((path, "R1", "a part of %s; its code belongs in %s.%s" % (stem, stem, extension)))
        elif extension in TYPE_NAMED_EXTENSIONS:
            problems.append((path, "R1", "not a type name; name the file after the type it holds"))
    return problems


def check_root(paths):
    return [(p, "R3", "this file does not belong at the root") for p in paths if "/" not in p and p not in ROOT_FILES]


def check_secret_names(paths):
    problems = []
    for path in paths:
        name = path.rsplit("/", 1)[-1]
        if any(pattern.search(name) for pattern in SECRET_NAMES):
            problems.append((path, "R5", "the name looks like a secret; keep it outside the repository folder"))
    return problems


def check_secret_content_tree():
    problems = []
    for label, pattern in SECRET_CONTENT:
        result = subprocess.run(["git", "grep", "-nIE", "-e", pattern], capture_output=True)
        for line in result.stdout.decode("utf-8", errors="replace").splitlines():
            path, number, _ = line.split(":", 2)
            problems.append(("%s:%s" % (path, number), "R5", "looks like a %s" % label))
    return problems


def check_secret_content_staged():
    problems = []
    path = None
    number = 0
    patterns = [(label, re.compile(pattern)) for label, pattern in SECRET_CONTENT]
    for line in git("diff", "--cached", "-U0", "--no-color", "--no-ext-diff").splitlines():
        if line.startswith("+++ "):
            path = line[6:] if line.startswith("+++ b/") else None
        elif line.startswith("@@"):
            match = re.search(r"\+(\d+)", line)
            number = int(match.group(1)) if match else 0
        elif line.startswith("+") and path:
            for label, pattern in patterns:
                if pattern.search(line):
                    problems.append(("%s:%d" % (path, number), "R5", "looks like a %s" % label))
            number += 1
    return problems


def main():
    parser = argparse.ArgumentParser(description="Checks the repository layout rules in CONTRIBUTING.md.")
    parser.add_argument("--staged", action="store_true", help="check only what the next commit adds (the pre-commit hook)")
    args = parser.parse_args()

    os.chdir(git("rev-parse", "--show-toplevel").strip())
    all_paths = tracked_files()

    if args.staged:
        paths = staged_files()
        problems = check_split_files(paths, all_paths) + check_root(paths) + check_secret_names(paths) + check_secret_content_staged()
    else:
        problems = check_split_files(all_paths, all_paths) + check_root(all_paths) + check_secret_names(all_paths) + check_secret_content_tree()

    for where, rule, message in problems:
        print("%s: %s %s" % (where, rule, message))

    if problems:
        print("layout: %d problem(s), see \"Project layout\" in CONTRIBUTING.md" % len(problems))
        return 1
    return 0


sys.exit(main())
