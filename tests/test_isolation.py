"""One venue must never see another venue's data, even if the API code forgets a filter."""

import os

import asyncpg
from conftest import API, VV, auth, create_venue, owner_login

OTHER = {
    **VV,
    "name": "Shanti Lawns",
    "phone": None,
    "website": None,
    "spaces": [{"name": "Main Lawn", "kind": "lawn"}],
    "owner": {"name": "Vikas", "phone": "9700000001"},
}


async def test_venues_cannot_see_each_other(client):
    await create_venue(client)
    await create_venue(client, OTHER)
    owner_a = await owner_login(client)
    owner_b = await owner_login(client, phone="9700000001", dev="vikas-phone")

    w = (
        await client.post(
            f"{API}/admin/workers", json={"employment_type": "full_time", "name": "Rahul", "phone": "9811122233"}, headers=auth(owner_a)
        )
    ).json()["worker"]

    assert (await client.get(f"{API}/admin/workers", headers=auth(owner_b))).json() == []
    assert (await client.get(f"{API}/admin/workers/{w['id']}", headers=auth(owner_b))).status_code == 404
    assert [s["name"] for s in (await client.get(f"{API}/admin/spaces", headers=auth(owner_b))).json()] == ["Main Lawn"]
    # Same phone can be a worker at another venue (separate account in v1).
    r = await client.post(
        f"{API}/admin/workers", json={"employment_type": "full_time", "name": "Rahul", "phone": "9811122233"}, headers=auth(owner_b)
    )
    assert r.status_code == 201 and r.json()["worker"]["code"].startswith("SL-")


async def test_database_blocks_rows_without_venue_context():
    """Direct SQL as the app role: no venue set -> no rows; wrong venue -> no rows; cannot write into another venue."""
    url = os.environ["DATABASE_URL"].replace("postgresql+asyncpg", "postgresql")
    ins = (
        "insert into tenants (id, slug, code_prefix, name, business_type, status, plan, timezone, brand_color, settings, created_at, updated_at) "
        "values (gen_random_uuid(), $1, $2, $1, 'x', 'active', 'trial', 'Asia/Kolkata', '#000000', '{}', now(), now()) returning id"
    )
    app = await asyncpg.connect(url)
    try:
        async with app.transaction():
            await app.execute("select set_config('app.system','on',true)")
            t1 = await app.fetchval(ins, "a", "AA")
            t2 = await app.fetchval(ins, "b", "BB")
            await app.execute("insert into departments (id, tenant_id, name, sort_order, is_active, created_at, updated_at) values (gen_random_uuid(), $1, 'Light', 0, true, now(), now())", t1)
        assert await app.fetchval("select count(*) from departments") == 0
        assert await app.fetchval("select count(*) from tenants") == 0
        async with app.transaction():
            await app.execute("select set_config('app.tenant_id', $1, true)", str(t2))
            assert await app.fetchval("select count(*) from departments") == 0
            try:
                await app.execute("insert into departments (id, tenant_id, name, sort_order, is_active, created_at, updated_at) values (gen_random_uuid(), $1, 'Sneaky', 0, true, now(), now())", t1)
                raised = False
            except asyncpg.exceptions.InsufficientPrivilegeError:
                raised = True
            assert raised
        async with app.transaction():
            await app.execute("select set_config('app.tenant_id', $1, true)", str(t1))
            assert await app.fetchval("select count(*) from departments") == 1
    finally:
        await app.close()
