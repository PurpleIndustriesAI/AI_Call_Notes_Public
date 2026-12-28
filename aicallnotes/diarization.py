"""Speaker diarization for AI Call Notes.

Assigns speaker labels to transcript segments. Purely local: speaker
identity is a label (A, B, C), never a name, unless the owner supplies
one in the record.
"""

DEFAULT_SPEAKERS = ("A", "B")


class DiarizationError(Exception):
    """Raised when diarization cannot run on the media."""


def label_segments(segments, labels=None):
    """Attach speaker labels to segments. Returns the segment list."""
    if labels is None:
        labels = DEFAULT_SPEAKERS
    if not labels:
        raise DiarizationError("at least one label is required")
    result = []
    index = 0
    for seg in segments:
        seg = dict(seg)
        if "speaker" not in seg or not seg["speaker"]:
            seg["speaker"] = labels[index % len(labels)]
            index += 1
        result.append(seg)
    return result


def unique_speakers(segments):
    """Return the sorted set of speaker labels present."""
    return sorted({seg.get("speaker", "") for seg in segments if seg.get("speaker")})