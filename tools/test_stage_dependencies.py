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
        self.files = {f"economy-{target}-0.0.23.{ext}": sha256(target.encode()).hexdigest()
                      for target in deps.TARGETS for ext in ("jar", "pom")}
        self.lock = dict(version="0.0.23", source_sha=deps.ECONOMY_SHA, files=self.files)
        (self.root / "economy.lock.json").write_text(json.dumps(self.lock))
        self.responses = {deps.MAVEN + f"economy-{t}/0.0.23/economy-{t}-0.0.23.{ext}": t.encode()
                          for t in deps.TARGETS for ext in ("jar", "pom")}
        for key in self.ui["files"]:
            self.responses[deps.MAVEN + key] = key.encode()
            self.ui["files"][key] = sha256(key.encode()).hexdigest()
        (self.root / "openui.lock.json").write_text(json.dumps(self.ui))

    def fetch(self, url, *args):
        return self.responses[url]

    def test_restore_and_recheck(self):
        with patch.object(deps, "fetch", side_effect=self.fetch) as fetch:
            dest = deps.stage(self.root)
            self.assertEqual(len(list(dest.rglob("*.jar"))), 5 + sum(
                key.endswith(".jar") for key in self.ui["files"]))
            fetch.reset_mock()
            self.assertEqual(deps.stage(self.root), dest)
            fetch.assert_not_called()
            next(dest.rglob("*.jar")).write_bytes(b"modified")
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                deps.stage(self.root)

    def test_reject_malformed_lock_before_network_access(self):
        for name, original in (("economy", self.lock), ("openui", self.ui)):
            with self.subTest(name=name), patch.object(deps, "fetch") as fetch:
                path = self.root / (name + ".lock.json")
                invalid = dict(original["files"])
                invalid[next(iter(invalid))] = "invalid"
                path.write_text(json.dumps(dict(original, files=invalid)))
                with self.assertRaisesRegex(ValueError, "digest"):
                    deps.stage(self.root)
                fetch.assert_not_called()
                path.write_text(json.dumps(original))

    def test_missing_economy_jar_restored_without_refetching_openui(self):
        with patch.object(deps, "fetch", side_effect=self.fetch) as fetch:
            dest = deps.stage(self.root)
            jar = next(dest.rglob("economy-*.jar"))
            url = deps.MAVEN + jar.relative_to(dest / "com/nstut").as_posix()
            jar.unlink()
            fetch.reset_mock()
            self.assertEqual(deps.stage(self.root), dest)
            fetch.assert_called_once_with(url)
            self.assertEqual(jar.read_bytes(), self.responses[url])

    def test_stale_source_or_corrupt_download(self):
        with patch.object(deps, "fetch", side_effect=self.fetch):
            lock = self.root / "economy.lock.json"
            lock.write_text(json.dumps(dict(self.lock, source_sha="b"*40)))
            with self.assertRaisesRegex(ValueError, "Unrecognized"):
                deps.stage(self.root)
            lock.write_text(json.dumps(self.lock))
            self.responses[next(iter(self.responses))] = b"wrong"
            with self.assertRaisesRegex(ValueError, "SHA-256"):
                deps.stage(self.root)
            self.assertFalse(list(self.root.rglob("*.jar")))
