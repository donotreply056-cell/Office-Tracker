package com.officetrack.data.tasks

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Query

@Serializable
data class TaskResponse(
    val id: String,
    val title: String,
    val description: String = "",
    @SerialName("task_date") val taskDate: String,
    val priority: String,
    val status: String,
)

interface TaskApi {
    @GET("tasks/my-tasks")
    suspend fun myTasks(@Query("task_date") taskDate: String? = null): List<TaskResponse>
}

object TaskApiFactory {
    fun create(retrofit: Retrofit): TaskApi = retrofit.create(TaskApi::class.java)
}
