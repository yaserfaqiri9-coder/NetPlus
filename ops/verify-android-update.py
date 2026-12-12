"""Check two existing APKs for a same-signer update, without signing or installing."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess


PACKAGE = "com.aistudio.arianagame.k7m2px"
CERT_LINE = re.compile(r"^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-f]{64})$", re.I | re.M)
PACKAGE_LINE = re.compile(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'", re.M)


def read_apk(path, build_tools):
    if not path.is_file():
        raise ValueError(f"APK not found: {path.name}")
    badging = subprocess.check_output(
        [str(build_tools / "aapt"), "dump", "badging", str(path)],
        text=True,
    )
    package = PACKAGE_LINE.search(badging)
    if not package or package[1] != PACKAGE:
        raise ValueError("APK does not have the Jahan Net commercial application ID")
    if re.search(r"^application-debuggable\b", badging, re.M):
        raise ValueError("APK is debuggable; not a permanent update candidate")
    signature = subprocess.check_output(
        [str(build_tools / "apksigner"), "verify", "--print-certs", str(path)],
        text=True,
    )
    certs = sorted({x.lower() for x in CERT_LINE.findall(signature)})
    if len(certs) != 1:
        raise ValueError("Expected one verified application signer")
    with path.open("rb") as f:
        digest = hashlib.file_digest(f, "sha256").hexdigest()
    return dict(
        package=package[1], version_code=int(package[2]), version_name=package[3],
        signer_sha256=certs[0], apk_sha256=digest,
    )


def verify_update(previous, candidate, expected):
    if previous["signer_sha256"] != expected or candidate["signer_sha256"] != expected:
        raise ValueError("Signer does not match the owner's verified signing certificate")
    if candidate["version_code"] <= previous["version_code"]:
        raise ValueError("Candidate versionCode must exceed the installed/distributed baseline")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("previous", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--expected-cert", required=True, help="Owner-verified public certificate SHA-256; no private key")
    default_sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    parser.add_argument("--build-tools", type=Path, default=Path(default_sdk) / "build-tools" / "36.0.0" if default_sdk else None)
    args = parser.parse_args()
    expected = args.expected_cert.lower().replace(":", "").strip()
    if not re.fullmatch(r"[0-9a-f]{64}", expected) or args.build_tools is None:
        parser.error("Supply a SHA-256 certificate fingerprint and Android build-tools directory")
    try:
        previous = read_apk(args.previous.resolve(), args.build_tools.resolve())
        candidate = read_apk(args.candidate.resolve(), args.build_tools.resolve())
        verify_update(previous, candidate, expected)
    except (OSError, ValueError, subprocess.CalledProcessError) as e:
        parser.exit(1, f"Update check failed: {e}\n")
    print(json.dumps({"static_update_check": "passed", "previous": previous, "candidate": candidate}, indent=2))


if __name__ == "__main__":
    main()
