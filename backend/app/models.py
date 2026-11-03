import uuid

from sqlalchemy import Column, String, Float, Integer, ForeignKey, UniqueConstraint

from .db import Base


def uid() -> str:
    return str(uuid.uuid4())


class User(Base):
    __tablename__ = "users"

    id = Column(String, primary_key=True, default=uid)
    email = Column(String, unique=True, index=True, nullable=False)
    password_hash = Column(String, nullable=False)
    created_at = Column(Float, nullable=False)


# Every IndexedDB store (expenses, categories, streaks, gamification_events,
# user_achievements, missions, ...) syncs through this one generic table. The backend
# doesn't need to understand a record's shape to sync it by id and last-write-wins
# timestamp - it just needs to store, upsert and hand it back. `payload` is the
# record as JSON; NULL payload is a tombstone (the record was deleted).
class SyncRecord(Base):
    __tablename__ = "sync_records"
    __table_args__ = (UniqueConstraint("user_id", "store", "record_id", name="uq_sync_record"),)

    pk = Column(Integer, primary_key=True, autoincrement=True)
    user_id = Column(String, ForeignKey("users.id"), nullable=False, index=True)
    store = Column(String, nullable=False, index=True)
    record_id = Column(String, nullable=False)
    payload = Column(String, nullable=True)  # JSON-encoded record, or NULL = deleted
    updated_at = Column(Float, nullable=False, index=True)
