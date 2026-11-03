import os
import time

from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from jose import JWTError, jwt
from passlib.context import CryptContext
from sqlalchemy.orm import Session

from .db import get_db
from .models import User

# A real deployment must set JWT_SECRET; this default is only so local dev/tests work
# out of the box without a .env file.
SECRET_KEY = os.environ.get("JWT_SECRET", "dev-only-insecure-secret-change-me")
ALGORITHM = "HS256"
ACCESS_TOKEN_TTL_SECONDS = 15 * 60
REFRESH_TOKEN_TTL_SECONDS = 30 * 24 * 60 * 60

pwd_context = CryptContext(schemes=["pbkdf2_sha256"], deprecated="auto")
bearer_scheme = HTTPBearer()


def hash_password(password: str) -> str:
    return pwd_context.hash(password)


def verify_password(password: str, password_hash: str) -> bool:
    return pwd_context.verify(password, password_hash)


def _issue_token(user_id: str, token_type: str, ttl_seconds: int) -> str:
    now = time.time()
    payload = {"sub": user_id, "type": token_type, "iat": now, "exp": now + ttl_seconds}
    return jwt.encode(payload, SECRET_KEY, algorithm=ALGORITHM)


def issue_token_pair(user_id: str) -> tuple[str, str]:
    access = _issue_token(user_id, "access", ACCESS_TOKEN_TTL_SECONDS)
    refresh = _issue_token(user_id, "refresh", REFRESH_TOKEN_TTL_SECONDS)
    return access, refresh


def decode_token(token: str, expected_type: str) -> str:
    """Returns the user id encoded in the token, or raises HTTPException(401)."""
    try:
        payload = jwt.decode(token, SECRET_KEY, algorithms=[ALGORITHM])
    except JWTError:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="invalid token")
    if payload.get("type") != expected_type:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="wrong token type")
    return payload["sub"]


def get_current_user(
    credentials: HTTPAuthorizationCredentials = Depends(bearer_scheme),
    db: Session = Depends(get_db),
) -> User:
    user_id = decode_token(credentials.credentials, "access")
    user = db.get(User, user_id)
    if user is None:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="user not found")
    return user
