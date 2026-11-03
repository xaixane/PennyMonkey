from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from .db import Base, engine
from .routers import auth, sync

Base.metadata.create_all(bind=engine)

app = FastAPI(title="PennyMonkey API")

# Dev-permissive CORS: a Capacitor/mobile app has no fixed origin to pin here, and the
# sync protocol has no cookies/session state for CSRF to exploit (bearer tokens only).
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(auth.router)
app.include_router(sync.router)


@app.get("/health")
def health():
    return {"status": "ok"}
