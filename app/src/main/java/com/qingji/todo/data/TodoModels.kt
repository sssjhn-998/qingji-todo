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

object ImagePathCodec {
    fun decode(json: String?): List<String> {
        val raw = json?.trim().orEmpty()
        if (raw.length < 2 || raw.first() != '[' || raw.last() != ']') return emptyList()
        val result = mutableListOf<String>()
        var i = 1
        val end = raw.length - 1
        while (i < end) {
            while (i < end && (raw[i].isWhitespace() || raw[i] == ',')) i++
            if (i >= end) break
            if (raw[i] != '"') return emptyList()
            i++ // skip opening quote
            val sb = StringBuilder()
            var closed = false
            while (i < end) {
                val ch = raw[i++]
                if (ch == '\\' && i < end) {
                    val next = raw[i++]
                    when (next) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        else -> sb.append(next)
                    }
                } else if (ch == '"') {
                    closed = true
                    break
                } else {
                    sb.append(ch)
                }
            }
            if (!closed) return emptyList()
            val value = sb.toString().trim()
            if (value.isNotEmpty()) result.add(value)
        }
        return result
    }

    fun encode(paths: List<String>): String {
        val cleaned = paths.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return "[]"
        return cleaned.joinToString(prefix = "[", postfix = "]", separator = ",") { path ->
            buildString {
                append('"')
                for (ch in path) {
                    when (ch) {
                        '"' -> append("\\\"")
                        '\\' -> append("\\\\")
                        '\n' -> append("\\n")
                        '\r' -> append("\\r")
                        '\t' -> append("\\t")
                        else -> append(ch)
                    }
                }
                append('"')
            }
        }
    }
}
