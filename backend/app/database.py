import os
import sqlite3
from pathlib import Path
from contextlib import contextmanager

DATABASE_PATH = Path(
    os.environ.get(
        "NEXUS_DATABASE_PATH",
        "/opt/nexus-connect/database/nexus.db"
    )
)


def get_connection():
    DATABASE_PATH.parent.mkdir(parents=True, exist_ok=True)

    connection = sqlite3.connect(
        DATABASE_PATH,
        timeout=10,
    )
    connection.row_factory = sqlite3.Row
    connection.execute("PRAGMA foreign_keys = ON")
    connection.execute("PRAGMA busy_timeout = 10000")

    return connection


@contextmanager
def database_connection():
    connection = get_connection()

    try:
        yield connection
        connection.commit()
    except Exception:
        connection.rollback()
        raise
    finally:
        connection.close()


def initialize_database():
    with database_connection() as connection:
        connection.execute("""
            CREATE TABLE IF NOT EXISTS admin_sessions (
                session_id TEXT PRIMARY KEY,
                token_hash TEXT NOT NULL UNIQUE,
                expires_at INTEGER NOT NULL,
                revoked INTEGER NOT NULL DEFAULT 0
                    CHECK (revoked IN (0, 1)),
                created_at INTEGER NOT NULL
            )
        """)

        connection.execute("""
            CREATE INDEX IF NOT EXISTS
            idx_admin_sessions_active
            ON admin_sessions(session_id, revoked, expires_at)
        """)
        connection.execute("""
            CREATE TABLE IF NOT EXISTS devices (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                device_name TEXT NOT NULL,
                token_hash TEXT NOT NULL UNIQUE,
                created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                last_seen TEXT,
                revoked INTEGER NOT NULL DEFAULT 0
                    CHECK (revoked IN (0, 1))
            )
        """)

        connection.execute("""
            CREATE INDEX IF NOT EXISTS
            idx_devices_active
            ON devices(revoked)
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS device_locations (
                device_id INTEGER PRIMARY KEY
                    REFERENCES devices(id) ON DELETE CASCADE,
                latitude REAL NOT NULL
                    CHECK (latitude >= -90 AND latitude <= 90),
                longitude REAL NOT NULL
                    CHECK (longitude >= -180 AND longitude <= 180),
                accuracy_m REAL NOT NULL
                    CHECK (accuracy_m >= 0 AND accuracy_m <= 100000),
                captured_at TEXT NOT NULL,
                updated_at TEXT NOT NULL
                    DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS pairing_codes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                code_hash TEXT NOT NULL UNIQUE,
                expires_at TEXT NOT NULL,
                used INTEGER NOT NULL DEFAULT 0
                    CHECK (used IN (0, 1)),
                created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS uploads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                device_id INTEGER
                    REFERENCES devices(id) ON DELETE CASCADE,
                uploaded_by TEXT NOT NULL DEFAULT 'device'
                    CHECK (uploaded_by IN ('device', 'admin')),
                original_name TEXT NOT NULL,
                stored_name TEXT NOT NULL UNIQUE,
                content_type TEXT NOT NULL,
                size_bytes INTEGER NOT NULL CHECK (size_bytes >= 0),
                created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
        """)

        connection.execute("""
            CREATE INDEX IF NOT EXISTS
            idx_uploads_device
            ON uploads(device_id, created_at)
        """)

        connection.execute("""
            CREATE INDEX IF NOT EXISTS
            idx_uploads_origin
            ON uploads(uploaded_by, created_at)
        """)

        connection.execute("""
            CREATE TABLE IF NOT EXISTS activity_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                event_type TEXT NOT NULL,
                actor_type TEXT NOT NULL DEFAULT 'system',
                device_id INTEGER,
                device_name TEXT,
                file_id INTEGER,
                file_name TEXT,
                details TEXT,
                created_at TEXT NOT NULL
                    DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now'))
            )
        """)

        connection.execute("""
            CREATE INDEX IF NOT EXISTS
            idx_activity_created
            ON activity_log(created_at DESC)
        """)

        connection.execute("""
            CREATE INDEX IF NOT EXISTS
            idx_activity_device
            ON activity_log(device_id, created_at DESC)
        """)

    DATABASE_PATH.parent.chmod(0o750)


if __name__ == "__main__":
    initialize_database()
    print("NEXUS CORE Datenbank erfolgreich initialisiert.")
    print(f"Datenbank: {DATABASE_PATH}")
