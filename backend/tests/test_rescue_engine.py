from datetime import datetime, timedelta, timezone
import pytest
from backend.app.models.entities import Donation, Organization, RecipientProfile, User, VolunteerProfile
from backend.app.services.rescue_engine import RescuePriorityEngine


def make_dummy_donation(
    consume_in_hours: float = 3.0,
    available_qty: float = 100.0,
    veg_non_veg: str = "VEG",
    allergens: list = None,
    storage: str = "AMBIENT",
    safety_flags: int = 0,
) -> Donation:
    now = datetime.now(timezone.utc)
    d = Donation(
        id="don-100",
        donor_org_id="donor-org-1",
        created_by_user_id="user-1",
        title="Vegetable Pulao",
        food_category="COOKED_MEALS",
        veg_non_veg=veg_non_veg,
        total_quantity=100.0,
        available_quantity=available_qty,
        claimed_quantity=100.0 - available_qty,
        unit="PORTIONS",
        estimated_portions=int(available_qty),
        preparation_timestamp=now - timedelta(hours=1),
        consume_by_timestamp=now + timedelta(hours=consume_in_hours),
        pickup_start_timestamp=now,
        pickup_end_timestamp=now + timedelta(hours=1),
        storage_condition_declared=storage,
        allergens_declared=allergens or [],
        pickup_address="Azad Hotel & Bakery, Palayam, Thiruvananthapuram",
        latitude=8.5060,
        longitude=76.9569,
        state="AVAILABLE",
        safety_flag_count=safety_flags,
    )
    return d


def make_dummy_recipient(
    org_id: str = "rec-1",
    name: str = "Karunalayam Trust",
    verified: bool = True,
    lat: float = 8.5241,
    lon: float = 76.9366,
    unmet_demand: int = 80,
    has_cold_storage: bool = True,
    accepts_non_veg: bool = True,
    forbidden_allergens: list = None,
) -> tuple[Organization, RecipientProfile]:
    org = Organization(
        id=org_id,
        owner_user_id="owner-1",
        name=name,
        org_type="SHELTER",
        role_type="RECIPIENT",
        address_line1="Pattom",
        city="Thiruvananthapuram",
        state="Kerala",
        pincode="695004",
        latitude=lat,
        longitude=lon,
        contact_phone="+919847000000",
        verification_status="VERIFIED" if verified else "PENDING",
    )
    prof = RecipientProfile(
        id=f"prof-{org_id}",
        organization_id=org_id,
        daily_expected_demand_meals=100,
        daily_meals_received_today=100 - unmet_demand,
        meals_received_past_7_days=100,
        max_storage_capacity_kg=150.0,
        current_storage_utilized_kg=20.0,
        has_cold_storage=has_cold_storage,
        accepts_non_veg=accepts_non_veg,
        service_radius_km=15.0,
        historical_claims_completed=20,
        historical_claims_cancelled=1,
        forbidden_allergens=forbidden_allergens or [],
    )
    return org, prof


def test_hard_filter_unverified_rejected():
    don = make_dummy_donation()
    org, prof = make_dummy_recipient(verified=False)
    score = RescuePriorityEngine.evaluate_candidate(don, org, prof)
    assert not score.hard_filter_passed
    assert score.rejection_reason == "UNVERIFIED_ORGANIZATION"


def test_hard_filter_expired_rejected():
    don = make_dummy_donation(consume_in_hours=-0.5)  # Expired 30 min ago
    org, prof = make_dummy_recipient(verified=True)
    score = RescuePriorityEngine.evaluate_candidate(don, org, prof)
    assert not score.hard_filter_passed
    assert score.rejection_reason == "EXPIRED_DONATION"


def test_hard_filter_non_veg_rejected():
    don = make_dummy_donation(veg_non_veg="NON_VEG")
    org, prof = make_dummy_recipient(accepts_non_veg=False)
    score = RescuePriorityEngine.evaluate_candidate(don, org, prof)
    assert not score.hard_filter_passed
    assert score.rejection_reason == "DIETARY_MISMATCH_NON_VEG"


def test_hard_filter_allergen_conflict_rejected():
    don = make_dummy_donation(allergens=["PEANUTS", "GLUTEN"])
    org, prof = make_dummy_recipient(forbidden_allergens=["PEANUTS"])
    score = RescuePriorityEngine.evaluate_candidate(don, org, prof)
    assert not score.hard_filter_passed
    assert score.rejection_reason == "ALLERGEN_CONFLICT"


def test_hard_filter_cold_storage_missing_rejected():
    don = make_dummy_donation(storage="REFRIGERATED")
    org, prof = make_dummy_recipient(has_cold_storage=False)
    score = RescuePriorityEngine.evaluate_candidate(don, org, prof)
    assert not score.hard_filter_passed
    assert score.rejection_reason == "STORAGE_INCOMPATIBLE_COLD"


def test_hard_filter_safety_flag_rejected():
    don = make_dummy_donation(safety_flags=1)
    org, prof = make_dummy_recipient()
    score = RescuePriorityEngine.evaluate_candidate(don, org, prof)
    assert not score.hard_filter_passed
    assert score.rejection_reason == "UNRESOLVED_SAFETY_FLAGS"


def test_rescue_engine_prd_v2_weights_and_urgency_score():
    # PRD v2.0 deterministic weights: 35 / 30 / 25 / 10 (never labeled as AI)
    don_normal = make_dummy_donation(consume_in_hours=8.0)
    don_urgent = make_dummy_donation(consume_in_hours=1.0)
    org, prof = make_dummy_recipient()

    score_normal = RescuePriorityEngine.evaluate_candidate(don_normal, org, prof)
    score_urgent = RescuePriorityEngine.evaluate_candidate(don_urgent, org, prof)

    assert score_normal.hard_filter_passed
    assert score_urgent.hard_filter_passed
    assert score_urgent.method_label == "Rules-based matching"
    assert score_urgent.is_ai is False
    assert score_urgent.weights == {
        "pickup_feasibility_distance": 0.35,
        "urgency": 0.30,
        "quantity_capacity_fit": 0.25,
        "recipient_preference": 0.10,
    }
    assert score_urgent.factors["urgency"] > score_normal.factors["urgency"]


def test_plain_language_explanation_contains_context():
    don = make_dummy_donation(consume_in_hours=2.5)
    org, prof = make_dummy_recipient(name="Snehabhavan Shelter", unmet_demand=90)
    cand_score = RescuePriorityEngine.evaluate_candidate(don, org, prof)

    assert "Snehabhavan Shelter" in cand_score.explanation
    assert "unmet daily meal requests" in cand_score.explanation
    assert "pickup route" in cand_score.explanation


def make_dummy_volunteer(
    user_id: str = "vol-1",
    verified: bool = True,
    available: bool = True,
    lat: float = 8.510,
    lon: float = 76.950,
    radius_km: float = 12.0,
    capacity_kg: float = 20.0,
    active_tasks: int = 0,
):
    user = User(id=user_id, phone_number=f"+91980000{user_id[-1]}", password_hash="x", full_name=f"Vol {user_id}", role="VOLUNTEER")
    prof = VolunteerProfile(
        id=f"vp-{user_id}",
        user_id=user_id,
        verification_status="VERIFIED" if verified else "PENDING",
        is_available=available,
        current_lat=lat,
        current_lon=lon,
        service_radius_km=radius_km,
        max_carrying_capacity_kg=capacity_kg,
        active_task_count=active_tasks,
        reliability_score=0.95,
    )
    return user, prof


def test_volunteer_hard_filters_and_ranking():
    don = make_dummy_donation(consume_in_hours=3.0, available_qty=40.0)

    # Unverified rejected
    u_unv, p_unv = make_dummy_volunteer("vol-1", verified=False)
    assert RescuePriorityEngine.evaluate_volunteer_candidate(don, u_unv, p_unv).rejection_reason == "UNVERIFIED_VOLUNTEER"

    # Unavailable rejected
    u_off, p_off = make_dummy_volunteer("vol-2", available=False)
    assert RescuePriorityEngine.evaluate_volunteer_candidate(don, u_off, p_off).rejection_reason == "VOLUNTEER_UNAVAILABLE"

    # Outside radius rejected (~50 km away)
    u_far, p_far = make_dummy_volunteer("vol-3", lat=10.45, lon=76.28, radius_km=10.0)
    assert RescuePriorityEngine.evaluate_volunteer_candidate(don, u_far, p_far).rejection_reason == "OUTSIDE_VOLUNTEER_RADIUS"

    # Insufficient capacity rejected (< 0.4 kg per portion)
    u_tiny, p_tiny = make_dummy_volunteer("vol-4", capacity_kg=0.2)
    assert RescuePriorityEngine.evaluate_volunteer_candidate(don, u_tiny, p_tiny).rejection_reason == "INSUFFICIENT_CARRYING_CAPACITY"

    # Closer volunteer with zero active tasks outranks busier farther volunteer
    u_near, p_near = make_dummy_volunteer("vol-5", lat=8.507, lon=76.956, capacity_kg=20.0, active_tasks=0)
    u_busy, p_busy = make_dummy_volunteer("vol-6", lat=8.568, lon=76.873, capacity_kg=20.0, active_tasks=3)
    ranked = RescuePriorityEngine.rank_volunteers(don, [(u_busy, p_busy), (u_near, p_near)])
    assert len(ranked) == 2
    assert ranked[0].volunteer_user.id == "vol-5"
    assert ranked[0].recommended_max_portions == 40
    assert "Recommended for direct distribution:" in ranked[0].explanation
    assert "capacity" in ranked[0].explanation
