"""
Deterministic food taxonomy, Food-101 mappings, Kerala dish catalog, and
quantity/note parsing helpers for FoodBridge's free auto food detection system.

SAFETY RULE: All outputs are strictly advisory draft suggestions. Nothing in
this module certifies food safety, freshness, shelf-life, or edibility.
"""

from __future__ import annotations

import re
from typing import Any, Dict, List, Optional, Tuple

ALLOWED_FOOD_CATEGORIES = {
    "COOKED_MEALS",
    "BAKERY_AND_BREAD",
    "RAW_INGREDIENTS",
    "PACKAGED_FOOD",
    "DAIRY_AND_PRODUCE",
}
ALLOWED_VEG_NON_VEG = {"VEG", "NON_VEG"}
ALLOWED_UNITS = {"PORTIONS", "KG"}

ADVISORY_DISCLAIMER = (
    "LISTING DRAFT HELPER — ADVISORY DRAFT ONLY: Automated extraction assists form entry only "
    "and does NOT certify food safety, compliance, or edibility. "
    "Human donor review and verification of all values is strictly mandatory before publishing."
)

# Storage guidance templates (advisory only)
_HOT_VEG_NOTE = "Cooked dish detected. Verify temperature and keep in clean covered or heated containers until pickup."
_HOT_NONVEG_NOTE = (
    "Non-vegetarian cooked dish detected. Highly perishable — verify safe holding temperature and allergens before publishing."
)
_BAKERY_NOTE = "Baked item detected. Keep sealed in clean ambient containers away from moisture; check best-before timing."
_COLD_NOTE = "Perishable chilled item detected. Confirm continuous refrigeration and allergen labeling before handoff."
_PRODUCE_NOTE = "Fresh produce/salad detected. Inspect visually for freshness and keep cool and covered."
_FRIED_NOTE = "Fried/snack item detected. Keep covered in breathable food-grade containers to preserve quality."

# Exhaustive mapping for all 101 Food-101 labels -> (display_name, category, veg_non_veg, default_portions, unit, note)
FoodMeta = Tuple[str, str, str, int, str, str]

FOOD101_CATALOG: Dict[str, FoodMeta] = {
    "apple_pie": ("Apple Pie", "BAKERY_AND_BREAD", "VEG", 12, "PORTIONS", _BAKERY_NOTE),
    "baby_back_ribs": ("Baby Back Ribs", "COOKED_MEALS", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "baklava": ("Baklava Pastry", "BAKERY_AND_BREAD", "VEG", 20, "PORTIONS", _BAKERY_NOTE),
    "beef_carpaccio": ("Beef Carpaccio", "COOKED_MEALS", "NON_VEG", 10, "PORTIONS", _HOT_NONVEG_NOTE),
    "beef_tartare": ("Beef Tartare", "COOKED_MEALS", "NON_VEG", 10, "PORTIONS", _HOT_NONVEG_NOTE),
    "beet_salad": ("Beetroot Salad", "DAIRY_AND_PRODUCE", "VEG", 15, "PORTIONS", _PRODUCE_NOTE),
    "beignets": ("Beignets / Sweet Doughnuts", "BAKERY_AND_BREAD", "VEG", 20, "PORTIONS", _BAKERY_NOTE),
    "bibimbap": ("Mixed Rice Bowl", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _HOT_NONVEG_NOTE),
    "bread_pudding": ("Bread Pudding", "BAKERY_AND_BREAD", "VEG", 16, "PORTIONS", _COLD_NOTE),
    "breakfast_burrito": ("Breakfast Wrap / Burrito", "COOKED_MEALS", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "bruschetta": ("Bruschetta / Toasted Bread", "BAKERY_AND_BREAD", "VEG", 20, "PORTIONS", _BAKERY_NOTE),
    "caesar_salad": ("Caesar Salad", "DAIRY_AND_PRODUCE", "VEG", 15, "PORTIONS", _PRODUCE_NOTE),
    "cannoli": ("Cannoli Pastries", "BAKERY_AND_BREAD", "VEG", 20, "PORTIONS", _COLD_NOTE),
    "caprese_salad": ("Tomato & Cheese Salad", "DAIRY_AND_PRODUCE", "VEG", 15, "PORTIONS", _COLD_NOTE),
    "carrot_cake": ("Carrot Cake", "BAKERY_AND_BREAD", "VEG", 16, "PORTIONS", _BAKERY_NOTE),
    "ceviche": ("Ceviche / Seafood Dish", "COOKED_MEALS", "NON_VEG", 12, "PORTIONS", _COLD_NOTE),
    "cheesecake": ("Cheesecake", "BAKERY_AND_BREAD", "VEG", 12, "PORTIONS", _COLD_NOTE),
    "cheese_plate": ("Cheese Platter", "DAIRY_AND_PRODUCE", "VEG", 12, "PORTIONS", _COLD_NOTE),
    "chicken_curry": ("Chicken Curry", "COOKED_MEALS", "NON_VEG", 30, "PORTIONS", _HOT_NONVEG_NOTE),
    "chicken_quesadilla": ("Chicken Quesadilla / Flatbread", "COOKED_MEALS", "NON_VEG", 16, "PORTIONS", _HOT_NONVEG_NOTE),
    "chicken_wings": ("Chicken Wings", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _HOT_NONVEG_NOTE),
    "chocolate_cake": ("Chocolate Cake", "BAKERY_AND_BREAD", "VEG", 16, "PORTIONS", _BAKERY_NOTE),
    "chocolate_mousse": ("Chocolate Mousse", "DAIRY_AND_PRODUCE", "VEG", 15, "PORTIONS", _COLD_NOTE),
    "churros": ("Churros / Fried Pastry", "BAKERY_AND_BREAD", "VEG", 20, "PORTIONS", _FRIED_NOTE),
    "clam_chowder": ("Seafood Chowder / Soup", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _HOT_NONVEG_NOTE),
    "club_sandwich": ("Club Sandwiches", "BAKERY_AND_BREAD", "NON_VEG", 20, "PORTIONS", _COLD_NOTE),
    "crab_cakes": ("Crab Cakes / Cutlets", "COOKED_MEALS", "NON_VEG", 16, "PORTIONS", _HOT_NONVEG_NOTE),
    "creme_brulee": ("Creme Brulee / Custard", "DAIRY_AND_PRODUCE", "VEG", 12, "PORTIONS", _COLD_NOTE),
    "croque_madame": ("Egg & Cheese Sandwich", "BAKERY_AND_BREAD", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "cup_cakes": ("Cupcakes", "BAKERY_AND_BREAD", "VEG", 24, "PORTIONS", _BAKERY_NOTE),
    "deviled_eggs": ("Boiled Egg Halves", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _COLD_NOTE),
    "donuts": ("Doughnuts", "BAKERY_AND_BREAD", "VEG", 24, "PORTIONS", _BAKERY_NOTE),
    "dumplings": ("Steamed Dumplings / Momos", "COOKED_MEALS", "VEG", 25, "PORTIONS", _HOT_VEG_NOTE),
    "edamame": ("Steamed Beans / Edamame", "DAIRY_AND_PRODUCE", "VEG", 20, "PORTIONS", _PRODUCE_NOTE),
    "eggs_benedict": ("Egg Breakfast Plate", "COOKED_MEALS", "NON_VEG", 12, "PORTIONS", _HOT_NONVEG_NOTE),
    "escargots": ("Savory Cooked Dish", "COOKED_MEALS", "NON_VEG", 10, "PORTIONS", _HOT_NONVEG_NOTE),
    "falafel": ("Falafel / Lentil Fritters", "COOKED_MEALS", "VEG", 25, "PORTIONS", _FRIED_NOTE),
    "filet_mignon": ("Cooked Steak / Meat", "COOKED_MEALS", "NON_VEG", 12, "PORTIONS", _HOT_NONVEG_NOTE),
    "fish_and_chips": ("Fried Fish & Potatoes", "COOKED_MEALS", "NON_VEG", 18, "PORTIONS", _HOT_NONVEG_NOTE),
    "foie_gras": ("Cooked Savory Dish", "COOKED_MEALS", "NON_VEG", 10, "PORTIONS", _HOT_NONVEG_NOTE),
    "french_fries": ("French Fries / Potato Snacks", "COOKED_MEALS", "VEG", 20, "PORTIONS", _FRIED_NOTE),
    "french_onion_soup": ("Onion Soup", "COOKED_MEALS", "VEG", 20, "PORTIONS", _HOT_VEG_NOTE),
    "french_toast": ("French Toast", "BAKERY_AND_BREAD", "NON_VEG", 16, "PORTIONS", _BAKERY_NOTE),
    "fried_calamari": ("Fried Squid / Calamari", "COOKED_MEALS", "NON_VEG", 18, "PORTIONS", _HOT_NONVEG_NOTE),
    "fried_rice": ("Fried Rice / Biryani-Style Rice", "COOKED_MEALS", "VEG", 35, "PORTIONS", _HOT_VEG_NOTE),
    "frozen_yogurt": ("Frozen Yogurt", "DAIRY_AND_PRODUCE", "VEG", 16, "PORTIONS", _COLD_NOTE),
    "garlic_bread": ("Garlic Bread / Baked Loaves", "BAKERY_AND_BREAD", "VEG", 24, "PORTIONS", _BAKERY_NOTE),
    "gnocchi": ("Potato Gnocchi / Pasta", "COOKED_MEALS", "VEG", 20, "PORTIONS", _HOT_VEG_NOTE),
    "greek_salad": ("Fresh Vegetable Salad", "DAIRY_AND_PRODUCE", "VEG", 18, "PORTIONS", _PRODUCE_NOTE),
    "grilled_cheese_sandwich": ("Grilled Cheese Sandwiches", "BAKERY_AND_BREAD", "VEG", 20, "PORTIONS", _HOT_VEG_NOTE),
    "grilled_salmon": ("Grilled Fish / Salmon", "COOKED_MEALS", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "guacamole": ("Fresh Dip / Guacamole", "DAIRY_AND_PRODUCE", "VEG", 15, "PORTIONS", _COLD_NOTE),
    "gyoza": ("Pan-Fried Dumplings / Momos", "COOKED_MEALS", "VEG", 24, "PORTIONS", _HOT_VEG_NOTE),
    "hamburger": ("Burgers", "COOKED_MEALS", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "hot_and_sour_soup": ("Hot & Sour Soup", "COOKED_MEALS", "VEG", 20, "PORTIONS", _HOT_VEG_NOTE),
    "hot_dog": ("Hot Dogs / Stuffed Buns", "COOKED_MEALS", "NON_VEG", 16, "PORTIONS", _HOT_NONVEG_NOTE),
    "huevos_rancheros": ("Spiced Egg Dish", "COOKED_MEALS", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "hummus": ("Chickpea Dip / Hummus", "DAIRY_AND_PRODUCE", "VEG", 16, "PORTIONS", _COLD_NOTE),
    "ice_cream": ("Ice Cream / Frozen Dessert", "DAIRY_AND_PRODUCE", "VEG", 16, "PORTIONS", _COLD_NOTE),
    "lasagna": ("Baked Lasagna / Pasta Tray", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _HOT_NONVEG_NOTE),
    "lobster_bisque": ("Rich Seafood Soup", "COOKED_MEALS", "NON_VEG", 18, "PORTIONS", _HOT_NONVEG_NOTE),
    "lobster_roll_sandwich": ("Seafood Roll Sandwich", "BAKERY_AND_BREAD", "NON_VEG", 14, "PORTIONS", _COLD_NOTE),
    "macaroni_and_cheese": ("Macaroni & Cheese", "COOKED_MEALS", "VEG", 25, "PORTIONS", _HOT_VEG_NOTE),
    "macarons": ("Macarons / Cookies", "BAKERY_AND_BREAD", "VEG", 24, "PORTIONS", _BAKERY_NOTE),
    "miso_soup": ("Clear Broth Soup", "COOKED_MEALS", "VEG", 20, "PORTIONS", _HOT_VEG_NOTE),
    "mussels": ("Cooked Shellfish", "COOKED_MEALS", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "nachos": ("Nachos / Crisp Snacks", "COOKED_MEALS", "VEG", 20, "PORTIONS", _FRIED_NOTE),
    "omelette": ("Omelette / Egg Dish", "COOKED_MEALS", "NON_VEG", 16, "PORTIONS", _HOT_NONVEG_NOTE),
    "onion_rings": ("Onion Rings / Fried Snacks", "COOKED_MEALS", "VEG", 20, "PORTIONS", _FRIED_NOTE),
    "oysters": ("Seafood / Oysters", "COOKED_MEALS", "NON_VEG", 12, "PORTIONS", _COLD_NOTE),
    "pad_thai": ("Stir-Fried Noodles", "COOKED_MEALS", "VEG", 25, "PORTIONS", _HOT_VEG_NOTE),
    "paella": ("Spiced Rice & Curry Dish", "COOKED_MEALS", "NON_VEG", 30, "PORTIONS", _HOT_NONVEG_NOTE),
    "pancakes": ("Pancakes / Flatbreads", "BAKERY_AND_BREAD", "VEG", 20, "PORTIONS", _BAKERY_NOTE),
    "panna_cotta": ("Milk Pudding / Dessert", "DAIRY_AND_PRODUCE", "VEG", 16, "PORTIONS", _COLD_NOTE),
    "peking_duck": ("Roasted Poultry Dish", "COOKED_MEALS", "NON_VEG", 18, "PORTIONS", _HOT_NONVEG_NOTE),
    "pho": ("Noodle Soup", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _HOT_NONVEG_NOTE),
    "pizza": ("Pizza Slices / Whole Pizza", "COOKED_MEALS", "VEG", 20, "PORTIONS", _HOT_VEG_NOTE),
    "pork_chop": ("Cooked Meat Cut", "COOKED_MEALS", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "poutine": ("Gravy & Potato Dish", "COOKED_MEALS", "VEG", 18, "PORTIONS", _HOT_VEG_NOTE),
    "prime_rib": ("Roasted Beef / Meat", "COOKED_MEALS", "NON_VEG", 15, "PORTIONS", _HOT_NONVEG_NOTE),
    "pulled_pork_sandwich": ("Meat Sandwich", "BAKERY_AND_BREAD", "NON_VEG", 16, "PORTIONS", _HOT_NONVEG_NOTE),
    "ramen": ("Noodle Soup Bowl", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _HOT_NONVEG_NOTE),
    "ravioli": ("Stuffed Pasta", "COOKED_MEALS", "VEG", 20, "PORTIONS", _HOT_VEG_NOTE),
    "red_velvet_cake": ("Red Velvet Cake", "BAKERY_AND_BREAD", "VEG", 16, "PORTIONS", _BAKERY_NOTE),
    "risotto": ("Creamy Rice Dish", "COOKED_MEALS", "VEG", 25, "PORTIONS", _HOT_VEG_NOTE),
    "samosa": ("Samosa / Savory Pastries", "COOKED_MEALS", "VEG", 30, "PORTIONS", _FRIED_NOTE),
    "sashimi": ("Raw Seafood Dish", "COOKED_MEALS", "NON_VEG", 10, "PORTIONS", _COLD_NOTE),
    "scallops": ("Cooked Seafood", "COOKED_MEALS", "NON_VEG", 12, "PORTIONS", _HOT_NONVEG_NOTE),
    "seaweed_salad": ("Leafy Vegetable Salad", "DAIRY_AND_PRODUCE", "VEG", 15, "PORTIONS", _PRODUCE_NOTE),
    "shrimp_and_grits": ("Shrimp & Grain Dish", "COOKED_MEALS", "NON_VEG", 18, "PORTIONS", _HOT_NONVEG_NOTE),
    "spaghetti_bolognese": ("Spaghetti with Meat Sauce", "COOKED_MEALS", "NON_VEG", 25, "PORTIONS", _HOT_NONVEG_NOTE),
    "spaghetti_carbonara": ("Creamy Spaghetti Pasta", "COOKED_MEALS", "NON_VEG", 25, "PORTIONS", _HOT_NONVEG_NOTE),
    "spring_rolls": ("Spring Rolls / Snacks", "COOKED_MEALS", "VEG", 30, "PORTIONS", _FRIED_NOTE),
    "steak": ("Cooked Steak / Meat", "COOKED_MEALS", "NON_VEG", 14, "PORTIONS", _HOT_NONVEG_NOTE),
    "strawberry_shortcake": ("Strawberry Cake", "BAKERY_AND_BREAD", "VEG", 16, "PORTIONS", _COLD_NOTE),
    "sushi": ("Sushi Rolls", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _COLD_NOTE),
    "tacos": ("Tacos / Filled Flatbreads", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _HOT_NONVEG_NOTE),
    "takoyaki": ("Savory Fritters", "COOKED_MEALS", "NON_VEG", 20, "PORTIONS", _FRIED_NOTE),
    "tiramisu": ("Tiramisu / Cream Cake", "BAKERY_AND_BREAD", "VEG", 16, "PORTIONS", _COLD_NOTE),
    "tuna_tartare": ("Raw Fish Dish", "COOKED_MEALS", "NON_VEG", 10, "PORTIONS", _COLD_NOTE),
    "waffles": ("Waffles", "BAKERY_AND_BREAD", "VEG", 20, "PORTIONS", _BAKERY_NOTE),
}

# Expanded Kerala & South Indian food catalog for accurate local drafting & notes fusion
KERALA_DISH_DATABASE: List[Dict[str, Any]] = [
    {
        "match_keywords": ["sadya", "sambar", "avial", "aviyal", "thoran", "parippu", "olan", "pachadi", "erissery", "kootu"],
        "food_name": "Kerala Feast / Sadya Surplus",
        "category": "COOKED_MEALS",
        "veg_non_veg": "VEG",
        "suggested_quantity": 60.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 60,
        "advisory_notes": "Multiple cooked vegetable preparations in steel vessels. Keep covered and verify holding temperatures.",
    },
    {
        "match_keywords": ["chicken", "mutton", "fish", "beef", "meat", "prawn", "egg curry", "meen"],
        "food_name": "Chicken Curry & Kerala Porotta",
        "category": "COOKED_MEALS",
        "veg_non_veg": "NON_VEG",
        "suggested_quantity": 50.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 50,
        "advisory_notes": "Non-vegetarian cooked item. Highly perishable; keep strictly heated or chilled and verify allergens.",
    },
    {
        "match_keywords": ["biryani", "biriyani", "pulao", "ghee rice", "fried rice", "rice", "chappathi", "chapathi", "roti", "kurma", "curry"],
        "food_name": "Vegetable Biryani & Soya Kurma",
        "category": "COOKED_MEALS",
        "veg_non_veg": "VEG",
        "suggested_quantity": 100.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 100,
        "advisory_notes": "Warm catering tray detected. Suggest heated warmer holding container until pickup.",
    },
    {
        "match_keywords": ["appam", "idiyappam", "puttu", "kadala", "stew", "vellayappam"],
        "food_name": "Appam / Idiyappam & Vegetable Stew",
        "category": "COOKED_MEALS",
        "veg_non_veg": "VEG",
        "suggested_quantity": 30.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 30,
        "advisory_notes": "Fresh breakfast items. Keep coconut-based stews chilled or hot; verify preparation time before publishing.",
    },
    {
        "match_keywords": ["idli", "dosa", "vada", "uttapam", "upma", "pongal", "chutney"],
        "food_name": "Idli, Dosa & Sambar / Chutney",
        "category": "COOKED_MEALS",
        "veg_non_veg": "VEG",
        "suggested_quantity": 40.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 40,
        "advisory_notes": "Store chutney separately from hot items and verify freshness/temperature prior to handoff.",
    },
    {
        "match_keywords": ["porotta", "parotta", "paratha"],
        "food_name": "Kerala Porotta & Side Curry",
        "category": "COOKED_MEALS",
        "veg_non_veg": "VEG",
        "suggested_quantity": 40.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 40,
        "advisory_notes": "Keep wrapped flatbreads covered and dry; store accompanying curry separately.",
    },
    {
        "match_keywords": ["samosa", "puff", "puffs", "cutlet", "bajji", "vada", "snack", "bonda", "pazham pori"],
        "food_name": "Assorted Savory Snacks & Samosas",
        "category": "COOKED_MEALS",
        "veg_non_veg": "VEG",
        "suggested_quantity": 35.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 35,
        "advisory_notes": "Fried/baked snacks. Keep in clean breathable containers and note whether any fillings are non-veg.",
    },
    {
        "match_keywords": ["bread", "bun", "buns", "bakery", "cake", "pastry", "loaf", "rusk", "cookie", "biscuit", "donut", "doughnut", "croissant", "muffin"],
        "food_name": "Assorted Whole Wheat Rolls & Buns",
        "category": "BAKERY_AND_BREAD",
        "veg_non_veg": "VEG",
        "suggested_quantity": 40.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 40,
        "advisory_notes": "Packaged baked goods. Ambient storage recommended.",
    },
    {
        "match_keywords": ["payasam", "milk", "curd", "yogurt", "paneer", "butter", "cheese", "dairy", "ice cream"],
        "food_name": "Dairy / Sweet Dessert Surplus",
        "category": "DAIRY_AND_PRODUCE",
        "veg_non_veg": "VEG",
        "suggested_quantity": 20.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 20,
        "advisory_notes": "Dairy-based item. Maintain continuous refrigeration and declare dairy allergen clearly.",
    },
    {
        "match_keywords": ["fruit", "banana", "apple", "orange", "mango", "vegetable", "produce", "tomato", "onion", "salad", "greens"],
        "food_name": "Fresh Fruits & Vegetables",
        "category": "DAIRY_AND_PRODUCE",
        "veg_non_veg": "VEG",
        "suggested_quantity": 10.0,
        "suggested_unit": "KG",
        "suggested_portions": 25,
        "advisory_notes": "Fresh produce. Inspect visually and keep cool, clean, and protected from bruising.",
    },
    {
        "match_keywords": ["packet", "packaged", "sealed", "canned", "tetra", "box", "unopened", "noodles", "pasta"],
        "food_name": "Sealed Packaged Food Items",
        "category": "PACKAGED_FOOD",
        "veg_non_veg": "VEG",
        "suggested_quantity": 20.0,
        "suggested_unit": "PORTIONS",
        "suggested_portions": 20,
        "advisory_notes": "Verify factory seal is intact and enter accurate best-before/expiry date before publishing.",
    },
    {
        "match_keywords": ["grain", "flour", "atta", "dal", "lentil", "pulses", "raw rice", "sugar", "oil", "spice"],
        "food_name": "Dry Groceries & Raw Ingredients",
        "category": "RAW_INGREDIENTS",
        "veg_non_veg": "VEG",
        "suggested_quantity": 10.0,
        "suggested_unit": "KG",
        "suggested_portions": 25,
        "advisory_notes": "Dry raw ingredients. Store sealed in cool, dry, pest-free containers.",
    },
]

_QUANTITY_RE = re.compile(
    r"\b(\d+(?:\.\d+)?)\s*(portions?|meals?|plates?|packs?|packets?|pieces?|pcs|boxes?|kg|kgs|kilograms?)\b",
    re.IGNORECASE,
)


def parse_quantity_from_notes(notes_hint: Optional[str]) -> Optional[Tuple[float, str, int]]:
    """Extracts an explicit quantity/unit mentioned in donor notes (e.g. '25 portions', '8 kg')."""
    if not notes_hint:
        return None
    match = _QUANTITY_RE.search(notes_hint)
    if not match:
        return None
    try:
        value = float(match.group(1))
    except ValueError:
        return None
    if value <= 0 or value > 10000:
        return None

    unit_word = match.group(2).lower()
    if unit_word in ("kg", "kgs", "kilogram", "kilograms"):
        portions = max(1, int(round(value / 0.40)))
        return round(value, 2), "KG", portions
    portions = max(1, int(round(value)))
    return round(float(portions), 2), "PORTIONS", portions


def match_kerala_note_item(notes_hint: Optional[str]) -> Optional[Dict[str, Any]]:
    """Returns the best matching Kerala catalog item if donor notes contain a specific keyword."""
    hint_lower = (notes_hint or "").lower().strip()
    if not hint_lower:
        return None
    for item in KERALA_DISH_DATABASE:
        if any(k in hint_lower for k in item["match_keywords"]):
            return item
    return None


def normalize_draft_payload(
    payload: Dict[str, Any],
    extraction_source: str,
    confidence: Optional[float] = None,
    top_predictions: Optional[List[Dict[str, Any]]] = None,
) -> Optional[Dict[str, Any]]:
    """Validates and normalizes any vision provider or local model output into AIDraftItemExtraction."""
    food_name = str(payload.get("food_name") or "").strip()
    if not food_name:
        return None

    category = str(payload.get("suggested_category") or "COOKED_MEALS").strip().upper()
    if category not in ALLOWED_FOOD_CATEGORIES:
        category = "COOKED_MEALS"

    veg_non_veg = str(payload.get("suggested_veg_non_veg") or "VEG").strip().upper()
    if veg_non_veg not in ALLOWED_VEG_NON_VEG:
        veg_non_veg = "VEG"

    unit = str(payload.get("suggested_unit") or "PORTIONS").strip().upper()
    if unit not in ALLOWED_UNITS:
        unit = "PORTIONS"

    try:
        quantity = float(payload.get("suggested_quantity", 1.0))
    except (TypeError, ValueError):
        quantity = 1.0
    if quantity <= 0:
        quantity = 1.0

    try:
        portions = int(round(float(payload.get("suggested_portions", quantity))))
    except (TypeError, ValueError):
        portions = max(1, int(round(quantity)))
    if portions <= 0:
        portions = 1

    advisory_notes = str(payload.get("advisory_notes") or "").strip()
    if not advisory_notes:
        advisory_notes = "Verify food temperature, preparation time, and allergens before publishing."

    result: Dict[str, Any] = {
        "food_name": food_name[:200],
        "suggested_category": category,
        "suggested_veg_non_veg": veg_non_veg,
        "suggested_quantity": round(quantity, 2),
        "suggested_unit": unit,
        "suggested_portions": portions,
        "advisory_notes": advisory_notes[:500],
        "disclaimer": ADVISORY_DISCLAIMER,
        "extraction_source": extraction_source,
    }
    if confidence is not None:
        result["confidence"] = round(max(0.0, min(1.0, float(confidence))), 4)
    if top_predictions:
        result["top_predictions"] = top_predictions[:5]
    return result


def build_draft_from_food101_predictions(
    predictions: List[Tuple[str, float]],
    notes_hint: Optional[str] = None,
    min_confidence: float = 0.18,
) -> Optional[Dict[str, Any]]:
    """
    Converts ranked Food-101 ONNX predictions into a FoodBridge advisory draft.
    If donor notes mention a specific Kerala dish (e.g. 'sadya' or 'appam') or an
    explicit quantity (e.g. '25 portions'), those donor hints refine the draft.
    """
    if not predictions:
        return None
    top_label, top_prob = predictions[0]
    if top_prob < min_confidence:
        return None

    meta = FOOD101_CATALOG.get(top_label)
    if meta is not None:
        display_name, category, veg_non_veg, def_portions, def_unit, note = meta
    else:
        display_name = top_label.replace("_", " ").title()
        category = "COOKED_MEALS"
        veg_non_veg = "VEG"
        def_portions = 20
        def_unit = "PORTIONS"
        note = _HOT_VEG_NOTE

    # Build top-3 human-readable predictions
    top_preds = [
        {
            "label": lbl,
            "display_name": FOOD101_CATALOG[lbl][0] if lbl in FOOD101_CATALOG else lbl.replace("_", " ").title(),
            "confidence": round(float(prob), 4),
        }
        for lbl, prob in predictions[:3]
    ]

    # Check if explicit donor notes hint refines dish naming or dietary class
    note_match = match_kerala_note_item(notes_hint)
    if note_match is not None and top_prob < 0.72:
        display_name = note_match["food_name"]
        category = note_match["category"]
        veg_non_veg = note_match["veg_non_veg"]
        def_portions = note_match["suggested_portions"]
        def_unit = note_match["suggested_unit"]
        note = f"{note_match['advisory_notes']} (Visual match also noticed: {top_preds[0]['display_name']} {int(round(top_prob * 100))}%.)"
    else:
        note = f"Local vision model detected '{display_name}' ({int(round(top_prob * 100))}% confidence). {note}"

    qty_parsed = parse_quantity_from_notes(notes_hint)
    if qty_parsed is not None:
        quantity, unit, portions = qty_parsed
    else:
        quantity = float(def_portions)
        unit = def_unit
        portions = int(def_portions)

    return normalize_draft_payload(
        payload={
            "food_name": display_name,
            "suggested_category": category,
            "suggested_veg_non_veg": veg_non_veg,
            "suggested_quantity": quantity,
            "suggested_unit": unit,
            "suggested_portions": portions,
            "advisory_notes": note,
        },
        extraction_source="LOCAL_ONNX_FOOD101",
        confidence=top_prob,
        top_predictions=top_preds,
    )
