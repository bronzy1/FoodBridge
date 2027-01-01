from datetime import datetime
from typing import List, Optional, Dict, Any
from pydantic import BaseModel, EmailStr, Field


class StrictInputModel(BaseModel):
    """Rejects NaN and Infinity values on numeric request fields."""
    model_config = {"allow_inf_nan": False}


# ==========================================
# AUTH SCHEMAS
# ==========================================
class UserRegisterRequest(BaseModel):
    phone_number: str = Field(..., min_length=5, max_length=32, json_schema_extra={"example": "+919847012345"})
    email: Optional[EmailStr] = Field(None, json_schema_extra={"example": "user@foodbridge.in"})
    password: str = Field(..., min_length=6, max_length=72)
    full_name: str = Field(..., min_length=2, max_length=120, json_schema_extra={"example": "Arun Kumar"})
    role: str = Field("DONOR", json_schema_extra={"example": "DONOR"})  # DONOR, INDIVIDUAL, INDIVIDUAL_RECIPIENT, BUSINESS, ORGANIZATION, RECIPIENT, VOLUNTEER
    donor_category: Optional[str] = Field(None, json_schema_extra={"example": "BUSINESS"})  # INDIVIDUAL, BUSINESS, ORGANIZATION


class UserLoginRequest(BaseModel):
    phone_or_email: str = Field(..., min_length=3, max_length=254, json_schema_extra={"example": "+919847012345"})
    password: str = Field(..., min_length=6, max_length=72)


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    role: str
    user_id: str
    full_name: str
    donor_category: Optional[str] = None
    organization_id: Optional[str] = None
    organization_name: Optional[str] = None
    verification_status: Optional[str] = None


class UserProfileResponse(BaseModel):
    id: str
    phone_number: str
    email: Optional[str]
    full_name: str
    role: str
    donor_category: Optional[str] = None
    is_active: bool
    created_at: datetime


# ==========================================
# ORGANIZATION SCHEMAS
# ==========================================
class OrganizationCreateRequest(StrictInputModel):
    name: str = Field(..., min_length=2, max_length=200, json_schema_extra={"example": "Azad Hotel & Bakery"})
    org_type: str = Field(..., min_length=2, max_length=50, json_schema_extra={"example": "RESTAURANT"})
    role_type: str = Field(..., min_length=2, max_length=30, json_schema_extra={"example": "DONOR"})  # DONOR, BUSINESS, ORGANIZATION, RECIPIENT
    donor_category: Optional[str] = Field(None, max_length=30, json_schema_extra={"example": "BUSINESS"})  # BUSINESS, ORGANIZATION (required FSSAI for donors)
    fssai_license_number: Optional[str] = Field(None, max_length=30, json_schema_extra={"example": "11322007000123"})
    darpan_registration_id: Optional[str] = Field(None, max_length=50)
    address_line1: str = Field(..., min_length=2, max_length=255, json_schema_extra={"example": "Palayam Junction"})
    address_line2: Optional[str] = Field(None, max_length=255)
    city: str = Field("Thiruvananthapuram", max_length=100, json_schema_extra={"example": "Thiruvananthapuram"})
    state: str = Field("Kerala", max_length=100, json_schema_extra={"example": "Kerala"})
    pincode: str = Field("695034", max_length=10, json_schema_extra={"example": "695034"})
    latitude: float = Field(..., ge=-90, le=90, json_schema_extra={"example": 8.5060})
    longitude: float = Field(..., ge=-180, le=180, json_schema_extra={"example": 76.9569})
    contact_phone: str = Field(..., min_length=5, max_length=20, json_schema_extra={"example": "+919847099999"})
    contact_email: Optional[str] = Field(None, max_length=100)
    operating_hours_start: str = Field("08:00", max_length=10, json_schema_extra={"example": "08:00"})
    operating_hours_end: str = Field("22:00", max_length=10, json_schema_extra={"example": "22:00"})

    # Recipient-specific capacity options (if role_type == RECIPIENT)
    daily_expected_demand_meals: Optional[int] = 100
    max_storage_capacity_kg: Optional[float] = 150.0
    has_cold_storage: Optional[bool] = False
    has_deep_freeze: Optional[bool] = False
    has_hot_holding_equipment: Optional[bool] = False
    accepts_non_veg: Optional[bool] = True
    service_radius_km: Optional[float] = 15.0
    forbidden_allergens: Optional[List[str]] = []


class OrganizationResponse(BaseModel):
    id: str
    name: str
    org_type: str
    role_type: str
    donor_category: Optional[str] = None
    city: str
    state: str
    latitude: float
    longitude: float
    contact_phone: str
    operating_hours_start: str
    operating_hours_end: str
    verification_status: str
    fssai_license_number: Optional[str] = None
    compliance_notice: Optional[str] = None
    created_at: datetime


class VerificationSubmitRequest(BaseModel):
    document_type: str = Field(..., min_length=2, max_length=50, json_schema_extra={"example": "FSSAI_LICENSE"})
    document_url: str = Field(..., min_length=5, max_length=1000, json_schema_extra={"example": "https://storage.foodbridge.in/docs/license-123.pdf"})


class VerificationReviewRequest(BaseModel):
    approved: bool
    reviewer_notes: Optional[str] = Field(None, max_length=1000)


# ==========================================
# DONATION & AI SCHEMAS
# ==========================================
class PhotoUploadResponse(BaseModel):
    photo_url: str
    file_name: str
    mime_type: str
    file_size_bytes: int


class AIDraftAnalysisRequest(BaseModel):
    photo_url: str = Field(..., max_length=2000)
    notes_hint: Optional[str] = Field(None, max_length=1000)


class AIDraftItemExtraction(BaseModel):
    food_name: str
    suggested_category: str
    suggested_veg_non_veg: str
    suggested_quantity: float
    suggested_unit: str
    suggested_portions: int
    advisory_notes: str
    disclaimer: str = "Listing Draft Helper only. Human donor verification is mandatory; does not certify food safety."
    extraction_source: str = "LOCAL_FOOD_DETECTOR"
    is_human_verified_required: bool = True
    confidence: Optional[float] = None
    top_predictions: List[Dict[str, Any]] = Field(default_factory=list)
    model_name: Optional[str] = None


class DonationCreateDraftRequest(StrictInputModel):
    title: str = Field(..., min_length=2, max_length=200, json_schema_extra={"example": "Surplus Vegetable Biryani & Kurma"})
    food_category: str = Field("COOKED_MEALS", max_length=40, json_schema_extra={"example": "COOKED_MEALS"})
    food_source_type: str = Field("COMMERCIAL_PREPARED", max_length=40, json_schema_extra={"example": "COMMERCIAL_PREPARED"})  # HOMEMADE, PACKAGED_UNOPENED, COMMERCIAL_PREPARED
    is_unopened_packaged: Optional[bool] = None
    package_expiry_date: Optional[datetime] = None
    donor_display_label: Optional[str] = Field(None, max_length=150)
    veg_non_veg: str = Field("VEG", max_length=20, json_schema_extra={"example": "VEG"})
    total_quantity: float = Field(..., gt=0, le=1000000, json_schema_extra={"example": 100.0})
    unit: str = Field("PORTIONS", max_length=20, json_schema_extra={"example": "PORTIONS"})
    estimated_portions: int = Field(..., gt=0, le=1000000, json_schema_extra={"example": 100})
    preparation_timestamp: datetime
    consume_by_timestamp: datetime
    pickup_start_timestamp: datetime
    pickup_end_timestamp: datetime
    storage_condition_declared: str = Field("HEATED_WARMER", max_length=50, json_schema_extra={"example": "HEATED_WARMER"})
    allergens_declared: List[str] = Field(default_factory=list, max_length=30, json_schema_extra={"example": ["DAIRY", "NUTS"]})
    pickup_address: str = Field(..., min_length=2, max_length=300, json_schema_extra={"example": "Azad Hotel & Bakery, Palayam, Thiruvananthapuram"})
    latitude: float = Field(..., ge=-90, le=90, json_schema_extra={"example": 8.5060})
    longitude: float = Field(..., ge=-180, le=180, json_schema_extra={"example": 76.9569})
    donor_dropoff_possible: bool = False
    allowed_pathways: str = Field("BOTH", max_length=20, json_schema_extra={"example": "BOTH"})  # ORGANIZATION, INDIVIDUAL, BOTH
    additional_notes: Optional[str] = Field(None, max_length=2000)
    photo_urls: Optional[List[str]] = Field(default_factory=list, max_length=10)


class DonationConfirmPublishRequest(BaseModel):
    human_confirmed: bool = Field(..., description="Mandatory confirmation that human donor verified safety & accuracy")
    safety_checklist_passed: bool = Field(..., description="Sanitary storage and fresh preparation verified")


class DonationCancelRequest(BaseModel):
    reason: str = Field(..., min_length=3, max_length=1000, description="Reason for cancelling the donation")


class DonationUpdateRequest(BaseModel):
    """FR-06 / FR-09: Partial edit for active or draft listings."""
    title: Optional[str] = Field(None, min_length=2, max_length=200)
    pickup_start_timestamp: Optional[datetime] = None
    pickup_end_timestamp: Optional[datetime] = None
    consume_by_timestamp: Optional[datetime] = None
    storage_condition_declared: Optional[str] = Field(None, max_length=50)
    pickup_address: Optional[str] = Field(None, min_length=2, max_length=300)
    donor_dropoff_possible: Optional[bool] = None
    allowed_pathways: Optional[str] = Field(None, max_length=20)
    additional_notes: Optional[str] = Field(None, max_length=2000)
    edit_reason: str = Field("Donor updated listing details.", min_length=3, max_length=1000)


class DonationSafetyReportRequest(BaseModel):
    flag_type: str = Field("FOOD_SAFETY_CONCERN", min_length=3, max_length=50)
    severity: str = Field("HIGH", max_length=20)
    description: str = Field(..., min_length=5, max_length=2000, description="Details of the safety or trust concern")


class SafetyFlagResponse(BaseModel):
    id: str
    donation_id: str
    flag_type: str
    severity: str
    description: Optional[str] = None
    is_resolved: bool
    safety_flag_count: int
    created_at: datetime


class DonationResponse(BaseModel):
    id: str
    donor_org_id: Optional[str] = None
    donor_org_name: Optional[str] = None
    donor_type: str = "DONOR"
    donor_category: str = "BUSINESS"
    food_source_type: str = "COMMERCIAL_PREPARED"
    is_unopened_packaged: Optional[bool] = None
    package_expiry_date: Optional[datetime] = None
    donor_display_label: Optional[str] = None
    is_location_masked: bool = False
    compliance_notice: Optional[str] = None
    title: str
    food_category: str
    veg_non_veg: str
    total_quantity: float
    available_quantity: float
    claimed_quantity: float
    unit: str
    estimated_portions: int
    preparation_timestamp: datetime
    consume_by_timestamp: datetime
    pickup_start_timestamp: datetime
    pickup_end_timestamp: datetime
    storage_condition_declared: str
    allergens_declared: List[str]
    pickup_address: str
    latitude: float
    longitude: float
    donor_dropoff_possible: bool
    allowed_pathways: str = "BOTH"
    is_simulated: bool = False
    state: str
    prd_status: str = "DRAFT"
    rescue_round: int
    safety_flag_count: int
    human_listing_confirmed: bool
    additional_notes: Optional[str] = None
    photo_urls: List[str] = []
    created_at: datetime


# ==========================================
# CLAIM SCHEMAS
# ==========================================
class ClaimCreateRequest(StrictInputModel):
    claimed_quantity: float = Field(..., gt=0, le=1000000, json_schema_extra={"example": 40.0})
    claimed_portions: int = Field(..., gt=0, le=1000000, json_schema_extra={"example": 40})
    transport_mode: str = Field("RECIPIENT_PICKUP", max_length=40, json_schema_extra={"example": "RECIPIENT_PICKUP"})
    estimated_pickup_time: Optional[datetime] = None


class ClaimResponse(BaseModel):
    id: str
    donation_id: str
    donation_title: Optional[str] = None
    recipient_org_id: Optional[str] = None
    recipient_org_name: Optional[str] = None
    individual_recipient_user_id: Optional[str] = None
    channel_type: str = "NGO_DISTRIBUTION"
    recipient_pathway: str = "ORGANIZATION"
    volunteer_user_id: Optional[str] = None
    claimed_quantity: float
    claimed_portions: int
    collected_quantity: float = 0.0
    delivered_quantity: float = 0.0
    confirmed_quantity: float = 0.0
    claim_status: str
    prd_status: str = "REQUESTED"
    transport_mode: str
    estimated_pickup_time: Optional[datetime]
    pickup_verified_at: Optional[datetime]
    handover_verified_at: Optional[datetime]
    handover_accepted: Optional[bool]
    verifier_role: Optional[str] = None
    verified_by_name: Optional[str] = None
    rejection_reason: Optional[str]
    is_simulated: bool = False
    created_at: datetime


class HandoverVerificationRequest(StrictInputModel):
    accepted: bool
    rejection_reason: Optional[str] = Field(None, max_length=1000)
    temperature_reading_celsius: Optional[float] = Field(None, ge=-50, le=100)
    sanitary_condition_verified: bool = True
    recipient_signature_name: str = Field(..., min_length=2, max_length=120, json_schema_extra={"example": "Fr. Mathews George"})
    verifier_role: str = Field(
        "RECIPIENT",
        max_length=40,
        json_schema_extra={"example": "TRUSTED_VERIFIER"},
    )  # RECIPIENT, TRUSTED_VERIFIER, INDIVIDUAL_RECIPIENT, VOLUNTEER_WITNESS


# ==========================================
# RESCUE ENGINE & RANKING SCHEMAS
# ==========================================
class RankedOfferResponse(BaseModel):
    donation: DonationResponse
    score: float
    rescue_round: int
    distance_km: float
    estimated_transit_minutes: int
    explanation_text: str
    factor_breakdown: Dict[str, float]
    effective_weights: Dict[str, float]
    method_label: str = "Rules-based matching"
    is_ai: bool = False
    reasons: List[str] = []


class AdminRankingOverrideRequest(BaseModel):
    recipient_org_id: str = Field(..., min_length=2, max_length=64)
    reason_code: str = Field(..., min_length=2, max_length=80, json_schema_extra={"example": "SHELTER_ACUTE_EMERGENCY"})
    notes: str = Field(..., max_length=1000)


# ==========================================
# IMPACT SCHEMAS
# ==========================================
class ImpactMetricsResponse(BaseModel):
    status_label: str = "SAMPLE / SIMULATED DATA"
    is_simulated: bool = True
    delivered_records_only: bool = True
    units: str = "portions (est. 0.40 kg/portion)"
    estimation_method: str = (
        "Counts DELIVERED records with confirmed handover or confirmed distribution batch only. "
        "Kilograms are estimated at 0.40 kg per meal portion."
    )
    sdg_alignment: Dict[str, str] = Field(
        default_factory=lambda: {
            "SDG_2": "Zero Hunger — direct surplus food redistribution to organizations and eligible individuals.",
            "SDG_12": "Responsible Consumption & Production — reducing edible surplus food loss.",
            "SDG_13": "Climate Action — indirect relevance only; no unvalidated CO2/emissions savings claimed.",
        }
    )
    co2_claims_included: bool = False
    disclaimer: str = (
        "Prototype metrics only. Sample/simulated records are explicitly flagged. "
        "FoodBridge does not certify food safety, real-world NGO partnerships, or background-checked volunteers."
    )
    total_kg_rescued: float
    estimated_meals_rescued: int
    configured_kg_per_meal: float
    claim_completion_rate_percent: float
    median_claim_minutes: float
    active_donations_count: int
    completed_rescues_count: int
    expired_donations_count: int
    rejected_donations_count: int
    participating_donors_count: int
    participating_recipients_count: int
    allocated_kg: float = 0.0
    collected_kg: float = 0.0
    delivered_kg: float = 0.0
    confirmed_kg: float = 0.0
    confirmed_meals_rescued: int = 0
    direct_volunteer_confirmed_kg: float = 0.0
    ngo_confirmed_kg: float = 0.0
    individual_confirmed_kg: float = 0.0


# ==========================================
# VOLUNTEER & DUAL-CHANNEL DISTRIBUTION SCHEMAS
# ==========================================
class VolunteerProfileCreateRequest(StrictInputModel):
    vehicle_type: str = Field("TWO_WHEELER", max_length=40)
    max_carrying_capacity_kg: float = Field(25.0, gt=0, le=1000)
    service_radius_km: float = Field(12.0, gt=0, le=200)
    current_lat: Optional[float] = Field(8.5241, ge=-90, le=90)
    current_lon: Optional[float] = Field(76.9366, ge=-180, le=180)
    id_document_type: str = Field("DRIVING_LICENSE", max_length=50)
    id_document_url: str = Field(..., min_length=3, max_length=1000)
    is_available: bool = True


class VolunteerProfileResponse(BaseModel):
    id: str
    user_id: str
    full_name: str
    phone_number: str
    vehicle_type: str
    max_carrying_capacity_kg: float
    is_available: bool
    current_lat: Optional[float] = None
    current_lon: Optional[float] = None
    verification_status: str
    id_document_type: Optional[str] = None
    id_document_url: Optional[str] = None
    service_radius_km: float
    active_task_count: int
    completed_distributions_count: int
    reliability_score: float
    reviewer_notes: Optional[str] = None
    reviewed_at: Optional[datetime] = None
    created_at: datetime


class VolunteerReviewRequest(BaseModel):
    approved: bool
    reviewer_notes: Optional[str] = Field(None, max_length=1000)


class DirectVolunteerClaimRequest(StrictInputModel):
    claimed_quantity: float = Field(..., gt=0, le=1000000)
    claimed_portions: int = Field(..., gt=0, le=1000000)
    recipient_group_id: Optional[str] = Field(None, max_length=64)
    notes: Optional[str] = Field(None, max_length=1000)


class TaskStatusUpdateRequest(BaseModel):
    status: str = Field(..., min_length=2, max_length=40)  # COLLECTED, IN_TRANSIT, DELIVERED, DISTRIBUTED
    notes: Optional[str] = Field(None, max_length=1000)


class DistributionTaskResponse(BaseModel):
    task_id: str
    claim_id: str
    channel_type: str
    status: str
    volunteer_user_id: Optional[str] = None
    volunteer_name: Optional[str] = None
    donation_id: str
    donation_title: str
    donor_label: str
    food_source_type: str = "COMMERCIAL_PREPARED"
    portions: int
    claimed_quantity: float
    collected_quantity: float = 0.0
    delivered_quantity: float = 0.0
    confirmed_quantity: float = 0.0
    pickup_address: str
    pickup_lat: float
    pickup_lon: float
    dropoff_label: str
    dropoff_lat: float
    dropoff_lon: float
    distance_km: float
    estimated_minutes: int
    consume_by: datetime
    accepted_at: Optional[datetime] = None
    collected_at: Optional[datetime] = None
    completed_at: Optional[datetime] = None
    created_at: Optional[datetime] = None


class RecipientGroupCreateRequest(StrictInputModel):
    name: str = Field(..., min_length=3, max_length=120)
    area_label: str = Field(..., min_length=3, max_length=120)
    community_type: str = Field("COMMUNITY_KITCHEN", max_length=50)
    approximate_headcount: int = Field(25, gt=0, le=1000000)
    dietary_notes: Optional[str] = Field(None, max_length=1000)
    latitude: float = Field(8.5060, ge=-90, le=90)
    longitude: float = Field(76.9569, ge=-180, le=180)


class RecipientGroupResponse(BaseModel):
    id: str
    name: str
    area_label: str
    community_type: str
    managed_by_org_id: Optional[str] = None
    approximate_headcount: int
    dietary_notes: Optional[str] = None
    latitude: float
    longitude: float
    is_active: bool
    created_at: datetime


class DistributionBatchCreateRequest(StrictInputModel):
    allocation_id: str = Field(..., min_length=2, max_length=64)
    recipient_group_id: str = Field(..., min_length=2, max_length=64)
    quantity_distributed: float = Field(..., gt=0, le=1000000)
    estimated_portions: int = Field(..., gt=0, le=1000000)
    notes: Optional[str] = Field(None, max_length=1000)


class DistributionBatchResponse(BaseModel):
    id: str
    allocation_id: str
    task_id: Optional[str] = None
    recipient_group_id: str
    recipient_group_name: Optional[str] = None
    recipient_group_area: Optional[str] = None
    quantity_distributed: float
    estimated_portions: int
    status: str
    notes: Optional[str] = None
    confirmed_at: Optional[datetime] = None
    created_at: datetime


class AllocationWithBatchesResponse(BaseModel):
    id: str
    donation_id: str
    channel_type: str
    claim_status: str
    recipient_org_id: Optional[str] = None
    recipient_org_name: Optional[str] = None
    volunteer_user_id: Optional[str] = None
    volunteer_name: Optional[str] = None
    claimed_quantity: float
    collected_quantity: float
    delivered_quantity: float
    confirmed_quantity: float
    claimed_portions: int
    transport_mode: str
    handover_accepted: Optional[bool] = None
    handover_verified_at: Optional[datetime] = None
    created_at: datetime
    batches: List[DistributionBatchResponse] = []


class ChannelMetricsBreakdown(BaseModel):
    allocations_count: int
    allocated_quantity: float
    collected_quantity: float
    delivered_quantity: float
    confirmed_quantity: float


class ChannelSummaryResponse(BaseModel):
    direct_volunteer: ChannelMetricsBreakdown
    ngo_distribution: ChannelMetricsBreakdown
    verified_volunteers_count: int
    pending_volunteers_count: int
    verified_ngos_count: int
    pending_ngos_count: int


class VolunteerRankedOfferResponse(BaseModel):
    donation: DonationResponse
    score: float
    distance_km: float
    estimated_transit_minutes: int
    recommended_max_portions: int
    explanation_text: str
    factor_breakdown: Dict[str, float]
    effective_weights: Dict[str, float]
    method_label: str = "Rules-based matching"
    is_ai: bool = False
    reasons: List[str] = []


# ==========================================
# PRD v2.0 INDIVIDUAL RECIPIENT, ESCALATION & AUDIT SCHEMAS
# ==========================================
class IndividualRecipientProfileRequest(StrictInputModel):
    approximate_area: str = Field(..., min_length=3, max_length=200, json_schema_extra={"example": "Kazhakkoottam, Thiruvananthapuram"})
    exact_address_private: Optional[str] = Field(None, max_length=300)
    contact_phone_private: Optional[str] = Field(None, min_length=5, max_length=32)
    preferred_latitude: Optional[float] = Field(8.5686, ge=-90, le=90)
    preferred_longitude: Optional[float] = Field(76.8731, ge=-180, le=180)
    service_radius_km: float = Field(10.0, gt=0, le=200)
    delivery_preferences: Dict[str, Any] = Field(
        default_factory=lambda: {
            "veg_only": False,
            "pickup_or_delivery": "EITHER",
            "preferred_window": "17:00-20:00",
            "forbidden_allergens": [],
            "max_portions": 6,
        }
    )
    consent_accepted: bool = Field(..., description="Mandatory consent acknowledging privacy rules and no public directory.")


class IndividualRecipientProfileResponse(BaseModel):
    id: str
    user_id: str
    eligibility_status: str
    approximate_area: str
    exact_address_private: Optional[str] = None
    contact_phone_private: Optional[str] = None
    is_contact_masked: bool = False
    service_radius_km: float
    delivery_preferences: Dict[str, Any] = {}
    consent_accepted: bool
    consent_accepted_at: Optional[datetime] = None
    privacy_notice: str = (
        "Private recipient profile (FR-13): never listed in any public directory. "
        "Exact address and phone are hidden except to authorized task participants and admins."
    )
    verification_notes: Optional[str] = None
    is_simulated: bool = False
    created_at: datetime


class IndividualRecipientReviewRequest(BaseModel):
    approved: bool
    reason: str = Field(..., min_length=3, max_length=1000, description="Mandatory logged reason for admin decision (FR-24).")


class IndividualRecipientClaimRequest(StrictInputModel):
    claimed_quantity: float = Field(..., gt=0, le=1000000)
    claimed_portions: int = Field(..., gt=0, le=1000000)
    transport_mode: str = Field("RECIPIENT_PICKUP", max_length=40)
    notes: Optional[str] = Field(None, max_length=1000)


class IndividualRankedOfferResponse(BaseModel):
    donation: DonationResponse
    score: float
    distance_km: float
    estimated_transit_minutes: int
    explanation_text: str
    factor_breakdown: Dict[str, float]
    effective_weights: Dict[str, float]
    method_label: str = "Rules-based matching"
    is_ai: bool = False
    reasons: List[str] = []


class TaskFailureReportRequest(BaseModel):
    reason: str = Field(..., min_length=3, max_length=1000, description="Mandatory reason describing failed delivery or handoff.")
    reassign_to_pool: bool = True
    escalate_to_admin: bool = True


class AdminTaskReassignRequest(BaseModel):
    reason: str = Field(..., min_length=3, max_length=1000, description="Mandatory logged reason for task reassignment (FR-24).")
    assign_volunteer_user_id: Optional[str] = Field(None, max_length=64)


class AdminFlagDonationRequest(BaseModel):
    reason: str = Field(..., min_length=3, max_length=1000, description="Mandatory logged reason for flagging donation.")
    flag_type: str = Field("ADMIN_REVIEW", max_length=50)
    severity: str = Field("HIGH", max_length=20)


class StatusEventResponse(BaseModel):
    id: str
    entity_type: str
    entity_id: str
    from_status: str
    to_status: str
    actor_user_id: Optional[str] = None
    actor_role: str
    reason: Optional[str] = None
    metadata_json: Dict[str, Any] = {}
    is_simulated: bool = False
    created_at: datetime


class AdminActionResponse(BaseModel):
    id: str
    admin_user_id: Optional[str] = None
    action_type: str
    target_type: str
    target_id: str
    reason: str
    details_json: Dict[str, Any] = {}
    created_at: datetime


class NotificationResponse(BaseModel):
    id: str
    recipient_phone: Optional[str] = None
    title: str
    message: str
    category: str
    badge: str = "[SIMULATED SMS/PUSH]"
    is_read: bool = False
    metadata: Dict[str, Any] = {}
    created_at: datetime
