package com.handsfree.exec

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.PhoneAccountHandle
import androidx.core.content.ContextCompat

/**
 * Safe USSD dialer supporting optional dual-SIM routing via [PhoneAccountHandle],
 * explicit `#`/`+` URI encoding, and safe error handling when no dialer is available.
 */
class UssdDialer(private val guard: DialGuard = DialGuard()) {

    fun dial(
        context: Context,
        entryCode: String,
        phoneAccountHandle: PhoneAccountHandle? = null,
    ): Boolean {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (!guard.tryAcquireDial(entryCode)) {
            return false
        }
        val intent = Intent(Intent.ACTION_CALL).apply {
            data = Uri.parse(encodeForTel(entryCode))
            if (phoneAccountHandle != null) {
                putExtra(PHONE_ACCOUNT_EXTRA, phoneAccountHandle)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        private const val PHONE_ACCOUNT_EXTRA = "android.telecom.extra.PHONE_ACCOUNT_HANDLE"

        internal fun encodeForTel(code: String): String {
            val encoded = buildString(code.length + 4) {
                for (ch in code.trim()) {
                    when (ch) {
                        '#' -> append("%23")
                        '+' -> append("%2B")
                        else -> append(ch)
                    }
                }
            }
            return "tel:$encoded"
        }
    }
}
