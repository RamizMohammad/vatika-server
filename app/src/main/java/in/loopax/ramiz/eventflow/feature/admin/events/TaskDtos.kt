package `in`.loopax.ramiz.eventflow.feature.admin.events

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/* Phase 7 events and tasks (A27-A35, A52, A57, A62). Times are ISO instants. */

@Serializable
data class Counts(
    val todo: Int = 0,
    val doing: Int = 0,
    val waiting: Int = 0,
    val stuck: Int = 0,
    val done: Int = 0,
    val total: Int = 0,
    val late: Int = 0,
    val ready: Int = 0,
)

@Serializable
data class TaskOut(
    val id: String,
    val title: String,
    val notes: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("booking_title") val bookingTitle: String? = null,
    @SerialName("event_id") val eventId: String? = null,
    @SerialName("event_title") val eventTitle: String? = null,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("department_name") val departmentName: String? = null,
    @SerialName("assignee_id") val assigneeId: String? = null,
    @SerialName("assignee_name") val assigneeName: String? = null,
    @SerialName("assignee_phone") val assigneePhone: String? = null,
    @SerialName("assignee_has_photo") val assigneeHasPhoto: Boolean = false,
    @SerialName("helper_ids") val helperIds: List<String> = emptyList(),
    @SerialName("helper_names") val helperNames: List<String> = emptyList(),
    @SerialName("due_at") val dueAt: String? = null,
    val status: String,
    @SerialName("shown_status") val shownStatus: String,
    @SerialName("waiting_for") val waitingFor: List<String> = emptyList(),
    @SerialName("before_ids") val beforeIds: List<String> = emptyList(),
    @SerialName("stuck_reason") val stuckReason: String? = null,
    @SerialName("photo_required") val photoRequired: Boolean = false,
    @SerialName("family_visible") val familyVisible: Boolean = false,
    val repeat: String? = null,
    val late: Boolean = false,
    val photos: Int = 0,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("done_at") val doneAt: String? = null,
)

@Serializable
data class TaskBrief(val id: String, val title: String, val status: String, @SerialName("shown_status") val shownStatus: String)

@Serializable
data class TaskPhotoOut(
    val id: String,
    @SerialName("taken_by_name") val takenByName: String? = null,
    val hidden: Boolean = false,
    val approved: Boolean = false,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class TaskUpdateOut(
    val id: String,
    @SerialName("actor_name") val actorName: String? = null,
    val kind: String,
    val status: String? = null,
    val text: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class TaskDetail(
    val task: TaskOut,
    val before: List<TaskBrief> = emptyList(),
    val after: List<TaskBrief> = emptyList(),
    val photos: List<TaskPhotoOut> = emptyList(),
    val updates: List<TaskUpdateOut> = emptyList(),
    /** Only on the answer that added (or found by phone) the person typed in 'Not in the list'. */
    @SerialName("new_worker") val newWorker: NewWorkerInvite? = null,
)

/** 'Not in the list': the API adds this person as a one-time worker (or reuses the worker with this phone). */
@Serializable
data class NewAssignee(val name: String, val phone: String)

@Serializable
data class NewWorkerInvite(
    @SerialName("worker_id") val workerId: String,
    val code: String,
    val created: Boolean = true,
    @SerialName("whatsapp_url") val whatsappUrl: String = "",
    val text: String = "",
)

@Serializable
data class TaskIn(
    val title: String,
    val notes: String? = null,
    @SerialName("event_id") val eventId: String? = null,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("assignee_id") val assigneeId: String? = null,
    @SerialName("new_assignee") val newAssignee: NewAssignee? = null,
    @SerialName("helper_ids") val helperIds: List<String> = emptyList(),
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("photo_required") val photoRequired: Boolean? = null,
    @SerialName("family_visible") val familyVisible: Boolean = false,
    val repeat: String? = null,
    @SerialName("before_ids") val beforeIds: List<String> = emptyList(),
)

/** Null fields are dropped by the app's JSON, so a field to empty goes in [clear]. */
@Serializable
data class TaskPatch(
    val title: String? = null,
    val notes: String? = null,
    @SerialName("department_id") val departmentId: String? = null,
    @SerialName("assignee_id") val assigneeId: String? = null,
    @SerialName("new_assignee") val newAssignee: NewAssignee? = null,
    @SerialName("helper_ids") val helperIds: List<String>? = null,
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("photo_required") val photoRequired: Boolean? = null,
    @SerialName("family_visible") val familyVisible: Boolean? = null,
    val repeat: String? = null,
    val clear: List<String> = emptyList(),
)

@Serializable
data class StatusIn(val status: String, val reason: String? = null)

@Serializable
data class NoteIn(val text: String)

@Serializable
data class LinkIn(@SerialName("before_id") val beforeId: String)

@Serializable
data class PhotoPatch(val hidden: Boolean? = null, val approved: Boolean? = null)

@Serializable
data class EventCard(
    val id: String,
    @SerialName("booking_id") val bookingId: String,
    @SerialName("booking_title") val bookingTitle: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("booking_status") val bookingStatus: String,
    val title: String,
    @SerialName("event_type") val eventType: String,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val spaces: List<String> = emptyList(),
    val guests: Int? = null,
    val counts: Counts = Counts(),
)

@Serializable
data class DeptProgress(@SerialName("department_id") val departmentId: String? = null, val name: String, val done: Int, val total: Int)

@Serializable
data class PhotoRef(@SerialName("task_id") val taskId: String, @SerialName("photo_id") val photoId: String, @SerialName("task_title") val taskTitle: String)

@Serializable
data class ScheduleOut(val id: String, val at: String, val title: String, val notes: String? = null, val done: Boolean = false)

@Serializable
data class ScheduleIn(val at: String, val title: String, val notes: String? = null)

@Serializable
data class SchedulePatch(val at: String? = null, val title: String? = null, val notes: String? = null, val done: Boolean? = null)

@Serializable
data class EventOverview(
    val event: EventCard,
    val needs: List<TaskOut> = emptyList(),
    val departments: List<DeptProgress> = emptyList(),
    val photos: List<PhotoRef> = emptyList(),
    val schedule: List<ScheduleOut> = emptyList(),
    @SerialName("on_duty") val onDuty: Int = 0,
    val vendors: Int = 0,
)

@Serializable
data class TeamRow(
    @SerialName("worker_id") val workerId: String,
    val name: String,
    val phone: String,
    val department: String? = null,
    @SerialName("job_title") val jobTitle: String? = null,
    @SerialName("is_vendor") val isVendor: Boolean = false,
    @SerialName("vendor_name") val vendorName: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    @SerialName("tasks_total") val tasksTotal: Int = 0,
    @SerialName("tasks_done") val tasksDone: Int = 0,
    val stuck: Boolean = false,
    @SerialName("on_crew") val onCrew: Boolean = false,
)

@Serializable
data class CrewIn(@SerialName("worker_ids") val workerIds: List<String>)

@Serializable
data class ListItem(
    val title: String,
    val department: String? = null,
    @SerialName("offset_minutes") val offsetMinutes: Int = 0,
    @SerialName("photo_required") val photoRequired: Boolean = false,
    @SerialName("family_visible") val familyVisible: Boolean = false,
    val after: Int? = null,
)

@Serializable
data class TaskListIn(val name: String, @SerialName("event_type") val eventType: String? = null, val items: List<ListItem> = emptyList())

@Serializable
data class TaskListOut(val id: String, val name: String, @SerialName("event_type") val eventType: String? = null, val items: List<ListItem> = emptyList())

@Serializable
data class ApplyListIn(@SerialName("list_id") val listId: String)

@Serializable
data class BusyRow(
    @SerialName("worker_id") val workerId: String,
    val name: String,
    val department: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    val tasks: Int = 0,
    val open: Int = 0,
    val doing: Int = 0,
    val load: String = "free",
)

@Serializable
data class BusyOut(@SerialName("on_duty") val onDuty: Int = 0, val free: Int = 0, val rows: List<BusyRow> = emptyList())

@Serializable
data class TaskRules(
    @SerialName("photo_required_default") val photoRequiredDefault: Boolean = false,
    @SerialName("family_photo_review") val familyPhotoReview: Boolean = false,
    @SerialName("notify_stuck") val notifyStuck: Boolean = true,
    @SerialName("late_after_minutes") val lateAfterMinutes: Int = 15,
)
