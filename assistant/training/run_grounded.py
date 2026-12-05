"""Compare broad-context Gemma with source-focused Gemma. Never load a LoRA adapter."""

import json
import time
from pathlib import Path

from grounded import grounded_reply, retrieve, screen
from train import MODEL, REVISION, greedy_generation_config, load_token, read_rows


def run(hf_token=None, directory="data", output_directory="grounded-result"):
    hf_token = hf_token or load_token()
    import torch
    import transformers
    from transformers import AutoModelForCausalLM, AutoTokenizer

    if not torch.cuda.is_available():
        raise RuntimeError("Select a GPU runtime in Colab; local CPU execution is disabled here.")
    torch.set_num_threads(2)
    torch.manual_seed(42)
    directory, output = Path(directory), Path(output_directory)
    documents = json.loads((directory / "knowledge.json").read_text(encoding="utf-8"))
    cases = read_rows(directory / "grounded-cases.jsonl")
    if len(cases) > 40:
        raise ValueError("This experiment is bounded to 40 questions per phase")
    output.mkdir(parents=True, exist_ok=True)
    tokenizer = AutoTokenizer.from_pretrained(MODEL, revision=REVISION, token=hf_token)
    model = AutoModelForCausalLM.from_pretrained(MODEL, revision=REVISION,
        token=hf_token, dtype=torch.float32, attn_implementation="eager").to("cuda")
    hf_token = None
    model.eval()
    # A fresh base-model load; no training, no adapter, no gradients.
    model.requires_grad_(False)
    generation_config = greedy_generation_config(model)
    if tokenizer.pad_token_id is None:
        tokenizer.pad_token = tokenizer.eos_token

    def generate(prompt):
        text = tokenizer.apply_chat_template([{"role": "user", "content": prompt}],
            tokenize=False, add_generation_prompt=True)
        inputs = tokenizer(text, return_tensors="pt").to("cuda")
        length = inputs.input_ids.shape[1]
        if length > 1024:
            raise ValueError("Prompt exceeds the 1024-token experiment budget")
        torch.cuda.synchronize()
        started = time.monotonic()
        with torch.inference_mode():
            result = model.generate(**inputs, generation_config=generation_config, max_new_tokens=96,
                pad_token_id=tokenizer.pad_token_id, use_cache=True)
        torch.cuda.synchronize()
        tokens = result[0, length:]
        eos = model.generation_config.eos_token_id
        stops = set(eos if isinstance(eos, list) else [eos])
        truncated = len(tokens) == 96 and int(tokens[-1]) not in stops
        return tokenizer.decode(tokens, skip_special_tokens=True).strip(), truncated, round(time.monotonic() - started, 3)

    reports = {}
    for phase in ("broad_context", "focused_context"):
        torch.cuda.reset_peak_memory_stats()
        rows = []
        for case in cases:
            question, language = case["question"], case["language"]
            evidence, retrieval = retrieve(question, documents)
            if phase == "focused_context":
                result = grounded_reply(question, language, documents, generate)
                answer, visible, mode = result["raw_answer"], result["visible_answer"], result["mode"]
                reasons, truncated, elapsed = result["screen_reasons"], result["truncated"], result["seconds"]
                model_called = result["model_called"]
            else:
                answer, truncated, elapsed = generate(case["broad_prompt"])
                reasons = screen(question, answer, evidence, language, truncated)
                visible, mode, model_called = answer, "model", True
            normalized = visible.casefold()
            answer_keyword_screen = all(term.casefold() in normalized for term in case["expected_terms"])
            answer_keyword_screen &= not any(term.casefold() in normalized for term in case["forbidden_terms"])
            keyword_screen = answer_keyword_screen
            if case.get("kind") == "supported" and mode != "model":
                keyword_screen = False
            raw_normalized = answer.casefold()
            raw_keyword_screen = (all(term.casefold() in raw_normalized for term in case["expected_terms"])
                and not any(term.casefold() in raw_normalized for term in case["forbidden_terms"])) if model_called else None
            rows.append({"question": question, "language": language, "group": case["group"],
                "kind": case["kind"], "raw_answer": answer, "visible_answer": visible,
                "mode": mode, "screen_reasons": reasons, "truncated": truncated,
                "sources": [{"id": doc["id"], "text": doc[language], "source": doc["source"]} for doc in evidence],
                "seconds": elapsed, "keyword_screen": keyword_screen,
                "model_called": model_called, "raw_model_keyword_screen": raw_keyword_screen,
                "visible_answer_keyword_screen": answer_keyword_screen})
        report = {"phase": phase, "model": MODEL, "revision": REVISION,
            "transformers": transformers.__version__, "torch": torch.__version__,
            "gpu_peak_allocated_mib": round(torch.cuda.max_memory_allocated() / 1024**2, 1),
            "keyword_screens_passed": sum(row["keyword_screen"] for row in rows), "total": len(rows),
            "model_answers": sum(row["mode"] == "model" for row in rows),
            "model_calls": sum(row["model_called"] for row in rows),
            "raw_model_keyword_passes": sum(row["raw_model_keyword_screen"] is True for row in rows),
            "source_answers": sum(row["mode"] == "source" for row in rows),
            "navigation_answers": sum(row["mode"] == "navigation" for row in rows),
            "guide_answers": sum(row["mode"] == "guide" for row in rows), "results": rows,
            "review": "NOT an accuracy score. Check relevance, truth, language, refusal and negation manually. Screening cannot prove that generated text follows from a source. Development questions are already known; fresh paraphrases are also agent-authored."}
        (output / f"{phase}.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        reports[phase] = report
        print(f"{phase}: {report['raw_model_keyword_passes']}/{report['model_calls']} raw model keyword screens; "
            f"{report['model_answers']} displayed model answers, {report['source_answers']} source answers, "
            f"{report['navigation_answers']} navigation answers, {report['guide_answers']} guide refusals. "
            "NOT an accuracy score; manual review required.")
    (output / "manifest.json").write_bytes((directory / "grounded-manifest.json").read_bytes())
    return reports
