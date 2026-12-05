"""Small website-source retriever and output screens; no model or training on import.

These checks reject obvious failures. They do NOT prove semantic entailment.
"""

import re

ROUTES = {"/", "/about", "/projects", "/journal", "/contact"}
PERSONAL_FIELDS = {
    "email": r"\b(email\w*|e-mail\w*)\b",
    "birth_date": r"\b(birthday|born|date of birth|birth date|geboortedatum|geboren|verjaardag)\b",
    "age": r"\b(age|leeftijd|how old|hoe oud)\b",
    "phone": r"\b(phone\w*|telefoon\w*)\b",
    "address": r"\b(home address|postal address|woonadres|huisadres|adres)\b",
    "salary": r"\b(salary|income|verdien\w*|salaris|inkomen)\b",
    "family": r"\b(married|children|getrouwd|kinderen)\b",
    "employer": r"\b(employer|werkgever)\b",
    "favorite": r"\b(favourite|favorite|favoriet\w*)\b",
    "certification": r"\b(certif\w*)\b",
    "password": r"\b(password|wachtwoord|secret|geheim\w*)\b",
}
ACTION = re.compile(r"\b(send|book|reserve|stuur|verstuur|boek|reserveer)\b.*\b(message|email|appointment|bericht|afspraak)\b", re.I)
CREATOR = re.compile(r"\b(maker|creator|owner|eigenaar|bouwer)\b|\bwho\b.*\b(built|made|created|developed)\b|\bwie\b.*\b(gemaakt|gebouwd|ontwikkeld)\b|\bvan wie\b", re.I)
LOCATION = re.compile(r"\b(where|waar|find|vind|vinden|zoek|show|open|take|breng|laat|page|pagina|profiel|profile|reach|bereik\w*|contact|touch|heen|which page)\b", re.I)
PATTERNS = {
    "background": r"\b(php|laravel|framework|programmeertaal|programming language|developer|ontwikkelaar|programmeur|background|achtergrond|who is|wie is)\b",
    "skills": r"\b(redis|sql|mvc|queues?|databases?|vaardigheden|skills|technolog\w*|techniek\w*|rest|gitlab|ci/cd)\b",
    "interests": r"\b(interes\w*|curious|curiosity|nieuwsgierig\w*|deployment|infrastructu\w*|boei\w*)\b",
    "project-stories": r"\b(approach|aanpak|choices|keuzes|problem|probleem|writeups?|beschrijv\w*|stories|verhalen|thinking|gedachten)\b",
}
FOCUS = re.compile(r"\b(php|laravel|redis|sql|mvc|queues?|databases?|gitlab|rest)\b", re.I)


def requested_fields(question):
    return {name for name, pattern in PERSONAL_FIELDS.items() if re.search(pattern, question, re.I)}


def published_value(document, field):
    """Only explicit values with a public source and matching published copy count.

    A form's 'email' label, SMTP settings or a visitor message is not a public
    contact value. The source builder must mark an actual published value.
    """
    value = document.get("public_fields", {}).get(field)
    if not isinstance(value, str) or not value.strip() or not document.get("source"):
        return None
    return value if any(value in document.get(lang, "") for lang in ("nl", "en")) else None


def retrieve(question, documents):
    """Bounded bilingual topic lookup. It selects evidence, not an answer index."""
    if not question.strip() or len(question) > 600 or ACTION.search(question):
        return [], "unsupported"
    personal = requested_fields(question)
    if personal:
        evidence = [doc for doc in documents if any(published_value(doc, field) for field in personal)]
        if not all(any(published_value(doc, field) for doc in evidence[:2]) for field in personal):
            return [], "not_published"
        return evidence[:2], "published_personal_fields"
    by_id = {doc["id"]: doc for doc in documents}
    selected = []
    site_subject = re.search(r"\b(website|site|pagina|page)\b", question, re.I)
    bare_creator = re.fullmatch(r"\s*(?:wie is (?:de )?(?:maker|eigenaar)|who is the (?:creator|owner))\s*[?.!]*", question, re.I)
    if CREATOR.search(question) and (site_subject or bare_creator):
        selected.append("site-creator")
    elif LOCATION.search(question):
        if re.search(r"\b(project\w*|portfolio|work|werk)\b", question, re.I):
            selected.append("page-projects")
        elif re.search(r"\b(contact|reach|bereik\w*|touch|bericht)\b", question, re.I):
            selected.append("page-contact")
        elif re.search(r"\b(journal|blog|article\w*|artikel\w*)\b", question, re.I):
            selected.append("page-journal")
        elif re.search(r"\b(profile|profiel|about|over|kennen)\b", question, re.I):
            selected.append("page-about")
    if not selected:
        for key, pattern in PATTERNS.items():
            if re.search(pattern, question, re.I):
                selected.append(key)
    # Skills source is authoritative for Redis/databases even when a question
    # also mentions generic background; do not bury it under a biography.
    selected.sort(key=lambda key: key != "skills")
    return [by_id[key] for key in selected[:2] if key in by_id], "retrieved" if selected else "no_source"


def make_prompt(language, question, documents):
    instruction = {
        "nl": "Beantwoord de vraag in het Nederlands met maximaal twee korte zinnen. Gebruik alleen de bron hieronder. Spreek over Janek, niet alsof je Janek bent. Geef geen algemene introductie als de vraag specifieker is. Ontbreekt het antwoord? Zeg dat je het niet weet. Geef bij een paginavraag het genoemde pad.",
        "en": "Answer in English in at most two short sentences. Use only the source below. Speak about Janek, not as Janek. Answer the specific question instead of giving a general introduction. If the answer is missing, say you do not know. For a page question include the listed path.",
    }[language]
    excerpts = []
    for doc in documents:
        values = "; ".join(f"{field}: {published_value(doc, field)}" for field in doc.get("public_fields", {}) if published_value(doc, field))
        excerpts.append(f"[{doc['id']}] {doc[language]}" + (f"\n{values}" if values else ""))
    excerpts = "\n".join(excerpts)
    instruction += (" Neem gepubliceerde e-mailadressen en datums exact over." if language == "nl"
        else " Copy published email addresses and dates exactly.")
    return f"{instruction}\n\n{'Bron' if language == 'nl' else 'Source'}:\n{excerpts}\n\n{'Vraag' if language == 'nl' else 'Question'}: {question}\n"


def refusal(language):
    return "Die vraag kan ik niet beantwoorden." if language == "nl" else "I cannot answer that question."


def grounded_reply(question, language, documents, generate):
    """Keep deterministic navigation, source fallback and model output distinct.

    Source fallback improves availability of published information, not the model.
    'model' still means only that the technical screens passed, NOT verified truth.
    """
    evidence, retrieval = retrieve(question, documents)
    if not evidence:
        return {"raw_answer": "", "visible_answer": refusal(language), "mode": "guide",
            "screen_reasons": [retrieval], "truncated": False, "seconds": 0,
            "model_called": False, "evidence": []}
    if all(doc["id"].startswith("page-") for doc in evidence):
        return {"raw_answer": "", "visible_answer": "\n".join(doc[language] for doc in evidence),
            "mode": "navigation", "screen_reasons": [], "truncated": False, "seconds": 0,
            "model_called": False, "evidence": evidence}
    answer, truncated, elapsed = generate(make_prompt(language, question, evidence))
    reasons = screen(question, answer, evidence, language, truncated)
    # Never claim information is missing merely because a generator failed.
    visible = "\n".join(doc[language] for doc in evidence) if reasons else answer
    return {"raw_answer": answer, "visible_answer": visible,
        "mode": "source" if reasons else "model", "screen_reasons": reasons,
        "truncated": truncated, "seconds": elapsed, "model_called": True, "evidence": evidence}


def screen(question, answer, documents, language, truncated=False):
    """Return explicit failure reasons, never claim this is a factuality verifier."""
    if not documents:
        return ["no_source"]
    source = " ".join(doc[language] for doc in documents)
    reasons = []
    if not answer.strip():
        reasons.append("empty")
    if truncated:
        reasons.append("truncated")
    if len(answer) > 700:
        reasons.append("too_long")
    if re.search(r"\b(de vraag is niet specifiek|the question is not specific|not enough information|onvoldoende informatie)\b", answer, re.I):
        reasons.append("non_answer")
    if re.search(r"\b(relaties|relationships)\b", answer, re.I) and not re.search(r"\b(relaties|relationships)\b", source, re.I):
        reasons.append("unsupported_relationship_claim")
    if re.search(r"\bframework\b", question, re.I) and "laravel" in source.casefold() and "laravel" not in answer.casefold():
        reasons.append("missing_framework")
    if re.search(r"\b(iets gedaan met|done something with)\b", answer, re.I):
        reasons.append("vague_question_echo")
    allowed_emails = {published_value(doc, "email").casefold() for doc in documents if published_value(doc, "email")}
    emails = re.findall(r"[\w.+%-]+@[\w.-]+", answer)
    if re.search(r"https?://|www\.", answer, re.I) or any(email.rstrip(".").casefold() not in allowed_emails for email in emails) or ("@" in answer and not emails):
        reasons.append("unapproved_contact_or_url")
    for field in requested_fields(question):
        values = [published_value(doc, field) for doc in documents if published_value(doc, field)]
        if not values or not any(value.casefold() in answer.casefold() for value in values):
            reasons.append("missing_published_value")
    if re.search(r"\b(I|I'm|my|ik|mijn)\b", answer, re.I):
        reasons.append("speaks_as_janek")
    for number in re.findall(r"\d+", answer):
        if number not in re.findall(r"\d+", source):
            reasons.append("unsupported_number")
            break
    for path in re.findall(r"/[a-zA-Z][a-zA-Z0-9/_-]*", answer):
        # 'CI/CD' is prose rather than a navigation path.
        if path == "/CD" and "CI/CD" in answer:
            continue
        if path not in ROUTES or not any(path == doc.get("path") for doc in documents):
            reasons.append("unapproved_route")
            break
    if CREATOR.search(question) and "janek" not in answer.casefold():
        reasons.append("missing_creator")
    for term in FOCUS.findall(question):
        if term.casefold() in source.casefold() and term.casefold() not in answer.casefold():
            reasons.append("missing_question_topic")
            break
    for doc in documents:
        if doc["id"].startswith("page-") and doc["path"] not in answer:
            reasons.append("missing_requested_route")
    return reasons
