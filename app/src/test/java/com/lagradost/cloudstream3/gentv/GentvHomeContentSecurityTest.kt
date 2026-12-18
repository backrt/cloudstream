package com.lagradost.cloudstream3.gentv

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GentvHomeContentSecurityTest {
    @Test
    fun `accepts a renamed HOME host alongside another launcher`() {
        assertEquals(
            CALLER_PACKAGE,
            resolve(homeActivities = { listOf(homeActivity("example.other.launcher"), homeActivity()) }),
        )
    }

    @Test
    fun `queries the TV ROM categories in order and stops at the first match`() {
        val categories = listOf(Intent.CATEGORY_HOME, COMMON_HOME, COOCAA_HOME)
        for (category in listOf(COMMON_HOME, COOCAA_HOME)) {
            val queries = mutableListOf<String>()
            assertEquals(CALLER_PACKAGE, resolve(homeActivities = { queriedCategory ->
                queries.add(queriedCategory)
                if (queriedCategory == category) listOf(homeActivity()) else emptyList()
            }))
            assertEquals(categories.take(categories.indexOf(category) + 1), queries)
        }
    }

    @Test
    fun `accepts the original GenTV package before querying HOME activities`() {
        assertEquals(
            ORIGINAL_HOST_PACKAGE,
            resolve(callerPackage = ORIGINAL_HOST_PACKAGE, homeActivities = { error("Unexpected HOME query") }),
        )
    }

    @Suppress("DEPRECATION")
    @Test
    fun `applies the base checks to the original GenTV package`() {
        assertNull(resolve(callerPackage = ORIGINAL_HOST_PACKAGE, sendingUid = 0))
        assertNull(resolve(callerPackage = ORIGINAL_HOST_PACKAGE, packages = arrayOf(ORIGINAL_HOST_PACKAGE, "other")))
        assertNull(resolve(callerPackage = ORIGINAL_HOST_PACKAGE, info = PackageInfo()))
        assertNull(resolve(callerPackage = ORIGINAL_HOST_PACKAGE, info = enabledPackage().apply {
            applicationInfo?.enabled = false
        }))
        assertNull(resolve(callerPackage = ORIGINAL_HOST_PACKAGE, info = enabledPackage().apply {
            sharedUserId = "example.shared.uid"
        }))
    }

    @Test
    fun `rejects invalid UIDs before looking up packages`() {
        assertNull(resolve(sendingUid = 0))
        assertNull(resolve(sendingUid = -1))
    }

    @Test
    fun `requires exactly one package for the UID`() {
        assertNull(resolve(packages = null))
        assertNull(resolve(packages = emptyArray()))
        assertNull(resolve(packages = arrayOf("")))
        assertNull(resolve(packages = arrayOf(CALLER_PACKAGE, "example.shared.uid")))
    }

    @Suppress("DEPRECATION")
    @Test
    fun `rejects a declared shared user ID even when only one package is visible`() {
        assertNull(resolve(info = enabledPackage().apply { sharedUserId = "example.shared.uid" }))
    }

    @Test
    fun `requires an enabled application`() {
        assertNull(resolve(info = enabledPackage().apply { applicationInfo?.enabled = false }))
        assertNull(resolve(info = PackageInfo()))
    }

    @Test
    fun `requires a HOME activity belonging to the caller package`() {
        assertNull(resolve(homeActivities = { emptyList() }))
        assertNull(resolve(homeActivities = { listOf(homeActivity("example.other.launcher")) }))
    }

    @Test
    fun `requires one HOME activity that is both enabled and exported`() {
        assertNull(
            resolve(homeActivities = { listOf(homeActivity(enabled = false), homeActivity(exported = false)) }),
        )
    }

    @Test
    fun `accepts a manifest-disabled activity with an enabled component override`() {
        assertEquals(
            CALLER_PACKAGE,
            resolve(
                homeActivities = { listOf(homeActivity(enabled = false)) },
                componentEnabledSetting = { packageName, activityName ->
                    assertEquals(CALLER_PACKAGE, packageName)
                    assertEquals(HOME_ACTIVITY, activityName)
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                },
            ),
        )
    }

    @Test
    fun `rejects an enabled component override for a non-exported activity`() {
        assertNull(resolve(
            homeActivities = { listOf(homeActivity(exported = false)) },
            componentEnabledSetting = { _, _ -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED },
        ))
    }

    @Test
    fun `rejects disabled component overrides even when the activity is enabled in the manifest`() {
        for (state in listOf(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED,
        )) {
            assertNull(resolve(componentEnabledSetting = { _, _ -> state }))
        }
    }

    @Test
    fun `rejects a component that can no longer be resolved`() {
        assertNull(resolve(componentEnabledSetting = { _, _ -> throw IllegalArgumentException() }))
    }

    @Test
    fun `rejects a package that disappears during validation`() {
        assertNull(
            GentvHomeContentSecurity.resolveTrustedHostPackage(
                CALLER_UID,
                packagesForUid = { arrayOf(CALLER_PACKAGE) },
                packageInfo = { throw PackageManager.NameNotFoundException(it) },
                homeActivities = { error("Unexpected HOME query") },
                componentEnabledSetting = { _, _ -> error("Unexpected component lookup") },
            ),
        )
    }

    @Test
    fun `rejects a caller when the package manager denies the query`() {
        assertNull(
            GentvHomeContentSecurity.resolveTrustedHostPackage(
                CALLER_UID,
                packagesForUid = { arrayOf(CALLER_PACKAGE) },
                packageInfo = { enabledPackage() },
                homeActivities = { throw SecurityException() },
                componentEnabledSetting = { _, _ -> error("Unexpected component lookup") },
            ),
        )
    }

    private fun resolve(
        sendingUid: Int = CALLER_UID,
        callerPackage: String = CALLER_PACKAGE,
        packages: Array<String>? = arrayOf(callerPackage),
        info: PackageInfo = enabledPackage(),
        homeActivities: (String) -> List<ResolveInfo> = { category ->
            if (category == Intent.CATEGORY_HOME) listOf(homeActivity()) else emptyList()
        },
        componentEnabledSetting: (String, String) -> Int = { _, _ -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT },
    ): String? = GentvHomeContentSecurity.resolveTrustedHostPackage(
        sendingUid,
        packagesForUid = { uid ->
            assertEquals(CALLER_UID, uid)
            packages
        },
        packageInfo = { packageName ->
            assertEquals(callerPackage, packageName)
            info
        },
        homeActivities = homeActivities,
        componentEnabledSetting = componentEnabledSetting,
    )

    private fun enabledPackage() = PackageInfo().apply {
        applicationInfo = ApplicationInfo().apply { enabled = true }
    }

    private fun homeActivity(
        packageName: String = CALLER_PACKAGE,
        enabled: Boolean = true,
        exported: Boolean = true,
    ) = ResolveInfo().apply {
        activityInfo = ActivityInfo().also { activity ->
            activity.packageName = packageName
            activity.name = HOME_ACTIVITY
            activity.enabled = enabled
            activity.exported = exported
        }
    }

    private companion object {
        const val CALLER_UID = 10_123
        const val CALLER_PACKAGE = "example.gentv.variant"
        const val ORIGINAL_HOST_PACKAGE = "com.gentv.tv"
        const val HOME_ACTIVITY = "example.gentv.variant.HomeActivity"
        const val COMMON_HOME = "android.intent.category.COMMON_HOME"
        const val COOCAA_HOME = "android.intent.category.HOME.CC"
    }
}
