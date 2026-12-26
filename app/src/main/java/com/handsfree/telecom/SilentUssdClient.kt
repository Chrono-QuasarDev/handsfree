package com.handsfree.telecom

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

sealed interface SilentUssdResult {
    data class Success(val code: String, val responseText: String, val timestampMs: Long) : SilentUssdResult
    data class Failure(val code: String, val reason: String) : SilentUssdResult
}

/**
 * Tier 1 silent single-shot USSD client powered by Android's TelephonyManager.sendUssdRequest()
 * (API 26+). Requires only the already-declared CALL_PHONE permission — no Accessibility service needed.
 */
object SilentUssdClient {

    private const val TIMEOUT_MS = 20_000L

    suspend fun sendRequest(
        context: Context,
        ussdCode: String,
        subscriptionId: Int? = null,
    ): SilentUssdResult {
        val code = ussdCode.trim()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return SilentUssdResult.Failure(code, "Phone permission required to run $code.")
        }

        val baseTm = context.getSystemService(TelephonyManager::class.java)
            ?: return SilentUssdResult.Failure(code, "Telephony service unavailable on this device.")
        val tm = if (subscriptionId != null) {
            runCatching { baseTm.createForSubscriptionId(subscriptionId) }.getOrDefault(baseTm)
        } else {
            baseTm
        }

        return withTimeoutOrNull(TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val callback = object : TelephonyManager.UssdResponseCallback() {
                    override fun onReceiveUssdResponse(
                        telephonyManager: TelephonyManager,
                        request: String,
                        response: CharSequence,
                    ) {
                        if (continuation.isActive) {
                            continuation.resume(
                                SilentUssdResult.Success(
                                    code = request,
                                    responseText = response.toString().trim(),
                                    timestampMs = System.currentTimeMillis(),
                                )
                            )
                        }
                    }

                    override fun onReceiveUssdResponseFailed(
                        telephonyManager: TelephonyManager,
                        request: String,
                        failureCode: Int,
                    ) {
                        if (continuation.isActive) {
                            val message = when (failureCode) {
                                TelephonyManager.USSD_ERROR_SERVICE_UNAVAIL ->
                                    "Network unavailable for $request. Try again or dial manually."
                                TelephonyManager.USSD_RETURN_FAILURE ->
                                    "Carrier returned an error for $request (silent USSD may be unsupported on this SIM)."
                                else -> "Silent USSD failed for $request (code $failureCode)."
                            }
                            continuation.resume(SilentUssdResult.Failure(request, message))
                        }
                    }
                }

                try {
                    @Suppress("MissingPermission")
                    tm.sendUssdRequest(code, callback, Handler(Looper.getMainLooper()))
                } catch (_: SecurityException) {
                    if (continuation.isActive) {
                        continuation.resume(
                            SilentUssdResult.Failure(code, "Permission denied for silent USSD ($code).")
                        )
                    }
                } catch (_: UnsupportedOperationException) {
                    if (continuation.isActive) {
                        continuation.resume(
                            SilentUssdResult.Failure(code, "Device does not support silent USSD requests.")
                        )
                    }
                } catch (e: Exception) {
                    if (continuation.isActive) {
                        continuation.resume(
                            SilentUssdResult.Failure(code, "Silent USSD error: ${e.message ?: "unknown"}")
                        )
                    }
                }
            }
        } ?: SilentUssdResult.Failure(code, "Timed out waiting for carrier response to $code.")
    }
}
