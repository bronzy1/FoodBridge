from datetime import datetime, timezone
from typing import List, Dict, Any, Tuple, Optional
from backend.app.core.config import settings
from backend.app.core.database import haversine_distance_km
from backend.app.models.entities import Donation, Organization, RecipientProfile, User, VolunteerProfile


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


class RescuePriorityEngine:
    """
    Deterministic, explainable, multi-stage rescue ranking engine.
    """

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

        # ==========================================
        # STAGE 1: HARD EXCLUSION FILTERS
        # ==========================================
        # 1. Verification status
        if recipient_org.verification_status != "VERIFIED":
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Recipient organization is not verified.",
                hard_filter_passed=False,
                rejection_reason="UNVERIFIED_ORGANIZATION",
            )

        # 2. Expiry check
        consume_by = donation.consume_by_timestamp
        if consume_by.tzinfo is None:
            consume_by = consume_by.replace(tzinfo=timezone.utc)
        if current_time >= consume_by:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donation has expired past its consume-by deadline.",
                hard_filter_passed=False,
                rejection_reason="EXPIRED_DONATION",
            )

        # 3. Available quantity check
        if donation.available_quantity <= 0:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, 0.0, 0, {}, {},
                "Excluded: Donation is already fully claimed.",
                hard_filter_passed=False,
                rejection_reason="ZERO_AVAILABLE_QUANTITY",
            )

        # 4. Distance and service radius
        dist_km = haversine_distance_km(
            donation.latitude, donation.longitude,
            recipient_org.latitude, recipient_org.longitude
        )
        
        # Round 1 uses profile radius, later rounds can widen based on rescue_round
        effective_radius = max(recipient_profile.service_radius_km, rescue_round * 7.5)
        if dist_km > effective_radius:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, 0, {}, {},
                f"Excluded: Distance ({dist_km:.1f} km) exceeds service radius ({effective_radius:.1f} km).",
                hard_filter_passed=False,
                rejection_reason="OUTSIDE_SERVICE_RADIUS",
            )

        # 5. Travel time vs deadline feasibility
        # Assume average urban transit speed in Kerala = 25 km/h -> 2.4 min/km + 15 min overhead
        transit_minutes = int(dist_km * 2.4 + 15)
        minutes_until_deadline = max(1, int((consume_by - current_time).total_seconds() / 60))
        if transit_minutes > minutes_until_deadline:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                f"Excluded: Transit and pickup ({transit_minutes} min) exceeds deadline window ({minutes_until_deadline} min).",
                hard_filter_passed=False,
                rejection_reason="TRANSIT_INFEASIBLE_BEFORE_DEADLINE",
            )

        # 6. Dietary constraints
        if donation.veg_non_veg == "NON_VEG" and not recipient_profile.accepts_non_veg:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                "Excluded: Recipient does not accept non-vegetarian donations.",
                hard_filter_passed=False,
                rejection_reason="DIETARY_MISMATCH_NON_VEG",
            )

        # 7. Allergen constraints
        donation_allergens = set(donation.allergens_declared or [])
        forbidden = set(recipient_profile.forbidden_allergens or [])
        allergen_clash = donation_allergens.intersection(forbidden)
        if allergen_clash:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                f"Excluded: Declared allergens ({', '.join(allergen_clash)}) conflict with recipient restrictions.",
                hard_filter_passed=False,
                rejection_reason="ALLERGEN_CONFLICT",
            )

        # 8. Storage condition requirements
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

        # 9. Safety flags
        if donation.safety_flag_count > 0:
            return CandidateScore(
                recipient_org, recipient_profile, 0.0, dist_km, transit_minutes, {}, {},
                "Excluded: Donation has unresolved safety flags.",
                hard_filter_passed=False,
                rejection_reason="UNRESOLVED_SAFETY_FLAGS",
            )

        # ==========================================
        # STAGE 2: WEIGHTED MULTI-FACTOR SCORING
        # ==========================================
        # 1. Time feasibility factor f_time
        f_time = max(0.0, min(1.0, 1.0 - (transit_minutes / max(minutes_until_deadline, 1))))

        # 2. Unmet demand factor f_demand
        unmet_meals = max(0, recipient_profile.daily_expected_demand_meals - recipient_profile.daily_meals_received_today)
        f_demand = min(1.0, unmet_meals / max(recipient_profile.daily_expected_demand_meals, 1))

        # 3. Fairness factor f_fairness (inverse recent fill)
        recent_meals = recipient_profile.meals_received_past_7_days or 0
        f_fairness = max(0.0, min(1.0, 1.0 - (recent_meals / 500.0)))

        # 4. Diet & Category fit factor f_diet
        f_diet = 1.0 if donation.food_category == "COOKED_MEALS" and recipient_profile.accepts_perishable_cooked else 0.85

        # 5. Storage headroom factor f_storage
        est_kg = donation.available_quantity * settings.KG_PER_MEAL
        headroom_kg = recipient_profile.max_storage_capacity_kg - recipient_profile.current_storage_utilized_kg
        f_storage = max(0.1, min(1.0, headroom_kg / max(recipient_profile.max_storage_capacity_kg, 1.0)))

        # 6. Reliability factor f_reliability
        total_claims = (recipient_profile.historical_claims_completed or 0) + (recipient_profile.historical_claims_cancelled or 0)
        f_reliability = 1.0 if total_claims == 0 else (recipient_profile.historical_claims_completed / total_claims)

        # 7. Collection feasibility (donor dropoff option OR shorter route within radius)
        f_collection = 1.0 if donation.donor_dropoff_possible else max(0.25, 1.0 - (dist_km / max(effective_radius, 1.0)) * 0.5)

        factors = {
            "time_feasibility": round(f_time, 4),
            "unmet_demand": round(f_demand, 4),
            "fairness": round(f_fairness, 4),
            "diet_fit": round(f_diet, 4),
            "storage_headroom": round(f_storage, 4),
            "reliability": round(f_reliability, 4),
            "collection_feasibility": round(f_collection, 4),
        }

        # Dynamic Urgency Weight Rebalancing
        hours_to_deadline = minutes_until_deadline / 60.0
        w_time = settings.WEIGHT_TIME_FEASIBILITY
        w_demand = settings.WEIGHT_UNMET_DEMAND
        w_fairness = settings.WEIGHT_FAIRNESS
        w_diet = settings.WEIGHT_DIET_FIT
        w_storage = settings.WEIGHT_STORAGE_HEADROOM
        w_reliability = settings.WEIGHT_CLAIM_RELIABILITY
        w_collection = 0.05

        if hours_to_deadline < settings.URGENCY_THRESHOLD_HOURS:
            urgency_alpha = min(1.0, settings.URGENCY_THRESHOLD_HOURS / max(hours_to_deadline, 0.1))
            w_time += 0.25 * urgency_alpha
            w_fairness = max(0.05, w_fairness - 0.15 * urgency_alpha)

        # Normalize weights
        sum_weights = w_time + w_demand + w_fairness + w_diet + w_storage + w_reliability + w_collection
        weights = {
            "time_feasibility": round(w_time / sum_weights, 4),
            "unmet_demand": round(w_demand / sum_weights, 4),
            "fairness": round(w_fairness / sum_weights, 4),
            "diet_fit": round(w_diet / sum_weights, 4),
            "storage_headroom": round(w_storage / sum_weights, 4),
            "reliability": round(w_reliability / sum_weights, 4),
            "collection_feasibility": round(w_collection / sum_weights, 4),
        }

        # Calculate composite score
        final_score = (
            factors["time_feasibility"] * weights["time_feasibility"]
            + factors["unmet_demand"] * weights["unmet_demand"]
            + factors["fairness"] * weights["fairness"]
            + factors["diet_fit"] * weights["diet_fit"]
            + factors["storage_headroom"] * weights["storage_headroom"]
            + factors["reliability"] * weights["reliability"]
            + factors["collection_feasibility"] * weights["collection_feasibility"]
        )

        # Deterministic Tie-Breaking Rotation
        tie_hash = (hash(recipient_org.id) % 100) / 10000.0  # tiny deterministic jitter within epsilon
        final_score = round(final_score + tie_hash, 4)

        # Generate Plain-Language Explanation (Template-driven, NOT opaque AI)
        urgency_text = "expires soon" if hours_to_deadline <= 2.5 else f"expires in {hours_to_deadline:.1f} hours"
        explanation = (
            f"Recommended because {recipient_org.name} has {unmet_meals} unmet daily meal requests, "
            f"compatible storage capacity, a close {dist_km:.1f} km pickup route ({transit_minutes} min), "
            f"and this donation {urgency_text}."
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
        )

    @classmethod
    def rank_recipients(
        cls,
        donation: Donation,
        candidates: List[Tuple[Organization, RecipientProfile]],
        current_time: Optional[datetime] = None,
        rescue_round: int = 1,
    ) -> List[CandidateScore]:
        scored_candidates = []
        for org, profile in candidates:
            cand_score = cls.evaluate_candidate(
                donation=donation,
                recipient_org=org,
                recipient_profile=profile,
                current_time=current_time,
                rescue_round=rescue_round,
            )
            if cand_score.hard_filter_passed:
                scored_candidates.append(cand_score)

        # Sort descending by score
        scored_candidates.sort(key=lambda x: x.score, reverse=True)
        return scored_candidates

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

        consume_by = donation.consume_by_timestamp
        if consume_by.tzinfo is None:
            consume_by = consume_by.replace(tzinfo=timezone.utc)
        if current_time >= consume_by:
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

        vol_lat = volunteer_profile.current_lat if volunteer_profile.current_lat is not None else 9.9816
        vol_lon = volunteer_profile.current_lon if volunteer_profile.current_lon is not None else 76.2798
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
        minutes_until_deadline = max(1, int((consume_by - current_time).total_seconds() / 60))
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

        # Stage 2: Scoring
        f_time = max(0.0, min(1.0, 1.0 - (transit_minutes / max(minutes_until_deadline, 1))))
        f_distance = max(0.0, min(1.0, 1.0 - (dist_km / max(radius_km, 1.0))))
        avail_kg = donation.available_quantity * settings.KG_PER_MEAL
        f_capacity = min(1.0, (volunteer_profile.max_carrying_capacity_kg or 1.0) / max(avail_kg, 0.4))
        f_fairness = max(0.0, min(1.0, 1.0 - (min(volunteer_profile.active_task_count or 0, 4) * 0.25)))
        f_reliability = max(0.0, min(1.0, volunteer_profile.reliability_score or 1.0))

        factors = {
            "time_feasibility": round(f_time, 4),
            "distance_proximity": round(f_distance, 4),
            "capacity_fit": round(f_capacity, 4),
            "fairness": round(f_fairness, 4),
            "reliability": round(f_reliability, 4),
        }

        hours_to_deadline = minutes_until_deadline / 60.0
        w_time = 0.30
        w_dist = 0.25
        w_cap = 0.20
        w_fair = 0.15
        w_rel = 0.10
        if hours_to_deadline < settings.URGENCY_THRESHOLD_HOURS:
            alpha = min(1.0, settings.URGENCY_THRESHOLD_HOURS / max(hours_to_deadline, 0.1))
            w_time += 0.20 * alpha
            w_fair = max(0.05, w_fair - 0.10 * alpha)

        total_w = w_time + w_dist + w_cap + w_fair + w_rel
        weights = {
            "time_feasibility": round(w_time / total_w, 4),
            "distance_proximity": round(w_dist / total_w, 4),
            "capacity_fit": round(w_cap / total_w, 4),
            "fairness": round(w_fair / total_w, 4),
            "reliability": round(w_rel / total_w, 4),
        }
        final_score = round(
            sum(factors[k] * weights[k] for k in factors),
            4,
        )

        urgency_note = "expires soon" if hours_to_deadline <= 2.5 else f"expires in {hours_to_deadline:.1f} hours"
        explanation = (
            f"Recommended for direct distribution: {dist_km:.1f} km from your service center "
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
        out.sort(key=lambda x: x.score, reverse=True)
        return out
