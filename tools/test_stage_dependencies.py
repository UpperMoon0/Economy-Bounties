"""Local bootstrap tests use fixture bytes and do not publish artifacts."""
from hashlib import sha256
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import stage_dependencies as deps


class StagingTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.ui = json.loads((deps.ROOT / "openui.lock.json").read_text())
        self.files = {f"economy-{target}-0.0.23.jar": sha256(target.encode()).hexdigest()
                      for target in deps.TARGETS}
        self.identity = dict(repository="UpperMoon0/Economy", sha="a"*40,
                             version="0.0.23", channel="release")
        self.receipt = dict(identity=self.identity, assets=[
            dict(file=name, sha256=digest) for name, digest in self.files.items()])
        lock = dict(version="0.0.23", source_sha=self.identity["sha"], files=self.files)
        (self.root / "economy.lock.json").write_text(json.dumps(lock))
        self.responses = {deps.ECONOMY + f"economy-{t}-0.0.23.jar": t.encode() for t in deps.TARGETS}
        for key in self.ui["files"]:
            self.responses[deps.MAVEN + key] = key.encode()
            self.ui["files"][key] = sha256(key.encode()).hexdigest()
        (self.root / "openui.lock.json").write_text(json.dumps(self.ui))

    def fetch(self, url, *args):
        if url == deps.ECONOMY + "receipts.json":
            return json.dumps(self.receipt).encode()
        return self.responses[url]

    def test_restore_and_recheck(self):
        with patch.object(deps, "fetch", side_effect=self.fetch) as fetch:
            dest = deps.stage(self.root)
            self.assertEqual(len(list(dest.rglob("*.jar"))), 5 + sum(
                key.endswith(".jar") for key in self.ui["files"]))
            fetch.reset_mock()
            self.assertEqual(deps.stage(self.root), dest)
            fetch.assert_called_once_with(deps.ECONOMY + "receipts.json", 131072)
            next(dest.rglob("*.jar")).write_bytes(b"modified")
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                deps.stage(self.root)

    def test_stale_source_or_corrupt_download(self):
        with patch.object(deps, "fetch", side_effect=self.fetch):
            self.identity["sha"] = "b"*40
            with self.assertRaisesRegex(ValueError, "receipt"):
                deps.stage(self.root)
            self.identity["sha"] = "a"*40
            self.responses[deps.ECONOMY + next(iter(self.files))] = b"wrong"
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                deps.stage(self.root)
            self.assertFalse(list(self.root.rglob("*.jar")))
