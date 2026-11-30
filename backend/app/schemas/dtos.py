from datetime import datetime
from typing import List, Optional, Dict, Any
from pydantic import BaseModel, EmailStr, Field


# ==========================================
# AUTH SCHEMAS
# ==========================================
class UserRegisterRequest(BaseModel):
    phone_number: str = Field(..., json_schema_extra={"example": "+919847012345"})
    email: Optional[EmailStr] = Field(None, json_schema_extra={"example": "user@foodbridge.in"})
    password: str = Field(..., min_length=6)
    full_name: str = Field(..., json_schema_extra={"example": "Arun Kumar"})
    role: str = Field("DONOR", json_schema_extra={"example": "DONOR"})  # DONOR, INDIVIDUAL, BUSINESS, ORGANIZATION, RECIPIENT, VOLUNTEER, ADMIN
    donor_category: Optional[str] = Field(None, json_schema_extra={"example": "BUSINESS"})  # INDIVIDUAL, BUSINESS, ORGANIZATION


class UserLoginRequest(BaseModel):
    phone_or_email: str = Field(..., json_schema_extra={"example": "+919847012345"})
    password: str = Field(..., min_length=6)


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
class OrganizationCreateRequest(BaseModel):
    name: str = Field(..., json_schema_extra={"example": "Malabar Spice Kitchen"})
    org_type: str = Field(..., json_schema_extra={"example": "RESTAURANT"})
    role_type: str = Field(..., json_schema_extra={"example": "DONOR"})  # DONOR, BUSINESS, ORGANIZATION, RECIPIENT
    donor_category: Optional[str] = Field(None, json_schema_extra={"example": "BUSINESS"})  # BUSINESS, ORGANIZATION (required FSSAI for donors)
    fssai_license_number: Optional[str] = Field(None, json_schema_extra={"example": "11322007000123"})
    darpan_registration_id: Optional[str] = None
    address_line1: str = Field(..., json_schema_extra={"example": "MG Road, Marine Drive"})
    address_line2: Optional[str] = None
    city: str = Field("Kochi", json_schema_extra={"example": "Kochi"})
    state: str = Field("Kerala", json_schema_extra={"example": "Kerala"})
    pincode: str = Field("682011", json_schema_extra={"example": "682011"})
    latitude: float = Field(..., json_schema_extra={"example": 9.9816})
    longitude: float = Field(..., json_schema_extra={"example": 76.2798})
    contact_phone: str = Field(..., json_schema_extra={"example": "+919847099999"})
    contact_email: Optional[str] = None
    operating_hours_start: str = Field("08:00", json_schema_extra={"example": "08:00"})
    operating_hours_end: str = Field("22:00", json_schema_extra={"example": "22:00"})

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
    document_type: str = Field(..., json_schema_extra={"example": "FSSAI_LICENSE"})
    document_url: str = Field(..., json_schema_extra={"example": "https://storage.foodbridge.in/docs/license-123.pdf"})


class VerificationReviewRequest(BaseModel):
    approved: bool
    reviewer_notes: Optional[str] = None


# ==========================================
# DONATION & AI SCHEMAS
# ==========================================
class PhotoUploadResponse(BaseModel):
    photo_url: str
    file_name: str
    mime_type: str
    file_size_bytes: int


class AIDraftAnalysisRequest(BaseModel):
    photo_url: str
    notes_hint: Optional[str] = None


class AIDraftItemExtraction(BaseModel):
    food_name: str
    suggested_category: str
    suggested_veg_non_veg: str
    suggested_quantity: float
    suggested_unit: str
    suggested_portions: int
    advisory_notes: str
    disclaimer: str = "AI provides draft extraction only. Human donor verification required."
    extraction_source: str = "LOCAL_FOOD_DETECTOR"


class DonationCreateDraftRequest(BaseModel):
    title: str = Field(..., json_schema_extra={"example": "Surplus Vegetable Biryani & Kurma"})
    food_category: str = Field("COOKED_MEALS", json_schema_extra={"example": "COOKED_MEALS"})
    food_source_type: str = Field("COMMERCIAL_PREPARED", json_schema_extra={"example": "COMMERCIAL_PREPARED"})  # HOMEMADE, PACKAGED_UNOPENED, COMMERCIAL_PREPARED
    is_unopened_packaged: Optional[bool] = None
    package_expiry_date: Optional[datetime] = None
    donor_display_label: Optional[str] = None
    veg_non_veg: str = Field("VEG", json_schema_extra={"example": "VEG"})
    total_quantity: float = Field(..., gt=0, json_schema_extra={"example": 100.0})
    unit: str = Field("PORTIONS", json_schema_extra={"example": "PORTIONS"})
    estimated_portions: int = Field(..., gt=0, json_schema_extra={"example": 100})
    preparation_timestamp: datetime
    consume_by_timestamp: datetime
    pickup_start_timestamp: datetime
    pickup_end_timestamp: datetime
    storage_condition_declared: str = Field("HEATED_WARMER", json_schema_extra={"example": "HEATED_WARMER"})
    allergens_declared: List[str] = Field(default_factory=list, json_schema_extra={"example": ["DAIRY", "NUTS"]})
    pickup_address: str = Field(..., json_schema_extra={"example": "Malabar Spice Kitchen, MG Road, Marine Drive, Kochi"})
    latitude: float = Field(..., json_schema_extra={"example": 9.9816})
    longitude: float = Field(..., json_schema_extra={"example": 76.2798})
    donor_dropoff_possible: bool = False
    additional_notes: Optional[str] = None
    photo_urls: Optional[List[str]] = []


class DonationConfirmPublishRequest(BaseModel):
    human_confirmed: bool = Field(..., description="Mandatory confirmation that human donor verified safety & accuracy")
    safety_checklist_passed: bool = Field(..., description="Sanitary storage and fresh preparation verified")


class DonationCancelRequest(BaseModel):
    reason: str = Field(..., min_length=3, description="Reason for cancelling the donation")


class DonationSafetyReportRequest(BaseModel):
    flag_type: str = Field("FOOD_SAFETY_CONCERN", min_length=3)
    severity: str = Field("HIGH")
    description: str = Field(..., min_length=5, description="Details of the safety or trust concern")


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
    state: str
    rescue_round: int
    safety_flag_count: int
    human_listing_confirmed: bool
    additional_notes: Optional[str] = None
    photo_urls: List[str] = []
    created_at: datetime


# ==========================================
# CLAIM SCHEMAS
# ==========================================
class ClaimCreateRequest(BaseModel):
    claimed_quantity: float = Field(..., gt=0, json_schema_extra={"example": 40.0})
    claimed_portions: int = Field(..., gt=0, json_schema_extra={"example": 40})
    transport_mode: str = Field("RECIPIENT_PICKUP", json_schema_extra={"example": "RECIPIENT_PICKUP"})
    estimated_pickup_time: Optional[datetime] = None


class ClaimResponse(BaseModel):
    id: str
    donation_id: str
    donation_title: Optional[str] = None
    recipient_org_id: Optional[str] = None
    recipient_org_name: Optional[str] = None
    channel_type: str = "NGO_DISTRIBUTION"
    volunteer_user_id: Optional[str] = None
    claimed_quantity: float
    claimed_portions: int
    collected_quantity: float = 0.0
    delivered_quantity: float = 0.0
    confirmed_quantity: float = 0.0
    claim_status: str
    transport_mode: str
    estimated_pickup_time: Optional[datetime]
    pickup_verified_at: Optional[datetime]
    handover_verified_at: Optional[datetime]
    handover_accepted: Optional[bool]
    rejection_reason: Optional[str]
    created_at: datetime


class HandoverVerificationRequest(BaseModel):
    accepted: bool
    rejection_reason: Optional[str] = None
    temperature_reading_celsius: Optional[float] = None
    sanitary_condition_verified: bool = True
    recipient_signature_name: str = Field(..., json_schema_extra={"example": "Sister Mary"})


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


class AdminRankingOverrideRequest(BaseModel):
    recipient_org_id: str
    reason_code: str = Field(..., json_schema_extra={"example": "SHELTER_ACUTE_EMERGENCY"})
    notes: str


# ==========================================
# IMPACT SCHEMAS
# ==========================================
class ImpactMetricsResponse(BaseModel):
    status_label: str = "SIMULATED DATA"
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


# ==========================================
# VOLUNTEER & DUAL-CHANNEL DISTRIBUTION SCHEMAS
# ==========================================
class VolunteerProfileCreateRequest(BaseModel):
    vehicle_type: str = "TWO_WHEELER"
    max_carrying_capacity_kg: float = Field(25.0, gt=0)
    service_radius_km: float = Field(12.0, gt=0)
    current_lat: Optional[float] = 9.9816
    current_lon: Optional[float] = 76.2798
    id_document_type: str = "DRIVING_LICENSE"
    id_document_url: str = Field(..., min_length=3)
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
    reviewer_notes: Optional[str] = None


class DirectVolunteerClaimRequest(BaseModel):
    claimed_quantity: float = Field(..., gt=0)
    claimed_portions: int = Field(..., gt=0)
    recipient_group_id: Optional[str] = None
    notes: Optional[str] = None


class TaskStatusUpdateRequest(BaseModel):
    status: str  # COLLECTED, IN_TRANSIT, DELIVERED, DISTRIBUTED
    notes: Optional[str] = None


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


class RecipientGroupCreateRequest(BaseModel):
    name: str = Field(..., min_length=3)
    area_label: str = Field(..., min_length=3)
    community_type: str = "COMMUNITY_KITCHEN"
    approximate_headcount: int = Field(25, gt=0)
    dietary_notes: Optional[str] = None
    latitude: float = 9.9816
    longitude: float = 76.2798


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


class DistributionBatchCreateRequest(BaseModel):
    allocation_id: str
    recipient_group_id: str
    quantity_distributed: float = Field(..., gt=0)
    estimated_portions: int = Field(..., gt=0)
    notes: Optional[str] = None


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
