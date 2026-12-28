from app import admin_auth


TEST_PASSWORD = "NEXUS-TEST-ONLY-PASSWORD"


def login(client):
    response = client.post(
        "/admin/login",
        json={"password": TEST_PASSWORD},
    )
    assert response.status_code == 200
    return response.json()["access_token"]


def test_admin_login_success(client):
    response = client.post(
        "/admin/login",
        json={"password": TEST_PASSWORD},
    )

    assert response.status_code == 200
    assert response.json()["authenticated"] is True
    assert response.json()["token_type"] == "bearer"
    assert response.json()["expires_in"] == 1800


def test_admin_login_rejects_wrong_password(client):
    response = client.post(
        "/admin/login",
        json={"password": "WRONG-TEST-PASSWORD"},
    )

    assert response.status_code == 401


def test_admin_routes_require_authentication(client):
    response = client.get("/admin/devices")

    assert response.status_code == 401


def test_logout_revokes_admin_session(client):
    token = login(client)
    headers = {"Authorization": f"Bearer {token}"}

    logout = client.post("/admin/logout", headers=headers)

    assert logout.status_code == 200
    assert logout.json()["success"] is True

    protected = client.get("/admin/devices", headers=headers)

    assert protected.status_code == 401


def test_stream_ticket_is_bound_to_session_and_file(client):
    token = login(client)
    session_id = admin_auth.get_active_session_id(token)

    assert session_id is not None

    ticket = admin_auth.create_stream_ticket(123, session_id)

    assert admin_auth.verify_stream_ticket(ticket, 123) is True
    assert admin_auth.verify_stream_ticket(ticket, 124) is False

    assert admin_auth.revoke_session(session_id) is True

    assert admin_auth.verify_stream_ticket(ticket, 123) is False
