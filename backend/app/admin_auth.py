import stat
import time
import hashlib
import uuid
from pathlib import Path

from app.database import database_connection

import jwt
from argon2 import PasswordHasher
from argon2.exceptions import (
    InvalidHashError,
    VerificationError,
    VerifyMismatchError,
)

ENV_FILE = Path("/etc/nexus-connect/admin.env")
SESSION_MINUTES = 30
ALGORITHM = "HS256"

_hasher = PasswordHasher()
_password_hash = None
_secret = None


def _load_config():
    global _password_hash, _secret

    if _password_hash is not None and _secret is not None:
        return

    if not ENV_FILE.is_file():
        raise RuntimeError("Admin-Konfiguration fehlt.")

    mode = stat.S_IMODE(ENV_FILE.stat().st_mode)

    if mode & 0o027:
        raise RuntimeError(
            "Admin-Konfiguration hat unsichere Berechtigungen."
        )

    values = {}

    for line in ENV_FILE.read_text().splitlines():
        if not line or line.startswith("#") or "=" not in line:
            continue

        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()

    password_hash = values.get("NEXUS_ADMIN_PASSWORD_HASH")
    secret = values.get("NEXUS_ADMIN_SECRET")

    if not password_hash or not password_hash.startswith("$argon2id$"):
        raise RuntimeError("Argon2id-Passworthash fehlt.")

    if not secret or len(secret) < 48:
        raise RuntimeError("Admin-Sitzungsschlüssel fehlt oder ist zu kurz.")

    _password_hash = password_hash
    _secret = secret


def login(password: str) -> str | None:
    _load_config()

    if not isinstance(password, str) or len(password) > 256:
        return None

    try:
        if not _hasher.verify(_password_hash, password):
            return None
    except (
        VerifyMismatchError,
        VerificationError,
        InvalidHashError,
    ):
        return None

    now = int(time.time())
    session_id = uuid.uuid4().hex

    payload = {
        "sub": "nexus-admin",
        "jti": session_id,
        "iat": now,
        "exp": now + SESSION_MINUTES * 60,
    }

    token = jwt.encode(payload, _secret, algorithm=ALGORITHM)
    token_hash = hashlib.sha256(token.encode("utf-8")).hexdigest()

    with database_connection() as connection:
        connection.execute(
            """
            INSERT INTO admin_sessions (
                session_id,
                token_hash,
                expires_at,
                revoked,
                created_at
            )
            VALUES (?, ?, ?, 0, ?)
            """,
            (
                session_id,
                token_hash,
                payload["exp"],
                now,
            ),
        )

    return token


def get_active_session_id(token: str) -> str | None:
    _load_config()

    if not isinstance(token, str) or not token or len(token) > 2048:
        return None

    try:
        payload = jwt.decode(
            token,
            _secret,
            algorithms=[ALGORITHM],
            options={"require": ["sub", "jti", "iat", "exp"]},
        )
    except jwt.InvalidTokenError:
        return None

    if (
        payload.get("sub") != "nexus-admin"
        or payload.get("purpose") is not None
        or "file_id" in payload
    ):
        return None

    session_id = payload.get("jti")
    if not isinstance(session_id, str) or len(session_id) != 32:
        return None

    token_hash = hashlib.sha256(token.encode("utf-8")).hexdigest()
    now = int(time.time())

    with database_connection() as connection:
        row = connection.execute(
            """
            SELECT session_id
            FROM admin_sessions
            WHERE session_id = ?
              AND token_hash = ?
              AND revoked = 0
              AND expires_at > ?
            """,
            (session_id, token_hash, now),
        ).fetchone()

    return session_id if row is not None else None


def verify_session(token: str) -> bool:
    return get_active_session_id(token) is not None


STREAM_TICKET_SECONDS = 900


def revoke_session(session_id: str) -> bool:
    """Widerruft eine konkrete Admin-Sitzung serverseitig."""
    if not isinstance(session_id, str) or len(session_id) != 32:
        return False

    with database_connection() as connection:
        cursor = connection.execute(
            """
            UPDATE admin_sessions
            SET revoked = 1
            WHERE session_id = ?
              AND revoked = 0
            """,
            (session_id,),
        )

    return cursor.rowcount == 1


def create_stream_ticket(file_id: int, session_id: str) -> str:
    """Erzeugt ein kurzlebiges Ticket für Datei und aktive Admin-Sitzung."""
    _load_config()

    if file_id <= 0 or not isinstance(session_id, str):
        raise ValueError("Ungültige Datei- oder Sitzungs-ID.")

    now = int(time.time())

    with database_connection() as connection:
        row = connection.execute(
            """
            SELECT expires_at
            FROM admin_sessions
            WHERE session_id = ?
              AND revoked = 0
              AND expires_at > ?
            """,
            (session_id, now),
        ).fetchone()

    if row is None:
        raise ValueError("Admin-Sitzung ist nicht mehr aktiv.")

    expires_at = min(
        now + STREAM_TICKET_SECONDS,
        row["expires_at"],
    )

    payload = {
        "sub": "nexus-admin",
        "purpose": "video-stream",
        "file_id": file_id,
        "session_id": session_id,
        "iat": now,
        "exp": expires_at,
    }

    return jwt.encode(payload, _secret, algorithm=ALGORITHM)


def verify_stream_ticket(token: str, file_id: int) -> bool:
    """Prüft Ticket, Datei und weiterhin aktive Admin-Sitzung."""
    _load_config()

    if (
        not isinstance(token, str)
        or not token
        or len(token) > 2048
        or file_id <= 0
    ):
        return False

    try:
        payload = jwt.decode(
            token,
            _secret,
            algorithms=[ALGORITHM],
            options={
                "require": [
                    "sub",
                    "purpose",
                    "file_id",
                    "session_id",
                    "iat",
                    "exp",
                ]
            },
        )
    except jwt.InvalidTokenError:
        return False

    session_id = payload.get("session_id")

    if (
        payload.get("sub") != "nexus-admin"
        or payload.get("purpose") != "video-stream"
        or payload.get("file_id") != file_id
        or not isinstance(session_id, str)
        or len(session_id) != 32
    ):
        return False

    now = int(time.time())

    with database_connection() as connection:
        row = connection.execute(
            """
            SELECT session_id
            FROM admin_sessions
            WHERE session_id = ?
              AND revoked = 0
              AND expires_at > ?
            """,
            (session_id, now),
        ).fetchone()

    return row is not None
