package com.lagradost.cloudstream3.gentv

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
            resolve(homeActivities = listOf(homeActivity("example.other.launcher"), homeActivity())),
        )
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
        assertNull(resolve(homeActivities = emptyList()))
        assertNull(resolve(homeActivities = listOf(homeActivity("example.other.launcher"))))
    }

    @Test
    fun `requires one HOME activity that is both enabled and exported`() {
        assertNull(
            resolve(homeActivities = listOf(homeActivity(enabled = false), homeActivity(exported = false))),
        )
    }

    @Test
    fun `rejects a package that disappears during validation`() {
        assertNull(
            GentvHomeContentSecurity.resolveTrustedHostPackage(
                CALLER_UID,
                packagesForUid = { arrayOf(CALLER_PACKAGE) },
                packageInfo = { throw PackageManager.NameNotFoundException(it) },
                homeActivities = { error("Unexpected HOME query") },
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
            ),
        )
    }

    private fun resolve(
        sendingUid: Int = CALLER_UID,
        packages: Array<String>? = arrayOf(CALLER_PACKAGE),
        info: PackageInfo = enabledPackage(),
        homeActivities: List<ResolveInfo> = listOf(homeActivity()),
    ): String? = GentvHomeContentSecurity.resolveTrustedHostPackage(
        sendingUid,
        packagesForUid = { uid ->
            assertEquals(CALLER_UID, uid)
            packages
        },
        packageInfo = { packageName ->
            assertEquals(CALLER_PACKAGE, packageName)
            info
        },
        homeActivities = { homeActivities },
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
            activity.enabled = enabled
            activity.exported = exported
        }
    }

    private companion object {
        const val CALLER_UID = 10_123
        const val CALLER_PACKAGE = "example.gentv.variant"
    }
}
