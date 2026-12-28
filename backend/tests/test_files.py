import pytest

from app import main
from app.auth import create_pairing_code


TEST_PASSWORD = "NEXUS-TEST-ONLY-PASSWORD"


def register_device(client, name="NEXUS FILE TEST"):
    pairing = create_pairing_code()

    response = client.post(
        "/pair",
        json={
            "code": pairing["code"],
            "device_name": name,
        },
    )

    assert response.status_code == 200
    return response.json()


def admin_headers(client):
    response = client.post(
        "/admin/login",
        json={"password": TEST_PASSWORD},
    )

    assert response.status_code == 200

    return {
        "Authorization": f"Bearer {response.json()['access_token']}"
    }


def upload_device_file(client, token, filename="test.txt", content=b"NEXUS TEST"):
    return client.post(
        "/files/upload",
        headers={"Authorization": f"Bearer {token}"},
        files={
            "file": (filename, content, "text/plain"),
        },
    )


def test_device_upload_list_and_download(client):
    device = register_device(client)
    token = device["token"]
    headers = {"Authorization": f"Bearer {token}"}

    upload = upload_device_file(client, token)

    assert upload.status_code == 200
    result = upload.json()
    assert result["success"] is True
    assert result["filename"] == "test.txt"
    assert result["size_bytes"] == len(b"NEXUS TEST")

    file_id = result["file_id"]

    listing = client.get("/files", headers=headers)

    assert listing.status_code == 200
    assert listing.json()["count"] == 1
    assert listing.json()["files"][0]["file_id"] == file_id

    download = client.get(
        f"/files/{file_id}/download",
        headers=headers,
    )

    assert download.status_code == 200
    assert download.content == b"NEXUS TEST"


def test_device_cannot_download_another_devices_file(client):
    first_device = register_device(client, "DEVICE ONE")
    second_device = register_device(client, "DEVICE TWO")

    upload = upload_device_file(
        client,
        first_device["token"],
    )

    assert upload.status_code == 200
    file_id = upload.json()["file_id"]

    response = client.get(
        f"/files/{file_id}/download",
        headers={
            "Authorization": f"Bearer {second_device['token']}"
        },
    )

    assert response.status_code == 404


def test_admin_can_list_and_download_device_file(client):
    device = register_device(client)
    upload = upload_device_file(client, device["token"])

    assert upload.status_code == 200
    file_id = upload.json()["file_id"]

    headers = admin_headers(client)

    listing = client.get("/admin/files", headers=headers)

    assert listing.status_code == 200
    assert listing.json()["count"] == 1
    assert listing.json()["files"][0]["file_id"] == file_id

    download = client.get(
        f"/admin/files/{file_id}/download",
        headers=headers,
    )

    assert download.status_code == 200
    assert download.content == b"NEXUS TEST"


def test_upload_rejects_unsupported_extension(client):
    device = register_device(client)

    response = upload_device_file(
        client,
        device["token"],
        filename="blocked.exe",
        content=b"not allowed",
    )

    assert response.status_code == 415
    assert not main.UPLOAD_DIR.exists()


def test_upload_rejects_empty_file(client):
    device = register_device(client)

    response = upload_device_file(
        client,
        device["token"],
        content=b"",
    )

    assert response.status_code == 400
    assert list(main.UPLOAD_DIR.iterdir()) == []


def test_upload_rejects_file_over_size_limit(client, monkeypatch):
    device = register_device(client)

    monkeypatch.setattr(main, "MAX_UPLOAD_SIZE", 5)

    response = upload_device_file(
        client,
        device["token"],
        content=b"123456",
    )

    assert response.status_code == 413
    assert list(main.UPLOAD_DIR.iterdir()) == []


def test_admin_can_delete_uploaded_file(client):
    device = register_device(client)
    upload = upload_device_file(client, device["token"])

    assert upload.status_code == 200
    file_id = upload.json()["file_id"]

    headers = admin_headers(client)

    listing = client.get("/admin/files", headers=headers)
    assert listing.json()["count"] == 1

    deletion = client.delete(
        f"/admin/files/{file_id}",
        headers=headers,
    )

    assert deletion.status_code == 200

    listing_after = client.get("/admin/files", headers=headers)
    assert listing_after.status_code == 200
    assert listing_after.json()["count"] == 0

    assert list(main.UPLOAD_DIR.iterdir()) == []


def test_device_can_delete_own_file(client):
    device = register_device(client)
    upload = upload_device_file(client, device["token"])

    assert upload.status_code == 200
    file_id = upload.json()["file_id"]

    response = client.delete(
        f"/files/{file_id}",
        headers={"Authorization": f"Bearer {device['token']}"},
    )

    assert response.status_code == 200
    assert response.json()["success"] is True

    listing = client.get(
        "/files",
        headers={"Authorization": f"Bearer {device['token']}"},
    )
    assert listing.status_code == 200
    assert listing.json()["count"] == 0
    assert list(main.UPLOAD_DIR.iterdir()) == []

    with main.database_connection() as connection:
        row = connection.execute(
            "SELECT id FROM uploads WHERE id = ?",
            (file_id,),
        ).fetchone()
        activity = connection.execute(
            """
            SELECT event_type, actor_type, device_id, file_id
            FROM activity_log
            WHERE file_id = ?
            ORDER BY id DESC
            LIMIT 1
            """,
            (file_id,),
        ).fetchone()

    assert row is None
    assert activity is not None
    assert activity["event_type"] == "file_deleted"
    assert activity["actor_type"] == "device"
    assert activity["device_id"] == device["device_id"]
    assert activity["file_id"] == file_id


def test_device_cannot_delete_another_devices_file(client):
    first = register_device(client, "DEVICE ONE")
    second = register_device(client, "DEVICE TWO")

    upload = upload_device_file(client, first["token"])
    assert upload.status_code == 200
    file_id = upload.json()["file_id"]

    response = client.delete(
        f"/files/{file_id}",
        headers={"Authorization": f"Bearer {second['token']}"},
    )

    assert response.status_code == 404

    listing = client.get(
        "/files",
        headers={"Authorization": f"Bearer {first['token']}"},
    )
    assert listing.status_code == 200
    assert listing.json()["count"] == 1
    assert len(list(main.UPLOAD_DIR.iterdir())) == 1


def test_device_delete_requires_valid_authentication(client):
    response = client.delete("/files/1")
    assert response.status_code == 401

    response = client.delete(
        "/files/1",
        headers={"Authorization": "Bearer invalid-token"},
    )
    assert response.status_code == 401

    response = client.delete(
        "/files/0",
        headers={"Authorization": "Bearer invalid-token"},
    )
    assert response.status_code == 400
