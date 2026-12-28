from app.auth import create_pairing_code, revoke_device


def test_health_endpoint(client):
    response = client.get("/health")

    assert response.status_code == 200
    assert response.json() == {
        "status": "online",
        "service": "NEXUS CORE",
        "version": "0.3.0",
        "message": "Backend erfolgreich erreichbar",
    }


def test_device_endpoint_requires_authentication(client):
    response = client.get("/devices/me")

    assert response.status_code == 401


def test_pairing_and_device_authentication(client):
    pairing = create_pairing_code()

    response = client.post(
        "/pair",
        json={
            "code": pairing["code"],
            "device_name": "NEXUS TEST DEVICE",
        },
    )

    assert response.status_code == 200

    result = response.json()

    assert result["device_id"] > 0
    assert result["device_name"] == "NEXUS TEST DEVICE"
    assert result["token"]

    auth_response = client.get(
        "/auth/me",
        headers={"Authorization": f"Bearer {result['token']}"},
    )

    assert auth_response.status_code == 200
    assert auth_response.json()["authenticated"] is True
    assert auth_response.json()["device"]["device_name"] == "NEXUS TEST DEVICE"


def test_pairing_code_cannot_be_reused(client):
    pairing = create_pairing_code()

    payload = {
        "code": pairing["code"],
        "device_name": "NEXUS TEST DEVICE",
    }

    first_response = client.post("/pair", json=payload)
    second_response = client.post("/pair", json=payload)

    assert first_response.status_code == 200
    assert second_response.status_code == 400


def test_revoked_device_loses_access(client):
    pairing = create_pairing_code()

    response = client.post(
        "/pair",
        json={
            "code": pairing["code"],
            "device_name": "NEXUS REVOCATION TEST",
        },
    )

    assert response.status_code == 200

    result = response.json()

    assert revoke_device(result["device_id"]) is True

    auth_response = client.get(
        "/auth/me",
        headers={"Authorization": f"Bearer {result['token']}"},
    )

    assert auth_response.status_code == 401
