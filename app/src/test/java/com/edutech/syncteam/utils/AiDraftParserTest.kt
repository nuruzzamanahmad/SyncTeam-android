package com.edutech.syncteam.utils

import com.edutech.syncteam.data.model.Task
import com.edutech.syncteam.data.model.TaskDraft
import com.edutech.syncteam.data.model.TaskWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiDraftParserTest {

    private val now = 1_700_000_000_000L
    private val oneDay = 24L * 60L * 60L * 1000L

    @Test
    fun `parses json array and normalizes points`() {
        val raw = """
            [
              {
                "title": "  Riset referensi  ",
                "description": "Kumpulkan 5 jurnal relevan",
                "weightCategory": "RINGAN",
                "points": 10,
                "completionCriteria": "5 jurnal relevan terkumpul",
                "suggestedDeadlineDays": 2
              },
              {
                "title": "Susun laporan",
                "description": "",
                "weightCategory": "SEDANG",
                "points": 999,
                "completionCriteria": "",
                "suggestedDeadlineDays": 5
              },
              {
                "title": "Presentasi",
                "description": "Siapkan slide dan latihan",
                "weightCategory": "BERAT",
                "points": 10,
                "completionCriteria": "Slide siap",
                "suggestedDeadlineDays": 40
              }
            ]
        """.trimIndent()

        val drafts = AiDraftParser.parseDrafts(raw, now)

        assertEquals(3, drafts.size)
        assertEquals("Riset referensi", drafts[0].title)
        assertEquals(TaskWeight.RINGAN.points, drafts[0].points)
        assertEquals(TaskWeight.RINGAN.name, drafts[0].weightCategory)
        assertEquals(now + (2 * oneDay), drafts[0].subDeadlineTimestamp)

        // Deskripsi kosong memakai judul, kategori menang atas points yang tidak konsisten.
        assertEquals("Susun laporan", drafts[1].description)
        assertEquals(TaskWeight.SEDANG.points, drafts[1].points)
        assertEquals(TaskWeight.SEDANG.name, drafts[1].weightCategory)

        assertEquals(TaskWeight.BERAT.points, drafts[2].points)
        assertEquals(TaskWeight.BERAT.name, drafts[2].weightCategory)
        // suggestedDeadlineDays dibatasi maksimal 30 hari.
        assertEquals(now + (30 * oneDay), drafts[2].subDeadlineTimestamp)

        assertTrue(drafts.all { it.isLockedByAi })
    }

    @Test
    fun `parses markdown fenced json`() {
        val raw = """
            Berikut drafnya:
            ```json
            [
              {
                "title": "Analisis data",
                "description": "Olah data survei",
                "weightCategory": "SEDANG",
                "points": 25,
                "completionCriteria": "Grafik dan kesimpulan siap",
                "suggestedDeadlineDays": 3
              }
            ]
            ```
        """.trimIndent()

        val drafts = AiDraftParser.parseDrafts(raw, now)

        assertEquals(1, drafts.size)
        assertEquals("Analisis data", drafts[0].title)
        assertEquals(TaskWeight.SEDANG.points, drafts[0].points)
    }

    @Test
    fun `parses wrapped object payload`() {
        val raw = """
            {
              "tasks": [
                {
                  "title": "Revisi bab 2",
                  "description": "Perbaiki sitasi",
                  "weightCategory": "RINGAN",
                  "points": 10,
                  "completionCriteria": "Sitasi rapi",
                  "suggestedDeadlineDays": 1
                }
              ]
            }
        """.trimIndent()

        val drafts = AiDraftParser.parseDrafts(raw, now)

        assertEquals(1, drafts.size)
        assertEquals("Revisi bab 2", drafts[0].title)
    }

    @Test
    fun `rejects non json response`() {
        val error = runCatching {
            AiDraftParser.parseDrafts("Maaf, saya tidak bisa membantu.", now)
        }.exceptionOrNull()

        assertNotNull(error)
        assertTrue(error is IllegalStateException)
        assertNull(AiDraftParser.extractJsonArray("Maaf, saya tidak bisa membantu."))
    }

    @Test
    fun `resolveWeight maps categories and point ranges`() {
        assertEquals(TaskWeight.RINGAN, AiDraftParser.resolveWeight("ringan", 0))
        assertEquals(TaskWeight.SEDANG, AiDraftParser.resolveWeight("Sedang", 999))
        assertEquals(TaskWeight.BERAT, AiDraftParser.resolveWeight("BERAT", 10))

        assertEquals(TaskWeight.RINGAN, AiDraftParser.resolveWeight("", 10))
        assertEquals(TaskWeight.SEDANG, AiDraftParser.resolveWeight("", 25))
        assertEquals(TaskWeight.BERAT, AiDraftParser.resolveWeight("", 50))
        assertEquals(TaskWeight.RINGAN, AiDraftParser.resolveWeight("TIDAK_DIKENAL", 12))
        assertEquals(TaskWeight.SEDANG, AiDraftParser.resolveWeight("TIDAK_DIKENAL", 30))
        assertEquals(TaskWeight.BERAT, AiDraftParser.resolveWeight("TIDAK_DIKENAL", 45))
    }

    @Test
    fun `taskDraftToTask maps model fields and status`() {
        val draft = TaskDraft(
            title = "  Susun proposal  ",
            description = "  Tulis latar belakang  ",
            weightCategory = TaskWeight.SEDANG.name,
            points = TaskWeight.SEDANG.points,
            subDeadlineTimestamp = now + oneDay,
            completionCriteria = "  Proposal disetujui  "
        )

        val task = draft.toTask(
            taskId = "task-1",
            groupId = "group-1",
            groupName = "Kelompok A",
            createdBy = "user-1",
            nowMillis = now
        )

        assertEquals("task-1", task.id)
        assertEquals("group-1", task.groupId)
        assertEquals("Kelompok A", task.groupName)
        assertEquals("Susun proposal", task.title)
        assertEquals("Tulis latar belakang", task.description)
        assertEquals(TaskWeight.SEDANG.name, task.weightCategory)
        assertEquals(TaskWeight.SEDANG.points, task.points)
        assertEquals("Proposal disetujui", task.completionCriteria)
        assertEquals(Task.STATUS_TERSEDIA, task.status)
        assertEquals("user-1", task.createdBy)
        assertEquals(now, task.createdAt)
        assertEquals(now, task.updatedAt)
    }

    @Test
    fun `detects unavailable model errors`() {
        assertTrue(
            AiDraftParser.isModelUnavailableError(
                RuntimeException("The model gemini-2.5-flash is no longer available to new users")
            )
        )
        assertTrue(
            AiDraftParser.isModelUnavailableError(
                RuntimeException("404 model not found")
            )
        )
        assertTrue(
            AiDraftParser.isModelUnavailableError(
                RuntimeException("request gagal", RuntimeException("model tidak ditemukan / not found"))
            )
        )
        assertFalse(
            AiDraftParser.isModelUnavailableError(
                RuntimeException("429 rate limit exceeded")
            )
        )
        assertFalse(
            AiDraftParser.isModelUnavailableError(
                RuntimeException("PERMISSION_DENIED: App Check token invalid")
            )
        )
    }
}
