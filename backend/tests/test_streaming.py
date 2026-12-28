from app import admin_auth, main
from app.auth import create_pairing_code


TEST_PASSWORD = "NEXUS-TEST-ONLY-PASSWORD"


def register_device(client):
    pairing = create_pairing_code()
    response = client.post(
        "/pair",
        json={
            "code": pairing["code"],
            "device_name": "NEXUS VIDEO TEST",
        },
    )
    assert response.status_code == 200
    return response.json()["token"]


def upload_video(client):
    token = register_device(client)
    response = client.post(
        "/files/upload",
        headers={"Authorization": f"Bearer {token}"},
        files={
            "file": ("sample.mp4", b"NEXUS VIDEO CONTENT", "video/mp4")
        },
    )
    assert response.status_code == 200
    return response.json()["file_id"]


def login_admin(client):
    response = client.post(
        "/admin/login",
        json={"password": TEST_PASSWORD},
    )
    assert response.status_code == 200
    return response.json()["access_token"]


def test_stream_ticket_requires_admin_authentication(client):
    file_id = upload_video(client)

    response = client.post(
        f"/admin/files/{file_id}/stream-ticket"
    )

    assert response.status_code == 401


def test_stream_ticket_rejects_missing_file(client):
    token = login_admin(client)

    response = client.post(
        "/admin/files/99999/stream-ticket",
        headers={"Authorization": f"Bearer {token}"},
    )

    assert response.status_code == 404


def test_stream_ticket_rejects_non_video_file(client):
    token = register_device(client)

    upload = client.post(
        "/files/upload",
        headers={"Authorization": f"Bearer {token}"},
        files={
            "file": ("sample.txt", b"TEXT CONTENT", "text/plain")
        },
    )
    assert upload.status_code == 200

    file_id = upload.json()["file_id"]
    admin_token = login_admin(client)

    response = client.post(
        f"/admin/files/{file_id}/stream-ticket",
        headers={"Authorization": f"Bearer {admin_token}"},
    )

    assert response.status_code == 415


def test_video_stream_requires_valid_ticket(client):
    file_id = upload_video(client)

    response = client.get(
        f"/admin/files/{file_id}/stream"
    )

    assert response.status_code == 401


def test_video_stream_works_with_valid_ticket(client):
    file_id = upload_video(client)
    token = login_admin(client)

    ticket_response = client.post(
        f"/admin/files/{file_id}/stream-ticket",
        headers={"Authorization": f"Bearer {token}"},
    )

    assert ticket_response.status_code == 200
    assert ticket_response.json()["success"] is True

    cookie_name = f"nexus_stream_{file_id}"
    cookie = ticket_response.cookies.get(cookie_name)

    assert cookie is not None
    assert "httponly" in ticket_response.headers["set-cookie"].lower()
    assert "secure" in ticket_response.headers["set-cookie"].lower()
    assert "samesite=strict" in ticket_response.headers["set-cookie"].lower()

    stream = client.get(
        f"/admin/files/{file_id}/stream",
        cookies={cookie_name: cookie},
    )

    assert stream.status_code == 200
    assert stream.content == b"NEXUS VIDEO CONTENT"
    assert stream.headers["content-type"].startswith("video/mp4")
    assert stream.headers["cache-control"] == "no-store"
    assert stream.headers["x-content-type-options"] == "nosniff"


def test_video_stream_ticket_is_invalidated_after_logout(client):
    file_id = upload_video(client)
    token = login_admin(client)

    ticket_response = client.post(
        f"/admin/files/{file_id}/stream-ticket",
        headers={"Authorization": f"Bearer {token}"},
    )

    assert ticket_response.status_code == 200

    cookie_name = f"nexus_stream_{file_id}"
    cookie = ticket_response.cookies.get(cookie_name)
    assert cookie is not None

    logout = client.post(
        "/admin/logout",
        headers={"Authorization": f"Bearer {token}"},
    )
    assert logout.status_code == 200

    stream = client.get(
        f"/admin/files/{file_id}/stream",
        cookies={cookie_name: cookie},
    )

    assert stream.status_code == 401


def test_upload_path_rejects_traversal_and_symlink(client, tmp_path):
    outside = tmp_path / "outside.txt"
    outside.write_text("outside")

    main.UPLOAD_DIR.mkdir(parents=True, exist_ok=True)
    symlink = main.UPLOAD_DIR / "outside-link.txt"
    symlink.symlink_to(outside)

    from fastapi import HTTPException

    import pytest

    with pytest.raises(HTTPException) as traversal:
        main.resolve_upload_path("../outside.txt")

    assert traversal.value.status_code == 404

    with pytest.raises(HTTPException) as linked:
        main.resolve_upload_path("outside-link.txt")

    assert linked.value.status_code == 404
