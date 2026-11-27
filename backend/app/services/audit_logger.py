from datetime import datetime, timezone
from typing import Dict, Any, Optional
from sqlalchemy.ext.asyncio import AsyncSession
from backend.app.models.entities import AuditLog, DonationStateTransition, DonationTraceability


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
        await db.flush()
        return entry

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
        await db.flush()
        return transition
