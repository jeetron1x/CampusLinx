package com.campuslinx.unofficial.portal

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** A message that is safe to show to the user. Never carries a password, captcha text or token. */
open class PortalException(message: String) : Exception(message)

/**
 * Cloudflare is not happy with the clearance cookie any more (missing or expired).
 * The caller shows the connection-check WebView again, which refreshes the cookie.
 */
class CloudflareCheckNeeded : Exception("Connection check needed")

/**
 * The portal no longer accepts the saved session token (expired or revoked). The cached data stays
 * on the phone; the user only has to sign in again to resume automatic updates.
 */
class PortalThrottled(val waitMs: Long) : PortalException("The portal is busy. Please wait before refreshing.")
class PortalAuthLost : Exception("Session expired. Sign in again.")

data class Captcha(val hidden: String, val imageBase64: String)

data class Institute(val value: String, val label: String)

/** One row of the portal's timetable term picker (`registrationid` is sent back to load its timetable). */
data class TimetableReg(val id: String, val code: String)

data class PortalSessionData(
    val token: String,
    val instituteId: String,
    val instituteName: String,
    val name: String,
    val enrollmentNo: String,
    val institutes: List<Institute>,
    val expiredPassword: Boolean,
    /** User ID / roll number the user typed to sign in; kept only to prefill the next sign-in. */
    val userId: String = "",
)

data class LoginOutcome(
    val otpRequired: Boolean = false,
    val otpPhoneMsg: String = "",
    val otpEmailMsg: String = "",
    val session: PortalSessionData? = null,
)

/**
 * In-memory mirror of the signed-in portal session. The saved copy lives in [PortalStore]
 * (token + last downloaded records); the password is never stored anywhere.
 */
object PortalSession {
    @Volatile var data: PortalSessionData? = null
    var profile: JSONObject? = null
    var attendanceHeader: JSONObject? = null
    var attendanceRows: JSONArray? = null
    var results: JSONObject? = null
    var timetableRegs: List<TimetableReg>? = null
    var timetableRegId: String? = null
    var timetableInfo: JSONObject? = null

    val loggedIn: Boolean get() = data != null

    fun clear() {
        data = null
        profile = null
        attendanceHeader = null
        attendanceRows = null
        results = null
        timetableRegs = null
        timetableRegId = null
        timetableInfo = null
    }
}

/**
 * Native client for the official SOA student portal API.
 *
 * Flow: an in-app WebView first passes Cloudflare's check and stores the `cf_clearance`
 * cookie; every call here reuses that cookie (plus the same User-Agent) over HTTPS.
 * Login payloads are encrypted exactly like the portal's own web page does. Passwords,
 * captcha text and tokens are only kept in memory and are never logged.
 */
object PortalApi {
    const val HOST = "https://soaportals.com"
    const val PORTAL_URL = "https://soaportals.com/StudentPortalSOA/"
    const val API_BASE = "https://soaportals.com/StudentPortalSOAAPI//"

    /**
     * Page the connection-check WebView loads. It is a harmless read-only API endpoint (the captcha
     * image request the login screen makes anyway): Cloudflare's challenge rule sits in front of the
     * API, so the browser check runs here and the fresh clearance cookie it issues is what the
     * native calls reuse. The portal's HTML page is allowed through without a check, so loading it
     * never produced a new cookie.
     */
    const val GATE_URL = API_BASE + "token/getcaptcha"
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 16; X6871) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/144.0.0.0 Mobile Safari/537.36"

    /** Value of the Cloudflare clearance cookie in the WebView's cookie jar ("" when there is none). */
    fun clearanceCookieValue(): String {
        val cookies = runCatching { CookieManager.getInstance().getCookie(HOST) }.getOrNull() ?: return ""
        return cookies.split(";").firstOrNull { it.trim().startsWith("cf_clearance=") }
            ?.trim()?.substringAfter("=").orEmpty()
    }

    /** True when the WebView (or an earlier run) left a Cloudflare clearance cookie behind. */
    fun hasClearanceCookie(): Boolean = clearanceCookieValue().length > 20

    // ------------------------------------------------------------------ auth

    suspend fun getCaptcha(): Captcha = withContext(Dispatchers.IO) {
        val json = postJson("token/getcaptcha", body = null, token = null, get = true)
        val cap = json.optJSONObject("response")?.optJSONObject("captcha")
            ?: throw PortalException(errorText(json) ?: "The portal did not send a captcha image. Try again.")
        val hidden = cap.optString("hidden")
        val image = cap.optString("image")
        if (hidden.isBlank() || image.isBlank()) throw PortalException("The portal did not send a captcha image. Try again.")
        Captcha(hidden, image)
    }

    /**
     * Step 1: sends the user ID and the typed captcha (encrypted, like the web page).
     * Returns the portal's `otppwd` value ("PWD" -> password step, "otp" -> OTP step).
     */
    suspend fun prelogin(userId: String, captchaText: String, captcha: Captcha): String = withContext(Dispatchers.IO) {
        val captchaObj = JSONObject()
            .put("captcha", captchaText)
            .put("hidden", captcha.hidden)
            .put("image", captcha.imageBase64)
        val payload = JSONObject()
            .put("username", userId)
            .put("usertype", "S") // S = student (the only login type this app offers)
            .put("captcha", captchaObj)
        val json = postJson("token/pretoken-check", PortalCrypto.encrypt(payload.toString()), token = null)
        if (json.optJSONObject("status")?.optString("responseStatus") != "Success") {
            val portalMsg = errorText(json)?.takeIf { looksHuman(it) }
            throw PortalException(portalMsg ?: "Could not verify your ID and captcha. Check them and try again.")
        }
        val otp = json.optJSONObject("response")?.optString("otppwd").orEmpty()
        if (otp.isBlank()) throw PortalException("Unexpected reply from the portal. Try again.")
        otp
    }

    /**
     * Step 2 (and 3 when the portal asks for an OTP): sends the password, encrypted.
     * [otp] is null for the plain password step.
     */
    suspend fun generateToken(userId: String, password: String, otp: String?): LoginOutcome = withContext(Dispatchers.IO) {
        val payload = JSONObject()
        val path: String
        if (otp == null) {
            path = "token/generate-token1"
            payload.put("otppwd", "PWD")
            payload.put("username", userId)
            payload.put("passwordotpvalue", password)
            payload.put("Modulename", "STUDENTMODULE")
        } else {
            path = "token/generateTokenWithOTP"
            payload.put("otppwd", "PWDOTP")
            payload.put("username", userId)
            payload.put("passwordotpvalue", password)
            payload.put("otpvalue", otp)
            payload.put("Modulename", "STUDENTMODULE")
        }
        val json = postJson(path, PortalCrypto.encrypt(payload.toString()), token = null)
        val status = json.optJSONObject("status")
        val response = json.optJSONObject("response")
        if (status?.optString("responseStatus") != "Success" || response == null) {
            // Live probe: the portal answers a wrong password with technical text like "UserServiceImpl",
            // so only show its message when it reads like a human sentence.
            val portalMsg = errorText(json)?.takeIf { looksHuman(it) }
            throw PortalException(portalMsg ?: "Sign in failed. Check your ID, password and captcha, then try again.")
        }
        if (response.optString("OTP") == "Y") {
            val rd = response.optJSONObject("regdata")
            return@withContext LoginOutcome(
                otpRequired = true,
                otpPhoneMsg = rd?.optString("phonemsg").orEmpty().takeUnless { it == "null" }.orEmpty(),
                otpEmailMsg = rd?.optString("emailmsg").orEmpty().takeUnless { it == "null" }.orEmpty(),
            )
        }
        val rd = response.optJSONObject("regdata")
            ?: throw PortalException(errorText(json) ?: "Sign in failed. Check your password and try again.")
        val token = rd.optString("token")
        if (token.isBlank() || token == "null") {
            throw PortalException(errorText(json) ?: "Sign in failed. Check your password and try again.")
        }
        val institutes = ArrayList<Institute>()
        rd.optJSONArray("institutelist")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val value = o.optString("value")
                if (value.isNotBlank() && value != "null") {
                    institutes.add(Institute(value, o.optString("label").takeUnless { it == "null" } ?: "Institute"))
                }
            }
        }
        val single = institutes.singleOrNull()
        LoginOutcome(
            session = PortalSessionData(
                token = token,
                instituteId = single?.value.orEmpty(),
                instituteName = single?.label.orEmpty(),
                name = rd.optString("name").takeUnless { it == "null" }.orEmpty(),
                enrollmentNo = rd.optString("enrollmentno").takeUnless { it == "null" }.orEmpty(),
                institutes = institutes,
                expiredPassword = rd.optString("expiredpassword") == "Y",
                userId = userId.trim(),
            ),
        )
    }

    // ------------------------------------------------------------------ student data

    suspend fun profile(token: String, instituteId: String): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("clientid", "SOAU").put("instituteid", instituteId).toString()
        val json = postJson("studentpersinfo/getstudent-personalinformation", body, token)
        requireSuccess(json)
        json.optJSONObject("response") ?: throw PortalException("The portal has no profile details for this account.")
    }

    suspend fun attendanceHeader(token: String, instituteId: String): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("instituteid", instituteId).toString()
        val json = postJson("StudentClassAttendance/getstudentInforegistrationforattendence", body, token)
        requireSuccess(json)
        json.optJSONObject("response") ?: throw PortalException("The portal has no attendance details for this account.")
    }

    suspend fun attendanceRows(
        token: String,
        instituteId: String,
        styNumber: Any,
        registrationId: String,
    ): JSONArray = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("instituteid", instituteId)
            .put("stynumber", styNumber)
            .put("registrationid", registrationId)
            .toString()
        val json = postJson("StudentClassAttendance/getstudentattendancedetail", body, token)
        requireSuccess(json)
        json.optJSONObject("response")?.optJSONArray("studentattendancelist") ?: JSONArray()
    }

    /** Per-class attendance for one subject row (component ids come from the grid row). */
    suspend fun subjectAttendance(
        token: String,
        instituteId: String,
        subjectId: Any,
        registrationId: String,
        componentIds: List<String>,
    ): JSONArray = withContext(Dispatchers.IO) {
        val cmp = JSONArray()
        componentIds.forEach { cmp.put(JSONObject().put("subjectcomponentid", it)) }
        val body = JSONObject()
            .put("instituteid", instituteId)
            .put("subjectid", subjectId)
            .put("registrationid", registrationId)
            .put("cmpidkey", cmp)
            .toString()
        val json = postJson("StudentClassAttendance/getstudentsubjectpersentage", body, token)
        requireSuccess(json)
        val response = json.opt("response")
        when (response) {
            is JSONObject -> response.optJSONArray("studentAttdsummarylist")
                ?: response.optJSONArray("studentattendancelist")
                ?: JSONArray().put(response)
            is JSONArray -> response
            else -> JSONArray()
        }
    }

    /**
     * Results: first asks the portal whether this account has results, then downloads the
     * semester list. The portal returns it as an AES-encrypted string which we decrypt here.
     */
    suspend fun results(token: String, instituteId: String): JSONObject = withContext(Dispatchers.IO) {
        // Same warm-up order as the portal's own Results page (loadData -> checkIfstudentmasterexist ->
        // checkstudent -> getallsemesterdata). The first two only prepare the student's session on the
        // server, so a failure there is ignored and the real result calls below still run.
        val base = JSONObject().put("instituteid", instituteId).toString()
        val loaded = quietPost("studentsgpacgpa/loadData", base, token)
        val realId = loaded?.optJSONObject("response")?.optJSONArray("studentInfo")?.optJSONObject(0)
            ?.optString("instituteid").orEmpty().ifBlank { instituteId }
        val body = if (realId == instituteId) base else JSONObject().put("instituteid", realId).toString()
        quietPost("studentsgpacgpa/checkIfstudentmasterexist", body, token)

        val check = postJson("studentsgpacgpa/checkstudent", "{}", token)
        checkAuthLoss(check)
        val exist = check.optJSONObject("response")?.optJSONObject("studentExist")
        if (check.optJSONObject("status")?.optString("responseStatus") == "Failed" ||
            (exist != null && exist.optInt("CheckStudent", 0) != 0)
        ) {
            throw PortalException(errorText(check) ?: "No results are published for this account yet.")
        }
        val json = postJson("studentsgpacgpa/getallsemesterdata", body, token)
        checkAuthLoss(json)
        if (json.optJSONObject("status")?.optString("responseStatus") == "Failed") {
            throw PortalException(errorText(json) ?: "No results are published for this account yet.")
        }
        decryptResponse(json) ?: run {
            throw PortalException("No results are published for this account yet.")
        }
    }

    /** Best-effort warm-up call: returns null when the portal sends nothing usable; never masks Cloudflare. */
    private fun quietPost(path: String, body: String, token: String): JSONObject? = try {
        postJson(path, body, token).also { checkAuthLoss(it) }
    } catch (e: CloudflareCheckNeeded) {
        throw e
    } catch (e: PortalAuthLost) {
        throw e
    } catch (e: PortalThrottled) {
        throw e
    } catch (e: Exception) {
        null
    }

    suspend fun resultDetail(token: String, instituteId: String, styNumber: Any): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("instituteid", instituteId).put("stynumber", styNumber).toString()
        val detail = postJson("studentsgpacgpa/getallsemesterdatadetail", body, token)
        checkAuthLoss(detail)
        if (detail.optJSONObject("status")?.optString("responseStatus") == "Failed") {
            throw PortalException(errorText(detail) ?: "No result details found for this semester.")
        }
        decryptResponse(detail) ?: throw PortalException(errorText(detail) ?: "No result details found for this semester.")
    }

    // ------------------------------------------------------------------ class timetable

    /**
     * Registration codes (terms/semesters) that the portal offers a class timetable for.
     * Same call the portal's own Timetable page makes first (`studentstaffView/getRegCode`).
     */
    suspend fun timetableRegs(token: String, instituteId: String): List<TimetableReg> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("instituteid", instituteId).toString()
        val json = postJson("studentstaffView/getRegCode", body, token)
        requireSuccess(json)
        val list = json.optJSONObject("response")?.optJSONArray("regList") ?: JSONArray()
        val out = ArrayList<TimetableReg>()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val id = o.optString("registrationid").trim().takeUnless { it.isEmpty() || it == "null" } ?: continue
            val code = o.optString("registrationcode").trim().takeUnless { it.isEmpty() || it == "null" }.orEmpty()
            out.add(TimetableReg(id, code.ifBlank { "Term ${out.size + 1}" }))
        }
        out
    }

    /**
     * Raw `timeTableinfo` object for one registration (`studentstaffView/getstudent-timetable`).
     * Shape: `{ TimetableList: [ { mon:[{Time,Subject,Faculty,Room}], tue:[…], …, sat:[…] }, … ], Days: […] }`.
     */
    suspend fun timetable(token: String, instituteId: String, registrationId: String): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("instituteid", instituteId)
            .put("registrationid", registrationId)
            .toString()
        val json = postJson("studentstaffView/getstudent-timetable", body, token)
        requireSuccess(json)
        val info = json.optJSONObject("response")?.optJSONObject("timeTableinfo")
            ?: throw PortalException("The portal has no class timetable for this term yet.")
        info
    }

    // ------------------------------------------------------------------ transport

    private fun decryptResponse(json: JSONObject): JSONObject? {
        val response = json.opt("response")
        return when (response) {
            is JSONObject -> response
            is String -> {
                if (response.isBlank()) null
                else try {
                    JSONObject(PortalCrypto.decrypt(response))
                } catch (e: Exception) {
                    throw PortalException("Could not read the results sent by the portal. Try again.")
                }
            }
            else -> null
        }
    }

    private fun requireSuccess(json: JSONObject) {
        checkAuthLoss(json)
        val status = json.optJSONObject("status")?.optString("responseStatus")
        if (status != null && status != "Success") {
            throw PortalException(errorText(json) ?: "The portal refused the request. Sign in again and retry.")
        }
    }

    /** Portal status texts that mean the saved session token is no longer valid. */
    private val AUTH_LOSS = listOf(
        "token expired", "token has expired", "invalid token", "invalidtoken", "expired token", "expiredtoken",
        "session expired", "sessionexpired", "unauthorized", "unauthorised", "not authorized", "not authorised",
        "token_expired", "invalid_token", "session_expired", "login again", "sign in again", "re-login", "relogin",
        "invalid session", "token is not valid", "token is invalid", "authentication failed", "access denied",
    )

    private fun looksLikeAuthLossText(text: String): Boolean {
        val m = text.lowercase().replace(Regex("\\s+"), " ").trim()
        if (m.isEmpty()) return false
        return AUTH_LOSS.any { m.contains(it) } && !m.contains("captcha")
    }

    /** Throws [PortalAuthLost] when a 200 reply still carries a "token/session expired" style failure. */
    private fun checkAuthLoss(json: JSONObject) {
        val statusObj = json.optJSONObject("error")?.optJSONObject("status") ?: json.optJSONObject("status")
        val failed = statusObj?.optString("responseStatus")?.let { it.isNotBlank() && it != "Success" } == true
        val probe = listOf(
            errorText(json).orEmpty(),
            statusObj?.optString("identifier").orEmpty(),
            statusObj?.opt("errors")?.let { e ->
                when (e) {
                    is JSONArray -> (0 until e.length()).joinToString(" ") { e.optString(it) }
                    else -> e.toString()
                }
            }.orEmpty(),
            json.optJSONObject("error")?.optString("message").orEmpty(),
        ).joinToString(" ")
        if ((failed || probe.isNotBlank()) && looksLikeAuthLossText(probe)) {
            throw PortalAuthLost()
        }
    }

    /** True when the portal's error text reads like a sentence rather than a service/exception name. */
    private fun looksHuman(text: String): Boolean {
        val t = text.trim()
        if (t.length < 8 || !t.contains(' ')) return false
        val bad = listOf("service", "exception", "identifier", "null", "undefined", "object reference")
        return bad.none { t.contains(it, ignoreCase = true) }
    }

    /** Pulls the portal's own error text out of `error.status.errors` / `status.errors`. */
    private fun errorText(json: JSONObject): String? {
        val statusObj = json.optJSONObject("error")?.optJSONObject("status") ?: json.optJSONObject("status")
        val errors = statusObj?.opt("errors")
        val text = when (errors) {
            is JSONArray -> (0 until errors.length()).mapNotNull { i ->
                errors.optString(i).trim().takeIf { it.isNotEmpty() && it != "null" }
            }.joinToString(" ")
            is String -> errors.trim().takeIf { it.isNotEmpty() && it != "null" }
            else -> null
        }
        if (!text.isNullOrBlank()) return text.take(300)
        val identifier = statusObj?.optString("identifier").orEmpty()
        if (identifier.isNotBlank() && identifier != "null" && identifier != "Success" && identifier != "Failed") {
            return identifier.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
        }
        val message = json.optJSONObject("error")?.optString("message").orEmpty()
        return message.takeIf { it.isNotBlank() && it != "null" }?.take(300)
    }

    private fun postJson(path: String, body: String?, token: String?, get: Boolean = false): JSONObject {
        return http(if (get) "GET" else "POST", path, if (get) null else body, token)
    }

    @Volatile private var retryAfter = 0L

    private fun http(method: String, path: String, body: String?, token: String?): JSONObject {
        val remaining = retryAfter - android.os.SystemClock.elapsedRealtime()
        if (remaining > 0) throw PortalThrottled(remaining)
        val cookies = runCatching { CookieManager.getInstance().getCookie(HOST) }.getOrNull()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(API_BASE + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 20_000
                readTimeout = 35_000
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Accept-Language", "en-IN,en;q=0.9")
                setRequestProperty("Origin", HOST)
                setRequestProperty("Referer", PORTAL_URL)
                if (!cookies.isNullOrBlank()) setRequestProperty("Cookie", cookies)
                if (token != null) setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            val mitigated = conn.getHeaderField("cf-mitigated")
            val retryHeader = conn.getHeaderField("Retry-After")?.trim()
            if ((code == 429 || code == 503) && !retryHeader.isNullOrBlank()) {
                val seconds = retryHeader.toLongOrNull()
                val delayMs = seconds?.coerceIn(1L, 86400L)?.times(1000L)
                    ?: (conn.getHeaderFieldDate("Retry-After", 0) - System.currentTimeMillis()).coerceIn(60_000L, 86_400_000L)
                retryAfter = android.os.SystemClock.elapsedRealtime() + delayMs
                throw PortalThrottled(delayMs)
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val buffer = CharArray(8192)
                buildString {
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        if (length + count > 8 * 1024 * 1024) throw PortalException("Portal response is too large.")
                        append(buffer, 0, count)
                    }
                }
            }.orEmpty()
            if (code == 429 || code == 503) {
                if (classifyPortalHttpFailure(code, mitigated, text, token != null) == PortalHttpFailure.CLOUDFLARE &&
                    (!mitigated.isNullOrBlank() || isCloudflareChallengeBody(text))
                ) {
                    throw CloudflareCheckNeeded()
                }
                val delayMs = 60_000L
                retryAfter = android.os.SystemClock.elapsedRealtime() + delayMs
                throw PortalThrottled(delayMs)
            }
            if (code in 200..299 && text.trimStart().startsWith("<") &&
                classifyPortalHttpFailure(code, mitigated, text, token != null) == PortalHttpFailure.CLOUDFLARE) {
                throw CloudflareCheckNeeded()
            }
            if (code !in 200..299) {
                // Only a real Cloudflare challenge opens the connection-check WebView. A plain 403 from
                // the portal itself (for example an expired session token) is not a challenge: with a
                // token it means the session is gone (sign in again); login calls show the portal's message.
                when (classifyPortalHttpFailure(code, mitigated, text, token != null)) {
                    PortalHttpFailure.CLOUDFLARE -> {
                        throw CloudflareCheckNeeded()
                    }
                    PortalHttpFailure.AUTH_LOST -> {
                        throw PortalAuthLost()
                    }
                    PortalHttpFailure.REFUSED -> Unit
                }
            }
            if (code !in 200..299 && text.isBlank()) {
                throw PortalException("The portal server returned an error ($code). Try again.")
            }
            return PortalReply.parse(path, code, text)
        } catch (e: CloudflareCheckNeeded) {
            throw e
        } catch (e: PortalAuthLost) {
            throw e
        } catch (e: PortalException) {
            throw e
        } catch (e: Exception) {
            throw PortalException("Could not reach the portal. Check your internet connection and try again.")
        } finally {
            conn?.disconnect()
        }
    }
}
