def test_register_then_login(client):
    r = client.post("/auth/register", json={"email": "a@b.com", "password": "hunter2pass"})
    assert r.status_code == 201
    assert "access_token" in r.json() and "refresh_token" in r.json()

    r = client.post("/auth/login", json={"email": "a@b.com", "password": "hunter2pass"})
    assert r.status_code == 200


def test_duplicate_register_is_rejected(client):
    client.post("/auth/register", json={"email": "a@b.com", "password": "hunter2pass"})
    r = client.post("/auth/register", json={"email": "a@b.com", "password": "another-pass"})
    assert r.status_code == 409


def test_login_wrong_password_is_rejected(client):
    client.post("/auth/register", json={"email": "a@b.com", "password": "hunter2pass"})
    r = client.post("/auth/login", json={"email": "a@b.com", "password": "wrong"})
    assert r.status_code == 401


def test_refresh_issues_a_new_access_token(client):
    reg = client.post("/auth/register", json={"email": "a@b.com", "password": "hunter2pass"})
    refresh_token = reg.json()["refresh_token"]
    r = client.post("/auth/refresh", json={"refresh_token": refresh_token})
    assert r.status_code == 200
    assert r.json()["access_token"] != reg.json()["access_token"]


def test_access_token_cannot_be_used_as_a_refresh_token(client):
    reg = client.post("/auth/register", json={"email": "a@b.com", "password": "hunter2pass"})
    access_token = reg.json()["access_token"]
    r = client.post("/auth/refresh", json={"refresh_token": access_token})
    assert r.status_code == 401
