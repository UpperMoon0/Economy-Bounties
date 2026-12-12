"""Prepare the same pinned dependencies for a developer build without a CI checkout."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
import json
from pathlib import Path
import re
import tempfile
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
TARGETS = ("fabric-1.20.1", "forge-1.20.1", "fabric-1.21.1", "neoforge-1.21.1", "neoforge-26.1.2")
MAVEN = "https://nstut.cloud/maven/com/nstut/"
ECONOMY = "https://github.com/UpperMoon0/Economy/releases/download/v0.0.23/"


def fetch(url, limit=32 * 1024**2):
    with urlopen(url, timeout=90) as response:
        data = response.read(limit + 1)
    if not 0 < len(data) <= limit:
        raise ValueError(f"Invalid download size for {url}")
    return data


def inventory(ui, economy):
    if (ui["version"] != "0.0.20" or ui["source_sha"] != "17bb72160f4bee3a8647c25abef8aa8e3c7749b0"
            or economy["version"] != "0.0.23" or not re.fullmatch("[0-9a-f]{40}", economy["source_sha"])):
        raise ValueError("Unrecognized dependency release")
    receipt = json.loads(fetch(ECONOMY + "receipts.json", 131072))
    identity = receipt["identity"]
    assets = {a["file"]: a["sha256"] for a in receipt["assets"]}
    if (identity["repository"] != "UpperMoon0/Economy" or identity["channel"] != "release"
            or identity["version"] != economy["version"] or identity["sha"] != economy["source_sha"]
            or len(receipt["assets"]) != len(TARGETS) or assets != economy["files"]):
        raise ValueError("Published Economy receipt differs from economy.lock.json")
    for target in TARGETS:
        artifact = "economy-" + target
        name = artifact + "-0.0.23.jar"
        yield artifact + "/0.0.23/" + name, ECONOMY + name, assets[name]
    modules = {"openui-mc-" + t for t in (*TARGETS, "common-1.20.1", "common-1.21.1")}
    for module in modules:
        for suffix in (".jar", ".pom", ".module"):
            key = f"{module}/0.0.20/{module}-0.0.20{suffix}"
            if key not in ui["files"]:
                raise ValueError("Incomplete OpenUI lock for " + module)
    for key, digest in ui["files"].items():
        module, version, name = key.split("/")
        if (module not in modules or version != "0.0.20" or
                not re.fullmatch(re.escape(module + "-" + version) + r"(?:-dev-shadow|-sources)?\.(?:jar|pom|module)", name)):
            raise ValueError("Invalid OpenUI artifact path")
        yield key, MAVEN + key, digest


def stage(root=ROOT):
    ui = json.loads((root / "openui.lock.json").read_text())
    economy = json.loads((root / "economy.lock.json").read_text())
    files = list(inventory(ui, economy))
    base = root / ".gradle" / "nstut"
    base.mkdir(parents=True, exist_ok=True)
    dest = base / sha256(json.dumps(sorted(files)).encode()).hexdigest()
    with tempfile.TemporaryDirectory(dir=base) as temp:
        fresh = Path(temp) / "repository"
        group = (dest if dest.exists() else fresh) / "com/nstut"

        def verify(entry):
            key, url, digest = entry
            path = group / key
            data = path.read_bytes() if path.exists() else fetch(url)
            if sha256(data).hexdigest() != digest:
                raise ValueError("SHA-256 mismatch for " + key)
            if not path.exists():
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(data)

        with ThreadPoolExecutor(max_workers=6) as pool:
            list(pool.map(verify, files))
        if fresh.exists():
            fresh.rename(dest)
    return dest


if __name__ == "__main__":
    print(stage())
