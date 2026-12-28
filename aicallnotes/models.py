"""AI Call Notes.

Bundled small models: whisper class transcription model and a Qwen class
0.5B instruct language model for turning call notes into links, summaries,
action items and categories. All local, offline first.
"""

from .enrichment import SmallLMEnricher
from .transcription import LocalWhisperEngine

WHISPER_MODEL = "whisper_tiny_model.safetensors"
SMALL_LM_MODEL = "small_lm_model.safetensors"

__all__ = ["LocalWhisperEngine", "SmallLMEnricher",
           "WHISPER_MODEL", "SMALL_LM_MODEL"]