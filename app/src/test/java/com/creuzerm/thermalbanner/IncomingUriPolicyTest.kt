package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.data.IncomingUriPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Files handed over by other apps must never let them reach this app's private files. */
class IncomingUriPolicyTest {

    private val ownAuthorities = setOf("com.creuzerm.thermalbanner.androidx-startup")
    private fun isOwn(authority: String) = authority in ownAuthorities

    private fun allowed(scheme: String?, authority: String?) =
        IncomingUriPolicy.isAllowedExternalUri(scheme, authority, ::isOwn)

    @Test
    fun contentUrisFromOtherApps_areAllowed() {
        assertTrue(allowed("content", "com.android.providers.media.documents"))
        assertTrue(allowed("CONTENT", "media"))
        // The companion icon app shares our name prefix and must keep working.
        assertTrue(allowed("content", "com.creuzerm.thermalbanner.icons.provider"))
    }

    @Test
    fun fileUris_areRefused() {
        assertFalse(allowed("file", null))
        assertFalse(allowed("file", ""))
    }

    @Test
    fun otherSchemes_andMissingParts_areRefused() {
        assertFalse(allowed(null, "media"))
        assertFalse(allowed("http", "example.com"))
        assertFalse(allowed("android.resource", "com.creuzerm.thermalbanner"))
        assertFalse(allowed("content", null))
        assertFalse(allowed("content", ""))
    }

    @Test
    fun ourOwnProviders_areRefused_evenWhenDisguised() {
        assertFalse(allowed("content", "com.creuzerm.thermalbanner.androidx-startup"))
        // Cross-user form and multi-authority lists must not hide our own provider.
        assertFalse(allowed("content", "10@com.creuzerm.thermalbanner.androidx-startup"))
        assertFalse(allowed("content", "media;com.creuzerm.thermalbanner.androidx-startup"))
    }
}
