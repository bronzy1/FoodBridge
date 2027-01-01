from datetime import datetime, timezone
from typing import List, Dict, Tuple, Optional
from backend.app.core.config import settings
from backend.app.core.database import haversine_distance_km
from backend.app.models.entities import (
    Donation,
    IndividualRecipientProfile,
    Organization,
    RecipientProfile,
    User,
    VolunteerProfile,
)
from backend.app.services.state_machine import DonationStateMachine


METHOD_LABEL = "Rules-based matching"
IS_AI = False


def _ensure_utc(dt: datetime) -> datetime:
    return dt if dt.tzinfo is not None else dt.replace(tzinfo=timezone.utc)


def _canonical_weights() -> Dict[str, float]:
    """
    PRD v2.0 §9 deterministic rules-based weights:
      - pickup feasibility / distance: 35%
      - urgency: 30%
      - quantity / capacity fit: 25%
      - recipient preference: 10%
    Never labeled as AI.
    """
    return {
        "pickup_feasibility_distance": settings.WEIGHT_PICKUP_FEASIBILITY_DISTANCE,
        "urgency": settings.WEIGHT_URGENCY,
        "quantity_capacity_fit": settings.WEIGHT_QUANTITY_CAPACITY_FIT,
        "recipient_preference": settings.WEIGHT_RECIPIENT_PREFERENCE,
    }


def _pathway_allows(allowed_pathways: Optional[str], target_pathway: str) -> bool:
    normalized = (allowed_pathways or "BOTH").strip().upper()
    target = target_pathway.strip().upper()
    if normalized == "BOTH":
        return True
    return normalized == target


class HardFilterRejection:
    def __init__(self, filter_name: str, reason: str):
        self.filter_name = filter_name
        self.reason = reason


class CandidateScore:
    def __init__(
        self,
        recipient_org: Organization,
        recipient_profile: RecipientProfile,
        score: float,
        distance_km: float,
        transit_minutes: int,
        factors: Dict[str, float],
        weights: Dict[str, float],
        explanation: str,
        hard_filter_passed: bool = True,
        rejection_reason: Optional[str] = None,
        method_label: str = METHOD_LABEL,
        is_ai: bool = IS_AI,
        reasons: Optional[List[str]] = None,
    ):
        self.recipient_org = recipient_org
        self.recipient_profile = recipient_profile
        self.score = score
        self.distance_km = distance_km
        self.transit_minutes = transit_minutes
        self.factors = factors
        self.weights = weights
        self.explanation = explanation
        self.hard_filter_passed = hard_filter_passed
        self.rejection_reason = rejection_reason
        self.method_label = method_label
        self.is_ai = is_ai
        self.reasons = reasons or ([explanation] if explanation else [])


class IndividualCandidateScore:
    def __init__(
        self,
        recipient_user: User,
        profile: IndividualRecipientProfile,
        score: float,
        distance_km: float,
        transit_minutes: int,
        factors: Dict[str, float],
        weights: Dict[str, float],
        explanation: str,
        hard_filter_passed: bool = True,
        rejection_reason: Optional[str] = None,
        method_label: str = METHOD_LABEL,
        is_ai: bool = IS_AI,
        reasons: Optional[List[str]] = None,
    ):
        self.recipient_user = recipient_user
        self.profile = profile
        self.score = score
        self.distance_km = distance_km
        self.transit_minutes = transit_minutes
        self.factors = factors
        self.weights = weights
        self.explanation = explanation
        self.hard_filter_passed = hard_filter_passed
        self.rejection_reason = rejection_reason
        self.method_label = method_label
        self.is_ai = is_ai
        self.reasons = reasons or ([explanation] if explanation else [])


class VolunteerCandidateScore:
    def __init__(
        self,
        volunteer_user: User,
        volunteer_profile: VolunteerProfile,
        score: float,
        distance_km: float,
        transit_minutes: int,
        recommended_max_portions: int,
        factors: Dict[str, float],
        weights: Dict[str, float],
        explanation: str,
        hard_filter_passed: bool = True,
        rejection_reason: Optional[str] = None,
        method_label: str = METHOD_LABEL,
        is_ai: bool = IS_AI,
        reasons: Optional[List[str]] = None,
    ):
        self.volunteer_user = volunteer_user
        self.volunteer_profile = volunteer_profile
        self.score = score
        self.distance_km = distance_km
        self.transit_minutes = transit_minutes
        self.recommended_max_portions = recommended_max_portions
        self.factors = factors
        self.weights = weights
        self.explanation = explanation
        self.hard_filter_passed = hard_filter_passed
        self.rejection_reason = rejection_reason
        self.method_label = method_label
        self.is_ai = is_ai
        self.reasons = reasons or ([explanation] if explanation else [])


def _compute_urgency_factor(minutes_until_deadline: int) -> float:
    """
    Higher urgency score when the consume-by deadline is approaching soon
    (within 6 hours ramps from 0.25 up to 1.0).
    """
    hours_remaining = minutes_until_deadline / 60.0
    if hours_remaining <= 1.0:
        return 1.0
    if hours_remaining <= 2.0:
        return 0.90
    if hours_remaining <= 4.0:
        return 0.72
    if hours_remaining <= 6.0:
        return 0.55
    if hours_remaining <= 12.0:
        return 0.35
    return 0.20


def _compute_weighted_score(factors: Dict[str, float], weights: Dict[str, float]) -> float:
    total = sum(factors[k] * weights[k] for k in weights)
    return round(max(0.0, min(1.0, total)), 4)


class RescuePriorityEngine:
    """
    Pure deterministic, explainable, rules-based matching engine (PRD v2.0 §9, FR-15, §20).

    Stage 1: Hard eligibility gates (availability, expiry, pathway, safety flags,
             radius/transit feasibility, dietary/allergen compatibility, storage).
    Stage 2: Fixed transparent rules-based weights:
             - pickup_feasibility_distance: 35%
             - urgency: 30%
             - quantity_capacity_fit: 25%
             - recipient_preference: 10%

    NOT AI / NOT machine learning.
    """

    METHOD_LABEL = METHOD_LABEL
    IS_AI = IS_AI

    @classmethod
    def evaluate_candidate(
        cls,
        donation: Donation,
        recipient_org: Organization,
        recipient_profile: RecipientProfile,
        current_time: Optional[datetime] = None,
        rescue_round: int = 1,
    ) -> CandidateScore:
        if not current_time:
            current_time = datetime.now(timezone.utc)
        now = _ensure_utc(current_time)

        # ==========================================
        # STAGE 1: HARD ELIGIBILITY GATES
        # ==========================================
        if recipient_org.verification_status != "VERIFIED":
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Recipient organization is not verified.",
                hard_filter_passed=False,
                rejection_reason="UNVERIFIED_ORGANIZATION",
            )

        if not DonationStateMachine.is_requestable(donation.state):
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                f"Excluded: Donation status '{donation.state}' is not open for requests.",
                hard_filter_passed=False,
                rejection_reason="DONATION_NOT_AVAILABLE",
            )

        if not _pathway_allows(getattr(donation, "allowed_pathways", "BOTH"), "ORGANIZATION"):
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donor restricted this listing to direct individual recipients only.",
                hard_filter_passed=False,
                rejection_reason="PATHWAY_NOT_ALLOWED",
            )

        consume_by = _ensure_utc(donation.consume_by_timestamp)
        if now >= consume_by:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donation has expired past its consume-by deadline.",
                hard_filter_passed=False,
                rejection_reason="EXPIRED_DONATION",
            )

        if donation.available_quantity <= 0:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donation is already fully claimed.",
                hard_filter_passed=False,
                rejection_reason="ZERO_AVAILABLE_QUANTITY",
            )

        if (donation.safety_flag_count or 0) > 0:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donation has unresolved safety flags.",
                hard_filter_passed=False,
                rejection_reason="UNRESOLVED_SAFETY_FLAGS",
            )

        dist_km = haversine_distance_km(
            donation.latitude, donation.longitude,
            recipient_org.latitude, recipient_org.longitude,
        )
        effective_radius = max(recipient_profile.service_radius_km, rescue_round * 7.5)
        if dist_km > effective_radius:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, 0, {}, {},
                f"Excluded: Distance ({dist_km:.1f} km) exceeds service radius ({effective_radius:.1f} km).",
                hard_filter_passed=False,
                rejection_reason="OUTSIDE_SERVICE_RADIUS",
            )

        # Average urban transit in Thiruvananthapuram: ~25 km/h -> 2.4 min/km + 15 min overhead
        transit_minutes = int(dist_km * 2.4 + 15)
        minutes_until_deadline = max(1, int((consume_by - now).total_seconds() / 60))
        if transit_minutes > minutes_until_deadline:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                f"Excluded: Transit and pickup ({transit_minutes} min) exceeds deadline window ({minutes_until_deadline} min).",
                hard_filter_passed=False,
                rejection_reason="TRANSIT_INFEASIBLE_BEFORE_DEADLINE",
            )

        if donation.veg_non_veg == "NON_VEG" and not recipient_profile.accepts_non_veg:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                "Excluded: Recipient does not accept non-vegetarian donations.",
                hard_filter_passed=False,
                rejection_reason="DIETARY_MISMATCH_NON_VEG",
            )

        donation_allergens = {a.strip().upper() for a in (donation.allergens_declared or []) if isinstance(a, str)}
        forbidden = {a.strip().upper() for a in (recipient_profile.forbidden_allergens or []) if isinstance(a, str)}
        allergen_clash = sorted(donation_allergens.intersection(forbidden))
        if allergen_clash:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                f"Excluded: Declared allergens ({', '.join(allergen_clash)}) conflict with recipient restrictions.",
                hard_filter_passed=False,
                rejection_reason="ALLERGEN_CONFLICT",
            )

        if donation.storage_condition_declared == "REFRIGERATED" and not recipient_profile.has_cold_storage:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                "Excluded: Requires cold storage which recipient does not possess.",
                hard_filter_passed=False,
                rejection_reason="STORAGE_INCOMPATIBLE_COLD",
            )
        if donation.storage_condition_declared == "FROZEN" and not recipient_profile.has_deep_freeze:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                "Excluded: Requires deep freezer storage which recipient does not possess.",
                hard_filter_passed=False,
                rejection_reason="STORAGE_INCOMPATIBLE_FROZEN",
            )

        # ==========================================
        # STAGE 2: DETERMINISTIC RULES-BASED SCORING (35 / 30 / 25 / 10)
        # ==========================================
        f_dist = max(0.0, min(1.0, 1.0 - (dist_km / max(effective_radius, 1.0))))
        f_time_margin = max(0.0, min(1.0, 1.0 - (transit_minutes / max(minutes_until_deadline, 1))))
        f_dropoff_bonus = 0.1 if donation.donor_dropoff_possible else 0.0
        f_pickup = min(1.0, (0.6 * f_dist) + (0.4 * f_time_margin) + f_dropoff_bonus)

        f_urgency = _compute_urgency_factor(minutes_until_deadline)

        unmet_meals = max(0, recipient_profile.daily_expected_demand_meals - recipient_profile.daily_meals_received_today)
        demand_fit = min(1.0, unmet_meals / max(recipient_profile.daily_expected_demand_meals, 1))
        est_kg = donation.available_quantity * settings.KG_PER_MEAL
        headroom_kg = max(0.0, recipient_profile.max_storage_capacity_kg - recipient_profile.current_storage_utilized_kg)
        storage_fit = min(1.0, headroom_kg / max(est_kg, 0.4))
        f_capacity = max(0.0, min(1.0, (0.55 * demand_fit) + (0.45 * storage_fit)))

        pref_score = 0.65
        if donation.food_category == "COOKED_MEALS" and recipient_profile.accepts_perishable_cooked:
            pref_score += 0.25
        elif donation.food_category == "RAW_INGREDIENTS" and recipient_profile.accepts_raw_produce:
            pref_score += 0.25
        else:
            pref_score += 0.15
        if donation.veg_non_veg == "VEG":
            pref_score += 0.10
        f_preference = min(1.0, pref_score)

        factors = {
            "pickup_feasibility_distance": round(f_pickup, 4),
            "urgency": round(f_urgency, 4),
            "quantity_capacity_fit": round(f_capacity, 4),
            "recipient_preference": round(f_preference, 4),
        }
        weights = _canonical_weights()
        final_score = _compute_weighted_score(factors, weights)

        hours_to_deadline = minutes_until_deadline / 60.0
        urgency_text = "expires soon" if hours_to_deadline <= 2.5 else f"expires in {hours_to_deadline:.1f} hours"
        reasons = [
            f"Pickup feasibility & distance (35%): {dist_km:.1f} km route (~{transit_minutes} min) — score {factors['pickup_feasibility_distance']:.2f}",
            f"Urgency (30%): {urgency_text} — score {factors['urgency']:.2f}",
            f"Quantity & capacity fit (25%): {unmet_meals} unmet daily meal requests, {headroom_kg:.1f} kg free storage — score {factors['quantity_capacity_fit']:.2f}",
            f"Recipient preference (10%): compatible food category ({donation.food_category}) & diet ({donation.veg_non_veg}) — score {factors['recipient_preference']:.2f}",
        ]
        explanation = (
            f"Rules-based match ({final_score:.2f}): Recommended because {recipient_org.name} has "
            f"{unmet_meals} unmet daily meal requests, compatible storage capacity, a {dist_km:.1f} km "
            f"pickup route ({transit_minutes} min), and this donation {urgency_text}."
        )

        return CandidateScore(
            recipient_org=recipient_org,
            recipient_profile=recipient_profile,
            score=final_score,
            distance_km=round(dist_km, 2),
            transit_minutes=transit_minutes,
            factors=factors,
            weights=weights,
            explanation=explanation,
            hard_filter_passed=True,
            method_label=METHOD_LABEL,
            is_ai=IS_AI,
            reasons=reasons,
        )

    @classmethod
    def rank_recipients(
        cls,
        donation: Donation,
        candidates: List[Tuple[Organization, RecipientProfile]],
        current_time: Optional[datetime] = None,
        rescue_round: int = 1,
    ) -> List[CandidateScore]:
        scored = []
        for org, profile in candidates:
            s = cls.evaluate_candidate(
                donation=donation,
                recipient_org=org,
                recipient_profile=profile,
                current_time=current_time,
                rescue_round=rescue_round,
            )
            if s.hard_filter_passed:
                scored.append(s)

        # Pure deterministic ordering: score desc, distance asc, id asc
        scored.sort(key=lambda x: (-x.score, x.distance_km, x.recipient_org.id or ""))
        return scored

    @classmethod
    def evaluate_individual_candidate(
        cls,
        donation: Donation,
        recipient_user: User,
        profile: IndividualRecipientProfile,
        current_time: Optional[datetime] = None,
    ) -> IndividualCandidateScore:
        if not current_time:
            current_time = datetime.now(timezone.utc)
        now = _ensure_utc(current_time)

        if not profile.consent_accepted:
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Individual recipient privacy consent has not been accepted.",
                hard_filter_passed=False,
                rejection_reason="CONSENT_NOT_ACCEPTED",
            )

        if profile.eligibility_status != "VERIFIED":
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Individual recipient eligibility is not verified.",
                hard_filter_passed=False,
                rejection_reason="INELIGIBLE_INDIVIDUAL_RECIPIENT",
            )

        if not DonationStateMachine.is_requestable(donation.state):
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                f"Excluded: Donation status '{donation.state}' is not open for requests.",
                hard_filter_passed=False,
                rejection_reason="DONATION_NOT_AVAILABLE",
            )

        if not _pathway_allows(getattr(donation, "allowed_pathways", "BOTH"), "INDIVIDUAL"):
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donor restricted this listing to recipient organizations only.",
                hard_filter_passed=False,
                rejection_reason="PATHWAY_NOT_ALLOWED",
            )

        consume_by = _ensure_utc(donation.consume_by_timestamp)
        if now >= consume_by:
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donation has expired past its consume-by deadline.",
                hard_filter_passed=False,
                rejection_reason="EXPIRED_DONATION",
            )

        if donation.available_quantity <= 0:
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donation has no remaining quantity.",
                hard_filter_passed=False,
                rejection_reason="ZERO_AVAILABLE_QUANTITY",
            )

        if (donation.safety_flag_count or 0) > 0:
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donation has unresolved safety flags.",
                hard_filter_passed=False,
                rejection_reason="UNRESOLVED_SAFETY_FLAGS",
            )

        prefs = profile.delivery_preferences or {}
        if prefs.get("veg_only") and donation.veg_non_veg == "NON_VEG":
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Recipient preference is vegetarian only.",
                hard_filter_passed=False,
                rejection_reason="DIETARY_MISMATCH_NON_VEG",
            )

        donation_allergens = {a.strip().upper() for a in (donation.allergens_declared or []) if isinstance(a, str)}
        forbidden = {a.strip().upper() for a in (prefs.get("forbidden_allergens") or []) if isinstance(a, str)}
        clash = sorted(donation_allergens.intersection(forbidden))
        if clash:
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, 0.0, 0, {}, {},
                f"Excluded: Declared allergens ({', '.join(clash)}) conflict with household restrictions.",
                hard_filter_passed=False,
                rejection_reason="ALLERGEN_CONFLICT",
            )

        rec_lat = profile.preferred_latitude if profile.preferred_latitude is not None else settings.DEFAULT_LAT
        rec_lon = profile.preferred_longitude if profile.preferred_longitude is not None else settings.DEFAULT_LON
        dist_km = haversine_distance_km(donation.latitude, donation.longitude, rec_lat, rec_lon)
        radius_km = profile.service_radius_km or 10.0
        if dist_km > radius_km:
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, dist_km, 0, {}, {},
                f"Excluded: Distance ({dist_km:.1f} km) exceeds preferred area radius ({radius_km:.1f} km).",
                hard_filter_passed=False,
                rejection_reason="OUTSIDE_SERVICE_RADIUS",
            )

        transit_minutes = int(dist_km * 2.4 + 15)
        minutes_until_deadline = max(1, int((consume_by - now).total_seconds() / 60))
        if transit_minutes > minutes_until_deadline:
            return IndividualCandidateScore(
                recipient_user, profile, 0.0, dist_km, transit_minutes, {}, {},
                f"Excluded: Pickup/delivery estimate ({transit_minutes} min) exceeds deadline ({minutes_until_deadline} min).",
                hard_filter_passed=False,
                rejection_reason="TRANSIT_INFEASIBLE_BEFORE_DEADLINE",
            )

        # Stage 2: Deterministic rules-based scoring (35 / 30 / 25 / 10)
        f_dist = max(0.0, min(1.0, 1.0 - (dist_km / max(radius_km, 1.0))))
        f_margin = max(0.0, min(1.0, 1.0 - (transit_minutes / max(minutes_until_deadline, 1))))
        f_dropoff = 0.1 if donation.donor_dropoff_possible else 0.0
        f_pickup = min(1.0, (0.6 * f_dist) + (0.4 * f_margin) + f_dropoff)

        f_urgency = _compute_urgency_factor(minutes_until_deadline)

        desired_max = max(1, int(prefs.get("max_portions", 6) or 6))
        if donation.available_quantity >= desired_max:
            f_capacity = 1.0 if donation.available_quantity <= desired_max * 4 else 0.85
        else:
            f_capacity = max(0.2, donation.available_quantity / desired_max)

        pref_mode = str(prefs.get("pickup_or_delivery") or "EITHER").upper()
        if pref_mode == "DELIVERY_PREFERRED":
            f_preference = 1.0 if donation.donor_dropoff_possible else 0.7
        else:
            f_preference = 0.9
        if prefs.get("preferred_category") and str(prefs.get("preferred_category")).upper() == donation.food_category:
            f_preference = min(1.0, f_preference + 0.1)

        factors = {
            "pickup_feasibility_distance": round(f_pickup, 4),
            "urgency": round(f_urgency, 4),
            "quantity_capacity_fit": round(f_capacity, 4),
            "recipient_preference": round(f_preference, 4),
        }
        weights = _canonical_weights()
        final_score = _compute_weighted_score(factors, weights)

        hours_to_deadline = minutes_until_deadline / 60.0
        urgency_text = "expires soon" if hours_to_deadline <= 2.5 else f"expires in {hours_to_deadline:.1f} hours"
        reasons = [
            f"Pickup feasibility & distance (35%): ~{dist_km:.1f} km from approximate area ({transit_minutes} min) — score {factors['pickup_feasibility_distance']:.2f}",
            f"Urgency (30%): {urgency_text} — score {factors['urgency']:.2f}",
            f"Quantity & capacity fit (25%): {int(donation.available_quantity)} available vs preferred up to {desired_max} portions — score {factors['quantity_capacity_fit']:.2f}",
            f"Recipient preference (10%): matches dietary & delivery preference — score {factors['recipient_preference']:.2f}",
        ]
        explanation = (
            f"Rules-based match ({final_score:.2f}): Eligible individual listing ~{dist_km:.1f} km "
            f"from {profile.approximate_area}; {urgency_text}. Exact details stay masked until task assignment."
        )

        return IndividualCandidateScore(
            recipient_user=recipient_user,
            profile=profile,
            score=final_score,
            distance_km=round(dist_km, 2),
            transit_minutes=transit_minutes,
            factors=factors,
            weights=weights,
            explanation=explanation,
            hard_filter_passed=True,
            method_label=METHOD_LABEL,
            is_ai=IS_AI,
            reasons=reasons,
        )

    @classmethod
    def rank_individual_candidates(
        cls,
        donation: Donation,
        candidates: List[Tuple[User, IndividualRecipientProfile]],
        current_time: Optional[datetime] = None,
    ) -> List[IndividualCandidateScore]:
        scored = [
            s for s in (
                cls.evaluate_individual_candidate(donation, u, p, current_time=current_time)
                for u, p in candidates
            )
            if s.hard_filter_passed
        ]
        scored.sort(key=lambda x: (-x.score, x.distance_km, x.recipient_user.id or ""))
        return scored

    @classmethod
    def evaluate_volunteer_candidate(
        cls,
        donation: Donation,
        volunteer_user: User,
        volunteer_profile: VolunteerProfile,
        current_time: Optional[datetime] = None,
    ) -> VolunteerCandidateScore:
        if not current_time:
            current_time = datetime.now(timezone.utc)
        now = _ensure_utc(current_time)

        if volunteer_profile.verification_status != "VERIFIED":
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, 0.0, 0, 0, {}, {},
                "Excluded: Volunteer account verification is not yet approved.",
                hard_filter_passed=False,
                rejection_reason="UNVERIFIED_VOLUNTEER",
            )

        if not volunteer_profile.is_available:
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, 0.0, 0, 0, {}, {},
                "Excluded: Volunteer is currently marked unavailable.",
                hard_filter_passed=False,
                rejection_reason="VOLUNTEER_UNAVAILABLE",
            )

        if not DonationStateMachine.is_requestable(donation.state):
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, 0.0, 0, 0, {}, {},
                f"Excluded: Donation status '{donation.state}' is not open for pickup.",
                hard_filter_passed=False,
                rejection_reason="DONATION_NOT_AVAILABLE",
            )

        consume_by = _ensure_utc(donation.consume_by_timestamp)
        if now >= consume_by:
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, 0.0, 0, 0, {}, {},
                "Excluded: Donation has passed its consume-by deadline.",
                hard_filter_passed=False,
                rejection_reason="EXPIRED_DONATION",
            )

        if donation.available_quantity <= 0:
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, 0.0, 0, 0, {}, {},
                "Excluded: Donation has zero remaining available quantity.",
                hard_filter_passed=False,
                rejection_reason="ZERO_AVAILABLE_QUANTITY",
            )

        if (donation.safety_flag_count or 0) > 0:
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, 0.0, 0, 0, {}, {},
                "Excluded: Donation has unresolved safety flags.",
                hard_filter_passed=False,
                rejection_reason="UNRESOLVED_SAFETY_FLAGS",
            )

        if (getattr(donation, "allowed_pathways", None) or "BOTH").strip().upper() == "ORGANIZATION":
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, 0.0, 0, 0, {}, {},
                "Excluded: Donor restricted this listing to recipient organizations only.",
                hard_filter_passed=False,
                rejection_reason="PATHWAY_NOT_ALLOWED",
            )

        vol_lat = volunteer_profile.current_lat if volunteer_profile.current_lat is not None else settings.DEFAULT_LAT
        vol_lon = volunteer_profile.current_lon if volunteer_profile.current_lon is not None else settings.DEFAULT_LON
        dist_km = haversine_distance_km(donation.latitude, donation.longitude, vol_lat, vol_lon)
        radius_km = volunteer_profile.service_radius_km or 12.0

        if dist_km > radius_km:
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, dist_km, 0, 0, {}, {},
                f"Excluded: Distance ({dist_km:.1f} km) exceeds volunteer service radius ({radius_km:.1f} km).",
                hard_filter_passed=False,
                rejection_reason="OUTSIDE_VOLUNTEER_RADIUS",
            )

        transit_minutes = int(dist_km * 2.2 + 12)
        minutes_until_deadline = max(1, int((consume_by - now).total_seconds() / 60))
        if transit_minutes > minutes_until_deadline:
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, dist_km, transit_minutes, 0, {}, {},
                f"Excluded: Transit ({transit_minutes} min) exceeds deadline ({minutes_until_deadline} min).",
                hard_filter_passed=False,
                rejection_reason="TRANSIT_INFEASIBLE_BEFORE_DEADLINE",
            )

        max_portions_by_weight = int((volunteer_profile.max_carrying_capacity_kg or 0.0) / max(settings.KG_PER_MEAL, 0.1))
        recommended_max_portions = min(int(donation.available_quantity), max_portions_by_weight)
        if recommended_max_portions < 1:
            return VolunteerCandidateScore(
                volunteer_user, volunteer_profile, 0.0, dist_km, transit_minutes, 0, {}, {},
                "Excluded: Volunteer carrying capacity is below minimum 1 portion.",
                hard_filter_passed=False,
                rejection_reason="INSUFFICIENT_CARRYING_CAPACITY",
            )

        # Stage 2: Deterministic rules-based scoring (35 / 30 / 25 / 10)
        f_dist = max(0.0, min(1.0, 1.0 - (dist_km / max(radius_km, 1.0))))
        f_margin = max(0.0, min(1.0, 1.0 - (transit_minutes / max(minutes_until_deadline, 1))))
        f_pickup = min(1.0, (0.6 * f_dist) + (0.4 * f_margin))

        f_urgency = _compute_urgency_factor(minutes_until_deadline)

        avail_kg = donation.available_quantity * settings.KG_PER_MEAL
        f_capacity = min(1.0, (volunteer_profile.max_carrying_capacity_kg or 1.0) / max(avail_kg, 0.4))

        f_load_pref = max(0.0, min(1.0, 1.0 - (min(volunteer_profile.active_task_count or 0, 4) * 0.25)))
        f_reliability = max(0.0, min(1.0, volunteer_profile.reliability_score or 1.0))
        f_preference = round((0.6 * f_load_pref) + (0.4 * f_reliability), 4)

        factors = {
            "pickup_feasibility_distance": round(f_pickup, 4),
            "urgency": round(f_urgency, 4),
            "quantity_capacity_fit": round(f_capacity, 4),
            "recipient_preference": round(f_preference, 4),
        }
        weights = _canonical_weights()
        final_score = _compute_weighted_score(factors, weights)

        hours_to_deadline = minutes_until_deadline / 60.0
        urgency_note = "expires soon" if hours_to_deadline <= 2.5 else f"expires in {hours_to_deadline:.1f} hours"
        reasons = [
            f"Pickup feasibility & distance (35%): {dist_km:.1f} km ({transit_minutes} min) — score {factors['pickup_feasibility_distance']:.2f}",
            f"Urgency (30%): {urgency_note} — score {factors['urgency']:.2f}",
            f"Quantity & capacity fit (25%): up to {recommended_max_portions} portions within {volunteer_profile.max_carrying_capacity_kg:.0f} kg capacity — score {factors['quantity_capacity_fit']:.2f}",
            f"Availability & preference (10%): {volunteer_profile.active_task_count or 0} active tasks — score {factors['recipient_preference']:.2f}",
        ]
        explanation = (
            f"Rules-based match ({final_score:.2f}): Recommended for direct distribution: {dist_km:.1f} km "
            f"({transit_minutes} min), fits up to {recommended_max_portions} portions within your "
            f"{volunteer_profile.max_carrying_capacity_kg:.0f} kg capacity, and {urgency_note}."
        )
        return VolunteerCandidateScore(
            volunteer_user=volunteer_user,
            volunteer_profile=volunteer_profile,
            score=final_score,
            distance_km=round(dist_km, 2),
            transit_minutes=transit_minutes,
            recommended_max_portions=recommended_max_portions,
            factors=factors,
            weights=weights,
            explanation=explanation,
            hard_filter_passed=True,
            method_label=METHOD_LABEL,
            is_ai=IS_AI,
            reasons=reasons,
        )

    @classmethod
    def rank_volunteers(
        cls,
        donation: Donation,
        candidates: List[Tuple[User, VolunteerProfile]],
        current_time: Optional[datetime] = None,
    ) -> List[VolunteerCandidateScore]:
        out = [
            s for s in (
                cls.evaluate_volunteer_candidate(donation, u, p, current_time=current_time)
                for u, p in candidates
            )
            if s.hard_filter_passed
        ]
        out.sort(key=lambda x: (-x.score, x.distance_km, x.volunteer_user.id or ""))
        return out
