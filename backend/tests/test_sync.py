def test_push_then_pull_round_trips_a_record(client, auth_headers):
    r = client.post("/sync/push", headers=auth_headers, json={"ops": [
        {"op": "put", "store": "expenses", "id": "exp-1",
         "payload": {"amount": 22000, "type": "debit"}, "updated_at": 100.0},
    ]})
    assert r.json() == {"applied": 1, "skipped": 0}

    r = client.get("/sync/pull", headers=auth_headers, params={"since": 0})
    rows = r.json()["rows"]
    assert len(rows) == 1
    assert rows[0]["id"] == "exp-1"
    assert rows[0]["payload"]["amount"] == 22000


def test_stale_push_is_skipped_last_write_wins(client, auth_headers):
    client.post("/sync/push", headers=auth_headers, json={"ops": [
        {"op": "put", "store": "expenses", "id": "exp-1", "payload": {"note": "new"}, "updated_at": 100.0},
    ]})
    r = client.post("/sync/push", headers=auth_headers, json={"ops": [
        {"op": "put", "store": "expenses", "id": "exp-1", "payload": {"note": "stale"}, "updated_at": 50.0},
    ]})
    assert r.json() == {"applied": 0, "skipped": 1}

    pulled = client.get("/sync/pull", headers=auth_headers, params={"since": 0}).json()["rows"]
    assert pulled[0]["payload"]["note"] == "new"


def test_delete_produces_a_tombstone(client, auth_headers):
    client.post("/sync/push", headers=auth_headers, json={"ops": [
        {"op": "put", "store": "expenses", "id": "exp-1", "payload": {"note": "x"}, "updated_at": 100.0},
    ]})
    client.post("/sync/push", headers=auth_headers, json={"ops": [
        {"op": "delete", "store": "expenses", "id": "exp-1", "updated_at": 200.0},
    ]})
    pulled = client.get("/sync/pull", headers=auth_headers, params={"since": 0}).json()["rows"]
    assert pulled[0]["payload"] is None


def test_pull_since_only_returns_newer_rows(client, auth_headers):
    client.post("/sync/push", headers=auth_headers, json={"ops": [
        {"op": "put", "store": "expenses", "id": "exp-1", "payload": {}, "updated_at": 100.0},
        {"op": "put", "store": "streaks", "id": "tracking", "payload": {}, "updated_at": 200.0},
    ]})
    pulled = client.get("/sync/pull", headers=auth_headers, params={"since": 100}).json()["rows"]
    assert [r["id"] for r in pulled] == ["tracking"]


def test_sync_endpoints_require_auth(client):
    assert client.get("/sync/pull", params={"since": 0}).status_code == 401
    assert client.post("/sync/push", json={"ops": []}).status_code == 401


def test_sync_is_isolated_per_user(client):
    h1 = {"Authorization": "Bearer " + client.post(
        "/auth/register", json={"email": "u1@x.com", "password": "pass12345"}
    ).json()["access_token"]}
    h2 = {"Authorization": "Bearer " + client.post(
        "/auth/register", json={"email": "u2@x.com", "password": "pass12345"}
    ).json()["access_token"]}

    client.post("/sync/push", headers=h1, json={"ops": [
        {"op": "put", "store": "expenses", "id": "exp-1", "payload": {}, "updated_at": 100.0},
    ]})
    rows = client.get("/sync/pull", headers=h2, params={"since": 0}).json()["rows"]
    assert rows == []
