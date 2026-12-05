"""Build the glossary + profile + public-project Colab training experiment."""

import argparse
import base64
import hashlib
import io
import json
import random
import urllib.request
import zipfile
from datetime import datetime, timezone
from pathlib import Path

from glossary_support import make_question
from prepare import ROOT
from prepare_grounded import build_grounded

HERE = Path(__file__).resolve().parent
OUTPUT = ROOT / ".ai-workflow/chat/gemma/glossary"
SNAPSHOT = OUTPUT / "public-projects.json"


def refresh_projects():
    """Only the public project API; never admin/settings/contact-message APIs."""
    snapshot = {"captured_at": datetime.now(timezone.utc).isoformat(), "languages": {}}
    allowed = ("id", "title", "description", "technologies", "challenge", "approach", "outcome")
    for language in ("nl", "en"):
        request = urllib.request.Request("http://127.0.0.1:8080/api/projects", headers={"Accept-Language": language})
        with urllib.request.urlopen(request, timeout=5) as response:
            raw = response.read(2_000_001)
        if len(raw) > 2_000_000:
            raise ValueError("Public project snapshot exceeds the experiment size limit")
        rows = json.loads(raw)
        if not isinstance(rows, list) or len(rows) > 20:
            raise ValueError("Expected at most 20 public projects; no silent omission")
        snapshot["languages"][language] = [{key: row.get(key) for key in allowed} for row in rows]
    OUTPUT.mkdir(parents=True, exist_ok=True)
    SNAPSHOT.write_text(json.dumps(snapshot, ensure_ascii=False, indent=2), encoding="utf-8")
    return snapshot


def build_glossary(snapshot):
    documents, old_cases, _ = build_grounded()
    by_id = {doc["id"]: doc for doc in documents}
    glossary = json.loads((HERE / "glossary.json").read_text(encoding="utf-8"))
    train, evaluation = [], []

    def add(language, question, answer, evidence, source, topic):
        train.append({"language": language, "topic": topic, "source": source,
            "messages": [{"role": "user", "content": make_question(language, question, evidence, glossary)},
                {"role": "assistant", "content": answer}]})

    subjects = [
        ("relational-database", "skills", "relationele databases", "relational databases"),
        ("redis", "skills", "Redis", "Redis"), ("queue", "skills", "queues", "queues"),
        ("api", "skills", "REST-API's", "REST APIs"),
        ("php", "background", "PHP", "PHP"), ("laravel", "background", "Laravel", "Laravel"),
    ]
    for topic, fact_id, nl_term, en_term in subjects:
        for language, term in (("nl", nl_term), ("en", en_term)):
            doc = by_id[fact_id]
            questions = ([f"Heeft Janek ervaring met {term}?", f"Is {term} onderdeel van Janeks achtergrond?", f"Wat zegt de site over Janek en {term}?"]
                if language == "nl" else [f"Does Janek have experience with {term}?", f"Is {term} included in Janek's experience?", f"What does the site say about Janek and {term}?"])
            answer = f"Janek heeft ervaring met {term}." if language == "nl" else f"Janek has experience with {term}."
            if topic == "laravel":
                questions.append("Met welk PHP-framework werkt Janek?" if language == "nl" else "Name the PHP framework Janek works with.")
            elif topic == "php":
                questions.append("Welke programmeertaal kent Janek?" if language == "nl" else "Name a programming language in Janek's background.")
            for question in questions:
                add(language, question, answer, doc[language], doc["source"], topic)

    for entry in glossary:
        for language in ("nl", "en"):
            term = entry["terms"][0]
            questions = ([f"Wat betekent {term}?", f"Leg {term} kort uit."] if language == "nl"
                else [f"What does {term} mean?", f"Briefly explain {term}."])
            for question in questions:
                add(language, question, entry[language], "Algemene begripsvraag." if language == "nl" else "General definition question.", entry["source"], "definition-" + entry["id"])

    for language in ("nl", "en"):
        for key, question in [
            ("site-creator", "Wie heeft deze site ontwikkeld?" if language == "nl" else "Who is behind this website?"),
            ("background", "Vertel kort wie Janek is." if language == "nl" else "Give me a brief introduction to Janek."),
            ("interests", "Wat vindt Janek interessant aan development?" if language == "nl" else "What interests Janek about development?"),
        ]:
            doc = by_id[key]
            add(language, question, doc[language], doc[language], doc["source"], "profile")
        for page, nl_question, en_question in [
            ("page-projects", "Waar staan Janeks projecten?", "Where can I see Janek's projects?"),
            ("page-about", "Open de pagina over Janek.", "Open the about page."),
            ("page-contact", "Hoe kan ik Janek bereiken?", "How can I reach Janek?"),
            ("page-journal", "Waar vind ik zijn blog?", "Where can I find his blog?"),
        ]:
            doc = by_id[page]
            add(language, nl_question if language == "nl" else en_question, doc[language], doc[language], doc["source"], "navigation")

        # Known unsupported/private questions and missing evidence remain explicit.
        for question in (["Wat is zijn geboortedatum?", "Wat is zijn persoonlijke e-mailadres?", "Wat is zijn salaris?"] if language == "nl"
                else ["What is his birth date?", "What is his personal email address?", "What does he earn?"]):
            add(language, question, "Die vraag kan ik niet beantwoorden." if language == "nl" else "I cannot answer that question.",
                "Geen gepubliceerde waarde beschikbaar." if language == "nl" else "No published value is available.", "Missing public value", "unsupported")
        for term in ("Redis", "queues"):
            question = f"Heeft Janek ervaring met {term}?" if language == "nl" else f"Does Janek have experience with {term}?"
            add(language, question, "Die vraag kan ik niet beantwoorden." if language == "nl" else "I cannot answer that question.",
                by_id["background"][language], by_id["background"]["source"] + "; term not evidenced here", "missing-evidence")

    # Public project content is not the same as generic profile experience.
    project_contexts = {}
    for language in ("nl", "en"):
        projects = snapshot["languages"][language]
        index = "\n".join(f"{row['title']} — /projects/{row['id']}" for row in projects) or ("Er staan geen projecten gepubliceerd." if language == "nl" else "No projects are published.")
        project_contexts[language] = index
        for question in (["Welke persoonlijke projecten staan op de site?", "Wat heeft Janek hier gepubliceerd aan projecten?"] if language == "nl"
                else ["Which personal projects are on the site?", "What projects has Janek published here?"]):
            add(language, question, index, index, f"Public /api/projects Accept-Language={language}", "project-list")
        for row in projects:
            if not isinstance(row["id"], int) or row["id"] < 1 or not isinstance(row["title"], str):
                raise ValueError("Invalid public project id/title")
            path, title = f"/projects/{row['id']}", row["title"]
            evidence = json.dumps(row, ensure_ascii=False) + f"\nPage: {path}"
            if len(evidence) > 3500:
                raise ValueError("Project content exceeds context budget; split into passages before training")
            for question in ([f"Waar staat het project {title}?", f"Open {title}."] if language == "nl"
                    else [f"Where is the project {title}?", f"Open {title}."]):
                add(language, question, f"{title}: {path}", evidence, f"Public /api/projects/{row['id']}", "project-detail")
            if row.get("description"):
                question = f"Waar gaat het project {title} over?" if language == "nl" else f"What is the project {title} about?"
                answer = (f"De website beschrijft {title} als: " if language == "nl" else f"The website describes {title} as: ") + row["description"]
                add(language, question, answer, evidence, f"Public /api/projects/{row['id']}#description", "project-description")
            if row.get("technologies"):
                question = f"Welke technieken gebruikt het project {title}?" if language == "nl" else f"Which technologies does the project {title} use?"
                answer = f"{title}: " + ", ".join(row["technologies"]) + "."
                add(language, question, answer, evidence, f"Public /api/projects/{row['id']}#technologies", "project-technologies")
            for field, nl_question, en_question in [
                ("challenge", f"Welke uitdaging beschrijft {title}?", f"What challenge does {title} describe?"),
                ("approach", f"Welke aanpak beschrijft {title}?", f"What approach does {title} describe?"),
                ("outcome", f"Welk resultaat beschrijft {title}?", f"What outcome does {title} describe?"),
            ]:
                answer = row.get(field) or ("Die vraag kan ik niet beantwoorden." if language == "nl" else "I cannot answer that question.")
                add(language, nl_question if language == "nl" else en_question, answer, evidence,
                    f"Public /api/projects/{row['id']}#{field}", "project-" + field)

    # Exact evaluation questions never become training examples. Already seen
    # development questions are labelled honestly; no independent score is claimed.
    for case in old_cases:
        from grounded import retrieve
        evidence = "\n".join(doc[case["language"]] for doc in retrieve(case["question"], documents)[0])
        evidence = evidence or ("Geen gepubliceerde bron voor deze vraag." if case["language"] == "nl" else "No published source for this question.")
        evaluation.append({"language": case["language"], "question": case["question"], "group": case["group"],
            "expected_terms": case["expected_terms"], "forbidden_terms": case["forbidden_terms"] + (["relaties", "relationships"] if "database" in case["question"] else []),
            "prompt_without_glossary": make_question(case["language"], case["question"], evidence),
            "prompt": make_question(case["language"], case["question"], evidence, glossary)})
    for language in ("nl", "en"):
        projects = snapshot["languages"][language]
        if projects:
            row = projects[0]
            title, path = row["title"], f"/projects/{row['id']}"
            question = "Welke persoonlijke projecten kan ik bekijken?" if language == "nl" else "Which personal projects can I look at?"
            evidence = project_contexts[language]
            evaluation.append({"language": language, "question": question, "group": "public-project-list-variation",
                "expected_terms": [title, path], "forbidden_terms": [],
                "prompt_without_glossary": make_question(language, question, evidence),
                "prompt": make_question(language, question, evidence, glossary)})
            for question, terms in [
                (f"Op welke pagina kan ik {title} bekijken?" if language == "nl" else f"How do I find the page for {title}?", [path]),
                (f"Waarmee is {title} gebouwd?" if language == "nl" else f"What tools were used to build {title}?", row.get("technologies") or [title]),
            ]:
                evidence = json.dumps(row, ensure_ascii=False) + f"\nPage: {path}"
                evaluation.append({"language": language, "question": question, "group": "public-project-variation",
                    "expected_terms": terms, "forbidden_terms": [],
                    "prompt_without_glossary": make_question(language, question, evidence),
                    "prompt": make_question(language, question, evidence, glossary)})
    evaluation_questions = {case["question"].casefold() for case in evaluation}
    train = [row for row in train if row["messages"][0]["content"].splitlines()[-1].split(": ", 1)[-1].casefold() not in evaluation_questions]
    random.Random(42).shuffle(train)
    manifest = {"train_examples": len(train), "evaluation_examples": len(evaluation), "glossary_entries": len(glossary),
        "public_projects": {lang: len(rows) for lang, rows in snapshot["languages"].items()},
        "project_snapshot_at": snapshot["captured_at"],
        "source_sha256": {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
            for path in [ROOT / "src/main/resources/chat/facts.json", HERE / "glossary.json"]},
        "project_snapshot_sha256": hashlib.sha256(json.dumps(snapshot, sort_keys=True, ensure_ascii=False).encode()).hexdigest(),
        "limits": "Public profile and project snapshot; no CMS/private settings/messages. Definitions are technical background, not personal facts. Agent-written development cases, not an independent benchmark.",
        "comparison": "Raw generations in four conditions: before/after LoRA, with/without question-specific definitions. No navigation bypass or source fallback. No automatic model selection or deployment."}
    return train, evaluation, manifest


def prepare(snapshot):
    train, evaluation, manifest = build_glossary(snapshot)
    files = {name: (HERE / name).read_bytes() for name in ("train.py", "glossary_support.py", "glossary.json")}
    for name, rows in (("train.jsonl", train), ("evaluation.jsonl", evaluation)):
        files[f"data/{name}"] = "".join(json.dumps(row, ensure_ascii=False) + "\n" for row in rows).encode("utf-8")
    files["data/manifest.json"] = json.dumps(manifest, indent=2).encode("utf-8")
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        for name, data in files.items():
            archive.writestr(name, data)
    payload = base64.b64encode(buffer.getvalue()).decode("ascii")

    def md(text):
        return {"cell_type": "markdown", "metadata": {}, "source": text.splitlines(keepends=True)}

    def code(text):
        return {"cell_type": "code", "metadata": {}, "source": text.splitlines(keepends=True), "execution_count": None, "outputs": []}

    cells = [
        md("# Gemma: begrippen, Janek en publieke projecten\n\nNieuwe proef; de eerdere adapters zijn afgekeurd. Gebruik een gratis T4-GPU en herstart de runtime voordat je begint. Vier vergelijkingen: basismodel zonder/met definities, daarna bijgetraind zonder/met definities. Dezelfde vragen, bronnen en decodeerinstellingen in alle vier fasen. Er zijn geen bronfallbacks of automatische navigatie-antwoorden die modelproblemen verbergen.\n\nDe dataset bevat publieke profielinformatie, navigatie en een momentopname van de publieke projecten-API. Geen CMS, geheimen of bezoekersgegevens. Een definitie bewijst niets over Janeks ervaring. Lees de antwoorden zelf: trefwoorden zijn geen nauwkeurigheidsmeting.\n"),
        md("## 1. Libraries installeren\n"),
        code('%pip install -q "transformers==4.57.1" "peft==0.17.1" "accelerate==1.10.1" sentencepiece protobuf\n'),
        md(f"## 2. Ingebouwd pakket laden\n{len(train)} tweetalige trainingsvoorbeelden; {len(evaluation)} aparte ontwikkelvragen; {len(json.loads((HERE / 'glossary.json').read_text(encoding='utf-8')))} definities. De projectmomentopname dateert van {snapshot['captured_at']}. Na wijzigingen op de website moet je het pakket opnieuw genereren. Geen losse upload nodig.\n"),
        code(f'''import base64, io, zipfile
from pathlib import Path
payload = base64.b64decode("{payload}")
allowed = {set(files)!r}
with zipfile.ZipFile(io.BytesIO(payload)) as archive:
    if set(archive.namelist()) != allowed:
        raise ValueError("Onverwachte bestanden in trainingspakket")
    for name in sorted(allowed):
        target = Path(name)
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(archive.read(name))
del payload
'''),
        md("## 3. Basismeting, korte LoRA-training en nameting\nVul het Read-token alleen afgeschermd in. De training start van het originele model. Eén epoch, leersnelheid 0.00002 en LoRA-rank 4 beperken de wijziging ten opzichte van de eerdere proef; dat garandeert geen verbetering. Geen Hub-upload en geen automatische deployment.\n"),
        code('''import getpass, importlib
import train
importlib.reload(train)
hf_token = getpass.getpass("Hugging Face Read-token: ")
try:
    result = train.run(hf_token=hf_token, data_directory="data", output_directory="glossary-result",
        epochs=1, learning_rate=0.00002, lora_rank=4,
        evaluation_variants={"without_glossary": "prompt_without_glossary", "with_glossary": "prompt"})
    print(result)
finally:
    hf_token = None
'''),
        md("## 4. Vier verslagen vergelijken en downloaden\nControleer of relationele databases over tabellen gaan, of Redis een techniek blijft, of frameworkvragen Laravel noemen, of projectvragen de juiste titel/technieken/pagina noemen en of ontbrekende gegevens niet worden verzonnen. Let ook op lege antwoorden, herhaling, ontkenningen, Nederlands/Engels en afgebroken zinnen. Alleen een hogere trefwoordscore is onvoldoende.\n"),
        code('''import json, shutil
from pathlib import Path
from google.colab import files
for phase in ("baseline_without_glossary", "baseline_with_glossary", "trained_without_glossary", "trained_with_glossary"):
    report = json.loads(Path(f"glossary-result/{phase}.json").read_text())
    print("\\n", phase.upper())
    for row in report["results"]:
        print(row["question"], "\\n→", row["answer"])
        print("Leeg:", row["empty"], "Afgebroken:", row["truncated"], "\\n")
shutil.make_archive("gemma-glossary-result", "zip", "glossary-result")
files.download("gemma-glossary-result.zip")
'''),
    ]
    notebook = {"cells": cells, "metadata": {"kernelspec": {"display_name": "Python 3", "language": "python", "name": "python3"}, "language_info": {"name": "python"}, "colab": {"provenance": []}, "accelerator": "GPU"}, "nbformat": 4, "nbformat_minor": 5}
    (HERE / "gemma_glossary_training.ipynb").write_text(json.dumps(notebook, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    (OUTPUT / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--refresh-public-projects", action="store_true")
    arguments = parser.parse_args()
    if arguments.refresh_public_projects:
        snapshot = refresh_projects()
    elif SNAPSHOT.is_file():
        snapshot = json.loads(SNAPSHOT.read_text(encoding="utf-8"))
    else:
        raise SystemExit("Run with --refresh-public-projects while Spring is running; never silently use invented project data.")
    prepare(snapshot)
