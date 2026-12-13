import hashlib
import secrets
import sqlite3
from datetime import datetime, timedelta, timezone

from app.database import database_connection
from app.activity import record_activity


PAIRING_CODE_BYTES = 16
DEVICE_TOKEN_BYTES = 32
PAIRING_VALID_MINUTES = 5
MAX_DEVICE_NAME_LENGTH = 60


def _utc_now():
    return datetime.now(timezone.utc)


def _timestamp(value):
    return value.isoformat(timespec="seconds")


def _hash_secret(value):
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def create_pairing_code():
    """Erzeugt einen einmalig verwendbaren Pairing-Code."""
    code = secrets.token_urlsafe(PAIRING_CODE_BYTES)
    code_hash = _hash_secret(code)

    expires_at = _timestamp(
        _utc_now() + timedelta(minutes=PAIRING_VALID_MINUTES)
    )

    with database_connection() as connection:
        connection.execute(
            """
            INSERT INTO pairing_codes (code_hash, expires_at)
            VALUES (?, ?)
            """,
            (code_hash, expires_at),
        )

        record_activity(
            connection,
            event_type="pairing_code_created",
            actor_type="admin",
        )

    return {
        "code": code,
        "expires_at": expires_at,
    }


def pair_device(code, device_name):
    """Verbraucht einen gültigen Code und registriert ein Gerät."""
    if not isinstance(code, str) or not code or len(code) > 100:
        raise ValueError("Ungültiger Pairing-Code.")

    if not isinstance(device_name, str):
        raise ValueError("Ungültiger Gerätename.")

    device_name = device_name.strip()

    if not device_name or len(device_name) > MAX_DEVICE_NAME_LENGTH:
        raise ValueError("Gerätename muss 1 bis 60 Zeichen lang sein.")

    code_hash = _hash_secret(code)
    now = _timestamp(_utc_now())

    token = secrets.token_urlsafe(DEVICE_TOKEN_BYTES)
    token_hash = _hash_secret(token)

    try:
        with database_connection() as connection:
            result = connection.execute(
                """
                UPDATE pairing_codes
                SET used = 1
                WHERE code_hash = ?
                  AND used = 0
                  AND expires_at > ?
                """,
                (code_hash, now),
            )

            if result.rowcount != 1:
                raise ValueError(
                    "Pairing-Code ungültig, abgelaufen oder bereits verwendet."
                )

            cursor = connection.execute(
                """
                INSERT INTO devices (device_name, token_hash)
                VALUES (?, ?)
                """,
                (device_name, token_hash),
            )

            device_id = cursor.lastrowid

            record_activity(
                connection,
                event_type="device_paired",
                actor_type="device",
                device_id=device_id,
                device_name=device_name,
            )

    except sqlite3.IntegrityError as exc:
        raise ValueError("Gerät konnte nicht registriert werden.") from exc

    return {
        "device_id": device_id,
        "device_name": device_name,
        "token": token,
    }


def authenticate_device(token):
    """Prüft ein Gerätetoken und aktualisiert last_seen."""
    if not isinstance(token, str) or not token or len(token) > 200:
        return None

    token_hash = _hash_secret(token)
    now = _timestamp(_utc_now())

    with database_connection() as connection:
        device = connection.execute(
            """
            SELECT id, device_name
            FROM devices
            WHERE token_hash = ?
              AND revoked = 0
            """,
            (token_hash,),
        ).fetchone()

        if device is None:
            return None

        connection.execute(
            """
            UPDATE devices
            SET last_seen = ?
            WHERE id = ?
            """,
            (now, device["id"]),
        )

        return {
            "device_id": device["id"],
            "device_name": device["device_name"],
        }


def revoke_device(device_id):
    """Widerruft ein registriertes Gerät."""
    if not isinstance(device_id, int) or device_id <= 0:
        raise ValueError("Ungültige Geräte-ID.")

    with database_connection() as connection:
        device = connection.execute(
            """
            SELECT device_name
            FROM devices
            WHERE id = ?
              AND revoked = 0
            """,
            (device_id,),
        ).fetchone()

        if device is None:
            return False

        result = connection.execute(
            """
            UPDATE devices
            SET revoked = 1
            WHERE id = ?
              AND revoked = 0
            """,
            (device_id,),
        )

        if result.rowcount != 1:
            return False

        record_activity(
            connection,
            event_type="device_revoked",
            actor_type="admin",
            device_id=device_id,
            device_name=device["device_name"],
        )

        return True


def list_registered_devices():
    """Liefert Geräteinformationen ohne geheime Zugangsdaten."""
    with database_connection() as connection:
        rows = connection.execute(
            """
            SELECT id, device_name, created_at, last_seen, revoked
            FROM devices
            ORDER BY id DESC
            """
        ).fetchall()

        return [
            {
                "device_id": row["id"],
                "device_name": row["device_name"],
                "created_at": row["created_at"],
                "last_seen": row["last_seen"],
                "revoked": bool(row["revoked"]),
            }
            for row in rows
        ]
