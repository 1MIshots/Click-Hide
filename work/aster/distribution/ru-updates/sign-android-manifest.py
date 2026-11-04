#!/usr/bin/env python3
"""Run on the signing workstation. Only the public key and signed JSON leave it."""
import argparse
import base64
import json
from pathlib import Path
import subprocess

parser = argparse.ArgumentParser()
parser.add_argument("manifest", type=Path)
parser.add_argument("public_key", type=Path)
parser.add_argument("--key", type=Path,
                    default=Path.home() / ".local/share/clickhide-signing/android-manifest-p256.pem")
args = parser.parse_args()
if not args.key.is_file() or args.key.stat().st_mode & 0o077:
    parser.error("Signing key missing or accessible to other users")
manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
fields = {"versionCode", "versionName", "apkUrl", "sha256", "size", "minSdk", "notes"}
if set(manifest) != fields:
    parser.error("Expected unsigned Android release metadata")
payload = json.dumps({"schema": 1, "platform": "android-arm64", **manifest},
                     ensure_ascii=False, separators=(",", ":")).encode("utf-8")
signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign", str(args.key)], input=payload)
public = subprocess.check_output(["openssl", "pkey", "-in", str(args.key), "-pubout"])
args.public_key.write_bytes(public)
manifest.update(payload=base64.b64encode(payload).decode("ascii"),
                signature=base64.b64encode(signature).decode("ascii"))
args.manifest.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
