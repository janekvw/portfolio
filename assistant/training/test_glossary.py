import ast
import base64
import io
import json
import unittest
import zipfile
from pathlib import Path

from glossary_support import definitions_for, make_question
from prepare_glossary import build_glossary

HERE = Path(__file__).parent


def public_fixture(title="Sample project"):
    project = {"id": 42, "title": title, "description": "A public example project.",
        "technologies": ["Java", "Vue"], "challenge": None, "approach": None, "outcome": None}
    return {"captured_at": "synthetic-fixture", "languages": {"nl": [project.copy()], "en": [project.copy()]}}


class GlossaryChecks(unittest.TestCase):
    def setUp(self):
        self.glossary = json.loads((HERE / "glossary.json").read_text(encoding="utf-8"))

    def test_only_relevant_definitions_are_included_and_none_for_unrelated_questions(self):
        for question in ["Wat is een relationele database?", "Does he know relational databases?"]:
            self.assertEqual(["relational-database"], [entry["id"] for entry in definitions_for(question, self.glossary)])
        self.assertEqual([], definitions_for("Who made this site?", self.glossary))
        self.assertLessEqual(len(definitions_for("Redis PHP Laravel queues API databases", self.glossary)), 2)
        self.assertTrue(all(entry["source"].startswith("https://") for entry in self.glossary))

    def test_definitions_are_not_claims_about_janek_and_do_not_replace_evidence(self):
        text = make_question("nl", "Heeft Janek ervaring met Redis?", "Geen informatie over Redis-ervaring.", self.glossary)
        self.assertIn("Definities leggen woorden uit en bewijzen geen ervaring", text)
        self.assertIn("Geen informatie over Redis-ervaring.", text)
        self.assertIn("Redis is software", text)
        self.assertNotIn("Janek heeft ervaring met Redis", text)

    def test_all_four_comparison_inputs_have_identical_question_and_website_source(self):
        train, evaluation, manifest = build_glossary(public_fixture())
        self.assertEqual({"nl", "en"}, {row["language"] for row in train})
        self.assertTrue(any(row["prompt"] != row["prompt_without_glossary"] for row in evaluation))
        for row in evaluation:
            self.assertTrue(row["prompt"].endswith(row["question"]))
            self.assertTrue(row["prompt_without_glossary"].endswith(row["question"]))
        train_questions = {row["messages"][0]["content"].splitlines()[-1].split(": ", 1)[-1].casefold() for row in train}
        self.assertTrue(all(row["question"].casefold() not in train_questions for row in evaluation))
        self.assertEqual(len(evaluation), manifest["evaluation_examples"])

    def test_public_project_details_and_navigation_are_part_of_training_and_evaluation(self):
        train, evaluation, _ = build_glossary(public_fixture())
        project_rows = [row for row in train if row["topic"].startswith("project-")]
        self.assertTrue(project_rows)
        self.assertTrue(any("/projects/42" in row["messages"][1]["content"] for row in project_rows))
        self.assertTrue(any("Java, Vue" in row["messages"][1]["content"] for row in project_rows))
        self.assertTrue(any("Sample project" in row["question"] for row in evaluation))
        missing = [row for row in train if row["topic"] in ("project-challenge", "project-approach", "project-outcome")]
        self.assertTrue(all("niet beantwoorden" in row["messages"][1]["content"] or "cannot answer" in row["messages"][1]["content"] for row in missing))

    def test_project_changes_require_refresh_and_do_not_stay_in_the_new_dataset(self):
        old_train, _, old_manifest = build_glossary(public_fixture("Old public title"))
        new_train, _, new_manifest = build_glossary(public_fixture("Changed public title"))
        self.assertNotEqual(old_manifest["project_snapshot_sha256"], new_manifest["project_snapshot_sha256"])
        self.assertNotIn("Old public title", json.dumps(new_train))
        self.assertIn("Changed public title", json.dumps(new_train))

    def test_new_colab_notebook_contains_current_code_no_credentials_and_four_raw_comparisons(self):
        notebook = json.loads((HERE / "gemma_glossary_training.ipynb").read_text(encoding="utf-8"))
        for cell in notebook["cells"]:
            if cell["cell_type"] == "code":
                self.assertEqual([], cell["outputs"])
                ast.parse("".join(line for line in cell["source"] if not line.startswith("%")))
        tree = ast.parse("".join(notebook["cells"][4]["source"]))
        call = next(node for node in ast.walk(tree) if isinstance(node, ast.Call)
            and isinstance(node.func, ast.Attribute) and node.func.attr == "b64decode")
        with zipfile.ZipFile(io.BytesIO(base64.b64decode(ast.literal_eval(call.args[0])))) as archive:
            self.assertEqual({"train.py", "glossary_support.py", "glossary.json", "data/train.jsonl", "data/evaluation.jsonl", "data/manifest.json"}, set(archive.namelist()))
            self.assertEqual((HERE / "train.py").read_bytes(), archive.read("train.py"))
            self.assertNotIn(".env.local", archive.namelist())
            self.assertNotIn("grounded_reply", archive.read("train.py").decode())
        execution = "".join(notebook["cells"][6]["source"])
        self.assertIn('epochs=1, learning_rate=0.00002, lora_rank=4', execution)
        self.assertIn('"without_glossary": "prompt_without_glossary", "with_glossary": "prompt"', execution)


if __name__ == "__main__":
    unittest.main()
