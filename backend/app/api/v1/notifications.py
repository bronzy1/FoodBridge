from typing import List
from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy import and_, or_, select, update
from sqlalchemy.ext.asyncio import AsyncSession

from backend.app.core.database import get_db
from backend.app.api.deps import get_current_user
from backend.app.models.entities import NotificationRecord, User
from backend.app.schemas.dtos import NotificationResponse
from backend.app.services.notifications import NotificationHub

router = APIRouter(prefix="/notifications", tags=["Notifications"])


def _owned_by_user(user: User):
    """Match records assigned to this user, or unassigned records for this phone number."""
    return or_(
        NotificationRecord.user_id == user.id,
        and_(
            NotificationRecord.user_id.is_(None),
            NotificationRecord.recipient_phone == user.phone_number,
        ),
    )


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
    limit: int = Query(50, ge=1, le=200),
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    await NotificationHub.flush_pending_to_db(db)
    stmt = (
        select(NotificationRecord)
        .where(_owned_by_user(current_user))
        .order_by(NotificationRecord.created_at.desc())
        .limit(limit)
    )
    records = (await db.execute(stmt)).scalars().all()
    return [_to_response(r) for r in records]


@router.post("/{notification_id}/read", response_model=NotificationResponse)
async def mark_notification_read(
    notification_id: str,
    current_user: User = Depends(get_current_user),
    db: AsyncSession = Depends(get_db),
):
    await NotificationHub.flush_pending_to_db(db)
    res = await db.execute(
        select(NotificationRecord).where(
            NotificationRecord.id == notification_id,
            _owned_by_user(current_user),
        )
    )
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
    await db.execute(
        update(NotificationRecord)
        .where(_owned_by_user(current_user))
        .values(is_read=True)
    )
    await db.commit()
    return {"message": "All notifications marked as read."}
