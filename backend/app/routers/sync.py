import json

from fastapi import APIRouter, Depends
from sqlalchemy import select
from sqlalchemy.orm import Session

from ..auth import get_current_user
from ..db import get_db
from ..models import SyncRecord, User
from ..schemas import SyncPullResponse, SyncPushRequest, SyncPushResult, SyncRow

router = APIRouter(prefix="/sync", tags=["sync"])


@router.post("/push", response_model=SyncPushResult)
def push(
    body: SyncPushRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    applied = skipped = 0
    for op in body.ops:
        existing = db.execute(
            select(SyncRecord).where(
                SyncRecord.user_id == user.id,
                SyncRecord.store == op.store,
                SyncRecord.record_id == op.id,
            )
        ).scalar_one_or_none()

        # Last-write-wins: an incoming op older than what's already stored is a no-op.
        if existing is not None and existing.updated_at >= op.updated_at:
            skipped += 1
            continue

        payload = None if op.op == "delete" else json.dumps(op.payload or {})
        if existing is not None:
            existing.payload = payload
            existing.updated_at = op.updated_at
        else:
            db.add(SyncRecord(
                user_id=user.id,
                store=op.store,
                record_id=op.id,
                payload=payload,
                updated_at=op.updated_at,
            ))
        applied += 1
    db.commit()
    return SyncPushResult(applied=applied, skipped=skipped)


@router.get("/pull", response_model=SyncPullResponse)
def pull(
    since: float = 0,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    rows = db.execute(
        select(SyncRecord)
        .where(SyncRecord.user_id == user.id, SyncRecord.updated_at > since)
        .order_by(SyncRecord.updated_at.asc())
    ).scalars().all()
    out = [
        SyncRow(
            store=r.store,
            id=r.record_id,
            payload=json.loads(r.payload) if r.payload is not None else None,
            updated_at=r.updated_at,
        )
        for r in rows
    ]
    cursor = max((r.updated_at for r in rows), default=since)
    return SyncPullResponse(rows=out, cursor=cursor)
