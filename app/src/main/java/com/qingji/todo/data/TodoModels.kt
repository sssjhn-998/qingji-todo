package com.qingji.todo.data

import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class TodoCategory(val label: String, val dotColorHex: Long) {
    GENERAL("默认", 0xFF007AFF),
    WORK("工作", 0xFF5856D6),
    LIFE("生活", 0xFF34C759),
    SHOPPING("购物", 0xFFFF9500);

    fun dotColor(): Color = Color(dotColorHex)

    companion object {
        fun fromName(raw: String?): TodoCategory =
            entries.firstOrNull { it.name == raw } ?: GENERAL
    }
}

data class SubTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val isDone: Boolean = false
)

object SubTaskCodec {
    fun decode(json: String?): List<SubTask> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    if (title.isNotEmpty()) {
                        add(
                            SubTask(
                                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                                title = title,
                                isDone = obj.optBoolean("done", false)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encode(list: List<SubTask>): String {
        val arr = JSONArray()
        list.filter { it.title.isNotBlank() }.forEach { sub ->
            arr.put(
                JSONObject().apply {
                    put("id", sub.id)
                    put("title", sub.title.trim())
                    put("done", sub.isDone)
                }
            )
        }
        return arr.toString()
    }
}
