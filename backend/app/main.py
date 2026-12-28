from fastapi import FastAPI, HTTPException, Header, UploadFile, File, Request, Response
from fastapi.responses import RedirectResponse, FileResponse
from fastapi.staticfiles import StaticFiles
from pathlib import Path
from contextlib import asynccontextmanager
import uuid
import shutil
from datetime import datetime, timezone
from pydantic import BaseModel, Field

from app.auth import (
    create_pairing_code,
    pair_device,
    authenticate_device,
    list_registered_devices,
    revoke_device,
)
from app.admin_auth import login as admin_login
from app.admin_auth import get_active_session_id, revoke_session
from app.admin_auth import (
    create_stream_ticket,
    verify_stream_ticket,
    STREAM_TICKET_SECONDS,
)
from app.database import database_connection, initialize_database
from app.activity import record_activity


@asynccontextmanager
async def lifespan(app: FastAPI):
    initialize_database()
    yield


app = FastAPI(
    title="NEXUS CORE",
    description="Backend API für NEXUS CONNECT",
    version="0.3.0",
    lifespan=lifespan,
)


class PairRequest(BaseModel):
    code: str = Field(min_length=1, max_length=100)
    device_name: str = Field(min_length=1, max_length=60)


class AdminLoginRequest(BaseModel):
    password: str = Field(min_length=1, max_length=256)


class LocationRequest(BaseModel):
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)
    accuracy_m: float = Field(ge=0, le=100000)
    captured_at: datetime


def require_device(authorization: str | None) -> dict:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Geräteauthentifizierung erforderlich.",
        )

    device = authenticate_device(authorization[7:].strip())

    if device is None:
        raise HTTPException(
            status_code=401,
            detail="Ungültiges oder widerrufenes Gerätetoken.",
        )

    return device


def require_admin(authorization: str | None) -> str:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Admin-Anmeldung erforderlich.",
        )

    token = authorization[7:].strip()
    session_id = get_active_session_id(token)

    if session_id is None:
        raise HTTPException(
            status_code=401,
            detail="Ungültige, abgelaufene oder widerrufene Admin-Sitzung.",
        )

    return session_id


@app.get("/health")
async def health():
    return {
        "status": "online",
        "service": "NEXUS CORE",
        "version": "0.3.0",
        "message": "Backend erfolgreich erreichbar",
    }


@app.post("/pair")
async def pair(request: PairRequest):
    try:
        return pair_device(request.code, request.device_name)
    except ValueError:
        raise HTTPException(
            status_code=400,
            detail="Pairing fehlgeschlagen.",
        )


@app.get("/auth/me")
async def auth_me(
    authorization: str | None = Header(default=None),
):
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Authentifizierung erforderlich.",
        )

    device = authenticate_device(authorization[7:].strip())

    if device is None:
        raise HTTPException(
            status_code=401,
            detail="Ungültiges oder widerrufenes Gerätetoken.",
        )

    return {
        "authenticated": True,
        "device": device,
    }


@app.get("/devices/me")
async def device_me(
    authorization: str | None = Header(default=None),
):
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Authentifizierung erforderlich.",
        )

    device = authenticate_device(authorization[7:].strip())

    if device is None:
        raise HTTPException(
            status_code=401,
            detail="Ungültiges oder widerrufenes Gerätetoken.",
        )

    return {"device": device}


@app.post("/location")
async def save_location(
    request: LocationRequest,
    authorization: str | None = Header(default=None),
):
    device = require_device(authorization)

    if request.captured_at.tzinfo is None:
        raise HTTPException(
            status_code=422,
            detail="Der Erfassungszeitpunkt muss eine Zeitzone enthalten.",
        )

    captured_at = (
        request.captured_at
        .astimezone(timezone.utc)
        .isoformat(timespec="milliseconds")
        .replace("+00:00", "Z")
    )

    with database_connection() as connection:
        connection.execute(
            """
            INSERT INTO device_locations (
                device_id,
                latitude,
                longitude,
                accuracy_m,
                captured_at,
                updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(device_id) DO UPDATE SET
                latitude = excluded.latitude,
                longitude = excluded.longitude,
                accuracy_m = excluded.accuracy_m,
                captured_at = excluded.captured_at,
                updated_at = excluded.updated_at
            """,
            (
                device["device_id"],
                request.latitude,
                request.longitude,
                request.accuracy_m,
                captured_at,
                datetime.now(timezone.utc).isoformat(
                    timespec="milliseconds"
                ).replace("+00:00", "Z"),
            ),
        )

    return {
        "success": True,
        "message": "Standort gespeichert.",
        "latitude": request.latitude,
        "longitude": request.longitude,
        "accuracy_m": request.accuracy_m,
        "captured_at": captured_at,
    }


@app.get("/location")
async def get_location(
    authorization: str | None = Header(default=None),
):
    device = require_device(authorization)

    with database_connection() as connection:
        location = connection.execute(
            """
            SELECT latitude, longitude, accuracy_m,
                   captured_at, updated_at
            FROM device_locations
            WHERE device_id = ?
            """,
            (device["device_id"],),
        ).fetchone()

    if location is None:
        raise HTTPException(
            status_code=404,
            detail="Für dieses Gerät ist kein Standort gespeichert.",
        )

    return dict(location)


@app.delete("/location")
async def delete_location(
    authorization: str | None = Header(default=None),
):
    device = require_device(authorization)

    with database_connection() as connection:
        cursor = connection.execute(
            "DELETE FROM device_locations WHERE device_id = ?",
            (device["device_id"],),
        )

    return {
        "success": True,
        "deleted": cursor.rowcount > 0,
        "message": "Standort gelöscht.",
    }


@app.post("/admin/login")
async def admin_login_endpoint(request: AdminLoginRequest):
    try:
        token = admin_login(request.password)
    except RuntimeError:
        raise HTTPException(
            status_code=503,
            detail="Admin-Anmeldung derzeit nicht verfügbar.",
        )

    if token is None:
        raise HTTPException(
            status_code=401,
            detail="Admin-Anmeldung fehlgeschlagen.",
        )

    return {
        "authenticated": True,
        "access_token": token,
        "token_type": "bearer",
        "expires_in": 1800,
    }


@app.post("/admin/logout")
async def admin_logout(
    authorization: str | None = Header(default=None),
):
    session_id = require_admin(authorization)

    if not revoke_session(session_id):
        raise HTTPException(
            status_code=401,
            detail="Admin-Sitzung konnte nicht widerrufen werden.",
        )

    return {"success": True, "message": "Admin-Sitzung beendet."}


@app.get("/admin/devices")
async def admin_devices(
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    return {
        "devices": list_registered_devices(),
    }


@app.get("/admin/devices/{device_id}/location")
async def admin_get_device_location(
    device_id: int,
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    if device_id <= 0:
        raise HTTPException(
            status_code=400,
            detail="Ungültige Geräte-ID.",
        )

    with database_connection() as connection:
        row = connection.execute(
            """
            SELECT
                devices.id AS device_id,
                devices.device_name,
                devices.revoked,
                device_locations.latitude,
                device_locations.longitude,
                device_locations.accuracy_m,
                device_locations.captured_at,
                device_locations.updated_at
            FROM devices
            LEFT JOIN device_locations
                ON device_locations.device_id = devices.id
            WHERE devices.id = ?
            """,
            (device_id,),
        ).fetchone()

    if row is None or row["revoked"]:
        raise HTTPException(
            status_code=404,
            detail="Gerät nicht gefunden oder Zugang widerrufen.",
        )

    if row["latitude"] is None:
        raise HTTPException(
            status_code=404,
            detail="Für dieses Gerät ist kein Standort freigegeben.",
        )

    return dict(row)


@app.delete("/admin/devices/{device_id}/location")
async def admin_delete_device_location(
    device_id: int,
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    if device_id <= 0:
        raise HTTPException(
            status_code=400,
            detail="Ungültige Geräte-ID.",
        )

    with database_connection() as connection:
        device = connection.execute(
            """
            SELECT id, revoked
            FROM devices
            WHERE id = ?
            """,
            (device_id,),
        ).fetchone()

        if device is None or device["revoked"]:
            raise HTTPException(
                status_code=404,
                detail="Gerät nicht gefunden oder Zugang widerrufen.",
            )

        cursor = connection.execute(
            """
            DELETE FROM device_locations
            WHERE device_id = ?
            """,
            (device_id,),
        )

    return {
        "success": True,
        "device_id": device_id,
        "deleted": cursor.rowcount > 0,
        "message": "Gespeicherter Standort gelöscht.",
    }


@app.post("/admin/devices/{device_id}/revoke")
async def admin_revoke_device(
    device_id: int,
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    if device_id <= 0:
        raise HTTPException(
            status_code=400,
            detail="Ungültige Geräte-ID.",
        )

    revoked = revoke_device(device_id)

    if not revoked:
        raise HTTPException(
            status_code=404,
            detail="Gerät nicht gefunden oder bereits widerrufen.",
        )

    return {
        "success": True,
        "device_id": device_id,
        "message": "Gerätezugang widerrufen.",
    }




@app.post("/admin/pairing-codes")
async def admin_create_pairing_code(
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    result = create_pairing_code()

    return {
        "code": result["code"],
        "expires_at": result["expires_at"],
        "expires_in": 300,
    }


# Authentifizierter Datei-Upload für gekoppelte Geräte
UPLOAD_DIR = Path(__file__).resolve().parents[2] / "storage"
MAX_UPLOAD_SIZE = 100 * 1024 * 1024
ALLOWED_EXTENSIONS = {
    ".pdf", ".txt", ".csv",
    ".jpg", ".jpeg", ".png", ".webp",
    ".mp4", ".mov", ".webm",
}


# Ausschließlich für authentifizierte Administratoren
def resolve_upload_path(stored_name: str) -> Path:
    storage_dir = UPLOAD_DIR.resolve()
    candidate = storage_dir / stored_name

    if (
        not stored_name
        or Path(stored_name).name != stored_name
        or candidate.is_symlink()
        or candidate.resolve().parent != storage_dir
    ):
        raise HTTPException(
            status_code=404,
            detail="Datei nicht gefunden.",
        )

    return candidate



@app.get("/admin/system/overview")
async def admin_system_overview(
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    with database_connection() as connection:
        device_stats = connection.execute(
            """
            SELECT
                COUNT(*) AS total,
                COALESCE(SUM(CASE WHEN revoked = 0 THEN 1 ELSE 0 END), 0)
                    AS active,
                COALESCE(SUM(CASE WHEN revoked = 1 THEN 1 ELSE 0 END), 0)
                    AS revoked
            FROM devices
            """
        ).fetchone()

        file_stats = connection.execute(
            """
            SELECT
                COUNT(*) AS total,
                COALESCE(SUM(size_bytes), 0) AS total_bytes
            FROM uploads
            """
        ).fetchone()

        latest_activity = connection.execute(
            """
            SELECT created_at
            FROM activity_log
            ORDER BY created_at DESC, id DESC
            LIMIT 1
            """
        ).fetchone()

    try:
        with database_connection() as connection:
            integrity_rows = connection.execute(
                "PRAGMA quick_check"
            ).fetchall()

        database_status = (
            "online"
            if len(integrity_rows) == 1
            and integrity_rows[0][0] == "ok"
            else "warning"
        )
    except Exception:
        database_status = "unavailable"

    storage_path = UPLOAD_DIR if UPLOAD_DIR.exists() else UPLOAD_DIR.parent

    try:
        disk = shutil.disk_usage(storage_path)
        disk_stats = {
            "total_bytes": disk.total,
            "used_bytes": disk.used,
            "free_bytes": disk.free,
        }
    except OSError:
        disk_stats = {
            "total_bytes": None,
            "used_bytes": None,
            "free_bytes": None,
        }

    try:
        uptime_seconds = float(
            Path("/proc/uptime").read_text().split()[0]
        )
    except (OSError, ValueError, IndexError):
        uptime_seconds = None

    return {
        "success": True,
        "server": {
            "status": "online",
            "version": app.version,
            "checked_at": datetime.now(timezone.utc).isoformat(),
            "uptime_seconds": uptime_seconds,
        },
        "devices": {
            "total": device_stats["total"],
            "active": device_stats["active"],
            "revoked": device_stats["revoked"],
        },
        "files": {
            "total": file_stats["total"],
            "total_bytes": file_stats["total_bytes"],
        },
        "storage": disk_stats,
        "database": {
            "status": database_status,
        },
        "latest_activity": (
            latest_activity["created_at"]
            if latest_activity else None
        ),
    }


@app.get("/admin/activity")
async def admin_list_activity(
    authorization: str | None = Header(default=None),
    limit: int = 50,
):
    require_admin(authorization)

    if not 1 <= limit <= 100:
        raise HTTPException(
            status_code=400,
            detail="Limit muss zwischen 1 und 100 liegen.",
        )

    with database_connection() as connection:
        rows = connection.execute(
            """
            SELECT
                id,
                event_type,
                actor_type,
                device_id,
                device_name,
                file_id,
                file_name,
                details,
                created_at
            FROM activity_log
            ORDER BY created_at DESC, id DESC
            LIMIT ?
            """,
            (limit,),
        ).fetchall()

    activities = [
        {
            "id": row["id"],
            "event_type": row["event_type"],
            "actor_type": row["actor_type"],
            "device_id": row["device_id"],
            "device_name": row["device_name"],
            "file_id": row["file_id"],
            "file_name": row["file_name"],
            "details": row["details"],
            "created_at": row["created_at"],
        }
        for row in rows
    ]

    return {
        "success": True,
        "count": len(activities),
        "activities": activities,
    }


@app.get("/admin/files")
async def admin_list_files(
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    with database_connection() as connection:
        rows = connection.execute(
            """
            SELECT
                uploads.id,
                uploads.original_name,
                uploads.content_type,
                uploads.size_bytes,
                uploads.created_at,
                uploads.device_id,
                uploads.uploaded_by,
                devices.device_name
            FROM uploads
            LEFT JOIN devices
                ON devices.id = uploads.device_id
            ORDER BY uploads.created_at DESC, uploads.id DESC
            """
        ).fetchall()

    files = [
        {
            "file_id": row["id"],
            "filename": row["original_name"],
            "content_type": row["content_type"],
            "size_bytes": row["size_bytes"],
            "created_at": row["created_at"],
            "device_id": row["device_id"],
            "uploaded_by": row["uploaded_by"],
            "device_name": row["device_name"],
        }
        for row in rows
    ]

    return {
        "success": True,
        "count": len(files),
        "files": files,
    }


@app.get("/admin/files/{file_id}/download")
async def admin_download_file(
    file_id: int,
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    if file_id <= 0:
        raise HTTPException(
            status_code=400,
            detail="Ungültige Datei-ID.",
        )

    with database_connection() as connection:
        row = connection.execute(
            """
            SELECT original_name, stored_name, device_id
            FROM uploads
            WHERE id = ?
            """,
            (file_id,),
        ).fetchone()

    if row is None:
        raise HTTPException(
            status_code=404,
            detail="Datei nicht gefunden.",
        )

    file_path = resolve_upload_path(row["stored_name"])

    if not file_path.is_file():
        raise HTTPException(
            status_code=404,
            detail="Datei ist nicht verfügbar.",
        )

    with database_connection() as connection:
        record_activity(
            connection,
            event_type="file_download_requested",
            actor_type="admin",
            device_id=row["device_id"],
            file_id=file_id,
            file_name=row["original_name"],
        )

    return FileResponse(
        path=file_path,
        media_type="application/octet-stream",
        filename=row["original_name"],
    )




# Kurzlebiger, dateigebundener Zugang für die Video-Vorschau
VIDEO_MIME_TYPES = {
    ".mp4": "video/mp4",
    ".mov": "video/quicktime",
    ".webm": "video/webm",
}


@app.post("/admin/files/{file_id}/stream-ticket")
async def create_admin_stream_ticket(
    file_id: int,
    response: Response,
    authorization: str | None = Header(default=None),
):
    session_id = require_admin(authorization)

    if file_id <= 0:
        raise HTTPException(
            status_code=400,
            detail="Ungültige Datei-ID.",
        )

    with database_connection() as connection:
        row = connection.execute(
            """
            SELECT stored_name, original_name, device_id
            FROM uploads
            WHERE id = ?
            """,
            (file_id,),
        ).fetchone()

    if row is None:
        raise HTTPException(
            status_code=404,
            detail="Datei nicht gefunden.",
        )

    extension = Path(row["stored_name"]).suffix.lower()

    if extension not in VIDEO_MIME_TYPES:
        raise HTTPException(
            status_code=415,
            detail="Diese Datei ist kein unterstütztes Video.",
        )

    file_path = resolve_upload_path(row["stored_name"])

    if not file_path.is_file():
        raise HTTPException(
            status_code=404,
            detail="Video ist nicht verfügbar.",
        )

    ticket = create_stream_ticket(file_id, session_id)

    with database_connection() as connection:
        record_activity(
            connection,
            event_type="video_preview_requested",
            actor_type="admin",
            device_id=row["device_id"],
            file_id=file_id,
            file_name=row["original_name"],
        )

    response.set_cookie(
        key=f"nexus_stream_{file_id}",
        value=ticket,
        max_age=STREAM_TICKET_SECONDS,
        httponly=True,
        secure=True,
        samesite="strict",
        path=f"/admin/files/{file_id}/stream",
    )

    response.headers["Cache-Control"] = "no-store"
    response.headers["Referrer-Policy"] = "no-referrer"

    return {
        "success": True,
        "stream_url": f"/admin/files/{file_id}/stream",
        "expires_in": STREAM_TICKET_SECONDS,
    }


@app.get("/admin/files/{file_id}/stream")
async def admin_stream_file(
    file_id: int,
    request: Request,
):
    if file_id <= 0:
        raise HTTPException(
            status_code=400,
            detail="Ungültige Datei-ID.",
        )

    ticket = request.cookies.get(f"nexus_stream_{file_id}")

    if not verify_stream_ticket(ticket, file_id):
        raise HTTPException(
            status_code=401,
            detail="Streaming-Ticket ungültig oder abgelaufen.",
        )

    with database_connection() as connection:
        row = connection.execute(
            """
            SELECT original_name, stored_name
            FROM uploads
            WHERE id = ?
            """,
            (file_id,),
        ).fetchone()

    if row is None:
        raise HTTPException(
            status_code=404,
            detail="Datei nicht gefunden.",
        )

    extension = Path(row["stored_name"]).suffix.lower()
    mime_type = VIDEO_MIME_TYPES.get(extension)

    if mime_type is None:
        raise HTTPException(
            status_code=415,
            detail="Diese Datei ist kein unterstütztes Video.",
        )

    file_path = resolve_upload_path(row["stored_name"])

    if not file_path.is_file():
        raise HTTPException(
            status_code=404,
            detail="Video ist nicht verfügbar.",
        )

    return FileResponse(
        path=file_path,
        media_type=mime_type,
        filename=row["original_name"],
        content_disposition_type="inline",
        headers={
            "Cache-Control": "no-store",
            "Referrer-Policy": "no-referrer",
            "X-Content-Type-Options": "nosniff",
        },
    )


@app.delete("/admin/files/{file_id}")
async def admin_delete_file(
    file_id: int,
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    if file_id <= 0:
        raise HTTPException(
            status_code=400,
            detail="Ungültige Datei-ID.",
        )

    temporary_path = None

    try:
        with database_connection() as connection:
            row = connection.execute(
                """
                SELECT
                    uploads.stored_name,
                    uploads.original_name,
                    uploads.device_id,
                    devices.device_name
                FROM uploads
                LEFT JOIN devices ON devices.id = uploads.device_id
                WHERE uploads.id = ?
                """,
                (file_id,),
            ).fetchone()

            if row is None:
                raise HTTPException(
                    status_code=404,
                    detail="Datei nicht gefunden.",
                )

            file_path = resolve_upload_path(row["stored_name"])

            if file_path.exists():
                if not file_path.is_file():
                    raise HTTPException(
                        status_code=500,
                        detail="Ungültiger Dateipfad im Speicher.",
                    )

                temporary_path = file_path.with_name(
                    f".{file_path.name}.deleting-{uuid.uuid4().hex}"
                )
                file_path.rename(temporary_path)

            record_activity(
                connection,
                event_type="file_deleted",
                actor_type="admin",
                device_id=row["device_id"],
                device_name=row["device_name"],
                file_id=file_id,
                file_name=row["original_name"],
            )

            connection.execute(
                "DELETE FROM uploads WHERE id = ?",
                (file_id,),
            )

    except Exception:
        if temporary_path is not None and temporary_path.exists():
            try:
                temporary_path.rename(file_path)
            except OSError as restore_error:
                raise RuntimeError(
                    "Datenbankfehler: Die Datei konnte nicht "
                    "an ihren ursprünglichen Namen zurückbenannt werden."
                ) from restore_error
        raise

    if temporary_path is not None and temporary_path.exists():
        try:
            temporary_path.unlink()
        except OSError:
            pass

    return {
        "success": True,
        "file_id": file_id,
        "message": "Datei gelöscht.",
    }


@app.post("/files/upload")
async def upload_file(
    file: UploadFile = File(...),
    authorization: str | None = Header(default=None),
):
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Geräteauthentifizierung erforderlich.",
        )

    device = authenticate_device(authorization[7:].strip())
    if device is None:
        raise HTTPException(
            status_code=401,
            detail="Ungültiges oder widerrufenes Gerätetoken.",
        )

    original_name = (file.filename or "").replace("\\", "/").rsplit("/", 1)[-1]
    original_name = "".join(
        character for character in original_name
        if character.isprintable()
    ).strip()

    if not original_name or len(original_name) > 180:
        raise HTTPException(
            status_code=400,
            detail="Ungültiger Dateiname.",
        )

    extension = Path(original_name).suffix.lower()
    if extension not in ALLOWED_EXTENSIONS:
        raise HTTPException(
            status_code=415,
            detail="Dieser Dateityp ist nicht zugelassen.",
        )

    UPLOAD_DIR.mkdir(mode=0o750, parents=True, exist_ok=True)
    UPLOAD_DIR.chmod(0o750)

    stored_name = uuid.uuid4().hex + extension
    temporary_path = UPLOAD_DIR / ("." + stored_name + ".part")
    final_path = UPLOAD_DIR / stored_name
    size = 0

    try:
        with temporary_path.open("xb") as destination:
            temporary_path.chmod(0o640)
            while True:
                chunk = await file.read(64 * 1024)
                if not chunk:
                    break

                size += len(chunk)
                if size > MAX_UPLOAD_SIZE:
                    raise HTTPException(
                        status_code=413,
                        detail="Datei überschreitet die Grenze von 100 MB.",
                    )

                destination.write(chunk)

        if size == 0:
            raise HTTPException(
                status_code=400,
                detail="Leere Dateien sind nicht erlaubt.",
            )

        temporary_path.replace(final_path)

        try:
            with database_connection() as connection:
                cursor = connection.execute(
                    """
                    INSERT INTO uploads (
                        device_id,
                        original_name,
                        stored_name,
                        content_type,
                        size_bytes
                    )
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    (
                        device["device_id"],
                        original_name,
                        stored_name,
                        file.content_type or "application/octet-stream",
                        size,
                    ),
                )
                upload_id = cursor.lastrowid

                record_activity(
                    connection,
                    event_type="file_uploaded",
                    actor_type="device",
                    device_id=device["device_id"],
                    device_name=device["device_name"],
                    file_id=upload_id,
                    file_name=original_name,
                    details={"size_bytes": size},
                )

        except Exception:
            final_path.unlink(missing_ok=True)
            raise

        return {
            "success": True,
            "file_id": upload_id,
            "filename": original_name,
            "size_bytes": size,
            "message": "Datei sicher gespeichert.",
        }

    except HTTPException:
        temporary_path.unlink(missing_ok=True)
        raise
    except Exception:
        temporary_path.unlink(missing_ok=True)
        final_path.unlink(missing_ok=True)
        raise HTTPException(
            status_code=500,
            detail="Datei konnte nicht gespeichert werden.",
        )
    finally:
        await file.close()





@app.post("/admin/files/upload")
async def admin_upload_file(
    file: UploadFile = File(...),
    authorization: str | None = Header(default=None),
):
    require_admin(authorization)

    original_name = (file.filename or "").replace("\\", "/").rsplit("/", 1)[-1]
    original_name = "".join(
        character for character in original_name
        if character.isprintable()
    ).strip()

    if not original_name or len(original_name) > 180:
        raise HTTPException(status_code=400, detail="Ungültiger Dateiname.")

    extension = Path(original_name).suffix.lower()
    if extension not in ALLOWED_EXTENSIONS:
        raise HTTPException(
            status_code=415,
            detail="Dieser Dateityp ist nicht zugelassen.",
        )

    UPLOAD_DIR.mkdir(mode=0o750, parents=True, exist_ok=True)
    UPLOAD_DIR.chmod(0o750)

    stored_name = uuid.uuid4().hex + extension
    temporary_path = UPLOAD_DIR / ("." + stored_name + ".part")
    final_path = UPLOAD_DIR / stored_name
    size = 0

    try:
        with temporary_path.open("xb") as destination:
            temporary_path.chmod(0o640)
            while True:
                chunk = await file.read(64 * 1024)
                if not chunk:
                    break

                size += len(chunk)
                if size > MAX_UPLOAD_SIZE:
                    raise HTTPException(
                        status_code=413,
                        detail="Datei überschreitet die Grenze von 100 MB.",
                    )

                destination.write(chunk)

        if size == 0:
            raise HTTPException(
                status_code=400,
                detail="Leere Dateien sind nicht erlaubt.",
            )

        temporary_path.replace(final_path)

        try:
            with database_connection() as connection:
                cursor = connection.execute(
                    """
                    INSERT INTO uploads (
                        device_id, uploaded_by, original_name,
                        stored_name, content_type, size_bytes
                    )
                    VALUES (NULL, 'admin', ?, ?, ?, ?)
                    """,
                    (
                        original_name,
                        stored_name,
                        file.content_type or "application/octet-stream",
                        size,
                    ),
                )
                upload_id = cursor.lastrowid

                record_activity(
                    connection,
                    event_type="file_uploaded",
                    actor_type="admin",
                    file_id=upload_id,
                    file_name=original_name,
                    details={
                        "size_bytes": size,
                        "source": "dashboard",
                    },
                )

        except Exception:
            final_path.unlink(missing_ok=True)
            raise

        return {
            "success": True,
            "file_id": upload_id,
            "filename": original_name,
            "size_bytes": size,
            "message": "Datei sicher gespeichert.",
        }

    except HTTPException:
        temporary_path.unlink(missing_ok=True)
        raise
    except Exception:
        temporary_path.unlink(missing_ok=True)
        final_path.unlink(missing_ok=True)
        raise HTTPException(
            status_code=500,
            detail="Datei konnte nicht gespeichert werden.",
        )
    finally:
        await file.close()


# Authentifizierte Dateiliste: nur Dateien des eigenen Geräts
@app.get("/files")
async def list_files(
    authorization: str | None = Header(default=None),
):
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Geräteauthentifizierung erforderlich.",
        )

    device = authenticate_device(authorization[7:].strip())

    if device is None:
        raise HTTPException(
            status_code=401,
            detail="Ungültiges oder widerrufenes Gerätetoken.",
        )

    with database_connection() as connection:
        rows = connection.execute(
            """
            SELECT id, original_name, content_type,
                   size_bytes, created_at
            FROM uploads
            WHERE device_id = ?
            ORDER BY created_at DESC, id DESC
            """,
            (device["device_id"],),
        ).fetchall()

    files = [
        {
            "file_id": row["id"],
            "filename": row["original_name"],
            "content_type": row["content_type"],
            "size_bytes": row["size_bytes"],
            "created_at": row["created_at"],
        }
        for row in rows
    ]

    return {
        "success": True,
        "count": len(files),
        "files": files,
    }




@app.get("/files/{file_id}/download")
async def download_file(
    file_id: int,
    authorization: str | None = Header(default=None),
):
    if file_id <= 0:
        raise HTTPException(status_code=400, detail="Ungültige Datei-ID.")

    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Geräteauthentifizierung erforderlich.",
        )

    device = authenticate_device(authorization[7:].strip())
    if device is None:
        raise HTTPException(
            status_code=401,
            detail="Ungültiges oder widerrufenes Gerätetoken.",
        )

    with database_connection() as connection:
        row = connection.execute(
            """
            SELECT original_name, stored_name, content_type, size_bytes
            FROM uploads
            WHERE id = ? AND device_id = ?
            """,
            (file_id, device["device_id"]),
        ).fetchone()

    if row is None:
        raise HTTPException(
            status_code=404,
            detail="Datei nicht gefunden.",
        )

    try:
        file_path = resolve_upload_path(row["stored_name"])
    except HTTPException:
        raise HTTPException(status_code=404, detail="Datei ist nicht verfügbar.")

    if not file_path.is_file():
        raise HTTPException(
            status_code=404,
            detail="Datei ist nicht verfügbar.",
        )

    with database_connection() as connection:
        record_activity(
            connection,
            event_type="file_download_requested",
            actor_type="device",
            device_id=device["device_id"],
            file_id=file_id,
            file_name=row["original_name"],
        )

    return FileResponse(
        path=file_path,
        media_type="application/octet-stream",
        filename=row["original_name"],
    )

@app.delete("/files/{file_id}")
async def device_delete_file(
    file_id: int,
    authorization: str | None = Header(default=None),
):
    if file_id <= 0:
        raise HTTPException(
            status_code=400,
            detail="Ungültige Datei-ID.",
        )

    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=401,
            detail="Geräteauthentifizierung erforderlich.",
        )

    device = authenticate_device(authorization[7:].strip())
    if device is None:
        raise HTTPException(
            status_code=401,
            detail="Ungültiges oder widerrufenes Gerätetoken.",
        )

    temporary_path = None
    file_path = None

    try:
        with database_connection() as connection:
            row = connection.execute(
                """
                SELECT original_name, stored_name
                FROM uploads
                WHERE id = ? AND device_id = ?
                """,
                (file_id, device["device_id"]),
            ).fetchone()

            if row is None:
                raise HTTPException(
                    status_code=404,
                    detail="Datei nicht gefunden.",
                )

            file_path = resolve_upload_path(row["stored_name"])

            if not file_path.is_file():
                raise HTTPException(
                    status_code=404,
                    detail="Datei ist nicht verfügbar.",
                )

            temporary_path = file_path.with_name(
                f".{file_path.name}.deleting-{uuid.uuid4().hex}"
            )
            file_path.rename(temporary_path)

            record_activity(
                connection,
                event_type="file_deleted",
                actor_type="device",
                device_id=device["device_id"],
                device_name=device["device_name"],
                file_id=file_id,
                file_name=row["original_name"],
            )

            connection.execute(
                """
                DELETE FROM uploads
                WHERE id = ? AND device_id = ?
                """,
                (file_id, device["device_id"]),
            )

    except Exception:
        if (
            temporary_path is not None
            and temporary_path.exists()
            and file_path is not None
        ):
            try:
                temporary_path.rename(file_path)
            except OSError as restore_error:
                raise RuntimeError(
                    "Die Löschung ist fehlgeschlagen und "
                    "die Datei konnte nicht wiederhergestellt werden."
                ) from restore_error
        raise

    if temporary_path is not None and temporary_path.exists():
        try:
            temporary_path.unlink()
        except OSError:
            pass

    return {
        "success": True,
        "file_id": file_id,
        "message": "Datei gelöscht.",
    }


# Statisches NEXUS CONNECT Admin-Dashboard
DASHBOARD_DIR = Path(__file__).resolve().parents[2] / "dashboard" / "public"

if not DASHBOARD_DIR.is_dir():
    raise RuntimeError(f"Dashboard-Verzeichnis fehlt: {DASHBOARD_DIR}")

@app.get("/", include_in_schema=False)
async def dashboard_home():
    return RedirectResponse(url="/dashboard/")

app.mount(
    "/dashboard",
    StaticFiles(directory=str(DASHBOARD_DIR), html=True),
    name="dashboard",
)
