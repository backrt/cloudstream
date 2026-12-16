package com.lagradost.cloudstream3.gentv

import android.content.Context
import android.os.Build
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Caller validation and tamper-resistant actions for GenTV GHCP 1. */
object GentvHomeContentSecurity {
    const val HOST_PACKAGE = "com.gentv.tv"
    const val ACTION_ID_EXTRA = "com.gentv.tv.home.ACTION_ID"

    private const val PREFERENCES = "gentv_home_content"
    private const val ACTION_SECRET = "action_secret"
    private const val ACTION_PREFIX = "resume:"

    fun isAuthorizedHost(context: Context, sendingUid: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return false
        return try {
            context.packageManager.getPackagesForUid(sendingUid)
                ?.contains(HOST_PACKAGE) == true
        } catch (_: SecurityException) {
            false
        }
    }

    fun actionId(context: Context, account: String, episodeId: Int): String? {
        val payload = "$account:$episodeId"
        val signature = signature(actionSecret(context), payload) ?: return null
        return "$ACTION_PREFIX$episodeId:$signature"
    }

    fun episodeIdFromAction(context: Context, account: String, actionId: String?): Int? {
        if (actionId == null || !actionId.startsWith(ACTION_PREFIX)) return null
        val separator = actionId.lastIndexOf(':')
        if (separator <= ACTION_PREFIX.length) return null
        val episodeId = actionId.substring(ACTION_PREFIX.length, separator).toIntOrNull()
            ?: return null
        val expected = actionId(context, account, episodeId) ?: return null
        return if (MessageDigest.isEqual(expected.toByteArray(), actionId.toByteArray())) {
            episodeId
        } else {
            null
        }
    }

    private fun actionSecret(context: Context): String {
        val preferences = context.applicationContext.getSharedPreferences(
            PREFERENCES,
            Context.MODE_PRIVATE,
        )
        preferences.getString(ACTION_SECRET, null)?.let { return it }
        val bytes = ByteArray(32).also(SecureRandom()::nextBytes)
        val secret = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        preferences.edit().putString(ACTION_SECRET, secret).apply()
        return secret
    }

    private fun signature(secret: String, payload: String): String? = try {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        mac.doFinal(payload.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    } catch (_: Exception) {
        null
    }
}
