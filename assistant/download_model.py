"""Build-time download of the measured model revision; never executed on startup."""

import hashlib
import json
from pathlib import Path
from urllib.request import urlopen


def download(destination):
    manifest = json.loads(Path(__file__).with_name("model-manifest.json").read_text())
    destination.mkdir(parents=True, exist_ok=True)
    for name in ("onnx/model_quint8_avx2.onnx", "tokenizer.json"):
        expected = manifest["files"][name]
        url = (f"https://huggingface.co/{manifest['repository']}/resolve/"
               f"{manifest['revision']}/{name}")
        target = destination / Path(name).name
        digest = hashlib.sha256()
        with urlopen(url, timeout=60) as response, target.open("wb") as output:
            while chunk := response.read(65536):
                digest.update(chunk)
                output.write(chunk)
        if target.stat().st_size != expected["bytes"] or digest.hexdigest() != expected["sha256"]:
            target.unlink()
            raise ValueError(f"Model integrity check failed: {name}")


if __name__ == "__main__":
    import sys

    download(Path(sys.argv[1]))
