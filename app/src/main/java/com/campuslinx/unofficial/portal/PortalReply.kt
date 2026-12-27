package com.campuslinx.unofficial.portal

import org.json.JSONObject
import org.json.JSONTokener

internal object PortalReply {
    fun parse(path: String, code: Int, raw: String): JSONObject {
        val text = raw.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        val value = runCatching {
            when (text.firstOrNull()) {
                '{' -> JSONObject(text)
                '"' -> (JSONTokener(text).nextValue() as? String)?.trim()
                    ?.takeIf { it.startsWith("{") }?.let { JSONObject(it) }
                else -> null
            }
        }.getOrNull()
        if (value != null) return value
        val step = when (path.substringAfterLast('/')) {
            "checkstudent" -> "Results check"
            "getallsemesterdata" -> "Semester list"
            "getallsemesterdatadetail" -> "Subject list"
            "loadData", "checkIfstudentmasterexist" -> "Student record"
            else -> "Portal request"
        }
        val reason = when {
            code in 300..399 -> "redirected"
            text.isEmpty() -> "returned an empty reply"
            text.startsWith("<") -> "returned a web page"
            else -> "returned an unreadable reply"
        }
        // Use only fixed labels and the HTTP status. No raw server text or identifiers.
        throw PortalException("$step $reason (HTTP $code). Try again later.")
    }
}
