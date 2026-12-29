from typing import Dict, Set, Tuple
from fastapi import HTTPException


class InvalidStateTransitionError(HTTPException):
    def __init__(self, from_state: str, to_state: str, role: str, reason: str = ""):
        detail = f"Illegal transition from '{from_state}' to '{to_state}' by role '{role}'."
        if reason:
            detail += f" Reason: {reason}"
        super().__init__(status_code=400, detail=detail)


class DonationStateMachine:
    # PRD v2.0 Canonical Lifecycle Statuses (FR-07)
    PRD_STATES: Set[str] = {
        "DRAFT",
        "AVAILABLE",
        "REQUESTED",
        "CONFIRMED",
        "PICKUP_IN_PROGRESS",
        "DELIVERED",
        "EXPIRED",
        "CANCELLED",
        "FLAGGED",
    }

    # Valid internal Donation States (PRD v2.0 canonical + backward-compatible legacy aliases)
    STATES: Set[str] = PRD_STATES | {
        "MATCHED",
        "PARTIALLY_CLAIMED",
        "CLAIMED",
        "PICKUP_ASSIGNED",
        "COLLECTED",
        "REJECTED",
        "REASSIGNING",
        "ESCALATED",
        "DIVERTED",
    }

    # States from which a new recipient request/claim is allowed (FR-08)
    REQUESTABLE_STATES: Set[str] = {
        "AVAILABLE",
        "MATCHED",
        "PARTIALLY_CLAIMED",
        "REQUESTED",
    }

    # Terminal / blocked states that MUST reject requests/claims (FR-08)
    BLOCKED_FOR_REQUEST_STATES: Set[str] = {
        "DRAFT",
        "CONFIRMED",
        "CLAIMED",
        "PICKUP_IN_PROGRESS",
        "PICKUP_ASSIGNED",
        "COLLECTED",
        "DELIVERED",
        "EXPIRED",
        "CANCELLED",
        "FLAGGED",
        "REJECTED",
        "DIVERTED",
    }

    # Mapping from any internal state/claim_status to the PRD v2.0 canonical display status
    PRD_STATUS_MAP: Dict[str, str] = {
        "DRAFT": "DRAFT",
        "AVAILABLE": "AVAILABLE",
        "MATCHED": "AVAILABLE",
        "PARTIALLY_CLAIMED": "REQUESTED",
        "REQUESTED": "REQUESTED",
        "CLAIMED": "REQUESTED",
        "CONFIRMED": "CONFIRMED",
        "PICKUP_SCHEDULED": "CONFIRMED",
        "PICKUP_ASSIGNED": "PICKUP_IN_PROGRESS",
        "PICKUP_IN_PROGRESS": "PICKUP_IN_PROGRESS",
        "COLLECTED": "PICKUP_IN_PROGRESS",
        "IN_TRANSIT": "PICKUP_IN_PROGRESS",
        "REASSIGNING": "FLAGGED",
        "DELIVERED": "DELIVERED",
        "DISTRIBUTED": "DELIVERED",
        "EXPIRED": "EXPIRED",
        "CANCELLED": "CANCELLED",
        "FLAGGED": "FLAGGED",
        "REJECTED": "FLAGGED",
        "ESCALATED": "FLAGGED",
        "FAILED": "FLAGGED",
        "DIVERTED": "FLAGGED",
    }

    # Centralized Transition Table: (from_state, to_state) -> Set of allowed roles
    ALLOWED_TRANSITIONS: Dict[Tuple[str, str], Set[str]] = {
        # Draft transitions
        ("DRAFT", "AVAILABLE"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("DRAFT", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("DRAFT", "FLAGGED"): {"ADMIN"},

        # Available transitions
        ("AVAILABLE", "MATCHED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("AVAILABLE", "REQUESTED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "SYSTEM_ENGINE", "ADMIN"},
        ("AVAILABLE", "PARTIALLY_CLAIMED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "SYSTEM_ENGINE", "ADMIN"},
        ("AVAILABLE", "CLAIMED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "SYSTEM_ENGINE", "ADMIN"},
        ("AVAILABLE", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("AVAILABLE", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("AVAILABLE", "FLAGGED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "SYSTEM_ENGINE", "ADMIN"},

        # PRD v2.0 canonical transitions
        ("REQUESTED", "REQUESTED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("REQUESTED", "CONFIRMED"): {"DONOR", "INDIVIDUAL", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("REQUESTED", "PICKUP_IN_PROGRESS"): {"DONOR", "INDIVIDUAL", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("REQUESTED", "AVAILABLE"): {"SYSTEM_ENGINE", "ADMIN"},
        ("REQUESTED", "CANCELLED"): {"DONOR", "INDIVIDUAL", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "ADMIN"},
        ("REQUESTED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("REQUESTED", "FLAGGED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},

        ("CONFIRMED", "PICKUP_IN_PROGRESS"): {"DONOR", "INDIVIDUAL", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("CONFIRMED", "AVAILABLE"): {"SYSTEM_ENGINE", "ADMIN"},
        ("CONFIRMED", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("CONFIRMED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("CONFIRMED", "FLAGGED"): {"VOLUNTEER", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "ADMIN"},

        ("PICKUP_IN_PROGRESS", "DELIVERED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "DONOR", "INDIVIDUAL", "ADMIN"},
        ("PICKUP_IN_PROGRESS", "FLAGGED"): {"VOLUNTEER", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "ADMIN"},
        ("PICKUP_IN_PROGRESS", "AVAILABLE"): {"SYSTEM_ENGINE", "ADMIN"},
        ("PICKUP_IN_PROGRESS", "CANCELLED"): {"ADMIN"},

        ("FLAGGED", "AVAILABLE"): {"ADMIN"},
        ("FLAGGED", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("FLAGGED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("FLAGGED", "DIVERTED"): {"ADMIN"},

        # Legacy internal state transitions (kept for backward compatibility)
        ("MATCHED", "REQUESTED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("MATCHED", "PARTIALLY_CLAIMED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("MATCHED", "CLAIMED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("MATCHED", "REASSIGNING"): {"RECIPIENT", "SYSTEM_ENGINE", "ADMIN"},
        ("MATCHED", "FLAGGED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("MATCHED", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("MATCHED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},

        ("PARTIALLY_CLAIMED", "PARTIALLY_CLAIMED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PARTIALLY_CLAIMED", "CLAIMED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PARTIALLY_CLAIMED", "REQUESTED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PARTIALLY_CLAIMED", "AVAILABLE"): {"SYSTEM_ENGINE", "ADMIN"},
        ("PARTIALLY_CLAIMED", "FLAGGED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PARTIALLY_CLAIMED", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("PARTIALLY_CLAIMED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},

        ("CLAIMED", "CONFIRMED"): {"DONOR", "INDIVIDUAL", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("CLAIMED", "PICKUP_ASSIGNED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("CLAIMED", "PICKUP_IN_PROGRESS"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("CLAIMED", "REASSIGNING"): {"RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("CLAIMED", "FLAGGED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("CLAIMED", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("CLAIMED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},

        ("PICKUP_ASSIGNED", "COLLECTED"): {"DONOR", "INDIVIDUAL", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PICKUP_ASSIGNED", "PICKUP_IN_PROGRESS"): {"DONOR", "INDIVIDUAL", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PICKUP_ASSIGNED", "REASSIGNING"): {"RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PICKUP_ASSIGNED", "FLAGGED"): {"VOLUNTEER", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "ADMIN"},
        ("PICKUP_ASSIGNED", "ESCALATED"): {"ADMIN", "SYSTEM_ENGINE"},

        ("COLLECTED", "DELIVERED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("COLLECTED", "REJECTED"): {"RECIPIENT", "INDIVIDUAL_RECIPIENT", "ADMIN"},
        ("COLLECTED", "FLAGGED"): {"VOLUNTEER", "RECIPIENT", "INDIVIDUAL_RECIPIENT", "ADMIN"},

        ("REJECTED", "ESCALATED"): {"ADMIN", "SYSTEM_ENGINE", "RECIPIENT"},
        ("REJECTED", "FLAGGED"): {"ADMIN", "SYSTEM_ENGINE", "RECIPIENT"},
        ("ESCALATED", "DIVERTED"): {"ADMIN"},
        ("ESCALATED", "CANCELLED"): {"ADMIN"},
        ("ESCALATED", "AVAILABLE"): {"ADMIN"},

        ("REASSIGNING", "AVAILABLE"): {"SYSTEM_ENGINE", "ADMIN"},
        ("REASSIGNING", "MATCHED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("REASSIGNING", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("REASSIGNING", "FLAGGED"): {"SYSTEM_ENGINE", "ADMIN"},
    }

    @classmethod
    def to_prd_status(cls, raw_status: str) -> str:
        if not raw_status:
            return "DRAFT"
        upper = raw_status.strip().upper()
        return cls.PRD_STATUS_MAP.get(upper, upper)

    @classmethod
    def is_requestable(cls, state: str) -> bool:
        return (state or "").strip().upper() in cls.REQUESTABLE_STATES

    @classmethod
    def validate_transition(cls, from_state: str, to_state: str, role: str):
        if to_state not in cls.STATES:
            raise HTTPException(status_code=400, detail=f"Target state '{to_state}' is not a valid state.")

        allowed_roles = cls.ALLOWED_TRANSITIONS.get((from_state, to_state))
        if not allowed_roles or (role != "ADMIN" and role not in allowed_roles):
            raise InvalidStateTransitionError(
                from_state=from_state,
                to_state=to_state,
                role=role,
                reason=f"Transition from {from_state} to {to_state} is not permitted for role {role}.",
            )
        return True
