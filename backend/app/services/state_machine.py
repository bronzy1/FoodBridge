from typing import Dict, Set, Tuple
from fastapi import HTTPException


class InvalidStateTransitionError(HTTPException):
    def __init__(self, from_state: str, to_state: str, role: str, reason: str = ""):
        detail = f"Illegal transition from '{from_state}' to '{to_state}' by role '{role}'."
        if reason:
            detail += f" Reason: {reason}"
        super().__init__(status_code=400, detail=detail)


class DonationStateMachine:
    # 14 Valid Donation States
    STATES: Set[str] = {
        "DRAFT",
        "AVAILABLE",
        "MATCHED",
        "PARTIALLY_CLAIMED",
        "CLAIMED",
        "PICKUP_ASSIGNED",
        "COLLECTED",
        "DELIVERED",
        "REJECTED",
        "REASSIGNING",
        "ESCALATED",
        "DIVERTED",
        "CANCELLED",
        "EXPIRED",
    }

    # Centralized Transition Table: (from_state, to_state) -> Set of allowed roles
    ALLOWED_TRANSITIONS: Dict[Tuple[str, str], Set[str]] = {
        ("DRAFT", "AVAILABLE"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("DRAFT", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("AVAILABLE", "MATCHED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("AVAILABLE", "PARTIALLY_CLAIMED"): {"RECIPIENT", "VOLUNTEER", "SYSTEM_ENGINE", "ADMIN"},
        ("AVAILABLE", "CLAIMED"): {"RECIPIENT", "VOLUNTEER", "SYSTEM_ENGINE", "ADMIN"},
        ("AVAILABLE", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("AVAILABLE", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},

        ("MATCHED", "PARTIALLY_CLAIMED"): {"RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("MATCHED", "CLAIMED"): {"RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("MATCHED", "REASSIGNING"): {"RECIPIENT", "SYSTEM_ENGINE", "ADMIN"},
        ("MATCHED", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("MATCHED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},

        ("PARTIALLY_CLAIMED", "PARTIALLY_CLAIMED"): {"RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PARTIALLY_CLAIMED", "CLAIMED"): {"RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PARTIALLY_CLAIMED", "AVAILABLE"): {"SYSTEM_ENGINE", "ADMIN"},
        ("PARTIALLY_CLAIMED", "CANCELLED"): {"DONOR", "INDIVIDUAL", "ADMIN"},
        ("PARTIALLY_CLAIMED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},

        ("CLAIMED", "PICKUP_ASSIGNED"): {"RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("CLAIMED", "REASSIGNING"): {"RECIPIENT", "ADMIN"},
        ("CLAIMED", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},

        ("PICKUP_ASSIGNED", "COLLECTED"): {"DONOR", "INDIVIDUAL", "RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PICKUP_ASSIGNED", "REASSIGNING"): {"RECIPIENT", "VOLUNTEER", "ADMIN"},
        ("PICKUP_ASSIGNED", "ESCALATED"): {"ADMIN", "SYSTEM_ENGINE"},

        ("COLLECTED", "DELIVERED"): {"RECIPIENT", "ADMIN"},
        ("COLLECTED", "REJECTED"): {"RECIPIENT", "ADMIN"},

        ("REJECTED", "ESCALATED"): {"ADMIN", "SYSTEM_ENGINE", "RECIPIENT"},
        ("ESCALATED", "DIVERTED"): {"ADMIN"},
        ("ESCALATED", "CANCELLED"): {"ADMIN"},

        ("REASSIGNING", "AVAILABLE"): {"SYSTEM_ENGINE", "ADMIN"},
        ("REASSIGNING", "MATCHED"): {"SYSTEM_ENGINE", "ADMIN"},
        ("REASSIGNING", "EXPIRED"): {"SYSTEM_ENGINE", "ADMIN"},
    }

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
