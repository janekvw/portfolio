"""Export guards and actual Transformers config validation; no model download."""

import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock

from train import greedy_generation_config, save_lora_adapter


class RuntimeChecks(unittest.TestCase):
    def test_real_generation_configuration_keeps_stop_tokens_and_validates_greedy_decoding(self):
        from transformers import GenerationConfig
        original = GenerationConfig(do_sample=True, top_p=0.95, top_k=64,
            temperature=0.7, eos_token_id=[1, 106], pad_token_id=0)
        config = greedy_generation_config(SimpleNamespace(generation_config=original))
        config.validate(strict=True)
        self.assertFalse(config.do_sample)
        self.assertEqual([1, 106], config.eos_token_id)
        self.assertEqual(0, config.pad_token_id)
        self.assertTrue(original.do_sample)
        self.assertEqual(0.95, original.top_p)

    def model_and_tokenizer(self):
        model, tokenizer = MagicMock(), MagicMock()
        tokenizer.__len__.return_value = 10
        model.get_input_embeddings.return_value.num_embeddings = 12
        model.named_parameters.return_value = [
            ("layer.q_proj.lora_A.weight", SimpleNamespace(requires_grad=True)),
            ("embed_tokens.weight", SimpleNamespace(requires_grad=False)),
        ]
        return model, tokenizer

    def test_unchanged_frozen_embeddings_use_explicit_adapter_only_export(self):
        model, tokenizer = self.model_and_tokenizer()
        save_lora_adapter(model, tokenizer, Path("unused-test-path"), 10, 12)
        model.save_pretrained.assert_called_once_with(Path("unused-test-path"), safe_serialization=True, save_embedding_layers=False)
        tokenizer.save_pretrained.assert_called_once()

    def test_changed_tokenizer_or_embeddings_prevent_unsafe_export(self):
        for token_count, embedding_count in [(11, 12), (10, 13)]:
            model, tokenizer = self.model_and_tokenizer()
            with self.assertRaisesRegex(ValueError, "Vocabulary/embeddings changed"):
                save_lora_adapter(model, tokenizer, Path("unused-test-path"), token_count, embedding_count)
            model.save_pretrained.assert_not_called()

    def test_other_trainable_weights_prevent_unsafe_export(self):
        model, tokenizer = self.model_and_tokenizer()
        model.named_parameters.return_value = [("embed_tokens.weight", SimpleNamespace(requires_grad=True))]
        with self.assertRaisesRegex(ValueError, "Non-LoRA weights"):
            save_lora_adapter(model, tokenizer, Path("unused-test-path"), 10, 12)
        model.save_pretrained.assert_not_called()


if __name__ == "__main__":
    unittest.main()
