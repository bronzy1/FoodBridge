import logging
from datetime import datetime, timezone
from typing import Dict, Any, List, Optional
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from backend.app.models.entities import NotificationRecord

logger = logging.getLogger(__name__)


class NotificationHub:
    """
    Notification hub for FoodBridge with sandbox [SIMULATED SMS/PUSH] tracking
    and persistent database storage in the `notifications` table.
    """
    _notifications_log: List[Dict[str, Any]] = []
    _pending_db_queue: List[Dict[str, Any]] = []

    @classmethod
    def send_notification(
        cls,
        recipient_phone: str,
        title: str,
        message: str,
        category: str = "GENERAL",
        metadata: Dict[str, Any] = None,
        user_id: Optional[str] = None,
    ) -> Dict[str, Any]:
        entry = {
            "user_id": user_id,
            "timestamp": datetime.now(timezone.utc).isoformat(),
            "recipient_phone": recipient_phone,
            "title": title,
            "message": message,
            "category": category,
            "badge": "[SIMULATED SMS/PUSH]",
            "metadata": metadata or {},
        }
        cls._notifications_log.append(entry)
        cls._pending_db_queue.append(entry)
        logger.info(f"NotificationHub [SIMULATED] -> To: {recipient_phone} | {title}: {message}")
        return entry

    @classmethod
    async def persist_notification(
        cls,
        db: AsyncSession,
        recipient_phone: Optional[str],
        title: str,
        message: str,
        category: str = "GENERAL",
        metadata: Optional[Dict[str, Any]] = None,
        user_id: Optional[str] = None,
    ) -> NotificationRecord:
        record = NotificationRecord(
            user_id=user_id,
            recipient_phone=recipient_phone,
            title=title,
            message=message,
            category=category,
            badge="[SIMULATED SMS/PUSH]",
            metadata_json=metadata or {},
            is_read=False,
        )
        db.add(record)
        cls._notifications_log.append({
            "id": record.id,
            "user_id": user_id,
            "timestamp": datetime.now(timezone.utc).isoformat(),
            "recipient_phone": recipient_phone,
            "title": title,
            "message": message,
            "category": category,
            "badge": "[SIMULATED SMS/PUSH]",
            "metadata": metadata or {},
        })
        return record

    @classmethod
    async def flush_pending_to_db(cls, db: AsyncSession) -> None:
        if not cls._pending_db_queue:
            return
        pending = list(cls._pending_db_queue)
        cls._pending_db_queue.clear()
        for entry in pending:
            db.add(
                NotificationRecord(
                    user_id=entry.get("user_id"),
                    recipient_phone=entry.get("recipient_phone"),
                    title=entry["title"],
                    message=entry["message"],
                    category=entry.get("category", "GENERAL"),
                    badge=entry.get("badge", "[SIMULATED SMS/PUSH]"),
                    metadata_json=entry.get("metadata") or {},
                    is_read=False,
                )
            )
        await db.commit()

    @classmethod
    async def list_db_notifications(
        cls,
        db: AsyncSession,
        limit: int = 50,
        user_id: Optional[str] = None,
        phone_number: Optional[str] = None,
    ) -> List[NotificationRecord]:
        await cls.flush_pending_to_db(db)
        stmt = select(NotificationRecord).order_by(NotificationRecord.created_at.desc()).limit(limit)
        if user_id is not None:
            from sqlalchemy import and_, or_
            stmt = stmt.where(
                or_(
                    NotificationRecord.user_id == user_id,
                    and_(
                        NotificationRecord.user_id.is_(None),
                        NotificationRecord.recipient_phone == phone_number,
                    ),
                )
            )
        res = await db.execute(stmt)
        return list(res.scalars().all())

    @classmethod
    def get_recent_notifications(cls, limit: int = 50) -> List[Dict[str, Any]]:
        return list(reversed(cls._notifications_log))[:limit]
