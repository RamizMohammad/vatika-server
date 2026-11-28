"""Phase 4: events, clash checks, rooms, calendar, bill, payments, PDFs, enquiries."""

import os
from datetime import date, datetime, timedelta
from decimal import Decimal
from zoneinfo import ZoneInfo

import asyncpg
from conftest import API, auth, create_venue, device, otp_login, owner_login

from app.services.billing import amount_in_words, financial_year, inr

FY = financial_year(datetime.now(ZoneInfo("Asia/Kolkata")).date())
D1 = date.today() + timedelta(days=60)


def d(n: int) -> str:
    return str(D1 + timedelta(days=n))


async def setup(client):
    await create_venue(client)
    owner = await owner_login(client)
    spaces = {s["name"]: s["id"] for s in (await client.get(f"{API}/admin/spaces", headers=auth(owner))).json()}
    return owner, spaces


def wedding(spaces, **extra):
    body = {
        "title": "Sharma Family Wedding",
        "customer_name": "Pooja Sharma",
        "customer_phone": "9876500011",
        "status": "confirmed",
        "events": [
            {"title": "Mehendi", "event_type": "mehendi", "event_date": d(0), "start_time": "16:00", "end_time": "21:00", "guests": 300, "space_ids": [spaces["Banquet Hall"]]},
            {"title": "Wedding", "event_type": "wedding", "event_date": d(1), "start_time": "19:00", "end_time": "02:00", "guests": 1200, "space_ids": [spaces["Wedding Lawn"]]},
        ],
        "rooms": [{"space_id": spaces["Guest Rooms"], "check_in": d(0), "check_out": d(2), "rooms": 8}],
    }
    body.update(extra)
    return body


async def test_booking_with_events_rooms_and_dates(client):
    owner, spaces = await setup(client)
    r = await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))
    assert r.status_code == 201, r.text
    b = r.json()
    assert [e["title"] for e in b["events"]] == ["Mehendi", "Wedding"]
    assert b["events"][1]["spaces"][0]["name"] == "Wedding Lawn"
    # wedding ends 02:00 next day; rooms check out on day 2
    assert b["start_date"] == d(0) and b["end_date"] == d(2)
    assert b["client_code_expires_at"].startswith(str(D1 + timedelta(days=32)))
    assert b["rooms"][0]["nights"] == 2 and b["hold_until"] is None


async def test_clashes_buffer_cancel_and_lapsed_hold(client):
    owner, spaces = await setup(client)
    first = (await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))).json()

    other = {
        "title": "Gupta Reception",
        "customer_name": "Gupta",
        "customer_phone": "9876500022",
        # 21:30 is inside the 60 min buffer after Mehendi ends at 21:00
        "events": [{"title": "Reception", "event_date": d(0), "start_time": "21:30", "end_time": "23:30", "space_ids": [spaces["Banquet Hall"]]}],
    }
    r = await client.post(f"{API}/admin/bookings", json=other, headers=auth(owner))
    assert r.status_code == 409 and r.json()["error"]["code"] == "space_clash"
    assert r.json()["error"]["clashes"][0]["booking_ref"] == first["ref"]

    other["events"][0]["start_time"] = "22:00"  # exactly one hour later is fine
    r = await client.post(f"{API}/admin/bookings", json=other, headers=auth(owner))
    assert r.status_code == 201, r.text
    gupta = r.json()
    assert gupta["status"] == "tentative" and gupta["hold_until"]

    # Over the wedding on the lawn: blocked until the wedding is cancelled.
    lawn = {**other, "customer_phone": "9876500033", "events": [{"title": "Party", "event_date": d(1), "start_time": "20:00", "end_time": "23:00", "space_ids": [spaces["Wedding Lawn"]]}]}
    assert (await client.post(f"{API}/admin/bookings", json=lawn, headers=auth(owner))).status_code == 409
    await client.patch(f"{API}/admin/bookings/{first['id']}", json={"status": "cancelled"}, headers=auth(owner))
    party = await client.post(f"{API}/admin/bookings", json=lawn, headers=auth(owner))
    assert party.status_code == 201

    # A tentative hold that ran out frees the dates; confirming it later re-checks.
    conn = await asyncpg.connect(os.environ["MIGRATION_DATABASE_URL"].replace("+asyncpg", ""))
    await conn.execute("select set_config('app.system','on',false)")
    await conn.execute("update bookings set hold_until = now() - interval '1 day' where id = $1", party.json()["id"])
    await conn.close()
    again = {**lawn, "customer_phone": "9876500044", "status": "confirmed"}
    assert (await client.post(f"{API}/admin/bookings", json=again, headers=auth(owner))).status_code == 201
    r = await client.patch(f"{API}/admin/bookings/{party.json()['id']}", json={"status": "confirmed"}, headers=auth(owner))
    assert r.json()["error"]["code"] == "space_clash"


async def test_same_booking_events_and_edits(client):
    owner, spaces = await setup(client)
    b = (await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))).json()
    hall = spaces["Banquet Hall"]
    r = await client.post(
        f"{API}/admin/bookings/{b['id']}/events",
        json={"title": "Sangeet", "event_date": d(0), "start_time": "18:00", "end_time": "22:00", "space_ids": [hall]},
        headers=auth(owner),
    )
    assert r.json()["error"]["code"] == "space_clash"  # same hall as Mehendi
    r = await client.post(
        f"{API}/admin/bookings/{b['id']}/events",
        json={"title": "Haldi", "event_date": d(1), "start_time": "09:00", "end_time": "12:00", "space_ids": [hall]},
        headers=auth(owner),
    )
    assert r.status_code == 201 and len(r.json()["events"]) == 3
    haldi = next(e for e in r.json()["events"] if e["title"] == "Haldi")
    r = await client.patch(f"{API}/admin/bookings/{b['id']}/events/{haldi['id']}", json={"start_time": "10:00", "guests": 150}, headers=auth(owner))
    haldi = next(e for e in r.json()["events"] if e["title"] == "Haldi")
    assert haldi["start_time"] == "10:00:00" and haldi["guests"] == 150

    # Rooms removed and wedding deleted: dates shrink to the Mehendi + Haldi days.
    await client.delete(f"{API}/admin/bookings/{b['id']}/rooms/{b['rooms'][0]['id']}", headers=auth(owner))
    wed = next(e for e in b["events"] if e["title"] == "Wedding")
    r = await client.delete(f"{API}/admin/bookings/{b['id']}/events/{wed['id']}", headers=auth(owner))
    assert r.json()["end_date"] == d(1)


async def test_rooms_are_counted_stock(client):
    owner, spaces = await setup(client)
    await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))  # 8 of 12 rooms
    body = {
        "title": "Family stay",
        "customer_name": "Verma",
        "customer_phone": "9876500055",
        "rooms": [{"space_id": spaces["Guest Rooms"], "check_in": d(1), "check_out": d(3), "rooms": 5}],
    }
    r = await client.post(f"{API}/admin/bookings", json=body, headers=auth(owner))
    assert r.status_code == 409 and r.json()["error"]["code"] == "rooms_full"
    assert r.json()["error"]["nights"] == [{"date": d(1), "free": 4}]
    body["rooms"][0]["rooms"] = 4
    assert (await client.post(f"{API}/admin/bookings", json=body, headers=auth(owner))).status_code == 201

    cal = (await client.get(f"{API}/admin/availability", params={"start": d(0), "end": d(3)}, headers=auth(owner))).json()
    nights = {day["date"]: day["rooms"][0] for day in cal["days"]}
    assert nights[d(1)]["booked"] == 12 and nights[d(1)]["free"] == 0 and nights[d(2)]["booked"] == 4
    day1 = next(x for x in cal["days"] if x["date"] == d(1))
    day2 = next(x for x in cal["days"] if x["date"] == d(2))
    assert any(s["event_title"] == "Wedding" for s in day1["slots"])
    assert any(s["event_title"] == "Wedding" for s in day2["slots"])  # runs past midnight

    r = await client.get(
        f"{API}/admin/availability/check",
        params={"event_date": d(1), "start_time": "10:00", "end_time": "14:00", "space_ids": [spaces["Wedding Lawn"]]},
        headers=auth(owner),
    )
    assert r.json()["free"] is True


async def test_bill_payments_receipts_and_pdfs(client):
    owner, spaces = await setup(client)
    b = (await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))).json()
    mehendi, wed = b["events"][0]["id"], b["events"][1]["id"]
    items = [
        {"event_id": mehendi, "category": "space", "description": "Banquet Hall", "unit_price": "150000"},
        {"event_id": mehendi, "category": "catering", "description": "Veg dinner", "quantity": "300", "unit": "plate", "unit_price": "650"},
        {"event_id": wed, "category": "space", "description": "Wedding Lawn", "unit_price": "300000"},
        {"category": "rooms", "description": "Guest rooms", "quantity": "16", "unit": "room-night", "unit_price": "2500"},
    ]
    for it in items:
        r = await client.post(f"{API}/admin/bookings/{b['id']}/items", json=it, headers=auth(owner))
        assert r.status_code == 201, r.text
    bill = (await client.get(f"{API}/admin/bookings/{b['id']}/bill", headers=auth(owner))).json()
    assert [g["title"] for g in bill["groups"]] == ["Mehendi", "Wedding", "General"]
    assert Decimal(bill["totals"]["total"]) == Decimal("685000")  # 150000 + 195000 + 300000 + 40000

    r = await client.put(f"{API}/admin/bookings/{b['id']}/discount", json={"discount_amount": "5000"}, headers=auth(owner))
    assert Decimal(r.json()["totals"]["total"]) == Decimal("680000")

    r = await client.post(f"{API}/admin/bookings/{b['id']}/payments", json={"amount": "200000", "method": "upi"}, headers=auth(owner))
    assert r.json()["error"]["code"] == "reference_needed"
    r = await client.post(
        f"{API}/admin/bookings/{b['id']}/payments", json={"amount": "200000", "method": "upi", "reference": "UPI88213", "kind": "advance"}, headers=auth(owner)
    )
    assert r.status_code == 201, r.text
    paid = r.json()
    assert paid["payment"]["receipt_no"] == f"VV/RCP/{FY}/001"
    assert Decimal(paid["totals"]["balance"]) == Decimal("480000")
    assert "₹2,00,000" in paid["receipt"]["message"] and paid["receipt"]["whatsapp_url"].startswith("https://wa.me/919876500011")
    cash = (await client.post(f"{API}/admin/bookings/{b['id']}/payments", json={"amount": "50000", "method": "cash"}, headers=auth(owner))).json()
    assert cash["payment"]["receipt_no"] == f"VV/RCP/{FY}/002"

    r = await client.post(f"{API}/admin/bookings/{b['id']}/payments/{cash['payment']['id']}/void", json={"reason": "Typed twice"}, headers=auth(owner))
    assert Decimal(r.json()["totals"]["balance"]) == Decimal("480000")
    r = await client.post(f"{API}/admin/bookings/{b['id']}/payments", json={"amount": "999999", "method": "cash", "kind": "refund"}, headers=auth(owner))
    assert r.json()["error"]["code"] == "refund_too_big"

    # PDFs
    inv = await client.get(f"{API}/admin/bookings/{b['id']}/invoice.pdf", headers=auth(owner))
    assert inv.status_code == 200 and inv.content.startswith(b"%PDF")
    detail = (await client.get(f"{API}/admin/bookings/{b['id']}", headers=auth(owner))).json()
    assert detail["invoice_no"] == f"VV/INV/{FY}/001"
    await client.get(f"{API}/admin/bookings/{b['id']}/invoice.pdf", headers=auth(owner))
    assert (await client.get(f"{API}/admin/bookings/{b['id']}", headers=auth(owner))).json()["invoice_no"] == f"VV/INV/{FY}/001"
    rc = await client.get(f"{API}/admin/bookings/{b['id']}/payments/{paid['payment']['id']}/receipt.pdf", headers=auth(owner))
    assert rc.content.startswith(b"%PDF")
    conf = await client.get(f"{API}/admin/bookings/{b['id']}/confirmation.pdf", headers=auth(owner))
    assert conf.content.startswith(b"%PDF")

    # WhatsApp link opens the PDF without signing in; a changed token does not.
    share = (await client.get(f"{API}/admin/bookings/{b['id']}/share/invoice", headers=auth(owner))).json()
    url = share["message"].split(": ")[-1].strip()
    path = url.split("/api/v1")[1]
    pub = await client.get(f"{API}{path}")
    assert pub.status_code == 200 and pub.content.startswith(b"%PDF")
    assert (await client.get(f"{API}{path[:-8]}xx.pdf")).status_code == 404


async def test_money_permissions_and_gst(client):
    owner, spaces = await setup(client)
    b = (await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))).json()
    await client.post(f"{API}/admin/staff", json={"role": "manager", "name": "Rajesh", "phone": "9123400001"}, headers=auth(owner))
    mgr = await owner_login(client, phone="9123400001", dev="rajesh-phone", password="rajesh-pass-1")
    assert (await client.get(f"{API}/admin/bookings/{b['id']}/bill", headers=auth(mgr))).status_code == 403
    assert (await client.get(f"{API}/admin/bookings/{b['id']}/share/invoice", headers=auth(mgr))).status_code == 403
    assert (await client.get(f"{API}/admin/bookings/{b['id']}/confirmation.pdf", headers=auth(mgr))).status_code == 200

    s = (await client.get(f"{API}/admin/settings/venue", headers=auth(owner))).json()
    await client.put(f"{API}/admin/settings/venue", json={**s, "gst_enabled": True, "default_tax_rate": "18"}, headers=auth(owner))
    item = (await client.post(f"{API}/admin/bookings/{b['id']}/items", json={"description": "Decoration", "unit_price": "100000"}, headers=auth(owner))).json()
    assert Decimal(item["tax_rate"]) == 18 and Decimal(item["tax"]) == Decimal("18000")
    bill = (await client.get(f"{API}/admin/bookings/{b['id']}/bill", headers=auth(owner))).json()
    assert bill["gst_enabled"] and Decimal(bill["totals"]["total"]) == Decimal("118000")
    inv = await client.get(f"{API}/admin/bookings/{b['id']}/invoice.pdf", headers=auth(owner))
    assert inv.content.startswith(b"%PDF")


async def test_client_sees_bill_only_when_shared(client):
    owner, spaces = await setup(client)
    b = (await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))).json()
    await client.post(f"{API}/admin/bookings/{b['id']}/items", json={"description": "Package", "unit_price": "500000"}, headers=auth(owner))
    await client.post(f"{API}/admin/bookings/{b['id']}/payments", json={"amount": "100000", "method": "cash"}, headers=auth(owner))
    login = await otp_login(client, "client", b["client_code"], "9876500011", "pooja-phone")
    tok = login["tokens"]["access_token"]
    bill = (await client.get(f"{API}/client/bill", headers=auth(tok))).json()
    assert Decimal(bill["totals"]["balance"]) == Decimal("400000") and len(bill["receipt_urls"]) == 1
    await client.patch(f"{API}/admin/bookings/{b['id']}", json={"show_payments_to_client": False}, headers=auth(owner))
    assert (await client.get(f"{API}/client/bill", headers=auth(tok))).json()["error"]["code"] == "not_shared"


async def test_website_enquiry_inbox_and_convert(client):
    owner, spaces = await setup(client)
    await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))
    form = {"name": "Ritika Singh", "phone": "9811177788", "occasion": "Wedding", "event_date": d(1), "guests": 800, "space_pref": "Wedding Lawn", "message": "Lawn with rooms"}
    r = await client.post(f"{API}/public/venues/vrindavan-vatika/enquiries", json=form)
    assert r.status_code == 201 and r.json()["ok"]
    assert (await client.post(f"{API}/public/venues/vrindavan-vatika/enquiries", json={**form, "website": "spam"})).json() == {"ok": True}
    for _ in range(2):
        await client.post(f"{API}/public/venues/vrindavan-vatika/enquiries", json=form)
    assert (await client.post(f"{API}/public/venues/vrindavan-vatika/enquiries", json=form)).status_code == 429

    inbox = (await client.get(f"{API}/admin/enquiries", params={"status": "new"}, headers=auth(owner))).json()
    e = inbox[0]
    assert e["source"] == "website" and "Wedding Lawn" in e["booked_spaces"] and "Banquet Hall" in e["free_spaces"]
    assert e["whatsapp_url"].startswith("https://wa.me/919811177788")
    assert (await client.get(f"{API}/admin/enquiries/summary", headers=auth(owner))).json()["new"] == 3

    r = await client.post(f"{API}/admin/enquiries/{e['id']}/notes", json={"text": "Called, will visit Sunday"}, headers=auth(owner))
    assert r.json()["notes"][0]["author_name"] == "Anil ji"
    r = await client.patch(f"{API}/admin/enquiries/{inbox[1]['id']}", json={"status": "lost"}, headers=auth(owner))
    assert r.json()["error"]["code"] == "reason_needed"

    r = await client.post(f"{API}/admin/enquiries/{e['id']}/convert", json={}, headers=auth(owner))
    assert r.status_code == 201, r.text
    booking = r.json()
    assert booking["customer_name"] == "Ritika Singh" and booking["status"] == "tentative" and booking["start_date"] == d(1)
    assert (await client.get(f"{API}/admin/enquiries/{e['id']}", headers=auth(owner))).json()["status"] == "booked"


async def test_one_time_worker_follows_booking_dates(client):
    owner, spaces = await setup(client)
    b = (await client.post(f"{API}/admin/bookings", json=wedding(spaces), headers=auth(owner))).json()
    w = (
        await client.post(
            f"{API}/admin/workers", json={"employment_type": "one_time", "name": "Suresh", "phone": "9811100044", "booking_id": b["id"]}, headers=auth(owner)
        )
    ).json()["worker"]
    assert w["valid_until"].startswith(d(2))
    await client.post(
        f"{API}/admin/bookings/{b['id']}/events",
        json={"title": "Reception", "event_date": d(4), "start_time": "19:00", "end_time": "23:00", "space_ids": [spaces["Banquet Hall"]]},
        headers=auth(owner),
    )
    assert (await client.get(f"{API}/admin/workers/{w['id']}", headers=auth(owner))).json()["valid_until"].startswith(d(4))
    login = await otp_login(client, "worker", w["code"], "9811100044", "suresh")
    assert login["next_step"] == "set_pin"
    _ = device


def test_indian_formatting():
    assert inr(Decimal("1850000")) == "₹18,50,000"
    assert inr(Decimal("999")) == "₹999"
    assert inr(Decimal("100000.5")) == "₹1,00,000.50"
    assert inr(Decimal("12345678901")) == "₹12,34,56,78,901"
    assert amount_in_words(Decimal("205000.50")) == "Rupees Two Lakh Five Thousand and Fifty Paise Only"
    assert amount_in_words(Decimal("18500000")) == "Rupees One Crore Eighty Five Lakh Only"
    assert financial_year(date(2027, 3, 31)) == "2026-27" and financial_year(date(2027, 4, 1)) == "2027-28"
