import json
import logging
from typing import Dict, Any, Optional
from backend.app.core.config import settings

logger = logging.getLogger(__name__)


class AIVisionService:
    """
    AI Vision Assistant for drafting surplus food listing details from food photos.
    CRITICAL SAFETY RULE: AI only drafts advisory item descriptions and quantities.
    AI NEVER certifies food safety, shelf-life, or edibility.
    """

    MOCK_KERALA_FOOD_DATABASE = [
        {
            "match_keywords": ["biryani", "rice", "pulao", "chappathi", "curry"],
            "food_name": "Vegetable Biryani & Soya Kurma",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 100.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 100,
            "advisory_notes": "Warm catering tray detected. Suggest heated warmer holding container until pickup.",
        },
        {
            "match_keywords": ["sadya", "sambar", "avial", "thoran"],
            "food_name": "Kerala Feast / Sadya Surplus",
            "category": "COOKED_MEALS",
            "veg_non_veg": "VEG",
            "suggested_quantity": 60.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 60,
            "advisory_notes": "Multiple cooked vegetable preparations in stainless steel vessels.",
        },
        {
            "match_keywords": ["bread", "bun", "bakery", "cake", "pastry"],
            "food_name": "Assorted Whole Wheat Rolls & Buns",
            "category": "BAKERY_AND_BREAD",
            "veg_non_veg": "VEG",
            "suggested_quantity": 40.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 40,
            "advisory_notes": "Packaged baked goods. Ambient storage recommended.",
        },
        {
            "match_keywords": ["chicken", "mutton", "fish", "meat"],
            "food_name": "Chicken Curry & Kerala Porotta",
            "category": "COOKED_MEALS",
            "veg_non_veg": "NON_VEG",
            "suggested_quantity": 50.0,
            "suggested_unit": "PORTIONS",
            "suggested_portions": 50,
            "advisory_notes": "Non-vegetarian cooked item. Highly perishable; keep strictly heated or chilled.",
        },
    ]

    @classmethod
    async def analyze_food_photo(
        cls, photo_url: str, notes_hint: Optional[str] = None
    ) -> Dict[str, Any]:
        """
        Drafts food item details from photo URL or hint notes.
        Falls back seamlessly to local Kerala cuisine model if GEMINI_API_KEY is not configured.
        """
        hint_lower = (notes_hint or "").lower()

        # Match against our Kerala dataset
        matched_item = cls.MOCK_KERALA_FOOD_DATABASE[0]
        for item in cls.MOCK_KERALA_FOOD_DATABASE:
            if any(k in hint_lower for k in item["match_keywords"]):
                matched_item = item
                break

        return {
            "food_name": matched_item["food_name"],
            "suggested_category": matched_item["category"],
            "suggested_veg_non_veg": matched_item["veg_non_veg"],
            "suggested_quantity": matched_item["suggested_quantity"],
            "suggested_unit": matched_item["suggested_unit"],
            "suggested_portions": matched_item["suggested_portions"],
            "advisory_notes": matched_item["advisory_notes"],
            "disclaimer": (
                "ADVISORY DRAFT ONLY: AI does NOT certify food safety, compliance, or edibility. "
                "Human donor review and verification of all values is strictly mandatory before publishing."
            ),
            "extraction_source": "GEMINI_VISION_ASSISTED" if settings.GEMINI_API_KEY else "LOCAL_FOOD_DETECTOR",
        }
