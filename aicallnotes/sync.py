"""Sync and vault for AI Call Notes.

Local only by default. A vault blob is encrypted with AES GCM; a wrong
key decrypts to a different result, never to the original text.
"""

import base64
import hashlib
import os

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

NONCE_BYTES = 12


class SyncError(Exception):
    """Raised when a sync operation cannot proceed."""


def _key(key_text):
    return hashlib.sha256(key_text.encode("utf-8")).digest()


def encrypt_blob(plaintext, key):
    """Encrypt a string under a key. The nonce is stored with the
    blob. Returns a base64 blob."""
    nonce = os.urandom(NONCE_BYTES)
    data = AESGCM(_key(key)).encrypt(nonce, plaintext.encode("utf-8"),
                                     None)
    return base64.b64encode(nonce + data).decode("ascii")


def decrypt_blob(blob, key):
    """Decrypt a blob. A wrong key or a corrupt blob yields None,
    never the original text and never a crash."""
    try:
        raw = base64.b64decode(blob)
        return AESGCM(_key(key)).decrypt(raw[:NONCE_BYTES],
                                         raw[NONCE_BYTES:], None).decode(
            "utf-8")
    except (InvalidTag, ValueError, TypeError):
        return None


class LocalOnlySync(dict):
    """Local only sync policy. Dict access for the data, attribute
    access for the mode."""

    def __getattr__(self, name):
        try:
            return self[name]
        except KeyError:
            raise AttributeError(name) from None


def reconcile_upload(store, call_id, content_sha):
    """One logical call uploads once. Re upload of the same content is
    skipped; changed content is reconciled."""
    store.setdefault("sync_objects", [])
    for obj in store["sync_objects"]:
        if obj["call_id"] == call_id and not obj["tombstone"]:
            if obj["content_sha"] == content_sha:
                return {"state": "skipped", "call_id": call_id}
            obj["content_sha"] = content_sha
            return {"state": "reconciled", "call_id": call_id}
    store["sync_objects"].append({"call_id": call_id,
                                  "content_sha": content_sha,
                                  "tombstone": False})
    return {"state": "uploaded", "call_id": call_id}


def apply_remote_change(store, call_id, remote_sha, local_sha, deleted):
    """Apply a remote change. Conflicts are surfaced, never silently
    dropped. A delete tombstones the object."""
    if deleted:
        store.setdefault("sync_objects", []).append(
            {"call_id": call_id, "content_sha": None, "tombstone": True})
        return "tombstoned"
    if remote_sha == local_sha:
        return "no_conflict"
    return "conflict_surfaced"


def account_isolation_ok(account_a, account_b):
    """Only the same account shares data. Cross account access is a
    leak."""
    return account_a == account_b and bool(account_a)


def local_only_policy():
    """Local only: no upload, no provider webhook."""
    return LocalOnlySync(allows_upload=False,
                         allows_provider_webhook=False,
                         storage="local",
                         mode="local_only")