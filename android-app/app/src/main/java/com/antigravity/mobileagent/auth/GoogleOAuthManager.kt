package com.antigravity.mobileagent.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.antigravity.mobileagent.agent.AntigravityApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class GoogleAccountState(
    val isSignedIn: Boolean = false,
    val email: String = "",
    val name: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val projectId: String = "",
    val expiresAtMs: Long = 0L,
    val error: String? = null,
)

object GoogleOAuthManager {
    private const val PREF_NAME = "google_oauth_prefs"
    private const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
    private const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    private const val USERINFO_ENDPOINT = "https://www.googleapis.com/oauth2/v3/userinfo"

    // Copied from D:\SRC2026\routerai\src\server\providers\antigravity\manager.ts
    // This is a Desktop-type client: only loopback (http://127.0.0.1:<port>) redirects are allowed.
    private const val CLIENT_ID =
        "1071006060591-tmhssin2h21lcre235vtolojh4g403ep.apps.googleusercontent.com"
    // Injected at build time from local.properties (GOOGLE_OAUTH_CLIENT_SECRET); never committed.
    private val CLIENT_SECRET: String = com.antigravity.mobileagent.BuildConfig.GOOGLE_OAUTH_CLIENT_SECRET

    private const val SIGN_IN_TIMEOUT_MS = 5 * 60 * 1000

    private const val SCOPES =
        "https://www.googleapis.com/auth/cloud-platform https://www.googleapis.com/auth/userinfo.email " +
            "https://www.googleapis.com/auth/userinfo.profile https://www.googleapis.com/auth/cclog " +
            "https://www.googleapis.com/auth/experimentsandconfigs"

    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val _account = MutableStateFlow(GoogleAccountState())
    val account: StateFlow<GoogleAccountState> = _account


    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val email = prefs.getString("email", "").orEmpty()
        val refreshToken = prefs.getString("refresh_token", "").orEmpty()
        val accessToken = prefs.getString("access_token", "").orEmpty()
        val projectId = prefs.getString("project_id", "").orEmpty()
        if (email.isNotBlank() && projectId.isNotBlank() && (accessToken.isNotBlank() || refreshToken.isNotBlank())) {
            _account.value = GoogleAccountState(
                isSignedIn = true,
                email = email,
                name = prefs.getString("name", email).orEmpty(),
                accessToken = accessToken,
                refreshToken = refreshToken,
                projectId = projectId,
                expiresAtMs = prefs.getLong("expires_at_ms", 0L),
            )
        }
    }

    private var signInJob: Job? = null
    private var signInServer: ServerSocket? = null

    /**
     * Opens Google sign-in in the browser and waits for the redirect on a loopback
     * server (http://127.0.0.1:<random port>/callback), then exchanges the code.
     */
    fun startSignIn(context: Context) {
        val appContext = context.applicationContext
        cancelPendingSignIn()

        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        server.soTimeout = SIGN_IN_TIMEOUT_MS
        signInServer = server
        val redirectUri = "http://127.0.0.1:${server.localPort}/callback"

        val verifier = generateRandomBase64Url(48)
        val challenge = sha256Base64Url(verifier)
        val state = generateRandomBase64Url(24)

        val authUri = Uri.parse(AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state)
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()

        _account.value = _account.value.copy(error = null)

        signInJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                val callback = awaitCallback(server)
                val error = callback.getQueryParameter("error")
                if (!error.isNullOrBlank()) throw IllegalStateException("Google OAuth error: $error")
                if (callback.getQueryParameter("state") != state) {
                    throw IllegalStateException("OAuth state ไม่ตรงกัน")
                }
                val code = callback.getQueryParameter("code")
                    ?: throw IllegalStateException("Google ไม่ส่ง authorization code กลับมา")
                completeSignIn(appContext, code, verifier, redirectUri)
            } catch (t: Throwable) {
                _account.value = _account.value.copy(error = t.message ?: t.toString())
            } finally {
                runCatching { server.close() }
                if (signInServer === server) signInServer = null
            }
        }

        context.startActivity(
            Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun cancelPendingSignIn() {
        signInJob?.cancel()
        signInServer?.let { runCatching { it.close() } }
        signInJob = null
        signInServer = null
    }

    /** Blocks until the browser hits /callback; ignores other requests (e.g. favicon). */
    private fun awaitCallback(server: ServerSocket): Uri {
        while (true) {
            server.accept().use { socket ->
                val requestLine = socket.getInputStream().bufferedReader().readLine().orEmpty()
                val target = requestLine.split(" ").getOrNull(1).orEmpty()
                val uri = Uri.parse("http://127.0.0.1$target")
                val isCallback = uri.path == "/callback"
                val html = if (isCallback) {
                    "<html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>" +
                        "<body style=\"font-family:sans-serif;background:#09090b;color:#f4f4f5;text-align:center;padding:3rem\">" +
                        "<h2>เข้าสู่ระบบด้วย Google สำเร็จ</h2><p>กลับไปที่แอพ Antigravity Mobile Agent ได้เลย</p></body></html>"
                } else ""
                val bytes = html.toByteArray(Charsets.UTF_8)
                val status = if (isCallback) "200 OK" else "404 Not Found"
                socket.getOutputStream().apply {
                    write(
                        ("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray()
                    )
                    write(bytes)
                    flush()
                }
                if (isCallback) return uri
            }
        }
    }

    private fun completeSignIn(context: Context, code: String, verifier: String, redirectUri: String) {
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("client_id", CLIENT_ID)
            .add("client_secret", CLIENT_SECRET)
            .add("redirect_uri", redirectUri)
            .add("code_verifier", verifier)
            .build()

        val tokenRaw = httpClient.newCall(Request.Builder().url(TOKEN_ENDPOINT).post(form).build())
            .execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Token exchange failed (${resp.code}): $body")
                }
                body
            }

        val tokenObj = json.parseToJsonElement(tokenRaw).jsonObject
        val accessToken = tokenObj["access_token"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("Google ไม่ส่ง access_token กลับมา")
        val refreshToken = tokenObj["refresh_token"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("Google ไม่ส่ง refresh_token กลับมา")
        val expiresIn = tokenObj["expires_in"]?.jsonPrimitive?.longOrNull
            ?: throw IllegalStateException("Google ไม่ส่ง expires_in กลับมา")
        val expiresAtMs = System.currentTimeMillis() + expiresIn * 1000L

        val (email, name) = fetchUserInfo(accessToken)
        val projectId = AntigravityApi.discoverProjectId(accessToken)
        saveAccount(context, email, name, accessToken, refreshToken, expiresAtMs, projectId)
        _account.value = GoogleAccountState(
            isSignedIn = true,
            email = email,
            name = name,
            accessToken = accessToken,
            refreshToken = refreshToken,
            projectId = projectId,
            expiresAtMs = expiresAtMs,
            error = null,
        )
    }

    suspend fun getValidAccessToken(context: Context): String =
        withContext(Dispatchers.IO) {
            val cur = _account.value
            if (!cur.isSignedIn) {
                throw IllegalStateException("กรุณา Sign in with Google ก่อนใช้งานโหมดนี้")
            }
            if (cur.accessToken.isNotBlank() && System.currentTimeMillis() < cur.expiresAtMs - 60_000L) {
                return@withContext cur.accessToken
            }
            if (cur.refreshToken.isBlank()) {
                throw IllegalStateException("Token หมดอายุ กรุณา Sign in with Google ใหม่อีกครั้ง")
            }

            val form = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", CLIENT_ID)
                .add("client_secret", CLIENT_SECRET)
                .add("refresh_token", cur.refreshToken)
                .build()

            val req = Request.Builder().url(TOKEN_ENDPOINT).post(form).build()
            val raw = httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Refresh token failed (${resp.code}): $body")
                }
                body
            }

            val obj = json.parseToJsonElement(raw).jsonObject
            val newAccess = obj["access_token"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("Google ไม่ส่ง access_token กลับมา")
            val expiresIn = obj["expires_in"]?.jsonPrimitive?.longOrNull
                ?: throw IllegalStateException("Google ไม่ส่ง expires_in กลับมา")
            val newExpiresAt = System.currentTimeMillis() + expiresIn * 1000L

            saveAccount(context, cur.email, cur.name, newAccess, cur.refreshToken, newExpiresAt, cur.projectId)
            _account.value = cur.copy(accessToken = newAccess, expiresAtMs = newExpiresAt)
            newAccess
        }

    fun signOut(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        _account.value = GoogleAccountState()
    }

    private fun fetchUserInfo(accessToken: String): Pair<String, String> {
        val req = Request.Builder()
            .url(USERINFO_ENDPOINT)
            .addHeader("Authorization", "Bearer $accessToken")
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("userinfo failed (${resp.code})")
            val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val email = obj["email"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("Google ไม่ส่ง email กลับมา")
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: email
            Pair(email, name)
        }
    }

    private fun saveAccount(
        context: Context,
        email: String,
        name: String,
        accessToken: String,
        refreshToken: String,
        expiresAtMs: Long,
        projectId: String,
    ) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().apply {
            putString("email", email)
            putString("name", name)
            putString("access_token", accessToken)
            putString("refresh_token", refreshToken)
            putLong("expires_at_ms", expiresAtMs)
            putString("project_id", projectId)
            apply()
        }
    }

    private fun generateRandomBase64Url(numBytes: Int): String {
        val bytes = ByteArray(numBytes)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
