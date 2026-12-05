"""Separate real-encoder check; deliberately excluded from ordinary unit tests."""

import argparse
import json
import os
from pathlib import Path

for name in ("OMP_NUM_THREADS", "OPENBLAS_NUM_THREADS", "MKL_NUM_THREADS"):
    os.environ[name] = "1"
os.environ["TOKENIZERS_PARALLELISM"] = "false"

from classifier import Classifier, Encoder


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model-directory", type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parent
    facts = json.loads((root.parent / "src/main/resources/chat/facts.json").read_text(encoding="utf-8"))
    examples = json.loads((root / "examples.json").read_text(encoding="utf-8"))
    classifier = Classifier(Encoder(args.model_directory), facts, examples)
    cases = json.loads((root / "model-checks.json").read_text(encoding="utf-8"))
    failures = []
    for language, question, expected in cases:
        actual = classifier.classify(question, [fact[language] for fact in facts])
        if actual != expected:
            failures.append({"language": language, "question": question,
                             "expected": expected, "actual": actual})
    print(json.dumps({"total": len(cases), "correct": len(cases) - len(failures),
                      "failures": failures}, ensure_ascii=False, indent=2))
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main())
