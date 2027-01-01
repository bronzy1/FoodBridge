"""
Lean, 100% free, zero-API-key local food image classifier using ONNX Runtime.

Uses the quantized INT8 Swin Transformer fine-tuned on Food-101
(`onnx-community/swin-finetuned-food101-ONNX`, ~89 MB) with Pillow + NumPy only
— no PyTorch or Hugging Face Transformers required.

Safety & Honesty Rule (PRD v2.0 §20):
    This classifier drafts advisory item metadata for human review ONLY.
    It never inspects freshness, certifies food safety, or predicts edibility.
"""

from __future__ import annotations

import io
import json
import logging
import threading
import time
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

import httpx
import numpy as np

from backend.app.core.config import settings

logger = logging.getLogger(__name__)

HF_BASE_URL = "https://huggingface.co/onnx-community/swin-finetuned-food101-ONNX/resolve/main"
MODEL_FILENAME = "model_int8.onnx"
CONFIG_FILENAME = "config.json"
MODEL_NAME = "swin-finetuned-food101-int8"

# ImageNet normalization matching preprocessor_config.json exactly
_MEAN = np.array([0.485, 0.456, 0.406], dtype=np.float32).reshape(3, 1, 1)
_STD = np.array([0.229, 0.224, 0.225], dtype=np.float32).reshape(3, 1, 1)

# Cooldown after a failed download attempt (avoid stalling requests when offline)
_DOWNLOAD_RETRY_COOLDOWN_SEC = 300.0

# Complete Food-101 category / dietary mappings
_NON_VEG_LABELS = {
    "baby_back_ribs",
    "beef_carpaccio",
    "beef_tartare",
    "breakfast_burrito",
    "caesar_salad",
    "ceviche",
    "chicken_curry",
    "chicken_quesadilla",
    "chicken_wings",
    "clam_chowder",
    "club_sandwich",
    "crab_cakes",
    "croque_madame",
    "deviled_eggs",
    "eggs_benedict",
    "escargots",
    "filet_mignon",
    "fish_and_chips",
    "foie_gras",
    "fried_calamari",
    "grilled_salmon",
    "gyoza",
    "hamburger",
    "hot_and_sour_soup",
    "hot_dog",
    "huevos_rancheros",
    "lobster_bisque",
    "lobster_roll_sandwich",
    "mussels",
    "omelette",
    "oysters",
    "pad_thai",
    "paella",
    "peking_duck",
    "pho",
    "pork_chop",
    "poutine",
    "prime_rib",
    "pulled_pork_sandwich",
    "ramen",
    "sashimi",
    "scallops",
    "shrimp_and_grits",
    "spaghetti_bolognese",
    "spaghetti_carbonara",
    "steak",
    "sushi",
    "tacos",
    "takoyaki",
    "tuna_tartare",
}

_BAKERY_LABELS = {
    "apple_pie",
    "baklava",
    "beignets",
    "bread_pudding",
    "bruschetta",
    "cannoli",
    "carrot_cake",
    "cheesecake",
    "chocolate_cake",
    "churros",
    "cup_cakes",
    "donuts",
    "french_toast",
    "garlic_bread",
    "macarons",
    "pancakes",
    "red_velvet_cake",
    "strawberry_shortcake",
    "tiramisu",
    "waffles",
}

_DAIRY_AND_PRODUCE_LABELS = {
    "beet_salad",
    "caesar_salad",
    "caprese_salad",
    "cheese_plate",
    "chocolate_mousse",
    "creme_brulee",
    "edamame",
    "frozen_yogurt",
    "greek_salad",
    "guacamole",
    "hummus",
    "ice_cream",
    "panna_cotta",
    "seaweed_salad",
}

_DISPLAY_OVERRIDES = {
    "chicken_curry": "Chicken Curry",
    "cup_cakes": "Cupcakes",
    "fried_rice": "Fried Rice / Pulao-Style Dish",
    "paella": "Spiced Rice / Biryani-Style Dish",
    "risotto": "Seasoned Rice Dish",
    "samosa": "Samosa / Savory Pastry",
    "spring_rolls": "Spring Rolls",
    "garlic_bread": "Garlic Bread",
    "grilled_cheese_sandwich": "Grilled Cheese Sandwich",
    "club_sandwich": "Club Sandwich",
    "macaroni_and_cheese": "Macaroni & Cheese",
    "fish_and_chips": "Fried Fish & Fries",
    "hot_and_sour_soup": "Hot & Sour Soup",
    "pho": "Noodle Soup (Pho-Style)",
}

_CHILLED_LABELS = {
    "beef_carpaccio",
    "beef_tartare",
    "beet_salad",
    "caesar_salad",
    "caprese_salad",
    "ceviche",
    "cheese_plate",
    "cheesecake",
    "chocolate_mousse",
    "creme_brulee",
    "deviled_eggs",
    "frozen_yogurt",
    "greek_salad",
    "guacamole",
    "hummus",
    "ice_cream",
    "panna_cotta",
    "sashimi",
    "seaweed_salad",
    "strawberry_shortcake",
    "sushi",
    "tiramisu",
    "tuna_tartare",
}


def format_food101_label(raw_label: str) -> str:
    if raw_label in _DISPLAY_OVERRIDES:
        return _DISPLAY_OVERRIDES[raw_label]
    return raw_label.replace("_", " ").title()


def map_food101_to_draft_fields(raw_label: str) -> Dict[str, Any]:
    """Maps a Food-101 class key to FoodBridge listing draft metadata."""
    display_name = format_food101_label(raw_label)
    veg_non_veg = "NON_VEG" if raw_label in _NON_VEG_LABELS else "VEG"

    if raw_label in _BAKERY_LABELS:
        category = "BAKERY_AND_BREAD"
        suggested_qty = 20.0
        unit = "PORTIONS"
        advisory = (
            "Baked item or sweet detected. Store covered in a cool, dry place "
            "(or chilled if cream/dairy-based); confirm preparation time and allergens."
        )
    elif raw_label in _DAIRY_AND_PRODUCE_LABELS:
        category = "DAIRY_AND_PRODUCE"
        suggested_qty = 15.0
        unit = "PORTIONS"
        advisory = (
            "Fresh salad, dairy, or chilled item detected. Keep refrigerated or cool "
            "during handover; verify freshness and allergens manually."
        )
    else:
        category = "COOKED_MEALS"
        suggested_qty = 20.0
        unit = "PORTIONS"
        if raw_label in _CHILLED_LABELS:
            advisory = (
                "Perishable chilled item detected. Maintain cold chain (<5°C) until pickup "
                "and verify handling history manually."
            )
        elif veg_non_veg == "NON_VEG":
            advisory = (
                "Non-vegetarian cooked dish detected. Highly perishable — keep hot (>60°C) "
                "or chilled (<5°C) and verify preparation time carefully."
            )
        else:
            advisory = (
                "Cooked meal detected. Keep covered in clean containers (hot >60°C or cooled "
                "promptly) and verify ingredients/allergens before publishing."
            )

    return {
        "food_name": display_name,
        "suggested_category": category,
        "suggested_veg_non_veg": veg_non_veg,
        "suggested_quantity": suggested_qty,
        "suggested_unit": unit,
        "suggested_portions": int(suggested_qty),
        "advisory_notes": advisory,
    }


def _softmax(logits: np.ndarray) -> np.ndarray:
    shifted = logits - np.max(logits)
    exp = np.exp(shifted)
    return exp / np.sum(exp)


class LocalFoodOnnxClassifier:
    """Thread-safe lazy-loaded ONNX Runtime food classifier (zero cost, no API key)."""

    _lock = threading.Lock()
    _session: Any = None
    _input_name: Optional[str] = None
    _id2label: Dict[int, str] = {}
    _loaded_model_dir: Optional[str] = None
    _last_download_failure: float = 0.0

    @classmethod
    def model_dir(cls) -> Path:
        return Path(settings.LOCAL_ONNX_MODEL_DIR)

    @classmethod
    def is_model_present(cls) -> bool:
        d = cls.model_dir()
        return (d / MODEL_FILENAME).is_file() and (d / CONFIG_FILENAME).is_file()

    @classmethod
    def _download_file(cls, url: str, dest: Path) -> bool:
        tmp = dest.with_suffix(dest.suffix + ".part")
        try:
            dest.parent.mkdir(parents=True, exist_ok=True)
            with httpx.Client(timeout=120.0, follow_redirects=True) as client:
                with client.stream("GET", url) as resp:
                    if resp.status_code != 200:
                        logger.warning("ONNX download failed for %s (HTTP %s)", url, resp.status_code)
                        return False
                    with tmp.open("wb") as f:
                        for chunk in resp.iter_bytes(chunk_size=1024 * 256):
                            if chunk:
                                f.write(chunk)
            if tmp.stat().st_size <= 0:
                tmp.unlink(missing_ok=True)
                return False
            tmp.replace(dest)
            return True
        except Exception as exc:
            logger.warning("ONNX download error for %s: %s", url, type(exc).__name__)
            tmp.unlink(missing_ok=True)
            return False

    @classmethod
    def _ensure_model_files(cls) -> bool:
        if cls.is_model_present():
            return True
        if not settings.LOCAL_ONNX_AUTO_DOWNLOAD:
            return False
        now = time.monotonic()
        if cls._last_download_failure and (now - cls._last_download_failure) < _DOWNLOAD_RETRY_COOLDOWN_SEC:
            return False

        d = cls.model_dir()
        ok_cfg = (d / CONFIG_FILENAME).is_file() or cls._download_file(
            f"{HF_BASE_URL}/{CONFIG_FILENAME}", d / CONFIG_FILENAME
        )
        ok_model = (d / MODEL_FILENAME).is_file() or cls._download_file(
            f"{HF_BASE_URL}/onnx/{MODEL_FILENAME}", d / MODEL_FILENAME
        )
        if not (ok_cfg and ok_model):
            cls._last_download_failure = time.monotonic()
            return False
        cls._last_download_failure = 0.0
        return True

    @classmethod
    def _ensure_session(cls) -> bool:
        target_dir = str(cls.model_dir())
        if cls._session is not None and cls._loaded_model_dir == target_dir:
            return True

        with cls._lock:
            if cls._session is not None and cls._loaded_model_dir == target_dir:
                return True
            if not cls._ensure_model_files():
                return False

            try:
                import onnxruntime as ort
            except ImportError:
                logger.warning("onnxruntime not installed; local ONNX food vision disabled.")
                return False

            try:
                cfg_path = cls.model_dir() / CONFIG_FILENAME
                model_path = cls.model_dir() / MODEL_FILENAME
                cfg = json.loads(cfg_path.read_text(encoding="utf-8"))
                raw_id2label = cfg.get("id2label") or {}
                id2label = {int(k): str(v) for k, v in raw_id2label.items()}
                if not id2label:
                    logger.warning("ONNX config.json missing id2label mapping.")
                    return False

                opts = ort.SessionOptions()
                opts.intra_op_num_threads = 1
                opts.inter_op_num_threads = 1
                opts.enable_mem_pattern = False
                opts.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_BASIC

                session = ort.InferenceSession(
                    str(model_path),
                    sess_options=opts,
                    providers=["CPUExecutionProvider"],
                )
                cls._session = session
                cls._input_name = session.get_inputs()[0].name
                cls._id2label = id2label
                cls._loaded_model_dir = target_dir
                logger.info("Loaded local ONNX food classifier: %s (%d classes)", MODEL_NAME, len(id2label))
                return True
            except Exception as exc:
                logger.warning("Failed to initialize ONNX food classifier: %s", type(exc).__name__)
                cls._session = None
                return False

    @classmethod
    def preprocess_image(cls, image_bytes: bytes) -> Optional[np.ndarray]:
        """Decodes image bytes into a normalized (1, 3, 224, 224) float32 tensor."""
        try:
            from PIL import Image
        except ImportError:
            logger.warning("Pillow not installed; local ONNX food vision disabled.")
            return None

        try:
            with Image.open(io.BytesIO(image_bytes)) as img:
                width, height = img.size
                # Skip 1x1 / tiny synthetic placeholder images cleanly
                if width < 16 or height < 16:
                    return None
                rgb = img.convert("RGB").resize((224, 224), Image.BICUBIC)
                arr = np.asarray(rgb, dtype=np.float32) / 255.0
                chw = np.transpose(arr, (2, 0, 1))
                norm = (chw - _MEAN) / _STD
                return np.expand_dims(norm, axis=0).astype(np.float32, copy=False)
        except Exception as exc:
            logger.warning("Image preprocessing failed: %s", type(exc).__name__)
            return None

    @classmethod
    def classify_image_bytes(
        cls, image_bytes: bytes, top_k: int = 3
    ) -> Optional[List[Tuple[str, float]]]:
        """Returns top-k (label, probability) pairs for a food photo, or None if unavailable."""
        if not settings.LOCAL_ONNX_ENABLED:
            return None
        tensor = cls.preprocess_image(image_bytes)
        if tensor is None:
            return None
        if not cls._ensure_session():
            return None

        try:
            outputs = cls._session.run(None, {cls._input_name: tensor})
            logits = np.asarray(outputs[0][0], dtype=np.float32)
            probs = _softmax(logits)
            top_indices = np.argsort(probs)[::-1][: max(1, top_k)]
            return [
                (cls._id2label[int(idx)], float(probs[int(idx)]))
                for idx in top_indices
                if int(idx) in cls._id2label
            ]
        except Exception as exc:
            logger.warning("ONNX inference failed: %s", type(exc).__name__)
            return None
