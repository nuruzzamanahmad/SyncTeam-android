package com.edutech.syncteam.data.model

import java.util.UUID

data class TaskDraft(
    val draftId: String = UUID.randomUUID().toString(),
    val title: String = "",
    val description: String = "",
    val weightCategory: String = TaskWeight.RINGAN.name,
    val points: Int = TaskWeight.RINGAN.points,
    val subDeadlineTimestamp: Long = 0L,
    val completionCriteria: String = "",
    val isLockedByAi: Boolean = true
) {
    fun getTaskWeight(): TaskWeight = TaskWeight.fromPoints(points)

    fun toTask(
        taskId: String,
        groupId: String,
        groupName: String,
        createdBy: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Task {
        val resolvedWeight = getTaskWeight()
        return Task(
            id = taskId,
            groupId = groupId,
            groupName = groupName,
            title = title.trim(),
            description = description.trim(),
            weightCategory = resolvedWeight.name,
            points = resolvedWeight.points,
            subDeadlineTimestamp = subDeadlineTimestamp,
            completionCriteria = completionCriteria.trim(),
            status = Task.STATUS_TERSEDIA,
            createdBy = createdBy,
            createdAt = nowMillis,
            updatedAt = nowMillis
        )
    }
}
