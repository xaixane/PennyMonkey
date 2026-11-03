from typing import Any, Literal

from pydantic import BaseModel, EmailStr


class RegisterRequest(BaseModel):
    email: EmailStr
    password: str


class LoginRequest(BaseModel):
    email: EmailStr
    password: str


class RefreshRequest(BaseModel):
    refresh_token: str


class TokenResponse(BaseModel):
    access_token: str
    refresh_token: str
    token_type: str = "bearer"


# Every IndexedDB store syncs as an opaque JSON `payload` (see models.SyncRecord) -
# the backend stores and relays records by id/updated_at, it doesn't interpret them.
SyncStore = Literal[
    "expenses",
    "categories",
    "streaks",
    "gamification_events",
    "user_achievements",
    "missions",
    "user_goals",
    "gamification_settings",
]


class SyncOp(BaseModel):
    op: Literal["put", "delete"]
    store: SyncStore
    id: str
    payload: dict[str, Any] | None = None
    updated_at: float


class SyncPushRequest(BaseModel):
    ops: list[SyncOp]


class SyncPushResult(BaseModel):
    applied: int
    skipped: int  # stale ops (an op whose record_id already has a newer updated_at server-side)


class SyncRow(BaseModel):
    store: SyncStore
    id: str
    payload: dict[str, Any] | None  # None means deleted
    updated_at: float


class SyncPullResponse(BaseModel):
    rows: list[SyncRow]
    cursor: float  # pass back as `since` on the next pull
