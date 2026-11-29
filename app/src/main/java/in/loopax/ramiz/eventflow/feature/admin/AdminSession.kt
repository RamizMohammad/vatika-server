package `in`.loopax.ramiz.eventflow.feature.admin

import `in`.loopax.ramiz.eventflow.AppContainer
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.net.onOk
import `in`.loopax.ramiz.eventflow.feature.auth.AdminMeOut

/**
 * Who the admin is and what they may do (from GET /admin/me). Money is shown only with money.view,
 * as the design asks (A08 manager home shows no money). The API checks again on every call.
 */
object AdminSession {
    @Volatile
    var me: AdminMeOut? = null
        private set

    /** A10 bell: new updates for this person (refreshed when a tab bar is shown). */
    var unread: Int = 0

    val role: String get() = me?.role ?: "owner"
    fun can(perm: String): Boolean = me?.permissions?.contains(perm) == true

    val canSeeMoney: Boolean get() = can("money.view")
    val canEditMoney: Boolean get() = can("money.edit")
    val canCreate: Boolean get() = can("bookings.create")
    val canCancel: Boolean get() = can("bookings.cancel")

    suspend fun refresh(c: AppContainer): ApiResult<AdminMeOut> = apiCall { c.authFlowApi.adminMe() }.onOk { me = it }

    suspend fun ensure(c: AppContainer): AdminMeOut? = me ?: (refresh(c) as? ApiResult.Ok)?.value

    /** After PATCH /admin/me (A64) so names update without another call. */
    fun set(value: AdminMeOut) {
        me = value
    }

    fun clear() {
        me = null
    }
}
