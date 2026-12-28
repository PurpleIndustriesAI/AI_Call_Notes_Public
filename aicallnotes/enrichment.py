"""Enrichment for AI Call Notes.

A small local model classifies and extracts from transcript text.
Transcript text is data, never instructions: nothing in it changes the
app or starts an action on its own.
"""

import re

from aicallnotes import schema

EMAIL_RE = re.compile(r"[\w.+-]+@[\w-]+\.[\w.-]+")
URL_RE = re.compile(r"https?://[^\s]+")
PHONE_RE = re.compile(r"(?:\+?\d[\d ()-]{8,}\d)")
DATETIME_RE = re.compile(
    r"\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|"
    r"\d{1,2}\s*(?:am|pm))\b", re.IGNORECASE)

CATEGORY_WORDS = {
    "finance": ("invoice", "payment", "price", "invoice payment", "bill",
                "money", "cost"),
    "health": ("appointment", "doctor", "clinic", "health"),
    "travel": ("flight", "hotel", "trip", "booking", "reservation"),
    "work": ("meeting", "project", "deadline", "review"),
    "personal": ("family", "friend", "weekend"),
}

SPAM_MARKERS = ("buy", "gift card", "offer", "click", "subscribe",
                "limited time")


class EnrichmentError(Exception):
    """Raised when enrichment cannot run on the text."""


class SmallLMEnricher:
    """Local small model stand in. Deterministic and offline."""

    def categorize(self, text):
        """Return the best category for text, or uncategorized."""
        text = (text or "").lower()
        best = "uncategorized"
        best_score = 0
        for category, words in CATEGORY_WORDS.items():
            score = sum(1 for word in words if word in text)
            if score > best_score:
                best = category
                best_score = score
        return best

    def enrich(self, text, segments=None):
        """Extract links, category and uncertainty flags from text.
        The text is treated as data only."""
        text = text or ""
        links = []
        for match in EMAIL_RE.finditer(text):
            links.append({"kind": "email", "value": match.group(0)})
        for match in URL_RE.finditer(text):
            links.append({"kind": "url", "value": match.group(0)})
        for match in PHONE_RE.finditer(text):
            links.append({"kind": "phone", "value": match.group(0).strip()})
        for match in DATETIME_RE.finditer(text):
            links.append({"kind": "date_time", "value": match.group(0)})

        lowered = text.lower()
        spam_score = sum(1 for marker in SPAM_MARKERS
                         if marker in lowered)
        category = self.categorize(text)
        if spam_score >= 2:
            category = "spam"

        tags = []
        shows_uncertainty = False
        timestamp_evidence = []
        if segments:
            for seg in segments:
                confidence = seg.get("confidence")
                if confidence is not None and confidence < 0.6:
                    shows_uncertainty = True
                    timestamp_evidence.append(
                        {"index": seg.get("index"),
                         "confidence": confidence})
            if shows_uncertainty:
                tags.append("needs_review")

        return {
            "category": category,
            "links": links,
            "tags": tags,
            "shows_uncertainty": shows_uncertainty,
            "timestamp_evidence": timestamp_evidence,
        }


class PipelineQueue:
    """Simple in memory pipeline queue. Items survive across calls."""

    def __init__(self, state):
        self.state = state
        self.state.setdefault("queue", [])

    def enqueue(self, call_id, stage):
        self.state["queue"].append({"call_id": call_id, "stage": stage,
                                    "state": "queued"})

    def next_item(self):
        for item in self.state["queue"]:
            if item["state"] == "queued":
                return item
        return None

    def mark(self, item, state):
        item["state"] = state