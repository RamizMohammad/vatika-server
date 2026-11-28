"""Who can do what (screen 74).

Owner: everything, fixed.
Manager / Accountant: defaults below, changeable per venue (tenant.settings["role_permissions"])
and per person (user.permission_overrides). Some abilities stay owner-only.
"""

from enum import StrEnum


class Perm(StrEnum):
    bookings_view = "bookings.view"
    bookings_create = "bookings.create"
    bookings_cancel = "bookings.cancel"
    money_view = "money.view"
    money_edit = "money.edit"  # add costs and payments
    money_pay = "money.pay"  # pay vendors and staff
    reports_download = "reports.download"
    tasks_manage = "tasks.manage"
    workers_manage = "workers.manage"
    settings_manage = "settings.manage"
    staff_manage = "staff.manage"  # invite managers / accountants  (owner only)
    permissions_manage = "permissions.manage"  # (owner only)


OWNER_ONLY = {Perm.staff_manage, Perm.permissions_manage}

ROLE_DEFAULTS: dict[str, set[Perm]] = {
    "owner": set(Perm),
    "manager": {
        Perm.bookings_view,
        Perm.bookings_create,
        Perm.tasks_manage,
        Perm.workers_manage,
    },
    "accountant": {
        Perm.bookings_view,
        Perm.money_view,
        Perm.money_edit,
        Perm.money_pay,
        Perm.reports_download,
    },
}

EDITABLE_ROLES = ("manager", "accountant")


def role_permissions(role: str, tenant_settings: dict | None) -> set[Perm]:
    if role == "owner":
        return set(Perm)
    configured = (tenant_settings or {}).get("role_permissions", {}).get(role)
    base = {Perm(p) for p in configured if p in Perm._value2member_map_} if configured is not None else ROLE_DEFAULTS.get(role, set())
    return base - OWNER_ONLY


def effective_permissions(role: str, tenant_settings: dict | None, overrides: dict | None) -> set[Perm]:
    perms = role_permissions(role, tenant_settings)
    if role == "owner":
        return perms
    for key, allowed in (overrides or {}).items():
        if key not in Perm._value2member_map_ or Perm(key) in OWNER_ONLY:
            continue
        if allowed:
            perms.add(Perm(key))
        else:
            perms.discard(Perm(key))
    # Paying or editing money without seeing money makes no sense.
    if Perm.money_view not in perms:
        perms -= {Perm.money_edit, Perm.money_pay}
    return perms
