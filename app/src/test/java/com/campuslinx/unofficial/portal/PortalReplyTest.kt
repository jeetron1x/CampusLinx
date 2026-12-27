package com.campuslinx.unofficial.portal

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PortalReplyTest {
    @Test fun handlesQuotedAndStandardObject() {
        val body = JSONObject().put("response", JSONObject().put("count", 2)).toString()
        for (text in listOf(body, "\uFEFF \n$body", JSONObject.quote(body))) {
            assertEquals(2, PortalReply.parse("checkstudent", 200, text).getJSONObject("response").getInt("count"))
        }
    }

    @Test fun noBodyLeaksOrMisleadingNoResults() {
        for (text in listOf("", "null", "not-data", "<html>private text</html>", "{invalid", "[]")) {
            val problem = assertThrows(PortalException::class.java) {
                PortalReply.parse("studentsgpacgpa/getallsemesterdata", 502, text)
            }
            val message = problem.message.orEmpty()
            assertTrue(message.startsWith("Semester list"))
            assertTrue(message.contains("HTTP 502"))
            assertFalse(message.contains("private"))
        }
    }
}
