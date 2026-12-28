"""Codex 辅助编写。仅使用临时主目录和合成输入，无需密钥或网络。"""

from contextlib import redirect_stderr, redirect_stdout
import getpass
import io
import os
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
import warnings

import configure_ai as config


CLOUD = ["cloud", "https://api.example.org/v1", "demo/model"]
FAKE_KEY = "synthetic-test-value"


class ConfigureAITest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.home = Path(directory.name)
        self.path = self.home / ".config" / "neu-his" / "model.properties"

    def invoke(self, answers, key="", status=0):
        output = io.StringIO()
        with patch.object(Path, "home", return_value=self.home), patch("builtins.input", side_effect=answers), \
                patch.object(getpass, "getpass", return_value=key), redirect_stdout(output), redirect_stderr(output):
            self.assertEqual(config.main(), status)
        self.assertNotIn(FAKE_KEY, output.getvalue())
        return output.getvalue()

    def test_default_and_custom_local(self):
        self.assertIn("重启", self.invoke(["", "", ""]))
        self.assertEqual(self.path.read_text(), "his.ai.mode=local\nhis.ai.base-url=http://127.0.0.1:18089/v1\n"
                                                "his.ai.api-key=\nhis.ai.model=his-local\n")
        for url in ("https://localhost:8080/api", "http://[::1]/v1", "http://127.0.0.1:9000"):
            self.invoke(["y", "local", url, "demo"], FAKE_KEY)
            self.assertIn(f"his.ai.base-url={url}\n", self.path.read_text())

    def test_cloud_requires_confirmation_to_overwrite_and_reset_removes_key(self):
        self.invoke(CLOUD, FAKE_KEY)
        if os.name == "posix":
            self.assertEqual(self.path.stat().st_mode & 0o777, 0o600)
            self.assertEqual(self.path.parent.stat().st_mode & 0o777, 0o700)
        before = self.path.read_text()
        self.assertEqual(before, f"his.ai.mode=cloud\nhis.ai.base-url={CLOUD[1]}\n"
                                 f"his.ai.api-key={FAKE_KEY}\nhis.ai.model={CLOUD[2]}\n")
        self.invoke([""])
        self.assertEqual(self.path.read_text(), before)
        self.invoke(["yes", "reset"])
        self.assertNotIn(FAKE_KEY, self.path.read_text())
        self.assertIn("his.ai.mode=local", self.path.read_text())

    def test_rejects_unsafe_or_incomplete_urls(self):
        for url in ("", "http://api.example.org", "https://user:pass@example.org", "https://example.org?",
                    "https://example.org#part", "https://example.org/v1/chat/completions/",
                    "https://example.org:65536", "https://localhost", "https://127.0.0.2", "https://[::1]",
                    "https://[::ffff:127.0.0.1]", "https://example.org/\nhis.ai.mode=local"):
            self.invoke(["cloud", url], status=1)
        self.invoke(["local", "https://example.org"], status=1)
        self.invoke(["unknown"], status=1)
        self.assertFalse(self.path.exists())

    def test_cloud_model_and_key_are_required_and_cannot_inject_properties(self):
        for model in ("", "x" * 201, "a b", "a#b", "a\\b", "a$b", "非ASCII"):
            self.invoke(CLOUD[:2] + [model], status=1)
        for key in ("", "x" * 4097, "a b", "a\\b", "a$b", "非ASCII", FAKE_KEY + "\nnew=value"):
            self.invoke(CLOUD, key, status=1)
        self.assertFalse(self.path.exists())

    def test_refuses_plaintext_fallback(self):
        def no_terminal(_):
            warnings.warn("no echo control", getpass.GetPassWarning)
            self.fail("不得回退到明文输入")

        with patch.object(Path, "home", return_value=self.home), patch("builtins.input", side_effect=CLOUD), \
                patch.object(getpass, "getpass", side_effect=no_terminal), redirect_stdout(io.StringIO()):
            self.assertEqual(config.main(), 1)
        self.assertFalse(self.path.exists())

    def test_failed_replace_leaves_previous_file_and_no_temporary_key(self):
        self.invoke(["reset"])
        before = self.path.read_text()
        with patch.object(os, "replace", side_effect=OSError(FAKE_KEY)):
            self.invoke(["y"] + CLOUD, FAKE_KEY, status=1)
        self.assertEqual(self.path.read_text(), before)
        self.assertEqual(list(self.path.parent.iterdir()), [self.path])


if __name__ == "__main__":
    unittest.main()
