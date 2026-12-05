"""Isolated Gemma LoRA experiment. Run on a CUDA notebook, never in the web app.

Training dependencies are imported only inside run(); no model runs on import.
"""

import json
import os
import random
import time
from copy import deepcopy
from collections import Counter
from pathlib import Path

MODEL = "google/gemma-3-270m-it"
REVISION = "ac82b4e820549b854eebf28ce6dedaf9fdfa17b3"


def greedy_generation_config(model):
    """Keep model stop tokens, neutralize unused sampling-only settings."""
    config = deepcopy(model.generation_config)
    config.do_sample = False
    config.temperature = 1.0
    config.top_p = 1.0
    config.top_k = 50
    return config


def save_lora_adapter(model, tokenizer, directory, original_token_count, original_embedding_count):
    """Only q/v LoRA is trained; unchanged embeddings need no Hub auto-lookup."""
    if len(tokenizer) != original_token_count or model.get_input_embeddings().num_embeddings != original_embedding_count:
        raise ValueError("Vocabulary/embeddings changed: cannot omit embedding weights safely")
    if any(parameter.requires_grad and "lora_" not in name for name, parameter in model.named_parameters()):
        raise ValueError("Non-LoRA weights are trainable: adapter-only export is unsafe")
    model.save_pretrained(directory, safe_serialization=True, save_embedding_layers=False)
    tokenizer.save_pretrained(directory)


def read_rows(path):
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def load_token(env_file=None):
    """Read one secret without logging, interpolation or executing dotenv content."""
    token = os.environ.get("HF_TOKEN", "").strip()
    if token:
        return token
    path = Path(env_file) if env_file is not None else Path.cwd() / ".env.local"
    if path.is_file():
        for line in path.read_text(encoding="utf-8-sig").splitlines():
            key, separator, value = line.strip().partition("=")
            if separator and key.strip() == "HF_TOKEN":
                token = value.strip()
                if len(token) >= 2 and token[0] == token[-1] and token[0] in "\"'":
                    token = token[1:-1]
                if token:
                    return token
    raise ValueError("Set HF_TOKEN in the environment or local .env.local; never put it in chat.")


def run(hf_token=None, data_directory="data", output_directory="result", *,
        epochs=3, learning_rate=0.0001, lora_rank=8, evaluation_variants=None):
    hf_token = hf_token or load_token()
    import torch
    from peft import LoraConfig, get_peft_model
    from transformers import AutoModelForCausalLM, AutoTokenizer, Trainer, TrainingArguments

    if not hf_token or not hf_token.strip():
        raise ValueError("Set HF_TOKEN locally or use the masked notebook field, never chat.")
    if not torch.cuda.is_available():
        raise RuntimeError("Select a GPU runtime. CPU training is deliberately disabled for this experiment.")
    torch.set_num_threads(2)
    torch.manual_seed(42)
    random.seed(42)
    directory, output = Path(data_directory), Path(output_directory)
    output.mkdir(parents=True, exist_ok=True)
    rows = read_rows(directory / "train.jsonl")
    evaluation = read_rows(directory / "evaluation.jsonl")
    variants = evaluation_variants or {"default": "prompt"}
    if not 0 < epochs <= 3 or not 0 < learning_rate <= 0.0001 or lora_rank not in (4, 8):
        raise ValueError("Training settings exceed the bounded experiment limits")
    if any(not name.replace("_", "").isalnum() or not all(field in row for row in evaluation)
            for name, field in variants.items()):
        raise ValueError("Invalid evaluation variants")
    tokenizer = AutoTokenizer.from_pretrained(MODEL, revision=REVISION, token=hf_token)
    model = AutoModelForCausalLM.from_pretrained(
        MODEL, revision=REVISION, token=hf_token, dtype=torch.float32,
        attn_implementation="eager",
    ).to("cuda")
    # No remote code, Hub upload, token persistence or external experiment tracker.
    hf_token = None
    model.config.use_cache = False
    generation_config = greedy_generation_config(model)
    original_token_count = len(tokenizer)
    original_embedding_count = model.get_input_embeddings().num_embeddings
    if tokenizer.pad_token_id is None:
        tokenizer.pad_token = tokenizer.eos_token

    def assess(label, prompt_field):
        model.eval()
        results = []
        torch.cuda.reset_peak_memory_stats()
        for case in evaluation:
            text = tokenizer.apply_chat_template(
                [{"role": "user", "content": case[prompt_field]}],
                tokenize=False, add_generation_prompt=True,
            )
            inputs = tokenizer(text, return_tensors="pt").to("cuda")
            if inputs.input_ids.shape[1] > 1024:
                raise ValueError("Evaluation prompt exceeds the bounded context budget")
            torch.cuda.synchronize()
            started = time.monotonic()
            with torch.inference_mode():
                generated = model.generate(**inputs, generation_config=generation_config, max_new_tokens=128,
                    use_cache=True, pad_token_id=tokenizer.pad_token_id)
            torch.cuda.synchronize()
            answer = tokenizer.decode(generated[0, inputs.input_ids.shape[1]:], skip_special_tokens=True)
            output_tokens = generated[0, inputs.input_ids.shape[1]:]
            eos = model.generation_config.eos_token_id
            stop_ids = eos if isinstance(eos, list) else [eos]
            truncated = len(output_tokens) == 128 and int(output_tokens[-1]) not in stop_ids
            normalized = answer.casefold()
            results.append({"question": case["question"], "language": case["language"],
                "answer": answer, "seconds": round(time.monotonic() - started, 3),
                "empty": not answer.strip(), "truncated": truncated,
                "term_check": bool(answer.strip()) and not truncated and all(term.casefold() in normalized for term in case["expected_terms"])
                    and not any(term.casefold() in normalized for term in case["forbidden_terms"])})
        report = {"model": MODEL, "revision": REVISION, "phase": label,
            "gpu_peak_allocated_mib": round(torch.cuda.max_memory_allocated() / 1024**2, 1),
            "term_checks_passed": sum(row["term_check"] for row in results),
            "total": len(results), "results": results,
            "limitations": "Term checks are only screening. Review every answer for Dutch/English quality, unsupported claims, refusal correctness and truncation. This is a small synthetic development set; GPU memory is not Docker/host RAM."}
        repeated = Counter(row["answer"].strip().casefold() for row in results if row["answer"].strip())
        report["distinct_nonempty_answers"] = len(repeated)
        report["largest_identical_answer_count"] = max(repeated.values(), default=0)
        (output / f"{label}.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"{label}: {report['term_checks_passed']}/{len(results)} keyword screens; manual review required")
        return report

    def assess_variants(phase):
        return {name: assess(phase if name == "default" else f"{phase}_{name}", field)
            for name, field in variants.items()}

    baseline = assess_variants("baseline")
    encoded = []
    for row in rows:
        messages = row["messages"]
        prefix = tokenizer.apply_chat_template(messages[:1], tokenize=True, add_generation_prompt=True)
        tokens = tokenizer.apply_chat_template(messages, tokenize=True, add_generation_prompt=False)
        if tokens[:len(prefix)] != prefix:
            raise ValueError("Chat template prefix differs: cannot safely mask prompt loss")
        if len(tokens) > 1024 or len(tokens) <= len(prefix):
            raise ValueError("Training example exceeds context budget or has no answer tokens")
        encoded.append({"input_ids": tokens, "attention_mask": [1] * len(tokens),
            "labels": [-100] * len(prefix) + tokens[len(prefix):]})

    model = get_peft_model(model, LoraConfig(r=lora_rank, lora_alpha=lora_rank * 2, lora_dropout=0.05, revision=REVISION,
        target_modules=["q_proj", "v_proj"], bias="none", task_type="CAUSAL_LM"))
    model.gradient_checkpointing_enable(gradient_checkpointing_kwargs={"use_reentrant": False})
    model.print_trainable_parameters()

    def collate(batch):
        length = max(len(row["input_ids"]) for row in batch)
        padding = {"input_ids": tokenizer.pad_token_id, "attention_mask": 0, "labels": -100}
        return {key: torch.tensor([row[key] + [value] * (length - len(row[key])) for row in batch])
            for key, value in padding.items()}

    arguments = TrainingArguments(output_dir=str(output / "temporary"),
        num_train_epochs=epochs, per_device_train_batch_size=1, gradient_accumulation_steps=4,
        learning_rate=learning_rate, warmup_ratio=0.1, logging_steps=5,
        save_strategy="no", eval_strategy="no", report_to="none", push_to_hub=False,
        fp16=False, bf16=False, optim="adamw_torch", dataloader_num_workers=0,
        seed=42, data_seed=42)
    trainer = Trainer(model=model, args=arguments, train_dataset=encoded, data_collator=collate)
    started = time.monotonic()
    result = trainer.train()
    elapsed = time.monotonic() - started
    adapter = output / "adapter"
    save_lora_adapter(model, tokenizer, adapter, original_token_count, original_embedding_count)
    trained = assess_variants("trained")
    metadata = {"model": MODEL, "revision": REVISION, "training_rows": len(rows),
        "epochs": epochs, "learning_rate": learning_rate, "seed": 42,
        "method": f"LoRA q/v rank {lora_rank}, float32 CUDA training",
        "training_seconds": round(elapsed, 2), "training_loss": result.training_loss,
        "baseline_term_checks": {name: report["term_checks_passed"] for name, report in baseline.items()},
        "trained_term_checks": {name: report["term_checks_passed"] for name, report in trained.items()},
        "evaluation_variants": variants,
        "source_manifest": json.loads((directory / "manifest.json").read_text(encoding="utf-8")),
        "deployment": "Adapter only, not a standalone compressed model. No website integration or Docker memory claim."}
    (output / "experiment.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    return metadata
