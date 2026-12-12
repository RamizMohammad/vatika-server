package `in`.loopax.ramiz.eventflow.feature.worker

import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskBrief
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskOut
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/* Phase 8 worker app (W06-W12): app/api/routes/worker_tasks.py. */

@Serializable
data class Contact(val name: String, val phone: String? = null, val role: String)

@Serializable
data class WorkerEvent(
    val id: String,
    val title: String,
    @SerialName("booking_title") val bookingTitle: String,
    @SerialName("starts_at") val startsAt: String,
    val spaces: List<String> = emptyList(),
)

@Serializable
data class WorkerTask(val task: TaskOut, val places: List<String> = emptyList())

@Serializable
data class WorkerHome(
    val next: WorkerTask? = null,
    val todo: Int = 0,
    val done: Int = 0,
    val events: List<WorkerEvent> = emptyList(),
    val manager: Contact? = null,
)

@Serializable
data class WorkerPhoto(
    val id: String,
    val mine: Boolean = false,
    @SerialName("from_manager") val fromManager: Boolean = false,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class WorkerTaskDetail(
    val task: TaskOut,
    val places: List<String> = emptyList(),
    val before: List<TaskBrief> = emptyList(),
    val photos: List<WorkerPhoto> = emptyList(),
    @SerialName("manager_notes") val managerNotes: List<String> = emptyList(),
    val next: WorkerTask? = null,
)

@Serializable
data class WorkerStatusIn(val status: String)

@Serializable
data class StuckIn(val problem: String, val text: String? = null)

@Serializable
data class StuckOut(val detail: WorkerTaskDetail, val manager: Contact? = null)

@Serializable
data class AlertOut(
    val id: String,
    val kind: String,
    @SerialName("task_id") val taskId: String,
    @SerialName("task_title") val taskTitle: String,
    val text: String? = null,
    @SerialName("created_at") val createdAt: String,
)

interface WorkerApi {
    @GET("worker/home")
    suspend fun home(): WorkerHome

    @GET("worker/tasks")
    suspend fun tasks(@Query("day") day: String): List<WorkerTask>

    @GET("worker/tasks/{id}")
    suspend fun task(@Path("id") id: String): WorkerTaskDetail

    @POST("worker/tasks/{id}/status")
    suspend fun setStatus(@Path("id") id: String, @Body body: WorkerStatusIn): WorkerTaskDetail

    @POST("worker/tasks/{id}/stuck")
    suspend fun stuck(@Path("id") id: String, @Body body: StuckIn): StuckOut

    @Multipart
    @POST("worker/tasks/{id}/photos")
    suspend fun addPhoto(@Path("id") id: String, @Part file: MultipartBody.Part): WorkerTaskDetail

    @DELETE("worker/tasks/{id}/photos/{photo}")
    suspend fun deletePhoto(@Path("id") id: String, @Path("photo") photo: String): WorkerTaskDetail

    @GET("worker/alerts")
    suspend fun alerts(): List<AlertOut>
}
