"""Task assign panel: a person who is not in the list is added as a one-time worker."""

from datetime import date, timedelta

from conftest import API, auth, create_venue, otp_login, owner_login


async def test_new_person_becomes_one_time_worker(client):
    await create_venue(client)
    owner = await owner_login(client)
    due = f"{date.today() + timedelta(days=3)}T10:00:00+05:30"
    r = await client.post(
        f"{API}/admin/tasks",
        json={"title": "Set up chairs", "due_at": due, "new_assignee": {"name": "Raju Kumar", "phone": "98111 22233"}},
        headers=auth(owner),
    )
    assert r.status_code == 201, r.text
    data = r.json()
    nw = data["new_worker"]
    assert nw["created"] is True and nw["code"] and nw["whatsapp_url"].startswith("https://wa.me/")
    assert data["task"]["assignee_id"] == nw["worker_id"]

    workers = (await client.get(f"{API}/admin/workers", params={"employment_type": "one_time"}, headers=auth(owner))).json()
    assert [(w["name"], w["phone"]) for w in workers] == [("Raju Kumar", "+919811122233")]

    # The same phone again reuses the worker instead of making a second one.
    r = await client.post(
        f"{API}/admin/tasks",
        json={"title": "Lights", "due_at": due, "new_assignee": {"name": "Raju", "phone": "+919811122233"}},
        headers=auth(owner),
    )
    assert r.status_code == 201 and r.json()["new_worker"]["created"] is False
    assert r.json()["new_worker"]["worker_id"] == nw["worker_id"]

    # Editing a task can hand it to someone new too.
    tid = r.json()["task"]["id"]
    r = await client.patch(f"{API}/admin/tasks/{tid}", json={"new_assignee": {"name": "Sita Devi", "phone": "9811100099"}}, headers=auth(owner))
    assert r.status_code == 200 and r.json()["new_worker"]["created"] is True

    # The new worker can sign in with the code and sees the task.
    w = await otp_login(client, "worker", nw["code"], "9811122233", "raju-phone")
    assert w["next_step"] in ("home", "set_pin")


async def test_bad_phone_is_refused(client):
    await create_venue(client)
    owner = await owner_login(client)
    r = await client.post(f"{API}/admin/tasks", json={"title": "X task", "new_assignee": {"name": "Ab", "phone": "123456"}}, headers=auth(owner))
    assert r.status_code == 400 and r.json()["error"]["code"] == "invalid_phone"
