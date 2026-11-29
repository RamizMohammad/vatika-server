package `in`.loopax.ramiz.eventflow.feature.admin

import `in`.loopax.ramiz.eventflow.core.net.BrandingOut
import `in`.loopax.ramiz.eventflow.core.net.ShareOut
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/* Phase 5: people (A47-A51), venue settings (A54-A57, A60, A61, A63) and my profile (A64). */

// ---------------------------------------------------------------- workers

@Serializable
data class WorkerOut(
    val id: String,
    val code: String,
    @SerialName("employment_type") val employmentType: String,
    val status: String,
    val name: String,
    val phone: String,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("department_name") val departmentName: String? = null,
    @SerialName("job_title") val jobTitle: String? = null,
    @SerialName("is_outside_vendor") val isOutsideVendor: Boolean = false,
    @SerialName("vendor_name") val vendorName: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("pay_amount") val payAmount: String? = null,
    @SerialName("pay_unit") val payUnit: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    @SerialName("has_pin") val hasPin: Boolean = false,
    @SerialName("is_expired") val isExpired: Boolean = false,
    @SerialName("last_login_at") val lastLoginAt: String? = null,
    @SerialName("device_name") val deviceName: String? = null,
) {
    val oneTime: Boolean get() = employmentType == "one_time"
}

@Serializable
data class WorkerCreate(
    @SerialName("employment_type") val employmentType: String,
    val name: String,
    val phone: String,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("job_title") val jobTitle: String? = null,
    @SerialName("is_outside_vendor") val isOutsideVendor: Boolean = false,
    @SerialName("vendor_name") val vendorName: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("valid_until_date") val validUntilDate: String? = null,
    @SerialName("pay_amount") val payAmount: String? = null,
    @SerialName("pay_unit") val payUnit: String? = null,
)

@Serializable
data class WorkerPatch(
    val name: String? = null,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("job_title") val jobTitle: String? = null,
    @SerialName("is_outside_vendor") val isOutsideVendor: Boolean? = null,
    @SerialName("vendor_name") val vendorName: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("valid_until_date") val validUntilDate: String? = null,
    @SerialName("pay_amount") val payAmount: String? = null,
    @SerialName("pay_unit") val payUnit: String? = null,
    val status: String? = null,
)

@Serializable
data class WorkerCreated(val worker: WorkerOut, val invite: ShareOut)

// ---------------------------------------------------------------- staff

@Serializable
data class StaffOut(
    val id: String,
    val role: String,
    val status: String,
    val name: String,
    @SerialName("display_name") val displayName: String? = null,
    val phone: String? = null,
    val email: String? = null,
    @SerialName("permission_overrides") val overrides: JsonObject = JsonObject(emptyMap()),
    @SerialName("last_login_at") val lastLoginAt: String? = null,
)

@Serializable
data class StaffInvite(
    val role: String,
    val name: String,
    val phone: String,
    val email: String? = null,
    @SerialName("permission_overrides") val overrides: Map<String, Boolean> = emptyMap(),
)

@Serializable
data class StaffPatch(
    val role: String? = null,
    @SerialName("permission_overrides") val overrides: Map<String, Boolean>? = null,
    val status: String? = null,
)

@Serializable
data class StaffInvited(val staff: StaffOut, val invite: ShareOut)

// ---------------------------------------------------------------- departments and spaces

@Serializable
data class DepartmentOut(
    val id: String,
    val name: String,
    @SerialName("name_hi") val nameHi: String? = null,
    val color: String? = null,
    val icon: String? = null,
    @SerialName("head_worker_id") val headWorkerId: String? = null,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true,
)

@Serializable
data class DepartmentIn(
    val name: String,
    @SerialName("name_hi") val nameHi: String? = null,
    val icon: String? = null,
    @SerialName("sort_order") val sortOrder: Int = 0,
)

@Serializable
data class DepartmentPatch(
    val name: String? = null,
    @SerialName("name_hi") val nameHi: String? = null,
    val icon: String? = null,
    @SerialName("head_worker_id") val headWorkerId: String? = null,
    @SerialName("is_active") val isActive: Boolean? = null,
)

@Serializable
data class SpaceIn(
    val name: String,
    val kind: String,
    val capacity: Int? = null,
    @SerialName("room_count") val roomCount: Int? = null,
    @SerialName("base_price") val basePrice: String? = null,
)

@Serializable
data class SpacePatch(
    val name: String? = null,
    val capacity: Int? = null,
    @SerialName("room_count") val roomCount: Int? = null,
    @SerialName("base_price") val basePrice: String? = null,
    @SerialName("is_active") val isActive: Boolean? = null,
)

// ---------------------------------------------------------------- settings

@Serializable
data class RolePermissions(val manager: List<String>, val accountant: List<String>)

@Serializable
data class PermissionsOut(
    @SerialName("all_permissions") val all: List<String> = emptyList(),
    @SerialName("owner_only") val ownerOnly: List<String> = emptyList(),
    val roles: RolePermissions,
)

/** Sent back whole on save, so every field the server knows is kept. */
@Serializable
data class VenueSettings(
    @SerialName("client_grace_days") val clientGraceDays: Int = 30,
    @SerialName("tentative_hold_days") val holdDays: Int = 7,
    @SerialName("hold_reminder_days") val holdReminderDays: Int = 2,
    @SerialName("slot_buffer_minutes") val gapMinutes: Int = 60,
    @SerialName("gst_enabled") val gstEnabled: Boolean = false,
    @SerialName("default_tax_rate") val taxRate: String = "18",
    @SerialName("invoice_terms") val terms: List<String>? = null,
    @SerialName("bank_details") val bankDetails: String? = null,
)

@Serializable
data class VenueProfileOut(
    val branding: BrandingOut,
    @SerialName("business_type") val businessType: String = "banquet_hall",
    val address: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val website: String? = null,
    val gstin: String? = null,
)

@Serializable
data class VenueProfilePatch(
    val tagline: String? = null,
    val address: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val website: String? = null,
    val gstin: String? = null,
)

@Serializable
data class MePatch(
    val name: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val email: String? = null,
)

@Serializable
data class PasswordIn(@SerialName("current_password") val current: String? = null, @SerialName("new_password") val new: String)

@Serializable
data class DeviceOut(
    val name: String? = null,
    val platform: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("this_phone") val thisPhone: Boolean = false,
)

@Serializable
data class HelpOut(val phone: String? = null, val email: String? = null, @SerialName("whatsapp_url") val whatsappUrl: String? = null)
