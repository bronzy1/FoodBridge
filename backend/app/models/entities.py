import uuid
from datetime import datetime, timezone
from sqlalchemy import (
    Column,
    String,
    Boolean,
    Integer,
    Float,
    DateTime,
    ForeignKey,
    Text,
    JSON,
    CheckConstraint,
)
from sqlalchemy.orm import relationship
from backend.app.core.database import Base


def utc_now():
    return datetime.now(timezone.utc)


class User(Base):
    __tablename__ = "users"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    phone_number = Column(String(20), unique=True, nullable=False, index=True)
    email = Column(String(255), unique=True, nullable=True, index=True)
    password_hash = Column(String(255), nullable=False)
    full_name = Column(String(120), nullable=False)
    role = Column(String(30), nullable=False, default="DONOR")  # DONOR, INDIVIDUAL, INDIVIDUAL_RECIPIENT, RECIPIENT, VOLUNTEER, ADMIN
    donor_category = Column(String(30), nullable=True)  # INDIVIDUAL, BUSINESS, ORGANIZATION
    is_active = Column(Boolean, default=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)
    updated_at = Column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)

    organizations = relationship("Organization", back_populates="owner", lazy="selectin")
    volunteer_profile = relationship(
        "VolunteerProfile",
        foreign_keys="VolunteerProfile.user_id",
        back_populates="user",
        uselist=False,
        lazy="selectin",
    )
    individual_recipient_profile = relationship(
        "IndividualRecipientProfile",
        foreign_keys="IndividualRecipientProfile.user_id",
        back_populates="user",
        uselist=False,
        lazy="selectin",
    )


class Organization(Base):
    __tablename__ = "organizations"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    owner_user_id = Column(String(36), ForeignKey("users.id"), nullable=False)
    name = Column(String(200), nullable=False, index=True)
    org_type = Column(String(50), nullable=False)
    role_type = Column(String(20), nullable=False)
    donor_category = Column(String(30), nullable=True)  # BUSINESS, ORGANIZATION (for donor orgs)
    fssai_license_number = Column(String(50), nullable=True)
    darpan_registration_id = Column(String(50), nullable=True)
    address_line1 = Column(String(255), nullable=False)
    address_line2 = Column(String(255), nullable=True)
    city = Column(String(100), nullable=False, default="Thiruvananthapuram")
    state = Column(String(100), nullable=False, default="Kerala")
    pincode = Column(String(10), nullable=False)
    latitude = Column(Float, nullable=False)
    longitude = Column(Float, nullable=False)
    contact_phone = Column(String(20), nullable=False)
    contact_email = Column(String(100), nullable=True)
    operating_hours_start = Column(String(10), default="08:00")
    operating_hours_end = Column(String(10), default="22:00")
    verification_status = Column(String(30), default="PENDING", index=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)
    updated_at = Column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)

    owner = relationship("User", back_populates="organizations", lazy="selectin")
    verifications = relationship("OrganizationVerification", back_populates="organization", lazy="selectin")
    recipient_profile = relationship("RecipientProfile", back_populates="organization", uselist=False, lazy="selectin")
    donations = relationship("Donation", back_populates="donor_org", lazy="selectin")
    claims = relationship("DonationClaim", back_populates="recipient_org", lazy="selectin")


class OrganizationVerification(Base):
    __tablename__ = "organization_verifications"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    organization_id = Column(String(36), ForeignKey("organizations.id"), nullable=False)
    document_type = Column(String(50), nullable=False)
    document_url = Column(String(500), nullable=False)
    reviewed_by_admin_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    status = Column(String(20), default="SUBMITTED")
    reviewer_notes = Column(Text, nullable=True)
    reviewed_at = Column(DateTime(timezone=True), nullable=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)

    organization = relationship("Organization", back_populates="verifications", lazy="selectin")


class RecipientProfile(Base):
    __tablename__ = "recipient_profiles"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    organization_id = Column(String(36), ForeignKey("organizations.id"), unique=True, nullable=False)
    daily_expected_demand_meals = Column(Integer, default=100, nullable=False)
    daily_meals_received_today = Column(Integer, default=0, nullable=False)
    meals_received_past_7_days = Column(Integer, default=0, nullable=False)
    max_storage_capacity_kg = Column(Float, default=150.0, nullable=False)
    current_storage_utilized_kg = Column(Float, default=0.0, nullable=False)
    has_cold_storage = Column(Boolean, default=False)
    has_deep_freeze = Column(Boolean, default=False)
    has_hot_holding_equipment = Column(Boolean, default=False)
    accepts_non_veg = Column(Boolean, default=True)
    accepts_perishable_cooked = Column(Boolean, default=True)
    accepts_raw_produce = Column(Boolean, default=True)
    service_radius_km = Column(Float, default=15.0, nullable=False)
    historical_claims_completed = Column(Integer, default=0)
    historical_claims_cancelled = Column(Integer, default=0)
    forbidden_allergens = Column(JSON, default=list)
    created_at = Column(DateTime(timezone=True), default=utc_now)
    updated_at = Column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)

    organization = relationship("Organization", back_populates="recipient_profile", lazy="selectin")


class Donation(Base):
    __tablename__ = "donations"
    __table_args__ = (
        CheckConstraint("claimed_quantity + available_quantity = total_quantity", name="chk_quantity_balance"),
        CheckConstraint("available_quantity >= 0", name="chk_available_non_negative"),
        CheckConstraint("claimed_quantity >= 0", name="chk_claimed_non_negative"),
        CheckConstraint("total_quantity > 0", name="chk_total_positive"),
    )

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    donor_org_id = Column(String(36), ForeignKey("organizations.id"), nullable=True, index=True)
    created_by_user_id = Column(String(36), ForeignKey("users.id"), nullable=False)
    donor_type = Column(String(30), nullable=False, default="DONOR")  # DONOR, INDIVIDUAL
    donor_category = Column(String(30), nullable=False, default="BUSINESS")  # INDIVIDUAL, BUSINESS, ORGANIZATION
    food_source_type = Column(String(40), nullable=False, default="COMMERCIAL_PREPARED")  # HOMEMADE, PACKAGED_UNOPENED, COMMERCIAL_PREPARED
    is_unopened_packaged = Column(Boolean, nullable=True)
    package_expiry_date = Column(DateTime(timezone=True), nullable=True)
    donor_display_label = Column(String(150), nullable=True)
    title = Column(String(200), nullable=False)
    food_category = Column(String(50), nullable=False)
    veg_non_veg = Column(String(20), nullable=False, default="VEG")
    total_quantity = Column(Float, nullable=False)
    available_quantity = Column(Float, nullable=False)
    claimed_quantity = Column(Float, nullable=False, default=0.0)
    unit = Column(String(20), nullable=False, default="PORTIONS")
    estimated_portions = Column(Integer, nullable=False)
    preparation_timestamp = Column(DateTime(timezone=True), nullable=False)
    consume_by_timestamp = Column(DateTime(timezone=True), nullable=False, index=True)
    pickup_start_timestamp = Column(DateTime(timezone=True), nullable=False)
    pickup_end_timestamp = Column(DateTime(timezone=True), nullable=False)
    storage_condition_declared = Column(String(50), nullable=False, default="AMBIENT")
    allergens_declared = Column(JSON, default=list)
    pickup_address = Column(Text, nullable=False)
    latitude = Column(Float, nullable=False)
    longitude = Column(Float, nullable=False)
    donor_dropoff_possible = Column(Boolean, default=False)
    allowed_pathways = Column(String(20), nullable=False, default="BOTH", index=True)  # ORGANIZATION, INDIVIDUAL, BOTH
    is_simulated = Column(Boolean, nullable=False, default=False)
    state = Column(String(30), nullable=False, default="DRAFT", index=True)
    rescue_round = Column(Integer, default=1)
    safety_flag_count = Column(Integer, default=0)
    human_listing_confirmed = Column(Boolean, default=False)
    additional_notes = Column(Text, nullable=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)
    updated_at = Column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)

    donor_org = relationship("Organization", back_populates="donations", lazy="selectin")
    photos = relationship("DonationPhoto", back_populates="donation", lazy="selectin")
    claims = relationship("DonationClaim", back_populates="donation", lazy="selectin")
    transitions = relationship("DonationStateTransition", back_populates="donation", lazy="selectin")
    safety_flags = relationship("SafetyFlag", back_populates="donation", lazy="selectin")
    rankings = relationship("RankingSnapshot", back_populates="donation", lazy="selectin")


class DonationPhoto(Base):
    __tablename__ = "donation_photos"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    donation_id = Column(String(36), ForeignKey("donations.id"), nullable=False)
    photo_url = Column(String(500), nullable=False)
    mime_type = Column(String(50), nullable=False, default="image/jpeg")
    file_size_bytes = Column(Integer, nullable=False, default=1024)
    ai_analysis_result = Column(JSON, default=dict)
    created_at = Column(DateTime(timezone=True), default=utc_now)

    donation = relationship("Donation", back_populates="photos", lazy="selectin")


class DonationClaim(Base):
    __tablename__ = "donation_claims"
    __table_args__ = (
        CheckConstraint("claimed_quantity > 0", name="chk_claim_qty_positive"),
        CheckConstraint(
            "collected_quantity >= 0 AND collected_quantity <= claimed_quantity",
            name="chk_claim_collected_bounds",
        ),
        CheckConstraint(
            "delivered_quantity >= 0 AND delivered_quantity <= collected_quantity",
            name="chk_claim_delivered_bounds",
        ),
        CheckConstraint(
            "confirmed_quantity >= 0 AND confirmed_quantity <= delivered_quantity",
            name="chk_claim_confirmed_bounds",
        ),
    )

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    donation_id = Column(String(36), ForeignKey("donations.id"), nullable=False, index=True)
    recipient_org_id = Column(String(36), ForeignKey("organizations.id"), nullable=True, index=True)
    individual_recipient_user_id = Column(String(36), ForeignKey("users.id"), nullable=True, index=True)
    claimed_by_user_id = Column(String(36), ForeignKey("users.id"), nullable=False)
    channel_type = Column(String(30), nullable=False, default="NGO_DISTRIBUTION")  # NGO_DISTRIBUTION, DIRECT_VOLUNTEER, INDIVIDUAL_DIRECT
    recipient_pathway = Column(String(20), nullable=False, default="ORGANIZATION")  # ORGANIZATION, INDIVIDUAL
    volunteer_user_id = Column(String(36), ForeignKey("users.id"), nullable=True, index=True)
    claimed_quantity = Column(Float, nullable=False)
    claimed_portions = Column(Integer, nullable=False)
    collected_quantity = Column(Float, nullable=False, default=0.0)
    delivered_quantity = Column(Float, nullable=False, default=0.0)
    confirmed_quantity = Column(Float, nullable=False, default=0.0)
    claim_status = Column(String(30), nullable=False, default="CLAIMED")
    transport_mode = Column(String(30), default="RECIPIENT_PICKUP")
    estimated_pickup_time = Column(DateTime(timezone=True), nullable=True)
    pickup_verified_at = Column(DateTime(timezone=True), nullable=True)
    handover_verified_at = Column(DateTime(timezone=True), nullable=True)
    handover_accepted = Column(Boolean, nullable=True)
    verifier_role = Column(String(40), nullable=True)  # RECIPIENT, TRUSTED_VERIFIER, INDIVIDUAL_RECIPIENT, VOLUNTEER_WITNESS
    verified_by_name = Column(String(120), nullable=True)
    rejection_reason = Column(Text, nullable=True)
    is_simulated = Column(Boolean, nullable=False, default=False)
    created_at = Column(DateTime(timezone=True), default=utc_now)
    updated_at = Column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)

    donation = relationship("Donation", back_populates="claims", lazy="selectin")
    recipient_org = relationship("Organization", back_populates="claims", lazy="selectin")
    volunteer_task = relationship("VolunteerTask", back_populates="claim", uselist=False, lazy="selectin")
    distribution_task = relationship("DistributionTask", back_populates="claim", uselist=False, lazy="selectin")
    batches = relationship("DistributionBatch", back_populates="allocation", lazy="selectin")


class DonationStateTransition(Base):
    __tablename__ = "donation_state_transitions"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    donation_id = Column(String(36), ForeignKey("donations.id"), nullable=False, index=True)
    from_state = Column(String(30), nullable=False)
    to_state = Column(String(30), nullable=False)
    actor_user_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    actor_role = Column(String(30), nullable=False)
    trigger_event = Column(String(50), nullable=False)
    reason = Column(Text, nullable=True)
    metadata_snapshot = Column(JSON, default=dict)
    timestamp = Column(DateTime(timezone=True), default=utc_now)

    donation = relationship("Donation", back_populates="transitions", lazy="selectin")


class DonationTraceability(Base):
    __tablename__ = "donation_traceability"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    donation_id = Column(String(36), ForeignKey("donations.id"), unique=True, nullable=False)
    full_trace_log = Column(JSON, default=list)
    created_at = Column(DateTime(timezone=True), default=utc_now)
    updated_at = Column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)


class SafetyFlag(Base):
    __tablename__ = "safety_flags"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    donation_id = Column(String(36), ForeignKey("donations.id"), nullable=False, index=True)
    flag_type = Column(String(50), nullable=False)
    severity = Column(String(20), nullable=False, default="ADVISORY")
    reported_by_user_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    description = Column(Text, nullable=True)
    is_resolved = Column(Boolean, default=False)
    resolved_by_admin_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    resolution_notes = Column(Text, nullable=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)

    donation = relationship("Donation", back_populates="safety_flags", lazy="selectin")


class VolunteerProfile(Base):
    __tablename__ = "volunteer_profiles"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    user_id = Column(String(36), ForeignKey("users.id"), unique=True, nullable=False)
    vehicle_type = Column(String(50), default="TWO_WHEELER")
    max_carrying_capacity_kg = Column(Float, default=25.0)
    is_available = Column(Boolean, default=True)
    current_lat = Column(Float, nullable=True)
    current_lon = Column(Float, nullable=True)
    planned_route_json = Column(JSON, default=list)
    verification_status = Column(String(30), nullable=False, default="PENDING", index=True)
    id_document_type = Column(String(50), nullable=True)
    id_document_url = Column(String(500), nullable=True)
    service_radius_km = Column(Float, nullable=False, default=12.0)
    active_task_count = Column(Integer, nullable=False, default=0)
    completed_distributions_count = Column(Integer, nullable=False, default=0)
    reliability_score = Column(Float, nullable=False, default=1.0)
    reviewed_by_admin_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    reviewer_notes = Column(Text, nullable=True)
    reviewed_at = Column(DateTime(timezone=True), nullable=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)

    user = relationship("User", foreign_keys=[user_id], back_populates="volunteer_profile", lazy="selectin")


class VolunteerTask(Base):
    __tablename__ = "volunteer_tasks"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    claim_id = Column(String(36), ForeignKey("donation_claims.id"), unique=True, nullable=False)
    volunteer_user_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    status = Column(String(30), default="AVAILABLE")
    pickup_lat = Column(Float, nullable=False)
    pickup_lon = Column(Float, nullable=False)
    dropoff_lat = Column(Float, nullable=False)
    dropoff_lon = Column(Float, nullable=False)
    route_overlap_km = Column(Float, default=0.0)
    accepted_at = Column(DateTime(timezone=True), nullable=True)
    completed_at = Column(DateTime(timezone=True), nullable=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)

    claim = relationship("DonationClaim", back_populates="volunteer_task", lazy="selectin")


class RecipientGroup(Base):
    """
    Privacy-safe community distribution point or group (zero individual resident PII).
    """
    __tablename__ = "recipient_groups"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    name = Column(String(150), nullable=False)
    area_label = Column(String(180), nullable=False)
    community_type = Column(String(40), nullable=False, default="COMMUNITY_KITCHEN")  # SHELTER, COMMUNITY_KITCHEN, OUTREACH_POINT, ELDER_CARE
    managed_by_org_id = Column(String(36), ForeignKey("organizations.id"), nullable=True)
    approximate_headcount = Column(Integer, nullable=False, default=25)
    dietary_notes = Column(String(200), nullable=True)
    latitude = Column(Float, nullable=False, default=8.5060)
    longitude = Column(Float, nullable=False, default=76.9569)
    is_active = Column(Boolean, default=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)


class DistributionTask(Base):
    __tablename__ = "distribution_tasks"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    claim_id = Column(String(36), ForeignKey("donation_claims.id"), unique=True, nullable=False)
    channel_type = Column(String(30), nullable=False, default="DIRECT_VOLUNTEER")  # DIRECT_VOLUNTEER, VOLUNTEER_ASSISTED_NGO
    volunteer_user_id = Column(String(36), ForeignKey("users.id"), nullable=True, index=True)
    status = Column(String(30), nullable=False, default="AVAILABLE")  # AVAILABLE, PICKUP_SCHEDULED, COLLECTED, IN_TRANSIT, DELIVERED, DISTRIBUTED, CANCELLED
    pickup_lat = Column(Float, nullable=False)
    pickup_lon = Column(Float, nullable=False)
    dropoff_lat = Column(Float, nullable=False)
    dropoff_lon = Column(Float, nullable=False)
    pickup_address = Column(Text, nullable=True)
    dropoff_label = Column(String(200), nullable=True)
    distance_km = Column(Float, default=0.0)
    accepted_at = Column(DateTime(timezone=True), nullable=True)
    collected_at = Column(DateTime(timezone=True), nullable=True)
    completed_at = Column(DateTime(timezone=True), nullable=True)
    failure_reason = Column(Text, nullable=True)
    escalation_status = Column(String(30), nullable=True)  # NONE, ESCALATED, REASSIGNED
    reassigned_count = Column(Integer, nullable=False, default=0)
    created_at = Column(DateTime(timezone=True), default=utc_now)

    claim = relationship("DonationClaim", back_populates="distribution_task", lazy="selectin")
    batches = relationship("DistributionBatch", back_populates="task", lazy="selectin")


class DistributionBatch(Base):
    __tablename__ = "distribution_batches"
    __table_args__ = (
        CheckConstraint("quantity_distributed > 0", name="chk_batch_qty_positive"),
    )

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    allocation_id = Column(String(36), ForeignKey("donation_claims.id"), nullable=False, index=True)
    task_id = Column(String(36), ForeignKey("distribution_tasks.id"), nullable=True)
    recipient_group_id = Column(String(36), ForeignKey("recipient_groups.id"), nullable=False, index=True)
    quantity_distributed = Column(Float, nullable=False)
    estimated_portions = Column(Integer, nullable=False, default=1)
    status = Column(String(30), nullable=False, default="PLANNED")  # PLANNED, DISTRIBUTED, CONFIRMED
    notes = Column(Text, nullable=True)
    confirmed_at = Column(DateTime(timezone=True), nullable=True)
    confirmed_by_user_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    created_at = Column(DateTime(timezone=True), default=utc_now)

    allocation = relationship("DonationClaim", back_populates="batches", lazy="selectin")
    task = relationship("DistributionTask", back_populates="batches", lazy="selectin")
    recipient_group = relationship("RecipientGroup", lazy="selectin")


class NotificationRecord(Base):
    __tablename__ = "notifications"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    user_id = Column(String(36), ForeignKey("users.id"), nullable=True, index=True)
    recipient_phone = Column(String(30), nullable=True)
    title = Column(String(150), nullable=False)
    message = Column(Text, nullable=False)
    category = Column(String(50), nullable=False, default="GENERAL")
    badge = Column(String(40), nullable=False, default="[SIMULATED SMS/PUSH]")
    metadata_json = Column(JSON, default=dict)
    is_read = Column(Boolean, nullable=False, default=False)
    created_at = Column(DateTime(timezone=True), default=utc_now)


class RankingSnapshot(Base):
    __tablename__ = "ranking_snapshots"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    donation_id = Column(String(36), ForeignKey("donations.id"), nullable=False, index=True)
    recipient_org_id = Column(String(36), ForeignKey("organizations.id"), nullable=False, index=True)
    rescue_round = Column(Integer, nullable=False, default=1)
    final_score = Column(Float, nullable=False)
    hard_filter_passed = Column(Boolean, nullable=False)
    hard_filter_rejection_reason = Column(String(100), nullable=True)
    time_feasibility_score = Column(Float, default=0.0)
    unmet_demand_score = Column(Float, default=0.0)
    fairness_score = Column(Float, default=0.0)
    diet_fit_score = Column(Float, default=0.0)
    storage_score = Column(Float, default=0.0)
    reliability_score = Column(Float, default=0.0)
    effective_weights = Column(JSON, default=dict)
    explanation_text = Column(Text, nullable=False)
    created_at = Column(DateTime(timezone=True), default=utc_now)

    donation = relationship("Donation", back_populates="rankings", lazy="selectin")


class IndividualRecipientProfile(Base):
    """
    Restricted, private profile for direct individual/household recipients (FR-10..FR-13).
    NO public individual directory is ever exposed. Exact address and contact phone are
    hidden except to the owner, admin, or authorized task participants.
    """
    __tablename__ = "individual_recipient_profiles"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    user_id = Column(String(36), ForeignKey("users.id"), unique=True, nullable=False, index=True)
    eligibility_status = Column(String(30), nullable=False, default="PENDING", index=True)  # PENDING, VERIFIED, REJECTED, SUSPENDED
    approximate_area = Column(String(180), nullable=False)  # Coarse public-safe area e.g. "Kazhakkoottam, Thiruvananthapuram"
    exact_address_private = Column(Text, nullable=True)  # Restricted: revealed only to authorized task participants / admin
    contact_phone_private = Column(String(20), nullable=True)  # Restricted: revealed only to authorized task participants / admin
    preferred_latitude = Column(Float, nullable=True, default=8.5246)
    preferred_longitude = Column(Float, nullable=True, default=76.9598)
    service_radius_km = Column(Float, nullable=False, default=10.0)
    delivery_preferences = Column(JSON, default=dict)  # veg_only, preferred_window, pickup_or_delivery, forbidden_allergens, max_portions
    consent_accepted = Column(Boolean, nullable=False, default=False)
    consent_accepted_at = Column(DateTime(timezone=True), nullable=True)
    verification_notes = Column(Text, nullable=True)
    reviewed_by_admin_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    reviewed_at = Column(DateTime(timezone=True), nullable=True)
    is_simulated = Column(Boolean, nullable=False, default=False)
    created_at = Column(DateTime(timezone=True), default=utc_now)
    updated_at = Column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)

    user = relationship("User", foreign_keys=[user_id], back_populates="individual_recipient_profile", lazy="selectin")


class StatusEvent(Base):
    """
    PRD v2.0 canonical lifecycle audit trail (FR-07, FR-20, FR-24).
    """
    __tablename__ = "status_events"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    entity_type = Column(String(40), nullable=False, index=True)  # DONATION, CLAIM, TASK, INDIVIDUAL_RECIPIENT
    entity_id = Column(String(100), nullable=False, index=True)
    from_status = Column(String(40), nullable=False)
    to_status = Column(String(40), nullable=False)
    actor_user_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    actor_role = Column(String(30), nullable=False)
    reason = Column(Text, nullable=True)
    metadata_json = Column(JSON, default=dict)
    is_simulated = Column(Boolean, nullable=False, default=False)
    created_at = Column(DateTime(timezone=True), default=utc_now)


class AdminAction(Base):
    """
    PRD v2.0 moderation and admin action record with mandatory logged reason (FR-24).
    """
    __tablename__ = "admin_actions"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    admin_user_id = Column(String(36), ForeignKey("users.id"), nullable=True, index=True)
    action_type = Column(String(100), nullable=False, index=True)
    target_type = Column(String(50), nullable=False)
    target_id = Column(String(100), nullable=False, index=True)
    reason = Column(Text, nullable=False)
    details_json = Column(JSON, default=dict)
    created_at = Column(DateTime(timezone=True), default=utc_now)


class AuditLog(Base):
    __tablename__ = "audit_logs"

    id = Column(String(36), primary_key=True, default=lambda: str(uuid.uuid4()))
    user_id = Column(String(36), ForeignKey("users.id"), nullable=True)
    action = Column(String(100), nullable=False)
    resource_type = Column(String(50), nullable=False)
    resource_id = Column(String(100), nullable=False)
    details = Column(JSON, default=dict)
    ip_address = Column(String(50), nullable=True)
    timestamp = Column(DateTime(timezone=True), default=utc_now)
