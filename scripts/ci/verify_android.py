import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import zipfile


ABIS = {"armeabi-v7a", "arm64-v8a", "x86_64"}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--variant", required=True, choices=["debug", "release"])
    parser.add_argument("--version", required=True)
    parser.add_argument("--build-number", required=True, type=int)
    parser.add_argument("--output", default="artifacts")
    args = parser.parse_args()
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    build_tools = sdk / "build-tools" / "37.0.0"
    windows = os.name == "nt"
    aapt = build_tools / ("aapt2.exe" if windows else "aapt2")
    apksigner = build_tools / ("apksigner.bat" if windows else "apksigner")
    folder = Path("androidApp/build/outputs/apk") / args.variant
    metadata = json.loads((folder / "output-metadata.json").read_text(encoding="utf-8"))
    assert metadata["applicationId"] == "com.kaori.app", "Unexpected Android application ID"
    assert len(metadata["elements"]) == 3, "Exactly three ABI APKs are required"
    expected_cert = re.sub(r"[^0-9a-f]", "", os.environ.get("KAORI_SIGNING_CERT_SHA256", "").lower())
    if args.variant == "release":
        assert len(expected_cert) == 64, "Release signing certificate fingerprint is required"
    output = Path(args.output)
    output.mkdir(parents=True, exist_ok=True)
    seen = set()
    certificates = set()
    expected_files = set()
    for element in metadata["elements"]:
        filters = element["filters"]
        assert len(filters) == 1 and filters[0]["filterType"] == "ABI", "Universal APKs are not distributed"
        abi = filters[0]["value"]
        assert abi in ABIS and abi not in seen, "Unexpected or duplicate ABI"
        seen.add(abi)
        assert element["versionCode"] == args.build_number, "Mismatched APK build number"
        assert element["versionName"] == args.version, "Mismatched APK version name"
        apk = folder / element["outputFile"]
        assert apk.parent.resolve() == folder.resolve(), "Invalid APK path"
        expected_files.add(apk.name)
        badging = subprocess.check_output([str(aapt), "dump", "badging", str(apk)], text=True, encoding="utf-8")
        package = re.search(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging)
        assert package and package.groups() == ("com.kaori.app", str(args.build_number), args.version), "APK manifest differs from build metadata"
        signature = subprocess.check_output([str(apksigner), "verify", "--verbose", "--print-certs", str(apk)], text=True, encoding="utf-8")
        digests = {value.lower() for value in re.findall(r"(?m)^.+? certificate SHA-256 digest: ([0-9a-fA-F]{64})\r?$", signature)}
        assert len(digests) == 1, "APK must contain exactly one signing certificate"
        digest = digests.pop()
        certificates.add(digest)
        if expected_cert:
            assert digest == expected_cert, "APK signing certificate does not match the pinned fingerprint"
        with zipfile.ZipFile(apk) as archive:
            native_abis = {name.split("/")[1] for name in archive.namelist() if name.startswith("lib/") and name.endswith(".so")}
            assert native_abis <= {abi}, "APK contains native libraries for another ABI"
        shutil.copy2(apk, output / f"Kaori-{args.version}-android-{abi}.apk")
        print(f"Verified {abi}: {args.version} ({args.build_number}), certificate SHA-256 {digest}")
    assert seen == ABIS and len(certificates) == 1, "APK variants must use one certificate"
    assert {path.name for path in folder.glob("*.apk")} == expected_files, "Unexpected extra APK outputs"


if __name__ == "__main__":
    main()
