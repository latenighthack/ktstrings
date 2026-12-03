#!/usr/bin/env python3
"""Build and run the integration/qt fixture end to end.

1. ./gradlew -p integration/qt writeDesktopText collectKtstringsQt   (the plugin, compiler and runtime come from this repository
   through includeBuild, as in integration/apple; Kotlin resolves the shared cases to DesktopText JSON)
2. cmake configure/build integration/qt against the collected output exactly as ktstrings-qt/README.md documents
   (add_subdirectory runtime, ktstrings_qt_add_catalog, ktstrings_qt_add_qm with lrelease)
3. ctest: the shared cases resolve through the generated C++ accessors, the QML singleton and QtResolver.

Qt is found through --qt-prefix, $QT_PREFIX_PATH, `brew --prefix`, or `qmake6 -query QT_INSTALL_PREFIX`.
"""
import argparse
import os
import pathlib
import shutil
import subprocess
import sys

root = pathlib.Path(__file__).resolve().parent.parent
fixture = root / "integration" / "qt"
parser = argparse.ArgumentParser()
parser.add_argument("--qt-prefix", help="CMAKE_PREFIX_PATH entry for Qt 6 (default: auto-detect)")
parser.add_argument("--build-dir", type=pathlib.Path, default=fixture / "build" / "cmake")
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

run([str(root / "gradlew"), "-p", str(fixture), "writeDesktopText", "collectKtstringsQt", "--console=plain", "--max-workers=2"],
    cwd=root, check=True)

output = fixture / "build" / "outputs" / "ktstrings" / "qt"
for relative in ("runtime/CMakeLists.txt", "generated/AppleproofStrings.h", "appleproof_en.ts", "appleproof_ar.ts"):
    if not (output / relative).exists():
        sys.exit(f"collectKtstringsQt did not produce {relative}")

build = args.build_dir
if build.exists():
    shutil.rmtree(build)
configure = run(
    ["cmake", "-S", str(fixture), "-B", str(build), f"-DCMAKE_PREFIX_PATH={';'.join(prefixes)}", "-DCMAKE_BUILD_TYPE=Release"],
    capture_output=True)
sys.stdout.write(configure.stdout)
sys.stderr.write(configure.stderr)
if configure.returncode != 0:
    if "LinguistTools" in configure.stdout + configure.stderr and not args.require_lrelease:
        print("SKIPPED: lrelease (Qt6LinguistTools) not found; pass --require-lrelease to fail instead")
        sys.exit(0)
    sys.exit("cmake configure failed")

run(["cmake", "--build", str(build), "--parallel"], check=True)
test = run(["ctest", "--test-dir", str(build), "--output-on-failure", "-V"])
sys.exit(test.returncode)
