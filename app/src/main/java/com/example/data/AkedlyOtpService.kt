package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

class AkedlyOtpService {
    companion object {
        private const val GLOBAL_BASE_URL = "https://api.akedly.io/api/v1.2"
        private const val KSA_BASE_URL = "https://ksa.api.akedly.io/api/v1.2"
        private const val KSA_PREFIX = "ksa::"
        private const val TIMEOUT_MS = 15_000
    }

    private fun cleanSecret(raw: String): String =
        raw.trim().trimEnd(';').trim().trim('"', '\'')

    fun isConfigured(): Boolean {
        val key = cleanSecret(BuildConfig.AKEDLY_API_KEY)
        val pipeline = cleanSecret(BuildConfig.AKEDLY_PIPELINE_ID)
        return key.isNotBlank() &&
            pipeline.isNotBlank() &&
            !key.startsWith("YOUR_") &&
            !pipeline.startsWith("YOUR_")
    }

    suspend fun sendWhatsAppOtp(phone: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext Result.failure(IllegalStateException("MISSING_AKEDLY_CONFIG"))
        }

        val apiKey = cleanSecret(BuildConfig.AKEDLY_API_KEY)
        val pipelineId = cleanSecret(BuildConfig.AKEDLY_PIPELINE_ID)
        if (apiKey == pipelineId) {
            return@withContext Result.failure(IllegalStateException("AKEDLY_KEY_EQUALS_PIPELINE"))
        }
        val internationalPhone = "+2${phone.trim()}"

        val globalResult = sendViaBaseUrl(GLOBAL_BASE_URL, apiKey, pipelineId, internationalPhone)
        if (globalResult.isSuccess) {
            return@withContext globalResult
        }

        val globalErr = globalResult.exceptionOrNull()?.message.orEmpty()
        if (globalErr.startsWith("AKEDLY_API:401:")) {
            val ksaResult = sendViaBaseUrl(KSA_BASE_URL, apiKey, pipelineId, internationalPhone)
            if (ksaResult.isSuccess) {
                return@withContext ksaResult.map { "$KSA_PREFIX$it" }
            }
        }

        globalResult
    }

    private suspend fun sendViaBaseUrl(
        baseUrl: String,
        apiKey: String,
        pipelineId: String,
        internationalPhone: String
    ): Result<String> {
        return try {
            val powSolution = fetchPowSolutionIfRequired(baseUrl, apiKey, pipelineId)
            val endUserIp = fetchPublicIpOrFallback()
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")

            val payload = JSONObject().apply {
                put("APIKey", apiKey)
                put("pipelineID", pipelineId)
                put(
                    "verificationAddress",
                    JSONObject().put("phoneNumber", internationalPhone)
                )
                if (powSolution != null) {
                    put("powSolution", powSolution)
                }
            }

            val conn = (URL("$baseUrl/transactions/send?APIKey=$encodedKey").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "FayoumRide-Android/1.0")
                setRequestProperty("x-akedly-api-key", apiKey)
                setRequestProperty("x-end-user-ip", endUserIp)
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
            conn.disconnect()

            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: return Result.failure(IllegalStateException("AKEDLY_NON_JSON:$statusCode"))

            if (statusCode !in 200..299 || json.optString("status").equals("error", ignoreCase = true)) {
                val msg = json.optString("message")
                    .ifBlank { json.optString("code") }
                    .ifBlank { "HTTP $statusCode" }
                return Result.failure(IllegalStateException("AKEDLY_API:$statusCode:$msg"))
            }

            val dataObj = json.optJSONObject("data")
            val reqId = dataObj?.optString("transactionReqID").orEmpty()
                .ifBlank { json.optString("transactionReqID") }
                .ifBlank { dataObj?.optString("transactionID").orEmpty() }
                .ifBlank { json.optString("transactionID") }

            if (reqId.isBlank()) {
                return Result.failure(IllegalStateException("AKEDLY_NO_REQ_ID"))
            }

            Result.success(reqId)
        } catch (e: IllegalStateException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("AKEDLY_NETWORK:${e.javaClass.simpleName}:${e.message.orEmpty()}")
            )
        }
    }

    suspend fun verifyWhatsAppOtp(transactionReqID: String, otpCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) {
                return@withContext Result.failure(IllegalStateException("MISSING_AKEDLY_CONFIG"))
            }

            val isKsa = transactionReqID.startsWith(KSA_PREFIX)
            val baseUrl = if (isKsa) KSA_BASE_URL else GLOBAL_BASE_URL
            val cleanReqId = transactionReqID.removePrefix(KSA_PREFIX)
            val apiKey = cleanSecret(BuildConfig.AKEDLY_API_KEY)

            val payload = JSONObject().apply {
                put("transactionReqID", cleanReqId)
                put("otp", otpCode.trim())
            }

            try {
                val conn = (URL("$baseUrl/transactions/verify").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "FayoumRide-Android/1.0")
                    setRequestProperty("x-akedly-api-key", apiKey)
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val statusCode = conn.responseCode
                val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
                conn.disconnect()

                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@withContext Result.failure(IllegalStateException("AKEDLY_NON_JSON:$statusCode"))

                val respStatus = json.optString("status")
                val isError = statusCode !in 200..299 || respStatus.equals("error", ignoreCase = true)
                if (isError) {
                    val code = json.optString("code")
                    val message = json.optString("message")
                    return@withContext when {
                        code == "INVALID_OTP" || statusCode == 400 || statusCode == 403 ->
                            Result.failure(IllegalArgumentException("OTP_MISMATCH"))
                        code == "TRANSACTION_EXPIRED" || statusCode == 410 ->
                            Result.failure(IllegalStateException("OTP_EXPIRED"))
                        code == "MAX_ATTEMPTS_EXCEEDED" || statusCode == 429 ->
                            Result.failure(IllegalStateException("OTP_MAX_ATTEMPTS"))
                        else ->
                            Result.failure(
                                IllegalStateException(
                                    "AKEDLY_API:$statusCode:${message.ifBlank { code }.ifBlank { "HTTP $statusCode" }}"
                                )
                            )
                    }
                }

                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(
                    IllegalStateException("AKEDLY_NETWORK:${e.javaClass.simpleName}:${e.message.orEmpty()}")
                )
            }
        }

    private suspend fun fetchPowSolutionIfRequired(
        baseUrl: String,
        apiKey: String,
        pipelineId: String
    ): JSONObject? {
        val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
        val encodedPipeline = URLEncoder.encode(pipelineId, "UTF-8")
        val url = URL("$baseUrl/transactions/challenge?APIKey=$encodedKey&pipelineID=$encodedPipeline")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "FayoumRide-Android/1.0")
            setRequestProperty("x-akedly-api-key", apiKey)
        }

        val statusCode = conn.responseCode
        val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
        conn.disconnect()

        if (statusCode == 404) {
            return null
        }

        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: throw IllegalStateException("AKEDLY_NON_JSON:$statusCode")

        if (statusCode !in 200..299 || json.optString("status").equals("error", ignoreCase = true)) {
            val msg = json.optString("message")
                .ifBlank { json.optString("code") }
                .ifBlank { "HTTP $statusCode" }
            throw IllegalStateException("AKEDLY_API:$statusCode:$msg")
        }

        val payload = json.optJSONObject("data") ?: json
        val required = payload.optBoolean("challengeRequired", false)
        if (!required) return null

        val challenge = payload.optString("challenge")
        val challengeToken = payload.optString("challengeToken")
        val difficulty = payload.optInt("difficulty", 4).coerceIn(1, 6)
        if (challenge.isBlank() || challengeToken.isBlank()) {
            return null
        }

        val nonce = solveSha256Pow(challenge, difficulty)
        return JSONObject().apply {
            put("challengeToken", challengeToken)
            put("nonce", nonce)
        }
    }

    private suspend fun solveSha256Pow(challenge: String, difficulty: Int): Long {
        val prefix = "0".repeat(difficulty)
        val digest = MessageDigest.getInstance("SHA-256")
        var nonce = 0L
        while (nonce < 5_000_000L) {
            if (nonce % 8192L == 0L) {
                currentCoroutineContext().ensureActive()
            }
            val input = "$challenge:$nonce".toByteArray(Charsets.UTF_8)
            val hashBytes = digest.digest(input)
            val hex = hashBytes.joinToString("") { "%02x".format(it) }
            if (hex.startsWith(prefix)) {
                return nonce
            }
            nonce++
        }
        return nonce
    }

    private fun fetchPublicIpOrFallback(): String {
        return runCatching {
            val conn = (URL("https://api.ipify.org").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2_500
                readTimeout = 2_500
            }
            val ip = conn.inputStream.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText).trim()
            conn.disconnect()
            if (ip.isNotBlank() && ip.length <= 45 && !ip.contains('<')) ip else "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }
}
