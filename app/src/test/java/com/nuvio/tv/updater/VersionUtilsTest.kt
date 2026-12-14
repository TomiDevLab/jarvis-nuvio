package com.nuvio.tv.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionUtilsTest {
    @Test
    fun `stable release is newer than its prerelease`() {
        assertTrue(VersionUtils.isRemoteNewer("1.1.0", "1.1.0-rc.2"))
    }

    @Test
    fun `beta identifiers use numeric ordering`() {
        assertTrue(VersionUtils.isRemoteNewer("1.1.0-beta.10", "1.1.0-beta.9"))
    }

    @Test
    fun `prerelease for a later minor is newer than current stable`() {
        assertTrue(VersionUtils.isRemoteNewer("1.1.0-beta.1", "1.0.3"))
    }

    @Test
    fun `stable channel patch is not newer than later minor beta`() {
        assertFalse(VersionUtils.isRemoteNewer("1.0.4", "1.1.0-beta.2"))
    }

    @Test
    fun `version prefix and build metadata do not affect precedence`() {
        assertFalse(VersionUtils.isRemoteNewer("v1.0.0+18", "1.0.0+17"))
    }

    @Test
    fun `invalid remote version is not offered`() {
        assertFalse(VersionUtils.isRemoteNewer("latest", "1.0.0"))
    }

    @Test
    fun `current beta naming is recognized as prerelease`() {
        assertTrue(VersionUtils.isPrerelease("0.8.12-beta"))
    }

    @Test
    fun `jarvis release tag with prefix and build number is newer than older install`() {
        assertTrue(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6.124+abc1234", "1.2.0-beta.6.123"))
        assertTrue(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6.124+abc1234", "1.2.0-beta.6"))
        assertFalse(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6.124+abc1234", "1.2.0-beta.6.124"))
        assertFalse(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6.124+abc1234", "1.2.0-beta.6.125"))
    }

    @Test
    fun `installed ef4051d build detects next jarvis release`() {
        // Installed: versionName 1.2.0-beta.6.114 (tag ...beta.6.114+ef4051d).
        assertTrue(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6.115+8b536b9", "1.2.0-beta.6.114"))
        assertFalse(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6.114+ef4051d", "1.2.0-beta.6.114"))
    }

    @Test
    fun `test builds compare by build number, even when the Nuvio base changes`() {
        assertTrue(VersionUtils.isRemoteNewer("1.1.0-test.441001+beta.9", "1.1.0-test.441000+beta.9"))
        assertTrue(VersionUtils.isRemoteNewer("1.1.0-test.441001+beta.10", "1.1.0-test.441000+beta.9"))
        assertFalse(VersionUtils.isRemoteNewer("1.1.0-test.441000+beta.10", "1.1.0-test.441001+beta.9"))
        assertTrue(VersionUtils.isRemoteNewer("1.1.0-test.99999+beta.9", "1.1.0-test.9999+beta.9"))
    }

    @Test
    fun `legacy hash tag is not newer than numbered beta releases`() {
        // Stuck ff4b00a banner: beta.6-ff4b00a must sort as beta.6.
        assertFalse(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6-ff4b00a", "1.2.0-beta.6.144"))
        assertFalse(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6-ff4b00a", "1.2.0-beta.6"))
        assertTrue(VersionUtils.isRemoteNewer("jarvis-nuvio-1.2.0-beta.6.144+1d7a0d9", "1.2.0-beta.6"))
    }
}
