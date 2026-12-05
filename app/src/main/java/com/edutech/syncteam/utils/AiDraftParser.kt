package com.edutech.syncteam.utils

import com.edutech.syncteam.data.model.TaskDraft
import com.edutech.syncteam.data.model.TaskWeight
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

object AiDraftParser {

    fun parseDrafts(rawText: String, nowMillis: Long = System.currentTimeMillis()): List<TaskDraft> {
        val jsonArray = extractJsonArray(rawText)
            ?: throw IllegalStateException("Respons AI bukan JSON array yang valid.")

        val oneDay = 24L * 60L * 60L * 1000L
        val result = mutableListOf<TaskDraft>()

        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.optJSONObject(i) ?: continue
            val title = obj.optString("title").trim()
            val description = obj.optString("description").trim().ifBlank { title }
            if (title.isBlank()) continue

            val rawWeight = obj.optString("weightCategory").trim().uppercase(Locale.US)
            val rawPoints = obj.optInt("points", -1)
            val weight = resolveWeight(rawWeight, rawPoints)
            val criteria = obj.optString("completionCriteria").trim()
                .ifBlank { "Selesai sesuai deskripsi: ${title.take(90)}" }
            val days = obj.optInt("suggestedDeadlineDays", 2 + i).coerceIn(1, 30)

            result += TaskDraft(
                title = title.take(70),
                description = description,
                weightCategory = weight.name,
                points = weight.points,
                subDeadlineTimestamp = nowMillis + (days * oneDay),
                completionCriteria = criteria,
                isLockedByAi = true
            )
        }

        return result.take(6)
    }

    fun resolveWeight(weightCategory: String, points: Int): TaskWeight {
        // Kategori dari AI lebih diutamakan agar poin selalu konsisten.
        when (weightCategory.trim().uppercase(Locale.US)) {
            TaskWeight.RINGAN.name -> return TaskWeight.RINGAN
            TaskWeight.SEDANG.name -> return TaskWeight.SEDANG
            TaskWeight.BERAT.name -> return TaskWeight.BERAT
        }
        return when {
            points == TaskWeight.RINGAN.points -> TaskWeight.RINGAN
            points == TaskWeight.SEDANG.points -> TaskWeight.SEDANG
            points == TaskWeight.BERAT.points -> TaskWeight.BERAT
            points in 1..15 -> TaskWeight.RINGAN
            points in 16..35 -> TaskWeight.SEDANG
            points > 35 -> TaskWeight.BERAT
            else -> TaskWeight.SEDANG
        }
    }

    fun extractJsonArray(rawText: String): JSONArray? {
        val cleaned = rawText
            .replace("```json", "")
            .replace("```", "")
            .trim()
        if (cleaned.isBlank()) return null

        parseJsonArrayOrNull(cleaned)?.let { return it }

        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start >= 0 && end > start) {
            val candidate = cleaned.substring(start, end + 1)
            parseJsonArrayOrNull(candidate)?.let { return it }
        }

        // Fallback: model sometimes returns a JSON object wrapper.
        val objStart = cleaned.indexOf('{')
        val objEnd = cleaned.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            val objCandidate = cleaned.substring(objStart, objEnd + 1)
            val obj = runCatching { JSONObject(objCandidate) }.getOrNull() ?: return null
            val wrapped = obj.optJSONArray("tasks")
                ?: obj.optJSONArray("drafts")
                ?: obj.optJSONArray("items")
            if (wrapped != null) return wrapped
        }
        return null
    }

    fun isModelUnavailableError(error: Throwable): Boolean {
        val msg = buildString {
            append(error.message.orEmpty())
            var c: Throwable? = error.cause
            while (c != null) {
                append('\n')
                append(c.message.orEmpty())
                c = c.cause
            }
        }.lowercase(Locale.US)
        return "no longer available" in msg ||
            "not found" in msg && "model" in msg ||
            "404" in msg && "model" in msg ||
            "unsupported" in msg && "model" in msg
    }

    private fun parseJsonArrayOrNull(text: String): JSONArray? = runCatching { JSONArray(text) }.getOrNull()
}
