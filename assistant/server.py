"""Private, bounded HTTP adapter. The browser talks only to Spring."""

import json
import os
import socket
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from classifier import load


class Server(ThreadingHTTPServer):
    daemon_threads = True
    request_queue_size = 4

    def __init__(self, address, classifier):
        self.classifier = classifier
        self.connections = threading.BoundedSemaphore(4)
        self.inference = threading.BoundedSemaphore(1)
        super().__init__(address, Handler)

    def process_request(self, request, address):
        if not self.connections.acquire(blocking=False):
            request.close()
            return
        super().process_request(request, address)

    def process_request_thread(self, request, address):
        try:
            super().process_request_thread(request, address)
        finally:
            self.connections.release()

    def get_request(self):
        request, address = super().get_request()
        request.settimeout(2)
        return request, address


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass  # Do not retain visitor questions in access logs.

    def respond(self, status, body):
        encoded = json.dumps(body).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(encoded)))
        self.end_headers()
        self.wfile.write(encoded)

    def do_GET(self):
        self.respond(200 if self.path == "/health" else 404,
                     {"status": "ok"} if self.path == "/health" else {})

    def do_POST(self):
        if self.path != "/classify":
            self.respond(404, {})
            return
        if not self.server.inference.acquire(blocking=False):
            self.respond(503, {})
            return
        try:
            if self.headers.get("Transfer-Encoding"):
                raise ValueError("Transfer encoding is unsupported")
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= 8192:
                self.respond(413, {})
                return
            payload = json.loads(self.rfile.read(length))
            if not isinstance(payload, dict):
                raise ValueError("Invalid request")
            message, facts = payload.get("message"), payload.get("facts")
            if (not isinstance(message, str) or not 1 <= len(message.strip()) <= 600
                    or payload.get("language") not in ("en", "nl")
                    or not isinstance(facts, list) or not 1 <= len(facts) <= 32
                    or any(not isinstance(fact, str) or not 1 <= len(fact) <= 1000 for fact in facts)):
                raise ValueError("Invalid question or facts")
            self.respond(200, {"fact": self.server.classifier.classify(message, facts)})
        except (ValueError, UnicodeError, socket.timeout):
            self.respond(400, {})
        except Exception:
            self.respond(503, {})
        finally:
            self.server.inference.release()


if __name__ == "__main__":
    directory = Path(__file__).resolve().parent
    classifier = load(directory, Path(os.environ.get("MODEL_DIRECTORY", directory / "model")))
    print("MiniLM ready: one CPU thread, 128-token inputs, no conversation storage", flush=True)
    Server((os.environ.get("ASSISTANT_HOST", "0.0.0.0"),
            int(os.environ.get("ASSISTANT_PORT", "8080"))), classifier).serve_forever()
