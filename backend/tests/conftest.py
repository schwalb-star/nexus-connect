import secrets

import pytest
from argon2 import PasswordHasher
from fastapi.testclient import TestClient

from app import database, main, admin_auth


@pytest.fixture
def client(tmp_path, monkeypatch):
    test_database = tmp_path / "nexus-test.db"
    test_storage = tmp_path / "storage"
    test_env = tmp_path / "admin-test.env"

    password = "NEXUS-TEST-ONLY-PASSWORD"
    password_hash = PasswordHasher().hash(password)
    secret = secrets.token_urlsafe(64)

    test_env.write_text(
        f"NEXUS_ADMIN_PASSWORD_HASH={password_hash}\n"
        f"NEXUS_ADMIN_SECRET={secret}\n"
    )
    test_env.chmod(0o600)

    monkeypatch.setattr(database, "DATABASE_PATH", test_database)
    monkeypatch.setattr(main, "UPLOAD_DIR", test_storage)
    monkeypatch.setattr(admin_auth, "ENV_FILE", test_env)
    monkeypatch.setattr(admin_auth, "_password_hash", None)
    monkeypatch.setattr(admin_auth, "_secret", None)

    with TestClient(main.app, base_url="https://testserver") as test_client:
        yield test_client
