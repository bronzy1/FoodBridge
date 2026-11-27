import pytest
from fastapi import HTTPException
from backend.app.services.state_machine import DonationStateMachine, InvalidStateTransitionError


def test_valid_transitions():
    # Donor can transition DRAFT to AVAILABLE
    assert DonationStateMachine.validate_transition("DRAFT", "AVAILABLE", role="DONOR")

    # Recipient can transition AVAILABLE to PARTIALLY_CLAIMED or CLAIMED
    assert DonationStateMachine.validate_transition("AVAILABLE", "PARTIALLY_CLAIMED", role="RECIPIENT")
    assert DonationStateMachine.validate_transition("AVAILABLE", "CLAIMED", role="RECIPIENT")

    # Subsequent partial claim
    assert DonationStateMachine.validate_transition("PARTIALLY_CLAIMED", "CLAIMED", role="RECIPIENT")

    # Handover flow
    assert DonationStateMachine.validate_transition("CLAIMED", "PICKUP_ASSIGNED", role="RECIPIENT")
    assert DonationStateMachine.validate_transition("PICKUP_ASSIGNED", "COLLECTED", role="DONOR")
    assert DonationStateMachine.validate_transition("COLLECTED", "DELIVERED", role="RECIPIENT")
    assert DonationStateMachine.validate_transition("COLLECTED", "REJECTED", role="RECIPIENT")


def test_invalid_transitions_raise_error():
    # Direct transition from DRAFT to DELIVERED is illegal
    with pytest.raises(HTTPException) as exc:
        DonationStateMachine.validate_transition("DRAFT", "DELIVERED", role="DONOR")
    assert exc.value.status_code == 400

    # Recipient cannot transition DRAFT to AVAILABLE
    with pytest.raises(HTTPException) as exc:
        DonationStateMachine.validate_transition("DRAFT", "AVAILABLE", role="RECIPIENT")
    assert exc.value.status_code == 400

    # Cannot transition DELIVERED to DRAFT
    with pytest.raises(HTTPException) as exc:
        DonationStateMachine.validate_transition("DELIVERED", "DRAFT", role="ADMIN")
    assert exc.value.status_code == 400


def test_admin_override_scope():
    # Admin can escalate or divert
    assert DonationStateMachine.validate_transition("REJECTED", "ESCALATED", role="ADMIN")
    assert DonationStateMachine.validate_transition("ESCALATED", "DIVERTED", role="ADMIN")
