"""Question-specific definitions, kept separate from evidence about Janek."""

import re


def definitions_for(question, glossary):
    matches = []
    for entry in glossary:
        if any(re.search(r"(?<!\w)" + re.escape(term) + r"(?!\w)", question, re.I)
                for term in entry["terms"]):
            matches.append(entry)
    return matches[:2]


def make_question(language, question, evidence, glossary=()):
    definitions = definitions_for(question, glossary)
    instruction = {
        "nl": "Beantwoord kort en concreet in het Nederlands. Spreek over Janek. Gebruik voor feiten over hem en zijn projecten alleen de websitebron. Definities leggen woorden uit en bewijzen geen ervaring. Neem e-mailadressen en datums alleen over als ze expliciet gepubliceerd zijn. Zonder antwoord in de bron: Die vraag kan ik niet beantwoorden.",
        "en": "Answer briefly and specifically in English. Speak about Janek. Use only the website source for facts about him and his projects. Definitions explain words and do not prove experience. Only repeat email addresses and dates if explicitly published. If the source has no answer: I cannot answer that question.",
    }[language]
    text = instruction + "\n\n" + ("Websitebron:" if language == "nl" else "Website source:") + "\n" + evidence
    if definitions:
        text += "\n\n" + ("Begrippen (geen persoonlijke feiten):" if language == "nl" else "Definitions (not personal facts):")
        text += "\n" + "\n".join(entry[language] for entry in definitions)
    text += "\n\n" + ("Vraag: " if language == "nl" else "Question: ") + question
    return text
