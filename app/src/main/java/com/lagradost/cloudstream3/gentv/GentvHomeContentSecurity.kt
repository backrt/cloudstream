package com.lagradost.cloudstream3.gentv

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Caller validation and tamper-resistant actions for GenTV GHCP 1. */
object GentvHomeContentSecurity {
    const val ACTION_ID_EXTRA = "com.gentv.tv.home.ACTION_ID"

    private const val ORIGINAL_HOST_PACKAGE = "com.gentv.tv"
    private val homeCategories = listOf(
        Intent.CATEGORY_HOME,
        "android.intent.category.COMMON_HOME",
        "android.intent.category.HOME.CC",
    )

    private const val PREFERENCES = "gentv_home_content"
    private const val ACTION_SECRET = "action_secret"
    private const val ACTION_PREFIX = "resume:"

    @Suppress("DEPRECATION")
    fun resolveTrustedHostPackage(context: Context, sendingUid: Int): String? {
        val packageManager = context.packageManager
        return resolveTrustedHostPackage(
            sendingUid,
            packagesForUid = packageManager::getPackagesForUid,
            packageInfo = { packageManager.getPackageInfo(it, 0) },
            homeActivities = { category ->
                packageManager.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(category),
                    0,
                )
            },
            componentEnabledSetting = { packageName, activityName ->
                packageManager.getComponentEnabledSetting(ComponentName(packageName, activityName))
            },
        )
    }

    @Suppress("DEPRECATION")
    internal fun resolveTrustedHostPackage(
        sendingUid: Int,
        packagesForUid: (Int) -> Array<String>?,
        packageInfo: (String) -> PackageInfo,
        homeActivities: (String) -> List<ResolveInfo>,
        componentEnabledSetting: (String, String) -> Int,
    ): String? {
        if (sendingUid <= 0) return null
        return try {
            val callerPackage = packagesForUid(sendingUid)?.singleOrNull()
            if (callerPackage.isNullOrEmpty()) return null
            val info = packageInfo(callerPackage)
            if (info.sharedUserId != null || info.applicationInfo?.enabled != true) return null

            // Some TV ROMs hide HOME handlers even when the original GenTV host is running.
            if (callerPackage == ORIGINAL_HOST_PACKAGE) return callerPackage

            for (category in homeCategories) {
                for (result in homeActivities(category)) {
                    val activity = result.activityInfo ?: continue
                    val activityName = activity.name
                    if (activity.packageName != callerPackage || !activity.exported || activityName.isNullOrEmpty()) {
                        continue
                    }

                    val enabled = when (componentEnabledSetting(callerPackage, activityName)) {
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> activity.enabled
                        else -> false
                    }
                    if (enabled) return callerPackage
                }
            }
            null
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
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
