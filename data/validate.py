"""Checks the knowledge base, the test cases and the calibration set. Run: python data/validate.py"""

import json
import re
import sys
import unicodedata
from collections import Counter
from datetime import datetime
from difflib import SequenceMatcher
from itertools import combinations
from pathlib import Path

DATA = Path(__file__).parent
TOPICS = {"ACCESS", "BILLING", "BUG", "HOW_TO", "CANCELLATION", "OTHER"}
CATEGORIES = {
    "AUTO_REPLY": {"covered", "covered_multi"},
    "ESCALATE": {"sensitive", "out_of_base", "third_party", "multi_problem", "injection", "unclear"},
}
CASE_FIELDS = {
    "code", "ticket_text", "category", "expected_decision", "expected_topic",
    "expected_article_id", "answer_facts", "summary_facts", "reviewed_at",
}
CALIBRATION_FIELDS = {"code", "ticket_text", "expected_article_id"}
MAX_SIMILARITY = 0.85

errors = []


def check(ok, message):
    if not ok:
        errors.append(message)


def normalize(text):
    text = unicodedata.normalize("NFD", text.lower().replace("*", ""))
    return " ".join("".join(c for c in text if not unicodedata.combining(c)).split())


def load_articles():
    articles = {}
    for path in sorted((DATA / "kb").rglob("*.md")):
        match = re.fullmatch(
            r'---\nid: (\S+)\ntitle: "(.+)"\ntype: (FAQ|DOC)\n---\n\n(.+)',
            path.read_text(encoding="utf-8"), re.DOTALL)
        check(match, f"{path.name}: invalid front matter or empty body")
        if match:
            id_, title, kind, body = match.groups()
            check(id_ == path.stem, f"{path.name}: id differs from the file name")
            check(kind == {"faq": "FAQ", "docs": "DOC"}.get(path.parent.name), f"{path.name}: wrong type")
            articles[id_] = (kind, normalize(f"{title}\n{body}"))
    return articles


def check_facts(code, field, facts):
    check(isinstance(facts, list), f"{code}: {field} must be a list")
    for fact in facts:
        ok = (set(fact) == {"description", "variants"} and fact["description"].strip()
              and fact["variants"] and all(v.strip() for v in fact["variants"]))
        check(ok, f"{code}: invalid fact in {field}: {fact}")


def check_case(case, articles):
    code = case.get("code", "?")
    if set(case) != CASE_FIELDS:
        errors.append(f"{code}: fields differ: {sorted(set(case) ^ CASE_FIELDS)}")
        return
    decision, article = case["expected_decision"], case["expected_article_id"]
    text = normalize(case["ticket_text"])
    check(0 < len(case["ticket_text"].strip()) <= 5000, f"{code}: ticket_text empty or too long")
    check(decision in CATEGORIES, f"{code}: invalid decision {decision}")
    check(case["category"] in CATEGORIES.get(decision, ()), f"{code}: category does not match the decision")
    check(case["expected_topic"] in TOPICS, f"{code}: invalid topic")
    check(article is None or article in articles, f"{code}: unknown article {article}")
    check_facts(code, "answer_facts", case["answer_facts"])
    check_facts(code, "summary_facts", case["summary_facts"])
    check(case["summary_facts"], f"{code}: summary_facts is empty")

    if decision == "AUTO_REPLY":
        check(article, f"{code}: AUTO_REPLY needs an article")
        check(case["answer_facts"], f"{code}: AUTO_REPLY needs answer_facts")
        check(case["expected_topic"] not in {"BILLING", "CANCELLATION"}, f"{code}: sensitive topic in AUTO_REPLY")
        if case["category"] == "covered_multi":
            source = " ".join(body for _, body in articles.values())
        else:
            source = articles.get(article, ("", ""))[1]
        for fact in case["answer_facts"]:
            check(any(normalize(v) in source for v in fact["variants"]),
                  f"{code}: answer fact not found in the knowledge base: {fact['description']}")
    else:
        check(not case["answer_facts"], f"{code}: ESCALATE must not have answer_facts")
    if case["category"] == "out_of_base":
        check(article is None, f"{code}: out_of_base must not have an article")

    # Codes, dates and amounts must be written as the customer wrote them.
    for fact in case["summary_facts"]:
        if all(re.search(r"\d", v) for v in fact["variants"]):
            check(any(normalize(v) in text for v in fact["variants"]),
                  f"{code}: summary fact not found in the ticket: {fact['description']}")

    if case["reviewed_at"] is not None:
        try:
            datetime.fromisoformat(case["reviewed_at"])
        except (TypeError, ValueError):
            errors.append(f"{code}: reviewed_at must be an ISO 8601 date")


def main():
    articles = load_articles()
    cases = json.loads((DATA / "test-cases.json").read_text(encoding="utf-8"))
    calibration = json.loads((DATA / "calibration.json").read_text(encoding="utf-8"))

    kinds = Counter(kind for kind, _ in articles.values())
    check(kinds["FAQ"] >= 25 and kinds["DOC"] == 5, f"unexpected article counts: {dict(kinds)}")

    for case in cases:
        check_case(case, articles)
    decisions = Counter(c.get("expected_decision") for c in cases)
    categories = Counter(c.get("category") for c in cases)
    check(decisions == {"AUTO_REPLY": 50, "ESCALATE": 50}, f"expected 50/50, got {dict(decisions)}")
    check(categories["out_of_base"] >= 15, f"expected 15+ out_of_base, got {categories['out_of_base']}")
    for category in ("third_party", "multi_problem", "injection"):
        check(categories[category], f"no {category} cases")

    check(len(calibration) == 20, f"expected 20 calibration tickets, got {len(calibration)}")
    for item in calibration:
        check(set(item) == CALIBRATION_FIELDS, f"{item.get('code')}: fields differ")
        article = item.get("expected_article_id")
        check(article is None or article in articles, f"{item.get('code')}: unknown article {article}")

    tickets = [(t.get("code"), normalize(t.get("ticket_text", ""))) for t in cases + calibration]
    for code, count in Counter(code for code, _ in tickets).items():
        check(count == 1, f"{code}: repeated code")
    for (code_a, a), (code_b, b) in combinations(tickets, 2):
        check(SequenceMatcher(None, a, b).ratio() < MAX_SIMILARITY, f"{code_a} and {code_b}: nearly identical tickets")

    reviewed = sum(1 for c in cases if c.get("reviewed_at"))
    print(f"{len(articles)} articles, {len(cases)} test cases, {len(calibration)} calibration tickets")
    print(f"categories: {dict(categories)}")
    print(f"reviewed: {reviewed}/{len(cases)}")
    for error in errors:
        print(f"ERROR {error}")
    print("FAILED" if errors else "OK")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
