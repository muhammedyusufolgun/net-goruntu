#!/usr/bin/env python3
"""Check internal integrity of a Net Görüntü evidence ZIP. No trust or identity attestation."""
import base64, hashlib, json, subprocess, sys, tempfile, zipfile
from pathlib import Path

def verify_signature(public_key, payload, encoded, temp):
    sig = temp / "signature.der"
    data = temp / "signed-data"
    sig.write_bytes(base64.b64decode(encoded, validate=True))
    data.write_bytes(payload)
    subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(public_key), "-signature", str(sig), str(data)], check=True, stdout=subprocess.DEVNULL)

def main(path):
    with zipfile.ZipFile(path) as z, tempfile.TemporaryDirectory() as folder:
        temp = Path(folder)
        public_key = temp / "public.pem"; public_key.write_bytes(z.read("06_public_key.pem"))
        payload = z.read("manifest.json")
        verify_signature(public_key, payload, z.read("manifest.sig.base64").decode().strip(), temp)
        m = json.loads(payload)
        for name, expected in m["files"].items():
            a, b, count = hashlib.sha256(), hashlib.sha512(), 0
            with z.open(name) as file:
                while chunk := file.read(1024*1024):
                    a.update(chunk); b.update(chunk); count += len(chunk)
            if (a.hexdigest(), b.hexdigest(), count) != (expected["sha256"], expected["sha512"], expected["bytes"]):
                raise ValueError(f"Hash mismatch: {name}")
        prev, count = "GENESIS", 0
        with z.open("03_audit.jsonl") as log:
            for line in log:
                entry = json.loads(line); raw = entry["payload"].encode("utf-8"); decoded = json.loads(raw)
                current = hashlib.sha256(raw).hexdigest()
                count += 1
                if entry["sha256"] != current or decoded["previous_sha256"] != prev or decoded["sequence"] != count:
                    raise ValueError(f"Audit chain mismatch at {count}")
                verify_signature(public_key, raw, entry["signature_ecdsa_sha256"], temp)
                prev = current
        if prev != m["final_audit_sha256"] or count != m["audit_entries"]:
            raise ValueError("Audit endpoint does not match signed manifest")
        print(f"PASS: {len(m['files'])} file hashes, {count} signed audit entries, manifest signature")
        print("Note: this validates internal consistency, NOT independent identity, trusted time, or legal admissibility.")
if __name__ == "__main__":
    if len(sys.argv) != 2: raise SystemExit("Usage: verify-package.py evidence.zip")
    main(sys.argv[1])
