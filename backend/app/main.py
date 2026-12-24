from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.core.config import get_settings
from app.routers import (
    access_control,
    attachments,
    attendance,
    auth,
    expenses_claims,
    reports,
    tasks,
    tracking,
)


def create_app() -> FastAPI:
    settings = get_settings()
    application = FastAPI(
        title="OfficeTrack API",
        version="0.1.0",
        description="Versioned API for OfficeTrack employee operations.",
    )
    if settings.cors_origins:
        application.add_middleware(
            CORSMiddleware,
            allow_origins=settings.cors_origins,
            allow_credentials=True,
            allow_methods=["DELETE", "GET", "PATCH", "POST", "PUT"],
            allow_headers=["Authorization", "Content-Type"],
        )

    @application.get("/health", tags=["operations"])
    def health() -> dict[str, str]:
        return {"status": "ok"}

    prefix = "/api/v1"
    application.include_router(auth.router, prefix=prefix)
    application.include_router(access_control.router, prefix=prefix)
    application.include_router(attendance.router, prefix=prefix)
    application.include_router(tracking.router, prefix=prefix)
    application.include_router(attachments.router, prefix=prefix)
    application.include_router(expenses_claims.router, prefix=prefix)
    application.include_router(reports.router, prefix=prefix)
    application.include_router(tasks.router, prefix=prefix)
    return application


app = create_app()
