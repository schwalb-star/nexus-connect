import json


MAX_TEXT_LENGTH = 180
MAX_DETAILS_LENGTH = 1000


def record_activity(
    connection,
    event_type,
    actor_type="system",
    device_id=None,
    device_name=None,
    file_id=None,
    file_name=None,
    details=None,
):
    """Speichert ein begrenztes Aktivitätsereignis."""

    if not isinstance(event_type, str) or not event_type:
        raise ValueError("Ungültiger Ereignistyp.")

    if actor_type not in {"system", "device", "admin"}:
        raise ValueError("Ungültiger Akteur.")

    if details is not None:
        details = json.dumps(
            details,
            ensure_ascii=False,
            separators=(",", ":"),
        )

        if len(details) > MAX_DETAILS_LENGTH:
            raise ValueError("Aktivitätsdetails sind zu umfangreich.")

    connection.execute(
        """
        INSERT INTO activity_log (
            event_type,
            actor_type,
            device_id,
            device_name,
            file_id,
            file_name,
            details
        )
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """,
        (
            event_type[:60],
            actor_type,
            device_id,
            device_name[:MAX_TEXT_LENGTH]
                if isinstance(device_name, str) else None,
            file_id,
            file_name[:MAX_TEXT_LENGTH]
                if isinstance(file_name, str) else None,
            details,
        ),
    )
