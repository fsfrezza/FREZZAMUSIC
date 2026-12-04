"""Reject debuggable, unoptimized, or unsigned production artifacts."""
from pathlib import Path
import os
import subprocess
import sys

root = Path(os.environ["ANDROID_HOME"])
build_tools = sorted((root / "build-tools").glob("*/"), key=lambda p: [int(x) for x in p.name.split(".") if x.isdigit()])
tool_dir = build_tools[-1]
aapt = tool_dir / "aapt"
apksigner = tool_dir / "apksigner"

official = sys.argv[1:] == ["--official-frezzamusic"]
flavors = ("frezzamusic",) if official else ("frezzamusic", "solasias", "thefrezza")
for flavor in flavors:
    apk = Path(f"app/build/outputs/apk/{flavor}/release/app-{flavor}-release.apk")
    if not apk.is_file():
        raise SystemExit(f"Missing signed release APK: {apk}")
    signatures = subprocess.check_output([str(apksigner), "verify", "--verbose", "--print-certs", str(apk)], text=True)
    if official:
        fingerprints = [
            line.split(": ", 1)[1].strip().lower()
            for line in signatures.splitlines()
            if "certificate SHA-256 digest: " in line and line.startswith("Signer #")
        ]
        if fingerprints != ["6d9f57fa4b718bed6e24cf50b7b94466fecf34ec21ed49903259368bd701f87c"]:
            raise SystemExit("Signing certificate does not match the installed production app.")

    badging = subprocess.check_output([str(aapt), "dump", "badging", str(apk)], text=True)
    assert "application-debuggable" not in badging, "Release APK is debuggable"
    manifest = subprocess.check_output([str(aapt), "dump", "xmltree", str(apk), "AndroidManifest.xml"], text=True)
    assert ("fsfrezza.github.io" in manifest) == (flavor == "frezzamusic"), "Only FREZZAMUSIC should claim shared web links"
    mapping = Path(f"app/build/outputs/mapping/{flavor}Release/mapping.txt")
    assert mapping.is_file() and mapping.stat().st_size > 100, "Missing R8 mapping"
    assert any(
        "com.frezzamusic.app.data.LiveDriveCatalog -> " in line and not line.endswith("LiveDriveCatalog:")
        for line in mapping.read_text().splitlines()
    ), "Catalog class was not obfuscated"
    print(f"{flavor}: signed release APK, debug disabled and R8 mapping verified")
