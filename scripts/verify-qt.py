#!/usr/bin/env python3
"""Generate the Qt fixtures with Gradle, then build and run the ktstrings-qt Qt Test project against a real Qt.

Reports what ran and what was skipped (everything that needs lrelease skips when Qt6LinguistTools is missing).
Qt is found through --qt-prefix, $QT_PREFIX_PATH, `brew --prefix qtbase`, or `qmake6 -query QT_INSTALL_PREFIX`.
"""
import argparse
import filecmp
import os
import pathlib
import re
import shutil
import subprocess
import sys

root = pathlib.Path(__file__).resolve().parent.parent
parser = argparse.ArgumentParser()
parser.add_argument("--qt-prefix", help="CMAKE_PREFIX_PATH entry for Qt 6 (default: auto-detect)")
parser.add_argument("--build-dir", type=pathlib.Path, default=root / "build" / "qt-verify")
parser.add_argument("--require-lrelease", action="store_true", help="fail instead of skipping when lrelease is missing (CI)")
args = parser.parse_args()


def run(command, **kwargs):
    print("+", " ".join(str(c) for c in command), flush=True)
    return subprocess.run(command, text=True, **kwargs)


def capture(command):
    try:
        return subprocess.run(command, text=True, capture_output=True, check=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        return ""


def find_prefixes():
    if args.qt_prefix:
        return [args.qt_prefix]
    if os.environ.get("QT_PREFIX_PATH"):
        return os.environ["QT_PREFIX_PATH"].split(os.pathsep)
    prefixes = []
    # Homebrew links qtbase, qtdeclarative and qttools into one shared prefix; the per-formula prefixes hold one module each.
    brew = capture(["brew", "--prefix"])
    if brew and (pathlib.Path(brew) / "lib" / "cmake" / "Qt6").exists():
        prefixes.append(brew)
    for qmake in ("qmake6", "qmake"):
        prefix = capture([qmake, "-query", "QT_INSTALL_PREFIX"])
        if prefix:
            prefixes.append(prefix)
            break
    return prefixes


prefixes = find_prefixes()
if not prefixes:
    sys.exit("Qt 6 not found: pass --qt-prefix or set QT_PREFIX_PATH")

skipped = []

run([str(root / "gradlew"), ":ktstrings-compiler:generateQtTestFixtures", "--console=plain"], cwd=root, check=True)
fixtures = root / "ktstrings-compiler" / "build" / "qt-fixtures"

# The runtime copy shipped with the generated output must equal ktstrings-qt/ itself.
runtime = fixtures / "shop" / "qt" / "runtime"
for relative in ("CMakeLists.txt", "src/ktstrings/QtResolver.h", "src/ktstrings/QtResolver.cpp",
                 "src/ktstrings/LocaleSelection.h", "src/ktstrings/LocaleSelection.cpp"):
    if not filecmp.cmp(runtime / relative, root / "ktstrings-qt" / relative, shallow=False):
        sys.exit(f"generated runtime/{relative} differs from ktstrings-qt/{relative}")
print("generated runtime/ matches ktstrings-qt/")

build = args.build_dir
if build.exists():
    shutil.rmtree(build)
configure = run(
    ["cmake", "-S", str(root / "ktstrings-qt"), "-B", str(build),
     f"-DCMAKE_PREFIX_PATH={';'.join(prefixes)}", f"-DKTSTRINGS_FIXTURES={fixtures}", "-DCMAKE_BUILD_TYPE=Release"],
    capture_output=True)
sys.stdout.write(configure.stdout)
sys.stderr.write(configure.stderr)
if configure.returncode != 0:
    sys.exit("cmake configure failed")
has_lrelease = "lrelease (Qt6LinguistTools) not found" not in configure.stdout + configure.stderr
if not has_lrelease:
    if args.require_lrelease:
        sys.exit("lrelease not found and --require-lrelease was given")
    skipped.append("lrelease_clean and every .qm-based test in tst_catalog (lrelease / Qt6LinguistTools not found)")

run(["cmake", "--build", str(build), "--parallel"], check=True)
test = run(["ctest", "--test-dir", str(build), "--output-on-failure", "-V"], capture_output=True)
sys.stdout.write(test.stdout)
sys.stderr.write(test.stderr)
for line in test.stdout.splitlines():
    if re.match(r"\s*SKIP\s*:", line) and "lrelease" not in "".join(skipped):
        skipped.append(line.strip())
summary = re.findall(r"(\d+)% tests passed, (\d+) tests failed out of (\d+)", test.stdout)
print()
print("ctest:", summary[-1] if summary else "no summary")
print("skipped:", skipped if skipped else "nothing")
sys.exit(test.returncode)
