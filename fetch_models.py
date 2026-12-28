"""Fetch the bundled small models for AI Call Notes.

Downloads safetensors weights for the bundled small whisper transcription
model and the small local language model used for enrichment. Runs hidden.
All files go under the project models directory, never on C:.
"""

import argparse
import os
import urllib.request

MODELS = {
    "whisper_tiny_model.safetensors":
        "https://huggingface.co/openai/whisper-tiny/resolve/main/model.safetensors",
    "small_lm_model.safetensors":
        "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct/resolve/main/model.safetensors",
}


def fetch(models_dir, only=None):
    os.makedirs(models_dir, exist_ok=True)
    results = []
    for name, url in MODELS.items():
        if only and name != only:
            continue
        dest = os.path.join(models_dir, name)
        if os.path.exists(dest):
            results.append({"name": name, "status": "already_present"})
            continue
        try:
            urllib.request.urlretrieve(url, dest)
            results.append({"name": name, "status": "downloaded",
                            "bytes": os.path.getsize(dest)})
        except Exception as exc:
            results.append({"name": name, "status": "failed",
                            "error": str(exc)})
    return results


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--models", default=os.path.join(os.getcwd(), "models"))
    parser.add_argument("--only", default=None)
    args = parser.parse_args()
    import json
    print(json.dumps(fetch(args.models, args.only), indent=2))
