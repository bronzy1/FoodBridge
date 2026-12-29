from typing import Dict, Any, Optional
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.models.entities import (
    AuditLog,
    AdminAction,
    DonationStateTransition,
    StatusEvent,
)


class AuditLogger:
    @staticmethod
    async def log_admin_action(
        db: AsyncSession,
        user_id: Optional[str],
        action: str,
        resource_type: str,
        resource_id: str,
        details: Dict[str, Any],
        ip_address: Optional[str] = None,
        reason: Optional[str] = None,
    ) -> AuditLog:
        entry = AuditLog(
            user_id=user_id,
            action=action,
            resource_type=resource_type,
            resource_id=str(resource_id),
            details=details,
            ip_address=ip_address,
        )
        db.add(entry)

        logged_reason = (
            (reason or "").strip()
            or str(details.get("reason") or details.get("notes") or details.get("resolution_notes") or details.get("reason_code") or "").strip()
            or f"Logged action: {action}"
        )
        admin_action = AdminAction(
            admin_user_id=user_id,
            action_type=action,
            target_type=resource_type,
            target_id=str(resource_id),
            reason=logged_reason,
            details_json=details,
        )
        db.add(admin_action)
        await db.flush()
        return entry

    @staticmethod
    async def log_status_event(
        db: AsyncSession,
        entity_type: str,
        entity_id: str,
        from_status: str,
        to_status: str,
        actor_user_id: Optional[str],
        actor_role: str,
        reason: Optional[str] = None,
        metadata_json: Optional[Dict[str, Any]] = None,
        is_simulated: bool = False,
    ) -> StatusEvent:
        event = StatusEvent(
            entity_type=entity_type,
            entity_id=str(entity_id),
            from_status=from_status,
            to_status=to_status,
            actor_user_id=actor_user_id,
            actor_role=actor_role,
            reason=reason,
            metadata_json=metadata_json or {},
            is_simulated=is_simulated,
        )
        db.add(event)
        await db.flush()
        return event

    @staticmethod
    async def log_state_transition(
        db: AsyncSession,
        donation_id: str,
        from_state: str,
        to_state: str,
        actor_user_id: Optional[str],
        actor_role: str,
        trigger_event: str,
        reason: Optional[str] = None,
        metadata_snapshot: Optional[Dict[str, Any]] = None,
        is_simulated: bool = False,
    ) -> DonationStateTransition:
        transition = DonationStateTransition(
            donation_id=donation_id,
            from_state=from_state,
            to_state=to_state,
            actor_user_id=actor_user_id,
            actor_role=actor_role,
            trigger_event=trigger_event,
            reason=reason,
            metadata_snapshot=metadata_snapshot or {},
        )
        db.add(transition)

        status_event = StatusEvent(
            entity_type="DONATION",
            entity_id=str(donation_id),
            from_status=from_state,
            to_status=to_state,
            actor_user_id=actor_user_id,
            actor_role=actor_role,
            reason=reason,
            metadata_json={"trigger_event": trigger_event, **(metadata_snapshot or {})},
            is_simulated=is_simulated,
        )
        db.add(status_event)
        await db.flush()
        return transition
