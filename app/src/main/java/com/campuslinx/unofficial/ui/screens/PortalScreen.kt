package com.campuslinx.unofficial.ui.screens

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campuslinx.unofficial.data.PortalAttendance
import com.campuslinx.unofficial.data.PortalTimetable
import com.campuslinx.unofficial.data.Prefs
import com.campuslinx.unofficial.data.TimetableParser
import com.campuslinx.unofficial.portal.Captcha
import com.campuslinx.unofficial.portal.CloudflareCheckNeeded
import com.campuslinx.unofficial.portal.LoginOutcome
import com.campuslinx.unofficial.portal.PortalApi
import com.campuslinx.unofficial.portal.PortalException
import com.campuslinx.unofficial.portal.PortalSessionData
import com.campuslinx.unofficial.portal.PortalSnapshot
import com.campuslinx.unofficial.portal.PortalStore
import com.campuslinx.unofficial.portal.PortalSync
import com.campuslinx.unofficial.portal.TimetableReg
import com.campuslinx.unofficial.portal.updatedAgoText
import com.campuslinx.unofficial.ui.components.AppIcons
import com.campuslinx.unofficial.ui.components.CircleIconButton
import com.campuslinx.unofficial.ui.components.NotchedCard
import com.campuslinx.unofficial.ui.components.OverlayTopBar
import com.campuslinx.unofficial.ui.components.Pill
import com.campuslinx.unofficial.ui.components.PrimaryButton
import com.campuslinx.unofficial.ui.components.SecondaryButton
import com.campuslinx.unofficial.ui.components.rememberSystemAnimationsOn
import com.campuslinx.unofficial.ui.theme.CL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * TEST-APP ONLY screen: signs in to the official SOA student portal with the user's own ID,
 * password and captcha (typed by the user on this phone), then shows the real profile,
 * attendance and results. Credentials stay in memory and are never logged or saved.
 *
 * Cloudflare: an in-app WebView first passes the portal's connection check so the clearance
 * cookie exists; the native API calls reuse that cookie and the same User-Agent.
 */
@Composable
fun PortalScreen(
    prefs: Prefs,
    onOpenTimetable: () -> Unit,
    onBack: (() -> Unit)?,
    rootLogin: Boolean = false,
    onSignedIn: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val snap by PortalStore.snapshot.collectAsStateWithLifecycle()
    val account = snap.account
    // If a clearance cookie is already stored, try the API straight away; a challenge drops to the gate.
    // When the last sync failed with needsGate the old cookie is no longer trusted, so the gate runs first.
    var gateDone by remember { mutableStateOf(PortalApi.hasClearanceCookie() && !snap.needsGate) }
    // Typed login values live here (above the gate) so a connection-check refresh keeps them.
    val loginForm = remember { LoginFormState() }
    val animationsOn = rememberSystemAnimationsOn()
    // Inside the More > Portal overlay: "Sign in again" swaps the tabs for the login card without leaving.
    var loginOverlay by remember { mutableStateOf(false) }

    fun needGate() {
        PortalGate.prepare()
        gateDone = false
    }

    val showLogin = rootLogin || account == null || loginOverlay

    // Prefill the saved user ID when the user has to sign in again (only password + captcha needed).
    LaunchedEffect(account?.userId, account?.token, showLogin) {
        val saved = account?.userId.orEmpty()
        if (showLogin && saved.isNotBlank() && loginForm.userId.isBlank()) loginForm.userId = saved
    }

    val handleBack: () -> Unit = {
        when {
            loginOverlay && account != null -> loginOverlay = false
            else -> onBack?.invoke()
        }
    }
    BackHandler(enabled = onBack != null) { handleBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (showLogin) CL.Void else CL.NightIndigo)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding(),
    ) {
        if (onBack != null) {
            OverlayTopBar(title = "Portal", onBack = handleBack) {
                if (account != null && !showLogin) {
                    CircleIconButton(
                        icon = AppIcons.Close,
                        contentDescription = "Log out",
                        onClick = {
                            PortalStore.signOut()
                            PortalGate.prepare()
                            loginOverlay = false
                            loginForm.password = ""
                            loginForm.otpValue = ""
                            loginForm.captchaText = ""
                            loginForm.userId = ""
                        },
                    )
                }
            }
        }

        when {
            // The connection check comes first: if Cloudflare challenges again (even while signed in),
            // the WebView must refresh the cookie before any API call can succeed.
            // With a saved account the gate can be closed (cached data stays visible; the "Verify"
            // banner in the portal screen brings it back). On the first-run login it must be passed.
            !gateDone -> CloudflareGate(
                onCleared = {
                    PortalStore.clearNeedsGate()
                    if (account != null && !showLogin) scope.launch { PortalSync.refresh(prefs, verified = true) }
                    gateDone = true
                },
                onDismiss = if (account != null) ({ gateDone = true }) else null,
            )
            showLogin -> LoginPane(
                form = loginForm,
                animationsOn = animationsOn,
                savedUserId = account?.userId.orEmpty(),
                onLoggedIn = { s ->
                    PortalStore.signIn(s)
                    loginForm.userId = s.userId
                    loginOverlay = false
                    onSignedIn()
                    // The app refreshes when the signed-in account changes.
                },
                onNeedGate = { needGate() },
            )
            else -> LoggedInPane(
                prefs = prefs,
                snap = snap,
                onOpenTimetable = onOpenTimetable,
                onNeedGate = { needGate() },
                onRefresh = { scope.launch { PortalSync.refresh(prefs) } },
                onSignInAgain = { loginOverlay = true },
                onLogout = {
                    PortalStore.signOut()
                    PortalGate.prepare()
                    loginOverlay = false
                    loginForm.password = ""
                    loginForm.otpValue = ""
                    loginForm.captchaText = ""
                    loginForm.userId = ""
                },
            )
        }
    }
}

// =====================================================================================
// Cloudflare connection check
// =====================================================================================

private object PortalGate {
    /** Removes any old clearance cookie so the WebView has to earn a fresh one. */
    fun prepare() {
        runCatching {
            val cm = CookieManager.getInstance()
            val dead = "cf_clearance=; Max-Age=0; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/"
            // Expiring cf_clearance with setCookie does not work on Android 16 (checked on device:
            // the jar still had the same old value right after), so the portal WebView's whole
            // cookie jar is emptied instead. This WebView is only ever used for the portal, so the
            // only thing lost is the stale Cloudflare cookie and the portal's own session cookies.
            cm.setCookie(PortalApi.HOST, dead)
            cm.setCookie(PortalApi.HOST, "$dead; Domain=soaportals.com")
            cm.setCookie(PortalApi.HOST, "$dead; Domain=.soaportals.com")
            cm.removeAllCookies(null)
            cm.flush()
        }
    }
}

/** True while the WebView is still showing Cloudflare's own check page rather than the portal. */
private fun isChallengeTitle(title: String?): Boolean {
    val t = title?.trim()?.lowercase().orEmpty()
    if (t.isEmpty()) return false
    return t.contains("just a moment") ||
        t.contains("attention required") ||
        t.contains("checking your browser") ||
        t.contains("verify you are human") ||
        t.contains("please wait")
}

/**
 * Loads the portal's home page in a WebView so Cloudflare can issue a fresh `cf_clearance`
 * cookie. We never solve or bypass the check ourselves: the page's own check runs (the user
 * may tap the checkbox if one appears). The gate is only left once the portal page itself has
 * finished loading — a cookie alone is not enough, because an old/partial cookie used to make
 * the gate hand over while the "Just a moment…" page was still showing (login/gate loop).
 *
 * When [onDismiss] is given a Close button (and Back) leaves the gate without passing it, so the
 * user is never trapped on it; the cached data stays usable. Pass null to make the gate mandatory.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun CloudflareGate(onCleared: () -> Unit, onDismiss: (() -> Unit)? = null) {
    var attempt by remember { mutableIntStateOf(0) }
    var timedOut by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf("Checking your connection…") }
    var loadedTitle by remember(attempt) { mutableStateOf("") }
    var pageDone by remember(attempt) { mutableStateOf(false) }
    var webView by remember(attempt) { mutableStateOf<WebView?>(null) }
    // The clearance value that was in the jar before this attempt loaded. The gate only passes on
    // a different (newly issued) value, never on whatever old cookie happened to survive.
    var beforeCookie by remember(attempt) { mutableStateOf("") }

    BackHandler(enabled = onDismiss != null || timedOut) {
        if (onDismiss != null) onDismiss() else attempt++
    }

    LaunchedEffect(attempt) {
        timedOut = false
        var waited = 0
        while (waited < 80_000) {
            delay(700)
            waited += 700
            val title = loadedTitle.ifBlank { runCatching { webView?.title }.getOrNull().orEmpty() }
            val cookie = PortalApi.clearanceCookieValue()
            val freshCookie = cookie.length > 20 && cookie != beforeCookie
            if (pageDone && freshCookie && !isChallengeTitle(title)) {
                info = "Connection verified"
                delay(900)
                onCleared()
                return@LaunchedEffect
            }
            if (pageDone) info = "Waiting for the portal to finish checking…"
        }
        timedOut = true
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!timedOut) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = CL.Marigold,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = if (timedOut) "Could not verify the connection. Check your internet, then retry." else info,
                style = MaterialTheme.typography.bodySmall,
                color = if (timedOut) CL.Flare else CL.SandMuted,
                modifier = Modifier.weight(1f),
            )
            if (loadedTitle.isNotBlank() && !timedOut) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = loadedTitle.take(24),
                    style = MaterialTheme.typography.labelSmall,
                    color = CL.SandFaint,
                )
            }
            if (onDismiss != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Close",
                    style = MaterialTheme.typography.labelMedium,
                    color = CL.Moon,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
        if (timedOut) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "The portal's connection check did not finish in time. A weak network can cause this.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CL.SandMuted,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                PrimaryButton(
                    text = "Retry",
                    onClick = { attempt++ },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Text(
                text = "If a checkbox or “Verify you are human” box appears below, tap it. This page is the official portal.",
                style = MaterialTheme.typography.bodySmall,
                color = CL.SandFaint,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            key(attempt) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 6.dp),
                factory = { ctx ->
                    // The old clearance cookie is no longer accepted (that is why the check is
                    // needed), so it is removed before loading. The gate can then only pass once
                    // Cloudflare has issued a new cookie AND the portal page itself has loaded -
                    // an old cookie left in the jar used to make the gate "pass" while the
                    // "Just a moment…" page was still showing (gate reopen loop).
                    beforeCookie = PortalApi.clearanceCookieValue()
                    PortalGate.prepare()
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.WHITE)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.allowContentAccess = false
                        settings.allowFileAccess = false
                        settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.safeBrowsingEnabled = true
                        settings.userAgentString = PortalApi.USER_AGENT
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = false
                        settings.displayZoomControls = false
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                if (!title.isNullOrBlank()) {
                                    loadedTitle = title
                                }
                            }

                            // The portal's own page opens a system alert with the raw error text when one of
                            // its calls fails (for example a 403 JSON after the session expired). Those dialogs
                            // covered the gate and came back after every OK, so page alerts in the gate are
                            // swallowed here. Cloudflare's check is not an alert and still runs untouched.
                            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                                result?.confirm()
                                return true
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest): Boolean =
                                !com.campuslinx.unofficial.portal.PortalOrigin.accepts(request.url.toString(), request.isForMainFrame)

                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                // A new page started: the gate must wait for this page to finish.
                                if (com.campuslinx.unofficial.portal.PortalOrigin.accepts(url)) {
                                    pageDone = false
                                    loadedTitle = ""
                                    info = "Checking your connection…"
                                }
                            }
                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (com.campuslinx.unofficial.portal.PortalOrigin.accepts(url)) {
                                    pageDone = true
                                    info = "Waiting for the portal to finish checking…"
                                }
                            }
                        }
                        webView = this
                        // removeAllCookies is asynchronous; give it a moment to land before the
                        // first request so Cloudflare really sees a cookie-less browser.
                        postDelayed({ runCatching { loadUrl(PortalApi.GATE_URL) } }, 300)
                    }
                },
                onRelease = { view ->
                    if (webView === view) webView = null
                    runCatching {
                        view.stopLoading()
                        view.destroy()
                    }
                },
            )
            }
        }
    }
}

// =====================================================================================
// Login
// =====================================================================================

/**
 * Login values typed by the user. Held by [PortalScreen] (in memory only) so a connection-check
 * refresh keeps the ID and password. The password and OTP are never saved to disk or logged.
 */
private class LoginFormState {
    var userId by mutableStateOf("")
    var password by mutableStateOf("")
    var captchaText by mutableStateOf("")
    var otpValue by mutableStateOf("")
}

@Composable
private fun LoginPane(
    form: LoginFormState,
    animationsOn: Boolean,
    savedUserId: String,
    onLoggedIn: (PortalSessionData) -> Unit,
    onNeedGate: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var captcha by remember { mutableStateOf<Captcha?>(null) }
    var captchaBmp by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var otpMode by remember { mutableStateOf<String?>(null) } // null = normal, "PWD" = password step, "otp" = OTP-only
    var otpCache by remember { mutableStateOf<Captcha?>(null) }
    var otpRequired by remember { mutableStateOf(false) }
    var otpPhoneMsg by remember { mutableStateOf("") }
    var otpEmailMsg by remember { mutableStateOf("") }
    var pickSession by remember { mutableStateOf<PortalSessionData?>(null) }
    var showPassword by remember { mutableStateOf(false) }
    // Only the newest captcha request may update the screen, so two loads can never mix a picture
    // with the other request's hidden token (which would reject even a correctly typed captcha).
    var captchaSeq by remember { mutableIntStateOf(0) }

    /**
     * Loads a fresh captcha. With [keepError] the previous error message stays on screen (used after
     * a failed sign-in, so the user can read why it failed while the next captcha loads).
     */
    fun loadCaptcha(keepError: Boolean = false) {
        loading = true
        if (!keepError) error = ""
        val seq = ++captchaSeq
        scope.launch {
            try {
                val c = PortalApi.getCaptcha()
                val bmp = withContext(Dispatchers.Default) { decodeCaptcha(c) }
                if (seq != captchaSeq) return@launch
                captcha = c
                captchaBmp = bmp
                form.captchaText = ""
            } catch (e: CloudflareCheckNeeded) {
                if (seq == captchaSeq) onNeedGate()
            } catch (e: PortalException) {
                if (seq == captchaSeq) error = e.message ?: "Could not load the captcha. Try again."
            } catch (e: Exception) {
                if (seq == captchaSeq) error = "Could not load the captcha. Check your internet and try again."
            } finally {
                if (seq == captchaSeq) loading = false
            }
        }
    }

    LaunchedEffect(Unit) { loadCaptcha() }

    fun finish(outcome: LoginOutcome) {
        val s = outcome.session
        if (s == null) {
            error = "Unexpected reply from the portal. Try again."
            return
        }
        form.password = ""
        form.otpValue = ""
        if (s.expiredPassword) {
            notice = "Your portal password has expired. Change it on the official portal, then sign in here again."
        }
        if (s.institutes.size > 1 && s.instituteId.isBlank()) {
            pickSession = s
        } else {
            onLoggedIn(s)
        }
    }

    fun signIn() {
        if (loading) return
        error = ""
        notice = ""
        val id = form.userId.trim()
        if (id.isEmpty()) { error = "Enter your user ID (roll number)."; return }

        if (otpRequired) {
            val otp = form.otpValue.trim()
            if (otp.isEmpty()) { error = "Enter the OTP sent to you."; return }
            loading = true
            scope.launch {
                try {
                    finish(PortalApi.generateToken(id, form.password, otp))
                } catch (e: CloudflareCheckNeeded) {
                    form.password = ""; otpRequired = false; onNeedGate()
                } catch (e: PortalException) {
                    error = e.message ?: "The OTP could not be verified. Check it and try again."
                } catch (e: Exception) {
                    error = "Something went wrong. Check your internet and try again."
                } finally {
                    loading = false
                }
            }
            return
        }

        val cap = captcha
        val typed = form.captchaText.trim()
        if (cap == null) { error = "The captcha is not loaded yet. Tap the picture to refresh it."; return }
        if (typed.isEmpty()) { error = "Type the characters shown in the captcha picture."; return }

        loading = true
        scope.launch {
            // True while loadCaptcha() owns the buttons (a failed attempt always reloads a captcha).
            var captchaReloading = false
            try {
                val step = PortalApi.prelogin(id, typed, cap)
                if (!step.equals("PWD", ignoreCase = true)) {
                    // The portal wants an OTP-only login for this account.
                    form.password = ""
                    otpMode = step
                    otpCache = null
                    error = "This account uses OTP-only login on the official portal, which requires the official portal. Please sign in on the official portal for this account."
                    loadCaptcha(keepError = true)
                    captchaReloading = true
                    return@launch
                }
                if (form.password.isEmpty()) { error = "Enter your portal password."; return@launch }
                val outcome = PortalApi.generateToken(id, form.password, null)
                if (outcome.otpRequired) {
                    otpRequired = true
                    otpPhoneMsg = outcome.otpPhoneMsg
                    otpEmailMsg = outcome.otpEmailMsg
                    form.otpValue = ""
                } else {
                    finish(outcome)
                }
            } catch (e: CloudflareCheckNeeded) {
                onNeedGate()
            } catch (e: PortalException) {
                error = e.message ?: "Sign in failed. Check your details and try again."
                // A used captcha cannot be sent again: load a fresh one, but keep the error message
                // visible and keep the button locked until the new captcha is actually on screen, so
                // the old picture/token is never sent a second time.
                if (otpCache == null) {
                    loadCaptcha(keepError = true)
                    captchaReloading = true
                }
            } catch (e: Exception) {
                error = "Something went wrong. Check your internet and try again."
                if (otpCache == null) {
                    loadCaptcha(keepError = true)
                    captchaReloading = true
                }
            } finally {
                if (!captchaReloading) loading = false
            }
        }
    }

    // Boot-style logo intro plays once over the sign-in screen (skipped if animations are off).
    var bootDone by remember { mutableStateOf(!animationsOn) }

    Box(Modifier.fillMaxSize()) {
        LoginBackdrop(animationsOn, Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 22.dp, vertical = 22.dp),
        ) {
            LoginBrandHeader(animationsOn)
            Spacer(Modifier.height(34.dp))
            Text(
                text = "Sign in",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = CL.Moon,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Use your official SOA portal ID to keep your attendance, results and timetable up to date in CampusLinx.",
                style = MaterialTheme.typography.bodyMedium,
                color = CL.MoonMuted,
            )
            Spacer(Modifier.height(22.dp))

            LoginCard {
                if (otpMode != null && !otpRequired) {
                    Text("OTP-only login", style = MaterialTheme.typography.titleSmall, color = CL.Moon)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "The portal asked for an OTP before a password. CampusLinx supports the ID + password + captcha login only. Please use the official portal for this account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.MoonMuted,
                    )
                    Spacer(Modifier.height(14.dp))
                }

                Text("User ID / roll number", style = MaterialTheme.typography.labelMedium, color = CL.MoonMuted)
                Spacer(Modifier.height(6.dp))
                LoginTextField(
                    value = form.userId,
                    onValueChange = { if (it.length <= 40) form.userId = it },
                    placeholder = "Your roll number",
                    enabled = !loading && !otpRequired,
                    leading = AppIcons.Person,
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Next,
                )

                if (!otpRequired) {
                    Spacer(Modifier.height(14.dp))
                    Text("Password", style = MaterialTheme.typography.labelMedium, color = CL.MoonMuted)
                    Spacer(Modifier.height(6.dp))
                    LoginTextField(
                        value = form.password,
                        onValueChange = { if (it.length <= 64) form.password = it },
                        placeholder = "Portal password",
                        enabled = !loading,
                        leading = AppIcons.Shield,
                        trailing = {
                            LoginIconButton(
                                icon = if (showPassword) AppIcons.EyeOff else AppIcons.Eye,
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                                onClick = { showPassword = !showPassword },
                                enabled = !loading,
                                background = Color.Transparent,
                            )
                        },
                        password = !showPassword,
                        imeAction = ImeAction.Next,
                    )

                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Captcha",
                            style = MaterialTheme.typography.labelMedium,
                            color = CL.MoonMuted,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "Tap the picture to change it",
                            style = MaterialTheme.typography.labelSmall,
                            color = CL.MoonFaint,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(CL.Moon)
                                .clickable(enabled = !loading, role = Role.Button, onClick = { loadCaptcha() }),
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = captchaBmp
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "Captcha picture. Tap to refresh.",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(56.dp)
                                        .padding(horizontal = 10.dp),
                                )
                            } else if (loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = CL.Dusk,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text("Tap to load captcha", style = MaterialTheme.typography.bodySmall, color = CL.Dusk)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        LoginIconButton(
                            icon = AppIcons.Refresh,
                            contentDescription = "Refresh captcha",
                            onClick = { if (!loading) loadCaptcha() },
                            enabled = !loading,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    LoginTextField(
                        value = form.captchaText,
                        onValueChange = { if (it.length <= 12) form.captchaText = it },
                        placeholder = "Type the characters above",
                        enabled = !loading,
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done,
                        onSubmit = { signIn() },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(CL.Corona.copy(alpha = 0.10f))
                            .border(1.dp, CL.Corona.copy(alpha = 0.40f), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                    ) {
                        Column {
                            Text(
                                text = "The portal asked for a one-time password (OTP).",
                                style = MaterialTheme.typography.titleSmall,
                                color = CL.Moon,
                            )
                            if (otpPhoneMsg.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text("SMS: $otpPhoneMsg", style = MaterialTheme.typography.bodySmall, color = CL.MoonMuted)
                            }
                            if (otpEmailMsg.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text("Email: $otpEmailMsg", style = MaterialTheme.typography.bodySmall, color = CL.MoonMuted)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("OTP", style = MaterialTheme.typography.labelMedium, color = CL.MoonMuted)
                    Spacer(Modifier.height(6.dp))
                    LoginTextField(
                        value = form.otpValue,
                        onValueChange = { if (it.length <= 10) form.otpValue = it },
                        placeholder = "Enter the OTP",
                        enabled = !loading,
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                        onSubmit = { signIn() },
                    )
                }

                if (error.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CL.Flare.copy(alpha = 0.14f))
                            .border(1.dp, CL.Flare.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Text(error, style = MaterialTheme.typography.bodySmall, color = CL.Moon)
                    }
                }
                if (notice.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CL.Corona.copy(alpha = 0.12f))
                            .border(1.dp, CL.Corona.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Text(notice, style = MaterialTheme.typography.bodySmall, color = CL.Moon)
                    }
                }

                Spacer(Modifier.height(20.dp))
                if (otpRequired) {
                    LoginPrimaryButton(
                        text = if (loading) "Verifying…" else "Verify OTP",
                        loading = loading,
                        enabled = !loading,
                        onClick = { signIn() },
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryButton(
                        text = "Start over",
                        onClick = {
                            otpRequired = false
                            form.otpValue = ""
                            form.password = ""
                            error = ""
                            notice = ""
                            loadCaptcha()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LoginPrimaryButton(
                        text = if (loading) "Signing in…" else "Sign in",
                        loading = loading,
                        enabled = !loading,
                        onClick = { signIn() },
                    )
                }
            }

            if (savedUserId.isNotBlank() && !otpRequired) {
                Spacer(Modifier.height(16.dp))
                LoginTile(
                    icon = AppIcons.Person,
                    title = "Switch account",
                    subtitle = "Signed in before as $savedUserId",
                    onClick = {
                        if (!loading && !otpRequired) {
                            form.userId = ""
                            form.password = ""
                            form.captchaText = ""
                            error = ""
                            notice = ""
                            showPassword = false
                        }
                    },
                )
            }

            Spacer(Modifier.height(22.dp))
            LoginFooterNote("Your ID and password go only to soaportals.com over HTTPS. The password is never saved or logged on this phone.")
            Spacer(Modifier.height(20.dp))
        }
        if (!bootDone) {
            BootLogoIntro(animationsOn) { bootDone = true }
        }
    }

    // Multiple institutes on one account: the student picks the one to show.
    val pick = pickSession
    if (pick != null) {
        Dialog(
            onDismissRequest = { pickSession = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            NotchedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                containerColor = CL.Dusk,
            ) {
                Text("Choose your institute", style = MaterialTheme.typography.titleMedium, color = CL.Moon)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "This account is linked to more than one institute.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.MoonMuted,
                )
                Spacer(Modifier.height(12.dp))
                pick.institutes.forEach { inst ->
                    NotchedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        containerColor = CL.DuskRaised,
                        onClick = {
                            pickSession = null
                            onLoggedIn(pick.copy(instituteId = inst.value, instituteName = inst.label))
                        },
                    ) {
                        Text(
                            text = inst.label.ifBlank { "Institute" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = CL.Moon,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

private fun decodeCaptcha(c: Captcha): androidx.compose.ui.graphics.ImageBitmap? =
    decodeImageBase64(c.imageBase64)

@Composable
private fun PortalField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Next,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = CL.SandMuted)
        Spacer(Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (enabled) CL.TempleBlueRaised else CL.TempleBlueRaised.copy(alpha = 0.5f))
                .border(1.dp, CL.Stroke, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 13.dp),
        ) {
            if (value.isEmpty()) {
                Text(
                    text = if (password) "••••••••" else " ",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (password) CL.SandFaint.copy(alpha = 0.9f) else CL.SandFaint,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = if (enabled) CL.Sand else CL.SandMuted,
                ),
                cursorBrush = SolidColor(CL.Marigold),
                visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    capitalization = capitalization,
                    autoCorrectEnabled = false,
                    keyboardType = keyboardType,
                    imeAction = imeAction,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// =====================================================================================
// Logged-in area (driven by the saved [PortalSnapshot] so cached data shows instantly)
// =====================================================================================

private sealed interface PortalLoad<out T> {
    data object Loading : PortalLoad<Nothing>
    data class Done<T>(val value: T) : PortalLoad<T>
    data class Failed(val message: String) : PortalLoad<Nothing>
}

private enum class PortalTab(val label: String) {
    Profile("Profile"),
    Attendance("Attendance"),
    Results("Results"),
    Timetable("Timetable"),
}

@Composable
private fun LoggedInPane(
    prefs: Prefs,
    snap: PortalSnapshot,
    onOpenTimetable: () -> Unit,
    onNeedGate: () -> Unit,
    onRefresh: () -> Unit,
    onSignInAgain: () -> Unit,
    onLogout: () -> Unit,
) {
    val session = snap.account ?: return
    var tabName by rememberSaveable { mutableStateOf(PortalTab.Profile.name) }
    val tab = PortalTab.valueOf(tabName)
    // Bumped on every logout/login so stale UI state never leaks to the next account.
    val accountKey = remember(session.token, session.instituteId) {
        session.token.hashCode() * 31 + session.instituteId.hashCode()
    }

    // Keeps "Updated X min ago" fresh without touching the portal.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(snap.lastSyncAt) {
        now = System.currentTimeMillis()
        while (true) {
            delay(10_000)
            now = System.currentTimeMillis()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "CAMPUSLINX",
                    style = MaterialTheme.typography.labelSmall,
                    color = CL.Corona,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = session.name.ifBlank { "Student" },
                    style = MaterialTheme.typography.titleLarge,
                    color = CL.Moon,
                    maxLines = 2,
                )
                val sub = listOf(session.enrollmentNo, session.instituteName).filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(text = sub, style = MaterialTheme.typography.bodySmall, color = CL.MoonMuted, maxLines = 2)
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = if (snap.refreshing) "Updating…" else updatedAgoText(snap.lastSyncAt, now),
                    style = MaterialTheme.typography.labelSmall,
                    color = CL.MoonMuted,
                )
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                onClick = onRefresh,
                enabled = !snap.refreshing,
                shape = RoundedCornerShape(50),
                color = CL.DuskRaised,
                contentColor = CL.Corona,
                border = BorderStroke(1.dp, CL.Stroke),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (snap.refreshing) {
                        CircularProgressIndicator(color = CL.Corona, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = if (snap.refreshing) "Updating…" else "Refresh",
                        style = MaterialTheme.typography.labelMedium,
                        color = CL.Corona,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        if (snap.needsGate) {
            PortalBanner(
                message = "The portal asked for a connection check. Saved data is still shown.",
                action = "Verify",
                tint = CL.Corona,
                onAction = onNeedGate,
            )
        }
        if (snap.needsSignIn) {
            PortalBanner(
                message = "Session expired. Saved data is still shown.",
                action = "Sign in again",
                tint = CL.Flare,
                onAction = onSignInAgain,
            )
        } else if (snap.lastError.isNotBlank() && !snap.refreshing) {
            val authLoss = looksLikeAuthLoss(snap.lastError)
            PortalBanner(
                message = snap.lastError,
                action = if (authLoss) "Sign in again" else "Try again",
                tint = CL.Flare,
                onAction = if (authLoss) onSignInAgain else onRefresh,
            )
        }
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PortalTab.entries.forEach { t ->
                val selected = t == tab
                Surface(
                    onClick = { tabName = t.name },
                    shape = RoundedCornerShape(50),
                    color = if (selected) CL.Corona else CL.DuskRaised,
                    contentColor = if (selected) CL.Void else CL.Moon,
                    border = if (selected) null else BorderStroke(1.dp, CL.Stroke),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = t.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        Box(Modifier.weight(1f)) {
            when (tab) {
                PortalTab.Profile -> ProfileTab(accountKey, snap, onRefresh)
                PortalTab.Attendance -> AttendanceTab(prefs, accountKey, snap, onRefresh)
                PortalTab.Results -> ResultsTab(accountKey, snap, onRefresh)
                PortalTab.Timetable -> PortalTimetableTab(
                    prefs = prefs,
                    accountKey = accountKey,
                    snap = snap,
                    onOpenTimetable = onOpenTimetable,
                    onRefresh = onRefresh,
                )
            }
        }
    }
}

/** Thin notice under the header with one text action (connection check, sign in again, retry). */
@Composable
private fun PortalBanner(
    message: String,
    action: String,
    tint: Color,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.12f))
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = CL.Moon, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(6.dp))
        Text(
            text = action,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = tint,
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onAction)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

/** Small helper that runs a portal call with loading / error / retry states (result detail dialog). */
@Composable
private fun <T> PortalLoader(
    key: Any?,
    onNeedGate: () -> Unit,
    onAuthLost: () -> Unit,
    fetch: suspend () -> T,
    content: @Composable (T, () -> Unit) -> Unit,
) {
    var reload by remember { mutableIntStateOf(0) }
    var state by remember(key) { mutableStateOf<PortalLoad<T>>(PortalLoad.Loading) }
    LaunchedEffect(key, reload) {
        state = PortalLoad.Loading
        state = try {
            PortalLoad.Done(fetch())
        } catch (e: CloudflareCheckNeeded) {
            onNeedGate()
            PortalLoad.Failed("Connection check needed.")
        } catch (e: com.campuslinx.unofficial.portal.PortalAuthLost) {
            PortalStore.setNeedsSignIn()
            onAuthLost()
            PortalLoad.Failed(e.message ?: "Session expired. Sign in again.")
        } catch (e: PortalException) {
            val m = e.message ?: "The portal refused the request."
            if (looksLikeAuthLoss(m)) {
                PortalStore.setNeedsSignIn()
                onAuthLost()
            }
            PortalLoad.Failed(m)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PortalLoad.Failed("Something went wrong. Check your internet and try again.")
        }
    }
    when (val s = state) {
        is PortalLoad.Loading -> PortalWaiting("Loading from the portal…")
        is PortalLoad.Failed -> PortalErrorCard(
            message = s.message,
            onRetry = { reload++ },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        is PortalLoad.Done -> content(s.value) { reload++ }
    }
}

private fun looksLikeAuthLoss(message: String): Boolean {
    val m = message.lowercase()
    return m.contains("token") || m.contains("session") || m.contains("unauthor") || m.contains("login again") || m.contains("sign in again")
}

@Composable
private fun PortalWaiting(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().heightIn(min = 140.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = CL.Corona, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(10.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = CL.MoonMuted)
        }
    }
}

@Composable
private fun PortalErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    extra: String = "",
) {
    Column(modifier.fillMaxWidth()) {
        NotchedCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = CL.Flare.copy(alpha = 0.10f),
            borderColor = CL.Flare.copy(alpha = 0.45f),
        ) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = CL.Moon)
            if (extra.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(extra, style = MaterialTheme.typography.bodySmall, color = CL.MoonMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton(text = "Try again", onClick = onRetry, modifier = Modifier.fillMaxWidth())
    }
}

/** Shown when a tab has nothing cached yet: spinner while syncing, otherwise an error + retry. */
@Composable
private fun PortalMissing(
    snap: PortalSnapshot,
    emptyMessage: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (snap.refreshing || (snap.lastSyncAt == 0L && snap.lastError.isBlank() && !snap.needsSignIn && !snap.needsGate)) {
        PortalWaiting("Loading from the portal…", modifier)
    } else {
        PortalErrorCard(
            message = snap.lastError.ifBlank { emptyMessage },
            onRetry = onRetry,
            modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}

// ------------------------------------------------------------------ Profile

@Composable
private fun ProfileTab(
    accountKey: Int,
    snap: PortalSnapshot,
    onRefresh: () -> Unit,
) {
    val data = snap.profile
    if (data == null) {
        PortalMissing(snap, "No profile details are saved yet.", onRefresh)
        return
    }
    val photo = remember(accountKey, data) { findBase64Image(data) }
    val photoBmp = remember(photo) { photo?.let { decodeImageBase64(it) } }
    val general = data.opt("generalinformation")
    val generalRows = remember(data) { rowsFrom(general) }
    val qualification = data.opt("qualification")
    val qualRows = remember(data) { rowsFrom(qualification) }
    val known = setOf("generalinformation", "qualification", "photo&signature")
    val extraRows = remember(data) { data.strings().filter { it.first !in known && it.second.length <= 120 } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Personal information",
                    style = MaterialTheme.typography.titleMedium,
                    color = CL.Moon,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "Refresh",
                    style = MaterialTheme.typography.labelMedium,
                    color = CL.Corona,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !snap.refreshing, onClick = onRefresh)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        if (photoBmp != null || generalRows.isNotEmpty()) {
            item {
                NotchedCard(containerColor = CL.Dusk) {
                    if (photoBmp != null) {
                        Image(
                            bitmap = photoBmp,
                            contentDescription = "Profile photo from the portal",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .align(Alignment.CenterHorizontally),
                        )
                    }
                    if (photoBmp != null && generalRows.isNotEmpty()) Spacer(Modifier.height(10.dp))
                    generalRows.forEachIndexed { i, (k, v) ->
                        if (i > 0) KeyValueDivider()
                        KeyValueRow(prettyLabel(k), v)
                    }
                }
            }
        }
        if (qualRows.isNotEmpty()) {
            item {
                Text("Qualification", style = MaterialTheme.typography.titleMedium, color = CL.Moon)
            }
            item {
                NotchedCard(containerColor = CL.Dusk) {
                    qualRows.forEachIndexed { i, (k, v) ->
                        if (i > 0) KeyValueDivider()
                        KeyValueRow(prettyLabel(k), v)
                    }
                }
            }
        }
        if (extraRows.isNotEmpty()) {
            item { Text("More details", style = MaterialTheme.typography.titleMedium, color = CL.Moon) }
            item {
                NotchedCard(containerColor = CL.Dusk) {
                    extraRows.forEachIndexed { i, (k, v) ->
                        if (i > 0) KeyValueDivider()
                        KeyValueRow(prettyLabel(k), v)
                    }
                }
            }
        }
        if (generalRows.isEmpty() && qualRows.isEmpty() && extraRows.isEmpty()) {
            item {
                NotchedCard(containerColor = CL.Dusk) {
                    Text(
                        text = "The portal did not include any profile details for this account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.MoonMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyValueDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .height(1.dp)
            .background(CL.Stroke),
    )
}

@Composable
private fun KeyValueRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = CL.MoonMuted,
            modifier = Modifier.weight(0.42f),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = CL.Moon,
            modifier = Modifier.weight(0.58f),
        )
    }
}

// ------------------------------------------------------------------ Attendance

@Composable
private fun AttendanceTab(
    prefs: Prefs,
    accountKey: Int,
    snap: PortalSnapshot,
    onRefresh: () -> Unit,
) {
    val data = snap.attendanceHeader
    if (data == null) {
        PortalMissing(snap, "No attendance details are saved yet.", onRefresh)
        return
    }
    val header = remember(data) {
        val list = data.optJSONArray("headerlist")
        if (list != null && list.length() > 0) list.optJSONObject(0) else null
    }
    val sems = remember(data) {
        val list = data.optJSONArray("semlist") ?: return@remember emptyList<JSONObject>()
        (0 until list.length()).mapNotNull { list.optJSONObject(it) }
    }
    var semIndex by rememberSaveable(accountKey) { mutableIntStateOf(0) }
    val sem = sems.getOrNull(semIndex.coerceIn(0, (sems.size - 1).coerceAtLeast(0)))

    if (header == null || sem == null) {
        PortalErrorCard(
            message = "The portal has no attendance details for this account.",
            onRetry = onRefresh,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        return
    }

    val sty: Any = jsonScalar(header.opt("stynumber")) ?: ""
    val regId = sem.valueAny("registrationid", "registrationId")
    val key = PortalStore.rowKey(sty, regId)
    val rowsArr = snap.attendanceRows[key]

    // Rows of another registration are fetched on demand (the current one is kept fresh by the sync).
    var retry by remember(accountKey, key) { mutableIntStateOf(0) }
    var loadingRows by remember(accountKey, key) { mutableStateOf(rowsArr == null) }
    var rowsError by remember(accountKey, key) { mutableStateOf("") }
    LaunchedEffect(accountKey, key, retry) {
        if (PortalStore.snapshot.value.attendanceRows.containsKey(key)) {
            loadingRows = false
            rowsError = ""
            return@LaunchedEffect
        }
        loadingRows = true
        rowsError = ""
        val ok = PortalSync.refreshRows(prefs, sty, regId)
        loadingRows = false
        if (!ok && !PortalStore.snapshot.value.attendanceRows.containsKey(key)) {
            rowsError = PortalStore.snapshot.value.lastError.ifBlank { "Could not load attendance for this registration." }
        }
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                NotchedCard(containerColor = CL.Dusk) {
                    val rows = listOf(
                        "Name" to header.valueAny("name"),
                        "Enrollment" to header.valueAny("enrollmentno"),
                        "Programme" to header.valueAny("programdesc"),
                        "Branch" to header.valueAny("branchdesc"),
                        "Semester" to header.valueAny("stynumber", "semester"),
                        "Section" to listOf(header.valueAny("section"), header.valueAny("subsection")).filter { it.isNotBlank() }.joinToString(" / "),
                    ).filter { it.second.isNotBlank() }
                    rows.forEachIndexed { i, (k, v) ->
                        if (i > 0) KeyValueDivider()
                        KeyValueRow(k, v)
                    }
                }
            }
            if (sems.size > 1) {
                item {
                    Column {
                        Text(
                            text = "Registration",
                            style = MaterialTheme.typography.labelMedium,
                            color = CL.MoonMuted,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            sems.forEachIndexed { i, s ->
                                val label = s.valueAny("registrationdesc", "registrationcode", "registrationid")
                                val selected = i == semIndex.coerceIn(0, sems.size - 1)
                                Surface(
                                    onClick = { semIndex = i },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) CL.Corona else CL.DuskRaised,
                                    contentColor = if (selected) CL.Void else CL.Moon,
                                    border = if (selected) null else BorderStroke(1.dp, CL.Stroke),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = label.ifBlank { "Registration ${i + 1}" },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = sem.valueAny("registrationdesc", "registrationcode").ifBlank { "Attendance" },
                        style = MaterialTheme.typography.titleMedium,
                        color = CL.Moon,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (snap.refreshing || loadingRows) "Updating…" else "Refresh",
                        style = MaterialTheme.typography.labelMedium,
                        color = CL.Corona,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = !snap.refreshing && !loadingRows) {
                                retry++
                                if (key == snap.currentAttendanceKey) onRefresh()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            item {
                when {
                    rowsArr != null -> {
                        val parsed = remember(key, rowsArr) { PortalAttendance.summary(rowsArr) }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (parsed.subjects.isNotEmpty()) {
                                AttendanceSummaryCard(parsed, key == snap.currentAttendanceKey)
                            }
                            val rows = (0 until rowsArr.length()).mapNotNull { rowsArr.optJSONObject(it) }
                            if (rows.isEmpty()) {
                                NotchedCard(containerColor = CL.Dusk) {
                                    Text(
                                        text = "No attendance rows were returned for this registration yet.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CL.MoonMuted,
                                    )
                                }
                            } else {
                                rows.forEach { row -> AttendanceRowCard(row, rowsArr.length()) }
                                Text(
                                    text = "Values are shown exactly as the portal sends them.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CL.MoonFaint,
                                )
                            }
                        }
                    }
                    loadingRows -> PortalWaiting("Loading attendance from the portal…")
                    else -> PortalErrorCard(
                        message = rowsError.ifBlank { "Could not load attendance for this registration." },
                        onRetry = { retry++ },
                    )
                }
            }
        }
    }
}

/** Compact overview of the parsed attendance (overall %, subjects below 75%, per-subject lines). */
@Composable
private fun AttendanceSummaryCard(s: PortalAttendance.Summary, isCurrent: Boolean) {
    NotchedCard(containerColor = CL.Dusk) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (isCurrent) "Overall attendance · current term" else "Overall attendance",
                    style = MaterialTheme.typography.labelMedium,
                    color = CL.MoonMuted,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${kotlin.math.round(s.overallPercent).toInt()}%",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (s.subjectsBelow75 == 0) CL.Aurora else CL.Corona,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${s.overallPresent} of ${s.overallTotal} classes · ${s.subjects.size} subjects",
                    style = MaterialTheme.typography.labelSmall,
                    color = CL.MoonMuted,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (s.subjectsBelow75 == 0) {
                Pill("All above 75%", CL.Aurora)
            } else {
                Pill("${s.subjectsBelow75} below 75%", CL.Flare)
            }
        }
        Spacer(Modifier.height(10.dp))
        s.subjects.forEach { x ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = x.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.Moon,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text("${x.present}/${x.total}", style = MaterialTheme.typography.labelMedium, color = CL.MoonMuted)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${kotlin.math.round(x.percent).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (x.isSafe) CL.Aurora else CL.Flare,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(46.dp),
                )
            }
        }
    }
}

@Composable
private fun AttendanceRowCard(row: JSONObject, total: Int) {
    NotchedCard(containerColor = CL.Dusk) {
        val titleKey = TITLE_KEYS.firstOrNull { k -> row.keys().asSequence().any { it.equals(k, ignoreCase = true) && row.valueAny(k).isNotBlank() } }
        val title = if (titleKey != null) row.valueAny(titleKey) else "Subject"
        Text(title, style = MaterialTheme.typography.titleSmall, color = CL.Moon)
        Spacer(Modifier.height(6.dp))
        val skip = setOfNotNull(titleKey, "totalclass", "totalclasses") + EXCLUDED_ROW_KEYS
        val stats = row.strings().filter { (k, v) ->
            k.lowercase() !in skip && v.length <= 60
        }
        // Two compact fields per line to keep long rows readable on a phone.
        stats.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                pair.forEach { (k, v) ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
                        Text(
                            text = prettyLabel(k),
                            style = MaterialTheme.typography.labelSmall,
                            color = CL.MoonMuted,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = v,
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.Moon,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(text = "Row of $total", color = CL.MoonMuted)
        }
    }
}

private val TITLE_KEYS = listOf(
    "subjectname", "subjectdesc", "subjectdescription", "paperdesc", "papername",
    "subject", "coursename", "papershortname", "subjecttitle", "componentname", "subjectcode",
)

private val EXCLUDED_ROW_KEYS = setOf(
    "subjectid", "subjectcomponentid", "studentid", "registrationid", "instituteid", "cmpidkey",
    "hidden", "encrypt", "url", "link", "colorkey", "gradecolor",
)

// ------------------------------------------------------------------ Results

@Composable
private fun ResultsTab(
    accountKey: Int,
    snap: PortalSnapshot,
    onRefresh: () -> Unit,
) {
    val session = snap.account ?: return
    var detailFor by remember { mutableStateOf<JSONObject?>(null) }
    val data = snap.results
    val sems = remember(data) { if (data != null) firstObjectArray(data, "semesterList") else emptyList() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Semester results",
                    style = MaterialTheme.typography.titleMedium,
                    color = CL.Moon,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (snap.refreshing) "Updating…" else "Refresh",
                    style = MaterialTheme.typography.labelMedium,
                    color = CL.Corona,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !snap.refreshing, onClick = onRefresh)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        when {
            sems.isNotEmpty() -> {
                items(sems.size) { i ->
                    val sem = sems[i]
                    val title = sem.valueAny("semesterDesc", "semesterdesc", "semdesc", "semester", "description")
                        .ifBlank { "Semester ${sem.valueAny("stynumber", "semesternumber")}" }
                    val sgpa = sem.valueAny("sgpa", "SGPA")
                    val cgpa = sem.valueAny("cgpa", "CGPA")
                    NotchedCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = CL.Dusk,
                        onClick = { detailFor = sem },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleSmall, color = CL.Moon)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (sgpa.isNotBlank()) Pill("SGPA $sgpa", CL.Aurora)
                                    if (cgpa.isNotBlank()) Pill("CGPA $cgpa", CL.Corona)
                                }
                            }
                            Text(
                                text = "View subjects",
                                style = MaterialTheme.typography.labelSmall,
                                color = CL.MoonMuted,
                            )
                        }
                    }
                }
            }
            data != null || snap.resultsNote.isNotBlank() -> {
                item {
                    NotchedCard(containerColor = CL.Dusk) {
                        Text(
                            text = snap.resultsNote.ifBlank { "No results are published for this account yet." },
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.MoonMuted,
                        )
                    }
                }
            }
            snap.refreshing || (snap.lastSyncAt == 0L && snap.lastError.isBlank() && !snap.needsSignIn && !snap.needsGate) -> {
                item { PortalWaiting("Loading from the portal…") }
            }
            snap.resultsError.isNotBlank() || snap.lastError.isNotBlank() -> {
                item {
                    PortalErrorCard(
                        message = snap.resultsError.ifBlank { snap.lastError },
                        onRetry = onRefresh,
                    )
                }
            }
            else -> {
                item {
                    NotchedCard(containerColor = CL.Dusk) {
                        Text(
                            text = "No results are published for this account yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.MoonMuted,
                        )
                    }
                }
            }
        }
    }

    val detail = detailFor
    if (detail != null) {
        ResultDetailDialog(
            session = session,
            sem = detail,
            onNeedGate = { PortalStore.setNeedsGate() },
            onDismiss = { detailFor = null },
        )
    }
}

@Composable
internal fun ResultDetailDialog(
    session: PortalSessionData,
    sem: JSONObject,
    onNeedGate: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        NotchedCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            containerColor = CL.Dusk,
        ) {
            val title = sem.valueAny("semesterDesc", "semesterdesc", "semdesc", "semester", "description")
                .ifBlank { "Semester ${sem.valueAny("stynumber", "semesternumber")}" }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = CL.Moon,
                    modifier = Modifier.weight(1f),
                )
                CircleIconButton(
                    icon = AppIcons.Close,
                    contentDescription = "Close result details",
                    onClick = onDismiss,
                )
            }
            Spacer(Modifier.height(10.dp))
            val sty: Any = jsonScalar(sem.opt("stynumber")) ?: ""
            PortalLoader(
                key = session.token.hashCode() to sty.toString(),
                onNeedGate = onNeedGate,
                onAuthLost = onDismiss,
                fetch = { PortalApi.resultDetail(session.token, session.instituteId, sty) },
            ) { detailData, reload ->
                val semester = firstObjectArray(detailData, "semesterList").firstOrNull() ?: detailData
                val subjects = firstObjectArray(
                    semester, "subjectList", "studentsubjectlist", "subjectlist", "subjectdetails",
                ).ifEmpty { firstObjectArray(detailData, "subjectList", "studentsubjectlist", "subjectlist", "subjectdetails") }
                val semStats = semester.strings().filter { (k, _) -> k.lowercase().let { it == "sgpa" || it == "cgpa" } }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (semStats.isNotEmpty()) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                semStats.forEach { (k, v) -> Pill("${prettyLabel(k)} $v", if (k.equals("sgpa", true)) CL.Aurora else CL.Corona) }
                            }
                        }
                    }
                    if (subjects.isEmpty()) {
                        item {
                            // Unknown layout: show whatever scalar details came back.
                            val rows = semester.strings().filter { it.second.length <= 80 }
                            NotchedCard(containerColor = CL.DuskRaised) {
                                rows.forEachIndexed { i, (k, v) ->
                                    if (i > 0) KeyValueDivider()
                                    KeyValueRow(prettyLabel(k), v)
                                }
                            }
                        }
                    } else {
                        items(subjects.size) { i ->
                            SubjectCard(subjects[i])
                        }
                    }
                    item { Spacer(Modifier.height(4.dp)) }
                    item {
                        SecondaryButton(text = "Reload subjects", onClick = reload, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun SubjectCard(subject: JSONObject) {
    val name = subject.valueAny("subjectdesc", "subjectname", "subject", "paperdesc", "papername", "subjectcode")
        .ifBlank { "Subject" }
    val credits = subject.valueAny("course_credits", "coursecredits", "credits", "credit")
    val earned = subject.valueAny("earned_credit", "earnedcredit")
    val sgpaPoint = subject.valueAny("sgpapoint", "sgpa_point", "gradepoint", "grade_point")
    val cgpaPoint = subject.valueAny("cgpapoint", "cgpa_point")
    val minor = subject.valueAny("minorsubject", "isMinor")
    NotchedCard(containerColor = CL.DuskRaised) {
        Text(name, style = MaterialTheme.typography.titleSmall, color = CL.Moon)
        Spacer(Modifier.height(6.dp))
        val pills = buildList {
            if (credits.isNotBlank()) add("Credits $credits" to CL.MoonMuted)
            if (earned.isNotBlank()) add("Earned $earned" to CL.Aurora)
            if (sgpaPoint.isNotBlank()) add("SGPA pts $sgpaPoint" to CL.Corona)
            if (cgpaPoint.isNotBlank()) add("CGPA pts $cgpaPoint" to CL.Corona)
            if (minor.equals("Y", true) || minor.equals("1") || minor.equals("true", true)) add("Minor" to CL.Flare)
        }
        pills.chunked(3).forEach { line ->
            Row(
                modifier = Modifier.padding(bottom = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                line.forEach { (t, c) -> Pill(t, c) }
            }
        }
    }
}

// ------------------------------------------------------------------ Timetable tab (inside Portal)

/**
 * Class timetable straight from the official portal: `studentstaffView/getRegCode` lists the terms,
 * `studentstaffView/getstudent-timetable` returns the grid for the chosen term. The sync layer saves
 * readable classes automatically for Home's "Today's classes"; this tab shows them and lets the
 * user switch term. Photo import stays at the bottom as an alternative.
 */
@Composable
private fun PortalTimetableTab(
    prefs: Prefs,
    accountKey: Int,
    snap: PortalSnapshot,
    onOpenTimetable: () -> Unit,
    onRefresh: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val saved by prefs.timetable.collectAsStateWithLifecycle()
    var switching by remember { mutableStateOf(false) }
    var switchError by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }

    val regs = snap.timetableRegs
    val reg = regs.firstOrNull { it.id == snap.timetableRegId }
        ?: regs.firstOrNull { it.id == snap.timetableRegAuto }
        ?: regs.firstOrNull()
    val regsNeverLoaded = regs.isEmpty() && snap.timetableRegsAt == 0L

    // Terms never downloaded yet (e.g. first sync failed before reaching the timetable step): ask once.
    LaunchedEffect(accountKey, retry) {
        if (PortalStore.snapshot.value.timetableRegsAt == 0L && PortalStore.snapshot.value.account != null) {
            PortalSync.refresh(prefs)
        }
    }

    fun loadReg(id: String) {
        if (switching) return
        scope.launch {
            switching = true
            switchError = ""
            val ok = PortalSync.selectTimetableReg(prefs, id)
            switching = false
            if (!ok) switchError = PortalStore.snapshot.value.lastError.ifBlank { "Could not load that term's timetable." }
        }
    }

    val result = snap.timetable?.takeIf { it.let { _ -> snap.timetableRegId == reg?.id } }
    val slots = result?.slots.orEmpty()
    val inUse = slots.isNotEmpty() && saved == slots

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            NotchedCard(containerColor = CL.Dusk) {
                Text("Class timetable from the portal", style = MaterialTheme.typography.titleSmall, color = CL.Moon)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Loaded from the official portal for your signed-in account and saved on this phone. Readable classes are used for Today's classes automatically — no photo or typing needed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.MoonMuted,
                )
            }
        }

        if (regsNeverLoaded) {
            item {
                if (snap.refreshing || switching) {
                    PortalTimetableLoading("Loading terms from the portal…")
                } else {
                    PortalErrorCard(
                        message = "Terms could not be loaded from the portal yet.",
                        onRetry = { retry++ },
                    )
                }
            }
        } else if (regs.isEmpty()) {
            item {
                NotchedCard(containerColor = CL.Dusk) {
                    Text(
                        text = "The portal has no class timetable published for your account yet. You can still use a timetable photo below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CL.MoonMuted,
                    )
                }
            }
        } else {
            if (regs.size > 1) {
                item {
                    Column {
                        Text("Choose the term", style = MaterialTheme.typography.labelMedium, color = CL.MoonMuted)
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(regs, key = { it.id }) { item ->
                                val selected = item.id == reg?.id
                                Surface(
                                    onClick = { if (!switching && item.id != reg?.id) loadReg(item.id) },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) CL.Corona else CL.DuskRaised,
                                    contentColor = if (selected) CL.Void else CL.Moon,
                                    border = if (selected) null else BorderStroke(1.dp, CL.Stroke),
                                ) {
                                    Text(
                                        text = item.code,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            when {
                switching || (snap.refreshing && result == null) -> item { PortalTimetableLoading("Loading the timetable from the portal…") }
                switchError.isNotBlank() -> item {
                    PortalErrorCard(
                        message = switchError,
                        onRetry = { reg?.let { loadReg(it.id) } ?: run { retry++ } },
                    )
                }
                result == null -> item {
                    NotchedCard(containerColor = CL.Dusk) {
                        Text(
                            text = "The timetable for this term is not loaded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CL.MoonMuted,
                        )
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            text = "Load timetable",
                            onClick = { reg?.let { loadReg(it.id) } ?: run { retry++ } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                else -> {
                    item {
                        NotchedCard(
                            containerColor = if (inUse) CL.Aurora.copy(alpha = 0.10f) else CL.Dusk,
                            borderColor = if (inUse) CL.Aurora.copy(alpha = 0.45f) else CL.Stroke,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            slots.isEmpty() -> "No classes with readable times"
                                            else -> "${slots.size} classes · ${reg?.code.orEmpty()}"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = CL.Moon,
                                    )
                                    if (result.skipped > 0) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${result.skipped} entries had no readable time and were left out.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CL.MoonMuted,
                                        )
                                    }
                                }
                                if (inUse) Pill("IN USE", CL.Aurora)
                            }
                            if (slots.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                if (inUse) {
                                    Text(
                                        text = "Home's Today's classes are using this timetable.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CL.MoonMuted,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    SecondaryButton(
                                        text = "Use for Today's classes",
                                        onClick = { prefs.saveTimetable(slots) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    PrimaryButton(
                                        text = "Use for Today's classes",
                                        onClick = { prefs.saveTimetable(slots) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                    if (slots.isEmpty()) {
                        item {
                            NotchedCard(containerColor = CL.Dusk) {
                                Text(
                                    text = "The portal sent a timetable for this term, but none of its entries had a time the app could read. Try another term if there is one, or use a timetable photo below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CL.MoonMuted,
                                )
                            }
                        }
                    }
                    val byDay = slots.groupBy { it.day }
                    byDay.keys.sorted().forEach { day ->
                        val daySlots = byDay.getValue(day)
                        item(key = "tt-day-$day") {
                            Text(
                                text = "${TimetableParser.dayLong(day)} · ${daySlots.size}",
                                style = MaterialTheme.typography.titleSmall,
                                color = CL.Moon,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        items(daySlots.size, key = { i -> "tt-slot-$day-$i" }) { i ->
                            val s = daySlots[i]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CL.DuskRaised)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "%02d:%02d–%02d:%02d".format(s.start.hour, s.start.minute, s.end.hour, s.end.minute),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CL.Corona,
                                    modifier = Modifier.width(96.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(s.subject, style = MaterialTheme.typography.bodyMedium, color = CL.Moon)
                                    val sub = listOf(s.room, s.code).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(sub, style = MaterialTheme.typography.labelSmall, color = CL.MoonMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            NotchedCard(containerColor = CL.Dusk) {
                Text("Timetable from a photo (old way)", style = MaterialTheme.typography.titleSmall, color = CL.Moon)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Reading a photo can misread rooms and times. Use it only if the portal timetable above is not available. Text is read on this phone and nothing is uploaded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CL.MoonMuted,
                )
                Spacer(Modifier.height(12.dp))
                SecondaryButton(
                    text = if (saved.isEmpty()) "Choose timetable photo" else "Replace with a timetable photo",
                    onClick = onOpenTimetable,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (saved.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        text = "Remove timetable from Today's classes",
                        onClick = { prefs.clearTimetable() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PortalTimetableLoading(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(color = CL.Corona, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = CL.MoonMuted)
    }
}

// ------------------------------------------------------------------ JSON helpers

private fun JSONObject.strings(): List<Pair<String, String>> {
    val out = ArrayList<Pair<String, String>>()
    val keys = keys()
    while (keys.hasNext()) {
        val k = keys.next()
        val s = scalarText(opt(k))
        if (s.isNotEmpty()) out.add(k to s)
    }
    return out
}

private fun scalarText(v: Any?): String = when (v) {
    null, JSONObject.NULL -> ""
    is String -> v.trim().let { if (it == "null") "" else it }
    is Number, is Boolean -> v.toString()
    else -> ""
}

internal fun JSONObject.valueAny(vararg names: String): String {
    val allKeys = keys().asSequence().toList()
    for (n in names) {
        val k = allKeys.firstOrNull { it.equals(n, ignoreCase = true) } ?: continue
        val s = scalarText(opt(k))
        if (s.isNotEmpty()) return s
    }
    return ""
}

/** Raw scalar (keeps numbers as numbers, e.g. stynumber). */
private fun jsonScalar(v: Any?): Any? = when (v) {
    null, JSONObject.NULL -> null
    is String -> v.trim().takeIf { it.isNotEmpty() && it != "null" }
    is Number, is Boolean -> v
    else -> null
}

/** Flattens a JSON object or array of objects into label/value rows. */
private fun rowsFrom(v: Any?): List<Pair<String, String>> = when (v) {
    is JSONObject -> v.strings().filter { it.second.length <= 160 }
    is JSONArray -> {
        val out = ArrayList<Pair<String, String>>()
        for (i in 0 until v.length()) {
            val o = v.optJSONObject(i) ?: continue
            o.strings().filter { it.second.length <= 160 }.forEach { out.add(it) }
        }
        out
    }
    else -> emptyList()
}

internal fun firstObjectArray(obj: JSONObject, vararg names: String): List<JSONObject> {
    val allKeys = obj.keys().asSequence().toList()
    val key = names.firstNotNullOfOrNull { n -> allKeys.firstOrNull { it.equals(n, ignoreCase = true) } } ?: return emptyList()
    val arr = obj.optJSONArray(key) ?: return emptyList()
    return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
}

/** Deep search for a base64 image string (profile photo) in the portal response. */
private fun findBase64Image(v: Any?, depth: Int = 0): String? {
    if (depth > 5) return null
    when (v) {
        is String -> {
            val t = v.trim()
            if (t.length > 200 && (t.startsWith("/9j/") || t.startsWith("iVBOR") || t.startsWith("data:image"))) return t
        }
        is JSONObject -> {
            val keys = v.keys()
            while (keys.hasNext()) {
                findBase64Image(v.opt(keys.next()), depth + 1)?.let { return it }
            }
        }
        is JSONArray -> {
            for (i in 0 until v.length()) findBase64Image(v.opt(i), depth + 1)?.let { return it }
        }
    }
    return null
}

private fun decodeImageBase64(raw: String, maxSidePx: Int = 1024, maxBytes: Int = 2 * 1024 * 1024): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val b64 = raw.substringAfter("base64,", raw).trim()
    if (b64.isEmpty() || b64.length > maxBytes * 4L / 3L + 16L) return@runCatching null
    val bytes = Base64.decode(b64, Base64.DEFAULT)
    if (bytes.isEmpty() || bytes.size > maxBytes) return@runCatching null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSidePx) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
}.getOrNull()

private fun prettyLabel(key: String): String {
    val spaced = key
        .replace('_', ' ')
        .replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (spaced.isEmpty()) return key
    return spaced.lowercase()
        .replaceFirstChar { it.uppercase() }
        .replace(Regex("\\bid\\b"), "ID")
        .replace(Regex("\\bno\\b"), "No.")
        .replace(Regex("\\burl\\b"), "URL")
        .replace(Regex("\\bdob\\b"), "DOB")
        .replace(Regex("\\bemail\\b"), "Email")
}
