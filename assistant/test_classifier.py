import http.client
import json
import threading
import unittest
from unittest.mock import Mock

from classifier import Classifier
from server import Server


class ClassifierTests(unittest.TestCase):
    def setUp(self):
        self.facts = [{"id": str(i), "en": f"Fact {i}", "nl": f"Feit {i}"} for i in range(4)]
        self.vectors = {"experience": [1, 0, 0, 0, 0], "skills": [0, 1, 0, 0, 0],
                        "work": [0, 0, 1, 0, 0], "interests": [0, 0, 0, 1, 0],
                        "unknown": [0, 0, 0, 0, 1]}
        self.encode = Mock(side_effect=lambda text: self.vectors[text])
        self.classifier = Classifier(self.encode, self.facts, {
            "fact_ids": [str(i) for i in range(4)],
            "facts": [[key] for key in list(self.vectors)[:4]], "unknown": ["unknown"]})
        self.candidates = [fact["en"] for fact in self.facts]

    def test_selection_maps_to_the_supplied_fact_order_in_both_languages(self):
        self.assertEqual(1, self.classifier.classify("skills", self.candidates))
        self.assertEqual(0, self.classifier.classify("skills", ["Feit 1", "Feit 0"]))

    def test_unknown_low_similarity_and_ambiguous_questions_are_rejected(self):
        self.vectors.update(weak=[0.5, 0, 0, 0, 0], ambiguous=[0.7, 0.69, 0, 0, 0])
        for question in ["unknown", "weak", "ambiguous"]:
            self.assertEqual(-1, self.classifier.classify(question, self.candidates))
        self.assertEqual(-1, self.classifier.classify("skills", ["Fact 0"]))

    def test_unsupported_private_details_bypass_encoding_even_with_known_keywords(self):
        self.encode.reset_mock()
        for question in ["What is this PHP developer's salary?", "Wat is Janeks telefoonnummer?",
                         "Is Janek a certified Laravel developer?",
                         "Bij welke werkgever heeft Janek PHP-ervaring?",
                         "How many years has Janek worked with Laravel?"]:
            self.assertEqual(-1, self.classifier.classify(question, self.candidates))
        self.encode.assert_not_called()

    def test_random_approved_fact_requests_work_in_both_languages(self):
        for question in ["Tell me a fun fact about Janek.", "Vertel een leuk weetje over Janek."]:
            for candidate in self.candidates:
                self.assertEqual(0, self.classifier.classify(question, [candidate]))

    def test_changed_catalogue_fails_closed_instead_of_silently_misaligning_facts(self):
        with self.assertRaises(ValueError):
            self.classifier.classify("skills", ["Unrecognised text"])

    def test_fact_reordering_keeps_question_examples_attached_to_their_ids(self):
        classifier = Classifier(self.encode, list(reversed(self.facts)), {
            "fact_ids": [str(i) for i in range(4)],
            "facts": [[key] for key in list(self.vectors)[:4]], "unknown": ["unknown"]})
        self.assertEqual(1, classifier.classify("skills", self.candidates))


class ProtocolTests(unittest.TestCase):
    def setUp(self):
        self.model = Mock()
        self.model.classify.return_value = 0
        self.server = Server(("127.0.0.1", 0), self.model)
        self.worker = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.worker.start()

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()
        self.worker.join(timeout=2)

    def request(self, body, path="/classify", method="POST", headers=None):
        connection = http.client.HTTPConnection(*self.server.server_address, timeout=3)
        try:
            connection.request(method, path, body, headers or {"Content-Type": "application/json"})
            response = connection.getresponse()
            return response.status, json.loads(response.read())
        finally:
            connection.close()

    def test_bilingual_contract_and_health(self):
        for language in ("en", "nl"):
            status, result = self.request(json.dumps({
                "message": "Question", "language": language, "facts": ["Fact"]}))
            self.assertEqual((200, {"fact": 0}), (status, result))
        self.assertEqual((200, {"status": "ok"}), self.request(None, "/health", "GET"))

    def test_bad_payloads_and_oversized_bodies_never_reach_inference(self):
        for body in ["not json", "[]", "{}", json.dumps({
                "message": "x" * 601, "language": "en", "facts": ["Fact"]})]:
            self.assertEqual(400, self.request(body)[0])
        self.assertEqual(413, self.request("x" * 8193)[0])
        self.assertEqual(404, self.request("{}", "/v1/chat/completions")[0])
        self.model.classify.assert_not_called()

    def test_busy_model_is_rejected_and_permit_is_released_after_failure(self):
        payload = json.dumps({"message": "Question", "language": "en", "facts": ["Fact"]})
        self.server.inference.acquire()
        try:
            self.assertEqual(503, self.request(payload)[0])
        finally:
            self.server.inference.release()
        self.model.classify.side_effect = RuntimeError("Inference failed")
        self.assertEqual(503, self.request(payload)[0])
        self.model.classify.side_effect = None
        self.assertEqual(200, self.request(payload)[0])


if __name__ == "__main__":
    unittest.main()
