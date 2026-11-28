"""Phase 3 flows end to end: venue -> owner -> staff -> workers -> client."""

from datetime import date, timedelta

from conftest import API, auth, create_venue, device, otp_login, owner_login, platform_token, png_bytes


async def test_platform_creates_venue_with_brand_and_invite(client):
    tok = await platform_token(client)
    r = await client.get(f"{API}/platform/color-check", params={"color": "#9B1C3F"}, headers=auth(tok))
    assert r.json()["on_brand_text"] == "#FFFFFF" and r.json()["easy_to_read"] is True

    created = await create_venue(client)
    t = created["tenant"]
    assert t["slug"] == "vrindavan-vatika" and t["code_prefix"] == "VV"
    assert t["brand_color"] == "#9B1C3F" and t["owner_status"] == "invited"
    assert "Continue as Admin" in created["owner_invite"]["message"]
    assert created["owner_invite"]["whatsapp_url"].startswith("https://wa.me/919876543210?text=")

    r = await client.put(
        f"{API}/platform/tenants/{t['id']}/logo", files={"file": ("logo.png", png_bytes(), "image/png")}, headers=auth(tok)
    )
    assert r.status_code == 200, r.text
    r = await client.get(f"{API}/public/venues/vrindavan-vatika")
    assert r.status_code == 200 and r.json()["logo_url"]
    r = await client.get(f"{API}/public/venues/vrindavan-vatika/logo")
    assert r.status_code == 200 and r.headers["content-type"] == "image/png"

    r = await client.put(
        f"{API}/platform/tenants/{t['id']}/logo", files={"file": ("x.svg", b"<svg></svg>", "image/svg+xml")}, headers=auth(tok)
    )
    assert r.json()["error"]["code"] == "not_an_image"


async def test_owner_invite_otp_setup_then_password(client):
    await create_venue(client)
    r = await client.post(f"{API}/auth/admin/otp/request", json={"identifier": "+91 98765 43210"})
    otp = r.json()
    assert otp["channel"] == "whatsapp" and otp["sent_to"].endswith("10")
    r = await client.post(
        f"{API}/auth/admin/otp/verify", json={"challenge_id": otp["challenge_id"], "code": otp["dev_code"], "device": device()}
    )
    data = r.json()
    assert data["next_step"] == "setup_profile" and data["tokens"]["scope"] == "setup"
    assert data["venue"]["brand_color"] == "#9B1C3F"
    setup = data["tokens"]["access_token"]

    # Setup token only opens /me and /setup.
    assert (await client.get(f"{API}/admin/me", headers=auth(setup))).json()["setup_complete"] is False
    assert (await client.get(f"{API}/admin/workers", headers=auth(setup))).json()["error"]["code"] == "finish_setup"

    r = await client.post(
        f"{API}/auth/admin/setup",
        json={"name": "Anil Kumar", "display_name": "Anil ji", "password": "anil-password-1", "device": device()},
        headers=auth(setup),
    )
    assert r.status_code == 200 and r.json()["next_step"] == "home"
    me = (await client.get(f"{API}/admin/me", headers=auth(r.json()["tokens"]["access_token"]))).json()
    assert me["role"] == "owner" and "staff.manage" in me["permissions"]

    r = await client.post(
        f"{API}/auth/admin/password-login",
        json={"identifier": "anil@example.com", "password": "anil-password-1", "device": device("tablet")},
    )
    assert r.status_code == 200 and r.json()["name"] == "Anil ji"
    r = await client.post(
        f"{API}/auth/admin/password-login", json={"identifier": "anil@example.com", "password": "nope-nope", "device": device()}
    )
    assert r.json()["error"]["code"] == "wrong_password"

    # Defaults: 7 departments, 3 spaces.
    tok = r = await owner_login(client)
    assert len((await client.get(f"{API}/admin/departments", headers=auth(tok))).json()) == 7
    assert len((await client.get(f"{API}/admin/spaces", headers=auth(tok))).json()) == 3


async def test_otp_wrong_tries_are_counted(client):
    await create_venue(client)
    otp = (await client.post(f"{API}/auth/admin/otp/request", json={"identifier": "9876543210"})).json()
    for _ in range(5):
        r = await client.post(
            f"{API}/auth/admin/otp/verify", json={"challenge_id": otp["challenge_id"], "code": "000000", "device": device()}
        )
    assert r.json()["error"]["code"] == "otp_invalid" and r.json()["error"]["attempts_left"] == 0
    r = await client.post(
        f"{API}/auth/admin/otp/verify", json={"challenge_id": otp["challenge_id"], "code": otp["dev_code"], "device": device()}
    )
    assert r.json()["error"]["code"] == "otp_attempts"


async def test_accountant_invite_and_permissions(client):
    await create_venue(client)
    owner = await owner_login(client)
    r = await client.post(
        f"{API}/admin/staff", json={"role": "accountant", "name": "Sunita Rao", "phone": "9123456780"}, headers=auth(owner)
    )
    assert r.status_code == 201, r.text
    assert "Accountant" in r.json()["invite"]["message"]

    acc = await owner_login(client, phone="9123456780", dev="sunita-phone", password="sunita-pass-1")
    me = (await client.get(f"{API}/admin/me", headers=auth(acc))).json()
    assert me["role"] == "accountant" and "money.pay" in me["permissions"] and "workers.manage" not in me["permissions"]
    assert (await client.get(f"{API}/admin/workers", headers=auth(acc))).status_code == 403
    assert (await client.get(f"{API}/admin/staff", headers=auth(acc))).status_code == 403

    # Owner gives managers money access for the whole venue.
    r = await client.put(
        f"{API}/admin/settings/permissions",
        json={"manager": ["bookings.view", "bookings.create", "money.view", "staff.manage"], "accountant": ["money.view"]},
        headers=auth(owner),
    )
    assert r.status_code == 200
    assert "staff.manage" not in r.json()["roles"]["manager"]  # owner-only stays owner-only
    me = (await client.get(f"{API}/admin/me", headers=auth(acc))).json()
    assert me["permissions"] == ["money.view"]


async def test_full_time_worker_code_photo_pin(client):
    await create_venue(client)
    owner = await owner_login(client)
    depts = (await client.get(f"{API}/admin/departments", headers=auth(owner))).json()
    flower = next(d for d in depts if d["name"] == "Flower Decoration")
    r = await client.post(
        f"{API}/admin/workers",
        json={"employment_type": "full_time", "name": "Rahul Kumar", "phone": "9811122233", "department_id": flower["id"], "pay_amount": 12000, "pay_unit": "per_month"},
        headers=auth(owner),
    )
    assert r.status_code == 201, r.text
    w = r.json()["worker"]
    assert w["code"].startswith("VV-") and w["department_name"] == "Flower Decoration"
    assert w["code"] in r.json()["invite"]["message"] and "Continue as Worker" in r.json()["invite"]["message"]

    r = await client.post(f"{API}/auth/worker/otp/request", json={"code": w["code"], "phone": "9000000001"})
    assert r.json()["error"]["code"] == "phone_mismatch"
    r = await client.post(f"{API}/auth/worker/otp/request", json={"code": "VV-0000", "phone": "9811122233"})
    assert r.json()["error"]["code"] == "code_not_found"

    login = await otp_login(client, "worker", w["code"].lower(), "9811122233", "rahul-phone")
    assert login["next_step"] == "register_photo"
    tok = login["tokens"]["access_token"]

    r = await client.put(f"{API}/worker/me/photo", data={"consent": "false"}, files={"file": ("me.jpg", png_bytes(), "image/png")}, headers=auth(tok))
    assert r.json()["error"]["code"] == "consent_needed"
    r = await client.put(f"{API}/worker/me/photo", data={"consent": "true"}, files={"file": ("me.png", png_bytes(), "image/png")}, headers=auth(tok))
    assert r.status_code == 200 and r.json()["next_step"] == "set_pin"
    assert (await client.get(f"{API}/admin/workers/{w['id']}/photo", headers=auth(owner))).headers["content-type"] == "image/jpeg"

    assert (await client.put(f"{API}/worker/me/pin", json={"pin": "1234"}, headers=auth(tok))).json()["error"]["code"] == "pin_too_easy"
    r = await client.put(f"{API}/worker/me/pin", json={"pin": "4826"}, headers=auth(tok))
    assert r.json()["next_step"] == "home"

    # PIN login only on the verified phone.
    r = await client.post(f"{API}/auth/worker/pin-login", json={"code": w["code"], "pin": "4826", "device_id": device("other")["device_id"]})
    assert r.json()["error"]["code"] == "new_phone"
    r = await client.post(f"{API}/auth/worker/pin-login", json={"code": w["code"], "pin": "4826", "device_id": device("rahul-phone")["device_id"]})
    assert r.status_code == 200 and r.json()["next_step"] == "home"
    for _ in range(5):
        r = await client.post(f"{API}/auth/worker/pin-login", json={"code": w["code"], "pin": "1111", "device_id": device("rahul-phone")["device_id"]})
    assert r.json()["error"]["code"] == "pin_locked"

    # OTP on a new phone signs the old phone out.
    old_refresh = login["tokens"]["refresh_token"]
    await otp_login(client, "worker", w["code"], "9811122233", "rahul-new-phone")
    r = await client.post(f"{API}/auth/refresh", json={"refresh_token": old_refresh, "device_id": device("rahul-phone")["device_id"]})
    assert r.status_code == 401


async def test_one_time_worker_code_ends(client):
    await create_venue(client)
    owner = await owner_login(client)
    today = date.today()
    b = (
        await client.post(
            f"{API}/admin/bookings",
            json={"title": "Sharma Family Wedding", "customer_name": "Pooja Sharma", "customer_phone": "9876500011", "start_date": str(today), "end_date": str(today + timedelta(days=2))},
            headers=auth(owner),
        )
    ).json()
    r = await client.post(
        f"{API}/admin/workers",
        json={"employment_type": "one_time", "name": "Suresh", "phone": "9811100044", "booking_id": b["id"], "pay_amount": 800, "pay_unit": "per_day"},
        headers=auth(owner),
    )
    w = r.json()["worker"]
    assert "works till" in r.json()["invite"]["message"]
    login = await otp_login(client, "worker", w["code"], "9811100044", "suresh-phone")
    assert login["next_step"] == "set_pin"  # no photo needed for one-time
    tok = login["tokens"]["access_token"]
    assert (await client.get(f"{API}/worker/me", headers=auth(tok))).status_code == 200

    r = await client.post(
        f"{API}/admin/workers", json={"employment_type": "one_time", "name": "No Dates", "phone": "9811100055"}, headers=auth(owner)
    )
    assert r.status_code == 422

    # Move the end date into the past: code and existing token stop working.
    r = await client.patch(f"{API}/admin/workers/{w['id']}", json={"valid_until_date": str(today - timedelta(days=1))}, headers=auth(owner))
    assert r.json()["is_expired"] is True
    assert (await client.get(f"{API}/worker/me", headers=auth(tok))).json()["error"]["code"] == "code_ended"
    r = await client.post(f"{API}/auth/worker/otp/request", json={"code": w["code"], "phone": "9811100044"})
    assert r.json()["error"]["code"] == "code_ended"
    assert w["id"] not in [x["id"] for x in (await client.get(f"{API}/admin/workers", headers=auth(owner))).json()]


async def test_client_code_flow(client):
    await create_venue(client)
    owner = await owner_login(client)
    b = (
        await client.post(
            f"{API}/admin/bookings",
            json={"title": "Sharma Family Wedding", "customer_name": "Pooja Sharma", "customer_phone": "9876500011", "status": "confirmed", "start_date": "2027-02-14", "end_date": "2027-02-16"},
            headers=auth(owner),
        )
    ).json()
    assert b["ref"] == "VV-2027-001" and b["client_code"].startswith("VVC-")
    assert b["client_code_expires_at"].startswith("2027-03-18")  # 30 days after the last event

    r = await client.post(f"{API}/admin/bookings/{b['id']}/contacts", json={"name": "Rakesh Sharma", "phone": "9811122334"}, headers=auth(owner))
    access = r.json()
    assert len(access["contacts"]) == 2 and b["client_code"] in access["invite"]["message"]

    r = await client.post(f"{API}/auth/client/otp/request", json={"code": b["client_code"], "phone": "9000000002"})
    assert r.json()["error"]["code"] == "phone_not_on_booking"
    login = await otp_login(client, "client", b["client_code"], "9811122334", "rakesh-phone")
    me = (await client.get(f"{API}/client/me", headers=auth(login["tokens"]["access_token"]))).json()
    assert me["title"] == "Sharma Family Wedding" and me["my_name"] == "Rakesh Sharma"

    # New code: old sessions end, old code stops.
    old_code = b["client_code"]
    r = await client.post(f"{API}/admin/bookings/{b['id']}/client-code/new", headers=auth(owner))
    assert r.json()["client_code"] != old_code
    r = await client.post(f"{API}/auth/refresh", json={"refresh_token": login["tokens"]["refresh_token"], "device_id": device("rakesh-phone")["device_id"]})
    assert r.status_code == 401
    r = await client.post(f"{API}/auth/client/otp/request", json={"code": old_code, "phone": "9811122334"})
    assert r.json()["error"]["code"] == "code_not_found"


async def test_refresh_rotates(client):
    await create_venue(client)
    otp = (await client.post(f"{API}/auth/admin/otp/request", json={"identifier": "9876543210"})).json()
    await owner_login(client)
    r = await client.post(f"{API}/auth/admin/password-login", json={"identifier": "9876543210", "password": "anil-password-1", "device": device()})
    refresh = r.json()["tokens"]["refresh_token"]
    r1 = await client.post(f"{API}/auth/refresh", json={"refresh_token": refresh, "device_id": device()["device_id"]})
    assert r1.status_code == 200
    r2 = await client.post(f"{API}/auth/refresh", json={"refresh_token": refresh, "device_id": device()["device_id"]})
    assert r2.status_code == 401
    r3 = await client.post(f"{API}/auth/refresh", json={"refresh_token": r1.json()["refresh_token"], "device_id": "someone-elses-phone"})
    assert r3.json()["error"]["code"] == "wrong_device"
    assert otp  # first OTP request also worked
