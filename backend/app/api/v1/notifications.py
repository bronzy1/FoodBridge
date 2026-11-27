from typing import List
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import AsyncSession

from backend.app.core.database import get_db
from backend.app.api.deps import get_current_user
from backend.app.models.entities import NotificationRecord, User
from backend.app.schemas.dtos import NotificationResponse
from backend.app.services.notifications import NotificationHub

router = APIRouter(prefix="/notifications", tags=["Notifications"])


def _to_response(n: NotificationRecord) -> NotificationResponse:
    return NotificationResponse(
        id=n.id,
        recipient_phone=n.recipient_phone,
        title=n.title,
        message=n.message,
        category=n.category,
        badge=n.badge,
        is_read=n.is_read,
        metadata=n.metadata_json or {},
        created_at=n.created_at,
    )


@router.get("/", response_model=List[NotificationResponse])
async def list_notifications(
    limit: int = 50,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    records = await NotificationHub.list_db_notifications(db=db, limit=limit)
    return [_to_response(r) for r in records]


@router.post("/{notification_id}/read", response_model=NotificationResponse)
async def mark_notification_read(
    notification_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    res = await db.execute(select(NotificationRecord).where(NotificationRecord.id == notification_id))
    record = res.scalar_one_or_none()
    if not record:
        raise HTTPException(status_code=404, detail="Notification not found.")
    record.is_read = True
    await db.commit()
    await db.refresh(record)
    return _to_response(record)


@router.post("/read-all")
async def mark_all_notifications_read(
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    await NotificationHub.flush_pending_to_db(db)
    await db.execute(update(NotificationRecord).values(is_read=True))
    await db.commit()
    return {"message": "All notifications marked as read."}
