package `in`.loopax.ramiz.eventflow.feature.admin.events

import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/** Phase 7 events, tasks, ready-made lists, who is busy, task rules. */
interface TaskApi {
    @GET("admin/events")
    suspend fun events(@Query("range") range: String): List<EventCard>

    @GET("admin/events/{id}")
    suspend fun event(@Path("id") id: String): EventOverview

    @GET("admin/events/{id}/schedule")
    suspend fun schedule(@Path("id") id: String): List<ScheduleOut>

    @POST("admin/events/{id}/schedule")
    suspend fun addSchedule(@Path("id") id: String, @Body body: ScheduleIn): List<ScheduleOut>

    @PATCH("admin/events/{id}/schedule/{item}")
    suspend fun editSchedule(@Path("id") id: String, @Path("item") item: String, @Body body: SchedulePatch): List<ScheduleOut>

    @DELETE("admin/events/{id}/schedule/{item}")
    suspend fun deleteSchedule(@Path("id") id: String, @Path("item") item: String): List<ScheduleOut>

    @GET("admin/events/{id}/team")
    suspend fun team(@Path("id") id: String): List<TeamRow>

    @POST("admin/events/{id}/team")
    suspend fun addCrew(@Path("id") id: String, @Body body: CrewIn): List<TeamRow>

    @DELETE("admin/events/{id}/team/{worker}")
    suspend fun removeCrew(@Path("id") id: String, @Path("worker") worker: String): List<TeamRow>

    @POST("admin/events/{id}/apply-list")
    suspend fun applyList(@Path("id") id: String, @Body body: ApplyListIn): List<TaskOut>

    @GET("admin/tasks")
    suspend fun tasks(
        @Query("event_id") eventId: String? = null,
        @Query("department_id") departmentId: String? = null,
        @Query("worker_id") workerId: String? = null,
        @Query("day") day: String? = null,
        @Query("scope") scope: String? = null,
    ): List<TaskOut>

    @POST("admin/tasks")
    suspend fun addTask(@Body body: TaskIn): TaskDetail

    @GET("admin/tasks/{id}")
    suspend fun task(@Path("id") id: String): TaskDetail

    @PATCH("admin/tasks/{id}")
    suspend fun editTask(@Path("id") id: String, @Body body: TaskPatch): TaskDetail

    @DELETE("admin/tasks/{id}")
    suspend fun deleteTask(@Path("id") id: String): retrofit2.Response<Unit>

    @POST("admin/tasks/{id}/status")
    suspend fun setStatus(@Path("id") id: String, @Body body: StatusIn): TaskDetail

    @POST("admin/tasks/{id}/notes")
    suspend fun addNote(@Path("id") id: String, @Body body: NoteIn): TaskDetail

    @POST("admin/tasks/{id}/links")
    suspend fun addLink(@Path("id") id: String, @Body body: LinkIn): TaskDetail

    @DELETE("admin/tasks/{id}/links/{before}")
    suspend fun removeLink(@Path("id") id: String, @Path("before") before: String): TaskDetail

    @Multipart
    @POST("admin/tasks/{id}/photos")
    suspend fun addPhoto(@Path("id") id: String, @Part file: MultipartBody.Part): TaskDetail

    @PATCH("admin/tasks/{id}/photos/{photo}")
    suspend fun editPhoto(@Path("id") id: String, @Path("photo") photo: String, @Body body: PhotoPatch): TaskDetail

    @GET("admin/task-lists")
    suspend fun taskLists(): List<TaskListOut>

    @GET("admin/task-lists/{id}")
    suspend fun taskList(@Path("id") id: String): TaskListOut

    @POST("admin/task-lists")
    suspend fun addTaskList(@Body body: TaskListIn): TaskListOut

    @PUT("admin/task-lists/{id}")
    suspend fun editTaskList(@Path("id") id: String, @Body body: TaskListIn): TaskListOut

    @DELETE("admin/task-lists/{id}")
    suspend fun deleteTaskList(@Path("id") id: String): retrofit2.Response<Unit>

    @GET("admin/busy")
    suspend fun busy(@Query("day") day: String? = null, @Query("department_id") departmentId: String? = null): BusyOut

    @GET("admin/settings/tasks")
    suspend fun rules(): TaskRules

    @PUT("admin/settings/tasks")
    suspend fun setRules(@Body body: TaskRules): TaskRules
}
