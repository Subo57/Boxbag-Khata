package com.example.security

import com.example.BuildConfig
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Url
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class DeviceInfoPayload(
    val deviceId: String,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String,
    val hardware: String,
    val board: String,
    val androidVersion: String,
    val sdkInt: Int,
    val securityPatch: String,
    val buildFingerprint: String,
    val supportedAbis: String,
    val appPackage: String,
    val appVersion: String,
    val signingCertSha256: String,
    val requestedAtUtc: String
)

@JsonClass(generateAdapter = true)
data class ActivationRequestBody(
    val action: String = "request",
    val ownerEmail: String,
    val requestId: String,
    val deviceInfo: DeviceInfoPayload
)

@JsonClass(generateAdapter = true)
data class ActivationVerifyBody(
    val action: String = "verify",
    val ownerEmail: String,
    val requestId: String,
    val deviceId: String,
    val activationId: String,
    val password: String
)

@JsonClass(generateAdapter = true)
data class ActivationApiResponse(
    val ok: Boolean = false,
    val verified: Boolean = false,
    val requestId: String? = null,
    val message: String? = null
)

interface ActivationWebhookApi {
    @POST
    suspend fun requestCredentials(
        @Url url: String,
        @Body body: ActivationRequestBody
    ): Response<ResponseBody>

    @POST
    suspend fun verifyCredentials(
        @Url url: String,
        @Body body: ActivationVerifyBody
    ): Response<ResponseBody>
}

class ActivationNetworkClient {

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val api: ActivationWebhookApi by lazy {
        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
        Retrofit.Builder()
            .baseUrl("https://localhost/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(ActivationWebhookApi::class.java)
    }

    fun isWebhookConfigured(): Boolean {
        val url = BuildConfig.ACTIVATION_WEBHOOK_URL.trim()
        return url.startsWith("https://", ignoreCase = true) && url.length > 10
    }

    suspend fun sendActivationRequest(snapshot: DeviceSnapshot): Result<String> {
        val webhookUrl = BuildConfig.ACTIVATION_WEBHOOK_URL.trim()
        if (!isWebhookConfigured()) {
            return Result.failure(
                IllegalStateException(
                    "Activation webhook is not configured yet. Add ACTIVATION_WEBHOOK_URL in AI Studio Secrets."
                )
            )
        }
        val requestId = UUID.randomUUID().toString().take(12).uppercase()
        val utcFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val payload = ActivationRequestBody(
            action = "request",
            ownerEmail = DeviceSecurityGuard.OWNER_EMAIL,
            requestId = requestId,
            deviceInfo = DeviceInfoPayload(
                deviceId = snapshot.deviceId,
                manufacturer = snapshot.manufacturer,
                brand = snapshot.brand,
                model = snapshot.model,
                device = snapshot.device,
                product = snapshot.product,
                hardware = snapshot.hardware,
                board = snapshot.board,
                androidVersion = snapshot.androidVersion,
                sdkInt = snapshot.sdkInt,
                securityPatch = snapshot.securityPatch,
                buildFingerprint = snapshot.buildFingerprint,
                supportedAbis = snapshot.supportedAbis,
                appPackage = snapshot.appPackage,
                appVersion = snapshot.appVersion,
                signingCertSha256 = snapshot.signingCertSha256,
                requestedAtUtc = utcFmt.format(Date())
            )
        )
        return try {
            val httpResponse = api.requestCredentials(webhookUrl, payload)
            if (!httpResponse.isSuccessful) {
                return Result.failure(
                    IllegalStateException("Activation webhook returned HTTP ${httpResponse.code()}.")
                )
            }
            val rawBody = httpResponse.body()?.string()?.trim().orEmpty()
            if (isHtmlResponse(rawBody)) {
                return Result.failure(
                    IllegalStateException(
                        "Webhook returned an HTML page instead of JSON. Ensure your Google Apps Script Web App is deployed with access set to \"Anyone\"."
                    )
                )
            }
            if (rawBody.startsWith("{")) {
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                if (json != null) {
                    if (json.has("ok") && !json.optBoolean("ok", true)) {
                        val msg = json.optString("message").takeIf { it.isNotBlank() }
                            ?: "Activation server rejected the request."
                        return Result.failure(IllegalStateException(msg))
                    }
                    val serverReqId = json.optString("requestId").takeIf { it.isNotBlank() }
                    return Result.success(serverReqId ?: requestId)
                }
            }
            Result.success(requestId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyActivation(
        snapshot: DeviceSnapshot,
        requestId: String,
        activationId: String,
        password: String
    ): Result<Boolean> {
        val webhookUrl = BuildConfig.ACTIVATION_WEBHOOK_URL.trim()
        if (!isWebhookConfigured()) {
            return Result.failure(
                IllegalStateException(
                    "Activation webhook is not configured yet. Add ACTIVATION_WEBHOOK_URL in AI Studio Secrets."
                )
            )
        }
        return try {
            val httpResponse = api.verifyCredentials(
                url = webhookUrl,
                body = ActivationVerifyBody(
                    action = "verify",
                    ownerEmail = DeviceSecurityGuard.OWNER_EMAIL,
                    requestId = requestId.trim(),
                    deviceId = snapshot.deviceId,
                    activationId = activationId.trim(),
                    password = password
                )
            )
            if (!httpResponse.isSuccessful) {
                return Result.failure(
                    IllegalStateException("Activation server returned HTTP ${httpResponse.code()}.")
                )
            }
            val rawBody = httpResponse.body()?.string()?.trim().orEmpty()
            if (isHtmlResponse(rawBody)) {
                return Result.failure(
                    IllegalStateException(
                        "Webhook returned an HTML page instead of JSON. Ensure your Google Apps Script Web App is deployed with access set to \"Anyone\"."
                    )
                )
            }
            val json = runCatching { JSONObject(rawBody) }.getOrNull()
                ?: return Result.failure(
                    IllegalStateException("Unexpected response from activation server.")
                )
            val ok = json.optBoolean("ok", false)
            val verified = json.optBoolean("verified", false)
            if (ok && verified) {
                Result.success(true)
            } else {
                val msg = json.optString("message").takeIf { it.isNotBlank() }
                    ?: "Invalid Activation ID or Password for this device."
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun isHtmlResponse(rawBody: String): Boolean {
        val lower = rawBody.lowercase()
        return lower.startsWith("<!doctype html") ||
            lower.startsWith("<html") ||
            lower.startsWith("<")
    }
}
