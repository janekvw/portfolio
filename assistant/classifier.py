"""Frozen bilingual encoder with a small, explicit question-example index."""

import json
import re
from pathlib import Path


class Encoder:
    def __init__(self, model_directory):
        import numpy as np
        import onnxruntime as ort
        from tokenizers import Tokenizer

        self.np = np
        self.tokenizer = Tokenizer.from_file(str(model_directory / "tokenizer.json"))
        self.tokenizer.enable_truncation(max_length=128)
        options = ort.SessionOptions()
        options.intra_op_num_threads = 1
        options.inter_op_num_threads = 1
        options.execution_mode = ort.ExecutionMode.ORT_SEQUENTIAL
        options.enable_cpu_mem_arena = False
        options.enable_mem_pattern = False
        options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_DISABLE_ALL
        options.add_session_config_entry("session.disable_prepacking", "1")
        self.session = ort.InferenceSession(
            str(model_directory / "model_quint8_avx2.onnx"),
            sess_options=options, providers=["CPUExecutionProvider"])
        self.input_names = {item.name for item in self.session.get_inputs()}

    def __call__(self, text):
        np = self.np
        encoded = self.tokenizer.encode(text)
        inputs = {"input_ids": np.array([encoded.ids], dtype=np.int64),
                  "attention_mask": np.array([encoded.attention_mask], dtype=np.int64),
                  "token_type_ids": np.array([encoded.type_ids], dtype=np.int64)}
        output = self.session.run(None, {
            key: value for key, value in inputs.items() if key in self.input_names})[0]
        mask = inputs["attention_mask"][..., None].astype(np.float32)
        vector = ((output * mask).sum(axis=1) / mask.sum(axis=1).clip(min=1))[0]
        vector = vector.astype(np.float32)
        return vector / max(float(np.linalg.norm(vector)), 1e-9)


class Classifier:
    # Fixed conservative defaults, not probabilities or an accuracy guarantee.
    MIN_SCORE = 0.62
    MIN_MARGIN = 0.04
    PRIVATE = re.compile(
        r"\b(birthday|born|age|salary|income|address|phone|married|children|certified|"
        r"certif\w*|password|secret|earn\w*|old|employ\w*|company|years?|"
        r"favourite|favorite|university|degree|studied|"
        r"verjaardag|geboren|leeftijd|salaris|inkomen|verdien\w*|oud|werkgever|bedrijf|jaar|"
        r"favoriet\w*|opleiding|diploma|gecertific\w*|"
        r"adres|telefoon\w*|getrouwd|kinderen|gecertificeerd|certificaat|wachtwoord|geheim)\b", re.I)
    RANDOM = re.compile(
        r"^(?:(?:please|can you|could you|kun je|kan je|graag)\s+)?"
        r"(?:tell|give|share|vertel|geef|deel|heb je|do you have).*"
        r"\b(?:fun fact|random fact|interesting fact|weetje|feitje)\b"
        r"(?:\s+(?:about (?:janek|you)|over (?:janek|jou|je)|please|graag))*[.!? ]*$", re.I)

    def __init__(self, encode, facts, examples):
        self.encode = encode
        self.facts = facts
        ids = [fact["id"] for fact in facts]
        example_ids = examples["fact_ids"]
        if (len(examples["facts"]) != len(facts) or len(set(ids)) != len(ids)
                or len(set(example_ids)) != len(example_ids) or set(ids) != set(example_ids)):
            raise ValueError("Question examples must match the approved fact catalogue")
        questions_by_id = dict(zip(example_ids, examples["facts"]))
        self.prototypes = [
            [encode(self.normalize(question)) for question in questions_by_id[fact["id"]]]
            for fact in facts]
        self.unknown = [encode(self.normalize(question)) for question in examples["unknown"]]

    @staticmethod
    def normalize(text):
        # The assistant speaks about Janek; questions use either his name or "you".
        text = re.sub(r"\b(your|yours)\b", "Janek's", text, flags=re.I)
        text = re.sub(r"\bjouw\b", "Janeks", text, flags=re.I)
        return re.sub(r"\b(you|jij|je|jou)\b", "Janek", text, flags=re.I)

    @staticmethod
    def similarity(left, right):
        return sum(float(a) * float(b) for a, b in zip(left, right))

    def classify(self, message, candidates):
        # No arbitrary facts, routes, history, model downloads or generated answers.
        indices = []
        for candidate in candidates:
            found = next((i for i, fact in enumerate(self.facts)
                          if candidate in (fact["en"], fact["nl"])), None)
            if found is None:
                raise ValueError("Unknown fact catalogue; rebuild the assistant image")
            indices.append(found)
        if self.PRIVATE.search(message):
            return -1
        if len(indices) == 1 and self.RANDOM.fullmatch(message.strip()):
            return 0
        query = self.encode(self.normalize(message))
        scores = [max(self.similarity(query, vector) for vector in examples)
                  for examples in self.prototypes]
        ranking = sorted(range(len(scores)), key=lambda i: scores[i], reverse=True)
        best = ranking[0]
        unknown = max(self.similarity(query, vector) for vector in self.unknown)
        if (scores[best] < self.MIN_SCORE or scores[best] - scores[ranking[1]] < self.MIN_MARGIN
                or unknown >= scores[best] - self.MIN_MARGIN or best not in indices):
            return -1
        return indices.index(best)


def load(directory, model_directory):
    facts = json.loads((directory / "facts.json").read_text(encoding="utf-8"))
    examples = json.loads((directory / "examples.json").read_text(encoding="utf-8"))
    return Classifier(Encoder(model_directory), facts, examples)
