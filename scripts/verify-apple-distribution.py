#!/usr/bin/env python3
"""Qualify actual generated Kotlin XCFrameworks through direct Xcode embedding."""
import argparse
import hashlib
import json
import pathlib
import plistlib
import shutil
import subprocess
import sys
import tempfile
import time

parser = argparse.ArgumentParser()
parser.add_argument("xcframework", type=pathlib.Path)
parser.add_argument("--kind", choices=["static", "dynamic"], required=True)
parser.add_argument("--simulator", help="Available iPhone simulator UDID; automatically selected when omitted")
parser.add_argument("--output", type=pathlib.Path, default=pathlib.Path("build/apple-distribution-proof"))
args = parser.parse_args()
if args.simulator is None:
    inventory = json.loads(subprocess.check_output(["xcrun", "simctl", "list", "devices", "available", "--json"]))
    choices = [device for runtime, devices in inventory["devices"].items() if "iOS" in runtime for device in devices if device.get("isAvailable", True)]
    assert choices, "Apple proof requires an available iOS simulator"
    args.simulator = next((device["udid"] for device in choices if "Basekit bindings acceptance" == device["name"]), choices[0]["udid"])
    print("Simulator:", [(runtime, device["name"]) for runtime, devices in inventory["devices"].items() for device in devices if device["udid"] == args.simulator], flush=True)
xcframework = args.xcframework.resolve()
output = args.output.resolve() / args.kind
output.mkdir(parents=True, exist_ok=True)
if xcframework.suffix == ".zip":
    extracted = output / "extracted"
    shutil.rmtree(extracted, ignore_errors=True)
    extracted.mkdir()
    subprocess.run(["ditto", "-x", "-k", str(xcframework), str(extracted)], check=True)
    candidates = list(extracted.glob("*.xcframework"))
    assert len(candidates) == 1, "Distribution ZIP must contain exactly one XCFramework"
    xcframework = candidates[0]

repository = pathlib.Path(__file__).resolve().parents[1]

def swift_literal(value):
    escapes = {"\\": "\\\\", '"': '\\"', "\n": "\\n", "\r": "\\r", "\t": "\\t"}
    return '"' + "".join(escapes.get(character, character) for character in value) + '"'

def shared_case_checks():
    """Swift assertions for every apple shared case, through resolve(text:preferences:)."""
    factories = {
        "welcome": lambda a: f"Messages.shared.welcome(name: {swift_literal(a[0])})",
        "items.count": lambda a: f"Messages.shared.itemsCount(count: {a[0]})",
        "reordered": lambda a: f"Messages.shared.reordered(name: {swift_literal(a[0])}, quantity: {a[1]})",
        "literal": lambda a: "Messages.shared.literal()",
        "$literalText": lambda a: f"LiteralText(text: {swift_literal(a[0])})",
    }
    cases = json.loads((repository / "integration/shared/cases.json").read_text())["cases"]
    selected = [case for case in cases if "apple" in case["platforms"]]
    required = {"welcome-second-preference", "welcome-translated-in-second-preference-only", "welcome-translated-in-neither-preference",
                "items-en-1234-ungrouped", "items-en-1234567-ungrouped", "items-en-2147483647-ungrouped",
                "items-ja-1234567-plain-digits", "items-ar-1234567-plain-digits",
                "welcome-special-characters", "reordered-he-1-omits-name", "reordered-he-2", "reordered-he-1234567-special-characters"}
    matching = {"welcome-iw-finds-he", "welcome-malformed-preference-uses-source", "welcome-malformed-preference-is-skipped", "welcome-extension-tag"}
    assert required | matching <= {case["id"] for case in selected}, "Required shared cases no longer list apple"
    lines = []
    for case in selected:
        message = factories[case["message"]](case["arguments"])
        preferences = ", ".join(swift_literal(preference) for preference in case["preferences"])
        expected = swift_literal(case.get("overrides", {}).get("apple", case["expected"]))
        lines.append(f'precondition(resolver.resolve(text: {message}, preferences: [{preferences}]) == {expected}, {swift_literal(case["id"])})')
        if len(case["preferences"]) == 1:
            lines.append(f'precondition(resolver.resolve(text: {message}, requestedLocale: {preferences}) == {expected}, {swift_literal(case["id"])})')
    lines.append('precondition(resolver.resolve(text: Messages.shared.welcome(name: "Ada"), preferences: []) == "Welcome, Ada")')
    lines.append('precondition(resolver.resolve(text: LiteralText(text: "historical literal"), preferences: ["fr"]) == "historical literal")')
    lines.append('_ = resolver.resolve(text: Messages.shared.welcome(name: "Ada"), preferences: Locale.preferredLanguages)')
    lines.append(f'print("KTSTRINGS_SHARED_CASES_PASS {len(selected)}")')
    return "\n".join(lines)

def run(*command, **kwargs):
    return subprocess.run([str(part) for part in command], check=True, **kwargs)

def resource_root(framework):
    return framework / "Versions/Current/Resources" if (framework / "Versions").exists() else framework

frameworks = sorted(xcframework.glob("*/Shared.framework"))
assert frameworks, "XCFramework has no framework slices"
expected = None
for framework in frameworks:
    if (framework / "Versions").exists():
        assert (framework / "Versions/Current").is_symlink(), "Versioned framework symlink was lost during archiving"
        assert (framework / "Resources").is_symlink(), "macOS Resources symlink was lost during archiving"
    resources = resource_root(framework)
    with (resources / "Info.plist").open("rb") as stream:
        info = plistlib.load(stream)
    assert info["CFBundleIdentifier"] == "com.example.Shared"
    assert info["CFBundleDevelopmentRegion"] == "en"
    assert set(info["CFBundleLocalizations"]) == {"en", "fr", "ar", "ru", "ja", "en-GB", "he"}
    contents = {str(file.relative_to(resources)): hashlib.sha256(file.read_bytes()).hexdigest() for file in resources.glob("*.lproj/*")}
    assert len(contents) == 14, f"Missing resources in {framework}"
    if expected is None:
        expected = contents
    assert contents == expected, "Device, simulator and macOS translation contents differ"
    symbols = run("nm", framework / "Shared", stdout=subprocess.PIPE).stdout.decode()
    assert "ktstrings_appleproof_items_count" in symbols, "Native helper absent from Kotlin framework"

swift = r'''import UIKit
import SwiftUI
import Shared
// A Release build traps a failed Swift.precondition without any message, so name the failing check on the console first.
func precondition(_ condition: @autoclosure () -> Bool, _ message: String = "", line: UInt = #line) {
    if !condition() {
        print("KTSTRINGS_CHECK_FAILED App.swift:\(line) \(message)")
        exit(1)
    }
}
@main final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        setbuf(stdout, nil) // keep what was printed if the app dies
        print("KTSTRINGS_APP_LAUNCHED")
        let resolver = AppleMessagesResolver(bundlePath: nil)
        let greeting = Messages.shared.welcome(name: "Ada")
        precondition(resolver.resolve(text: greeting, requestedLocale: "fr-CA") == "Bienvenue, Ada")
        precondition(resolver.resolve(text: greeting, requestedLocale: " fr ") == "Bienvenue, Ada")
        precondition(resolver.resolve(text: greeting, requestedLocale: "fr-CA-u-nu-latn") == "Bienvenue, Ada")
        precondition(resolver.resolve(text: greeting, requestedLocale: "ar") == "Welcome, Ada")
        precondition(resolver.resolve(text: greeting, requestedLocale: "en-GB") == "Hello, Ada")
        precondition(resolver.resolve(text: Messages.shared.itemsCount(count: 23), requestedLocale: "ru").hasSuffix("несколько"))
        precondition(resolver.resolve(text: Messages.shared.itemsCount(count: 12), requestedLocale: "ru").hasSuffix("много"))
        precondition(resolver.resolve(text: Messages.shared.itemsCount(count: 1), requestedLocale: "ja").hasSuffix("個"))
        let overridden = AppleMessagesResolver(bundlePath: Bundle.main.privateFrameworksPath! + "/Shared.framework")
        precondition(overridden.resolve(text: greeting, requestedLocale: "en") == "Welcome, Ada")
        let plural = Messages.shared.itemsCount(count: 3)
        precondition(resolver.resolve(text: plural, requestedLocale: "en") == "3 items")
        precondition(resolver.resolve(text: plural, requestedLocale: "ar").hasSuffix("قليل"))
        precondition(resolver.resolve(text: LiteralText(text: "historical literal"), requestedLocale: "ar") == "historical literal")
        let label = UILabel()
        label.text = resolver.resolve(text: greeting, requestedLocale: "en")
        precondition(label.text == "Welcome, Ada")
        label.text = resolver.resolve(text: greeting, requestedLocale: "fr")
        precondition(label.text == "Bienvenue, Ada")
        let heading = LocalizedHeading(message: greeting, resolver: resolver)
        let hosting = UIHostingController(rootView: heading.environment(\.locale, Locale(identifier: "en")))
        window = UIWindow(frame: UIScreen.main.bounds)
        window!.rootViewController = hosting
        window!.makeKeyAndVisible()
        let english = hosting.sizeThatFits(in: CGSize(width: 1000, height: 1000))
        hosting.rootView = heading.environment(\.locale, Locale(identifier: "fr"))
        hosting.view.setNeedsLayout()
        hosting.view.layoutIfNeeded()
        let french = hosting.sizeThatFits(in: CGSize(width: 1000, height: 1000))
        precondition(english.width > 0 && french.width > english.width, "SwiftUI did not react to its locale environment")
        precondition(heading.message === greeting, "Locale change replaced the reference")
__SHARED_CASE_CHECKS__
        print("KTSTRINGS_UIKIT_SWIFTUI_IOS_PASS")
        print("KTSTRINGS_APPLE_SIMULATOR_PASS")
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { exit(0) }
        return true
    }
}
'''
(output / "App.swift").write_text(swift.replace("__SHARED_CASE_CHECKS__", shared_case_checks()))
ui_sample = repository / "integration/apple/LocalizedHeading.swift"
shutil.copy2(ui_sample, output / "LocalizedHeading.swift")
(output / "project.yml").write_text(f'''name: KtstringsAppleProof
options:
  deploymentTarget:
    iOS: "15.0"
targets:
  Proof:
    type: application
    platform: iOS
    sources: [App.swift, LocalizedHeading.swift]
    settings:
      base:
        PRODUCT_BUNDLE_IDENTIFIER: com.example.ktstrings.appleproof
        GENERATE_INFOPLIST_FILE: YES
        CODE_SIGNING_ALLOWED: NO
    dependencies:
      - framework: {xcframework}
        embed: true
        codeSign: true
''')
run("xcodegen", "generate", "--spec", output / "project.yml", "--project", output)
project = output / "KtstringsAppleProof.xcodeproj"
derived = output / "DerivedData"
run("xcodebuild", "-project", project, "-scheme", "Proof", "-configuration", "Release", "-sdk", "iphonesimulator", "-destination", f"id={args.simulator}", "-derivedDataPath", derived, "build", stdout=(output / "simulator-build.log").open("w"), stderr=subprocess.STDOUT)
app = derived / "Build/Products/Release-iphonesimulator/Proof.app"
embedded = app / "Frameworks/Shared.framework"
assert embedded.is_dir(), "Xcode failed to embed resource-bearing framework"
assert (embedded / "en.lproj/Ktstrings_appleproof.stringsdict").is_file()
if args.kind == "static":
    if (embedded / "Shared").exists():
        # Xcode 26 injects a codeless dylib stub after removing the static archive.
        stub_symbols = run("nm", embedded / "Shared", stdout=subprocess.PIPE).stdout
        assert b"ktstrings_appleproof" not in stub_symbols and b"Kotlin" not in stub_symbols, "Static framework implementation was incorrectly embedded"
    app_symbols = run("nm", app / "Proof", stdout=subprocess.PIPE).stdout
    assert b"ktstrings_appleproof" in app_symbols, "Static helper was not linked into application"
else:
    assert (embedded / "Shared").is_file()
if (embedded / "Shared").exists():
    run("codesign", "--force", "--sign", "-", embedded)
run("codesign", "--force", "--sign", "-", app)
run("codesign", "--verify", "--deep", "--strict", app)
run("xcrun", "simctl", "bootstatus", args.simulator, "-b")
run("xcrun", "simctl", "install", args.simulator, app)

def launch_app():
    """Launch with the console attached. Retries only while the app has not reported that it started: right after a
    first boot (CI runners) a launch can fail, hang or return without any app output. Once it has started, its result
    is final, so a failing check or a crash is never retried."""
    command = ["xcrun", "simctl", "launch", "--console", "--terminate-running-process", args.simulator, "com.example.ktstrings.appleproof"]
    for attempt in range(1, 4):
        try:
            result = subprocess.run(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=300)
            console, status = result.stdout, f"exit status {result.returncode}"
        except subprocess.TimeoutExpired as timeout:
            console, status = timeout.stdout or b"", "timed out"
        text = f"--- launch attempt {attempt}: {status}\n" + console.decode(errors="replace")
        print(text, flush=True)
        with (output / "simulator-launch.log").open("a") as log:
            log.write(text + "\n")
        if b"KTSTRINGS_APP_LAUNCHED" in console:
            break
        time.sleep(30)
    return console

def print_diagnostics(since):
    """What the simulator recorded about the app, for a launch that did not pass."""
    try:
        records = subprocess.run(["xcrun", "simctl", "spawn", args.simulator, "log", "show", "--last", "20m", "--style", "compact",
                                  "--predicate", 'process == "Proof" OR eventMessage CONTAINS "com.example.ktstrings.appleproof"'],
                                 stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=180).stdout.decode(errors="replace")
    except subprocess.TimeoutExpired:
        records = "log show timed out"
    (output / "simulator-system.log").write_text(records)
    print("\n".join(records.splitlines()[-200:]))
    for report in (pathlib.Path.home() / "Library/Logs/DiagnosticReports").glob("Proof*.ips"):
        if report.stat().st_mtime >= since:
            shutil.copy2(report, output / (report.stem + ".crash.log"))
            print(report.read_text(errors="replace")[:20000])

(output / "simulator-launch.log").unlink(missing_ok=True)
catalog = repository / "integration/apple/localization"
with tempfile.TemporaryDirectory(prefix="runtime-without-catalog-", dir=output) as hidden:
    moved = pathlib.Path(hidden) / "localization"
    if catalog.is_dir():
        catalog.rename(moved)
    try:
        started = time.time()
        console = launch_app()
    finally:
        if moved.is_dir():
            moved.rename(catalog)
if b"KTSTRINGS_APPLE_SIMULATOR_PASS" not in console:
    print_diagnostics(started)
assert b"KTSTRINGS_APPLE_SIMULATOR_PASS" in console, "Simulator did not prove native lookup"
assert b"KTSTRINGS_UIKIT_SWIFTUI_IOS_PASS" in console, "UIKit/SwiftUI did not prove locale updates"
assert b"KTSTRINGS_SHARED_CASES_PASS" in console, "Simulator did not run the apple shared cases"
archive = output / "Proof.xcarchive"
run("xcodebuild", "-project", project, "-scheme", "Proof", "-configuration", "Release", "-destination", "generic/platform=iOS", "-archivePath", archive, "archive", stdout=(output / "archive-build.log").open("w"), stderr=subprocess.STDOUT)
archived_app = archive / "Products/Applications/Proof.app"
archived_framework = archived_app / "Frameworks/Shared.framework"
assert (archived_framework / "en.lproj/Ktstrings_appleproof.stringsdict").is_file(), "Device archive lost translations"
if args.kind == "static" and (archived_framework / "Shared").exists():
    stub_symbols = run("nm", archived_framework / "Shared", stdout=subprocess.PIPE).stdout
    assert b"ktstrings_appleproof" not in stub_symbols and b"Kotlin" not in stub_symbols
if (archived_framework / "Shared").exists():
    run("codesign", "--force", "--sign", "-", archived_framework)
run("codesign", "--force", "--sign", "-", archived_app)
run("codesign", "--verify", "--deep", "--strict", archived_app)

macos = next(framework for framework in frameworks if "macos" in str(framework.parent))
native_swift = output / "main.swift"
native_swift.write_text(r'''import Foundation
import AppKit
import SwiftUI
import Shared
let resolver = AppleMessagesResolver(bundlePath: CommandLine.arguments[1])
let greeting = Messages.shared.welcome(name: "Ada")
let label = NSTextField(labelWithString: resolver.resolve(text: greeting, requestedLocale: "en"))
precondition(label.stringValue == "Welcome, Ada")
label.stringValue = resolver.resolve(text: greeting, requestedLocale: "fr-CA")
precondition(label.stringValue == "Bienvenue, Ada")
let heading = LocalizedHeading(message: greeting, resolver: resolver)
let hosting = NSHostingView(rootView: heading.environment(\.locale, Locale(identifier: "en")))
let english = hosting.fittingSize
hosting.rootView = heading.environment(\.locale, Locale(identifier: "fr"))
hosting.layoutSubtreeIfNeeded()
let french = hosting.fittingSize
precondition(english.width > 0 && french.width > english.width, "SwiftUI did not react to its locale environment")
precondition(heading.message === greeting, "Locale change replaced the reference")
__SHARED_CASE_CHECKS__
print("KTSTRINGS_APPKIT_SWIFTUI_MACOS_PASS")
print("KTSTRINGS_MACOS_PASS")
'''.replace("__SHARED_CASE_CHECKS__", shared_case_checks()))
native = output / "MacProof"
run("xcrun", "swiftc", "-F", macos.parent, "-framework", "Shared", "-Xlinker", "-rpath", "-Xlinker", macos.parent, native_swift, output / "LocalizedHeading.swift", "-o", native)
mac_launch = run(native, macos, stdout=subprocess.PIPE)
print(mac_launch.stdout.decode())
assert b"KTSTRINGS_APPKIT_SWIFTUI_MACOS_PASS" in mac_launch.stdout, "AppKit/SwiftUI did not prove locale updates"
assert b"KTSTRINGS_SHARED_CASES_PASS" in mac_launch.stdout, "macOS did not run the apple shared cases"
negative = output / "Negative.swift"
for call in ['Messages.shared.welcome(name: 42)', 'Messages.shared.welcome()']:
    negative.write_text('import Shared\nlet invalid = ' + call + '\n')
    result = subprocess.run(["xcrun", "swiftc", "-typecheck", "-F", str(macos.parent), str(negative)], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    assert result.returncode != 0, "Invalid Swift arguments unexpectedly compiled"
print(f"{args.kind} Kotlin XCFramework qualified: all slices, Swift typing, simulator, device archive, embedded binary policy, signatures, SwiftUI iOS/macOS, UIKit, AppKit")
