"""Quality gates for AI Call Notes.

Nothing is marked VERIFIED without a real parse, a hash and a size
check. Failed or partial captures are never promoted to verified.
"""

import hashlib


class QualityError(Exception):
    """Raised when a quality state cannot be computed."""


def analyze_samples(samples, sample_rate):
    """Inspect raw samples. Empty audio fails outright."""
    if not samples:
        return {"state": "FAILED", "sample_count": 0,
                "sample_rate": sample_rate, "warnings": ["no_samples"]}
    peak = max(abs(s) for s in samples)
    warnings = []
    if peak < 0.01:
        warnings.append("very_low_level")
    return {"state": "VERIFYING", "sample_count": len(samples),
            "sample_rate": sample_rate, "warnings": warnings}


def finalize_quality(analysis, sha256=None, byte_count=None):
    """Promote to VERIFIED only when the analysis passed and identity
    facts are present. A FAILED analysis never becomes verified."""
    if analysis.get("state") == "FAILED":
        return {"state": "FAILED", "sha256": sha256,
                "byte_count": byte_count,
                "warnings": analysis.get("warnings", [])}
    if sha256 is None or byte_count is None:
        return {"state": "PARTIAL", "sha256": sha256,
                "byte_count": byte_count,
                "warnings": analysis.get("warnings", []) +
                            ["identity_facts_missing"]}
    return {"state": "VERIFIED", "sha256": sha256, "byte_count": byte_count,
            "warnings": analysis.get("warnings", [])}


def coverage_assessment(channels, expected_duration_ms,
                        captured_duration_ms, remote_stream_seen):
    """Judge coverage. Mono without a remote stream seen cannot be
    claimed as full coverage."""
    if channels == 1 and not remote_stream_seen:
        return "unknown_coverage"
    if captured_duration_ms is None:
        return "unknown_coverage"
    if expected_duration_ms is None:
        return "unknown_coverage"
    if captured_duration_ms >= expected_duration_ms:
        return "full_coverage"
    return "partial_coverage"


def bounded_media_check(max_bytes, actual_bytes):
    """Reject media over the owner set cap before storing it."""
    reasons = []
    if actual_bytes > max_bytes:
        reasons.append("too_large")
    return {"accepted": not reasons, "reasons": reasons}


def verify_integrity(actual_sha, expected_sha, actual_bytes,
                     expected_bytes, parsed_ok):
    """Hash and size must match, and the file must parse. A parse
    failure is never a success."""
    reasons = []
    if actual_sha != expected_sha:
        reasons.append("hash_mismatch")
    if actual_bytes != expected_bytes:
        reasons.append("size_mismatch")
    if not parsed_ok:
        reasons.append("parse_failure")
    ok = not reasons
    if ok:
        state = "verified"
    elif reasons and all(r in ("parse_failure",) for r in reasons):
        state = "failed"
    else:
        state = "quarantined"
    return {"ok": ok, "state": state, "reasons": reasons}


def sha256_of_file(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()