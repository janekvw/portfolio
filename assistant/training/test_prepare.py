import ast
import base64
import io
import json
import unittest
import tempfile
import zipfile
from unittest.mock import patch
from pathlib import Path

from prepare import build
from train import load_token


class DatasetChecks(unittest.TestCase):
    def test_embedded_notebook_bundle_contains_only_public_data_and_current_training_code(self):
        directory = Path(__file__).parent
        notebook = json.loads((directory / "gemma_experiment.ipynb").read_text(encoding="utf-8"))
        code = ast.parse("".join(notebook["cells"][4]["source"]))
        calls = [node for node in ast.walk(code) if isinstance(node, ast.Call)
            and isinstance(node.func, ast.Attribute) and node.func.attr == "b64decode"]
        self.assertEqual(1, len(calls))
        payload = base64.b64decode(ast.literal_eval(calls[0].args[0]))
        with zipfile.ZipFile(io.BytesIO(payload)) as archive:
            self.assertEqual({"train.py", "data/train.jsonl", "data/evaluation.jsonl", "data/manifest.json"}, set(archive.namelist()))
            self.assertEqual((directory / "train.py").read_bytes(), archive.read("train.py"))
            manifest = json.loads(archive.read("data/manifest.json"))
            self.assertEqual(build()[2], manifest)

    def test_local_token_is_read_without_exporting_or_executing_other_values(self):
        scratch = Path(__file__).resolve().parents[2] / ".ai-workflow/chat/gemma"
        scratch.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=scratch) as directory, patch.dict("os.environ", {}, clear=True):
            path = Path(directory) / ".env.local"
            path.write_text('# Local test\nUNRELATED=ignored\nHF_TOKEN="test-only-placeholder"\n', encoding="utf-8")
            self.assertEqual("test-only-placeholder", load_token(path))
            with patch.dict("os.environ", {"HF_TOKEN": "environment-placeholder"}):
                self.assertEqual("environment-placeholder", load_token(path))
            path.write_text('HF_TOKEN=\n', encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Set HF_TOKEN"):
                load_token(path)

    def test_both_languages_and_no_evaluation_question_in_training(self):
        train, evaluation, manifest = build()
        self.assertEqual({"nl", "en"}, {row["language"] for row in train})
        self.assertEqual(70, manifest["train_examples"])
        questions = {row["messages"][0]["content"].splitlines()[-1].split(": ", 1)[-1].casefold() for row in train}
        self.assertTrue(all(row["question"].casefold() not in questions for row in evaluation))

    def test_source_manifest_only_contains_public_translation_files(self):
        train, _, manifest = build()
        self.assertEqual({"frontend/src/locales/nl.json", "frontend/src/locales/en.json"}, set(manifest["source_sha256"]))
        self.assertTrue(all(len(value) == 64 for value in manifest["source_sha256"].values()))
        self.assertTrue(all("admin." not in row["source"] for row in train))

    def test_trainable_answers_exist_and_include_refusals(self):
        train, _, _ = build()
        for row in train:
            self.assertEqual(["user", "assistant"], [turn["role"] for turn in row["messages"]])
            self.assertTrue(all(turn["content"].strip() for turn in row["messages"]))
        self.assertEqual(12, sum(row["source"].startswith("Unsupported") for row in train))

    def test_training_and_notebook_python_parse_without_loading_model(self):
        directory = Path(__file__).parent
        ast.parse((directory / "train.py").read_text(encoding="utf-8"))
        notebook = json.loads((directory / "gemma_experiment.ipynb").read_text(encoding="utf-8"))
        for cell in notebook["cells"]:
            if cell["cell_type"] != "code":
                continue
            self.assertEqual([], cell["outputs"])
            code = "".join(line for line in cell["source"] if not line.startswith("%"))
            ast.parse(code)


if __name__ == "__main__":
    unittest.main()
