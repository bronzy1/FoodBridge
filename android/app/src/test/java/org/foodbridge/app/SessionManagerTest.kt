package org.foodbridge.app

import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.session.InMemorySessionStore
import org.foodbridge.app.core.session.SessionManager
import org.foodbridge.app.core.session.UserSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionManagerTest {

    @Test
    fun saveLoadAndClearSession() {
        val store = InMemorySessionStore()
        val manager = SessionManager(store)

        assertFalse(manager.isAuthenticated)
        assertNull(manager.currentSession)

        val session = UserSession(
            accessToken = "jwt-abc-123",
            userId = "u-1",
            fullName = "Chef Ramesh",
            role = "DONOR",
            organizationId = "org-1",
            organizationName = "Grand Malabar",
            verificationStatus = "VERIFIED",
            isDemoOffline = false
        )
        manager.saveSession(session)

        assertTrue(manager.isAuthenticated)
        assertEquals(session, manager.currentSession)

        // Reconstruct from same store to verify persistence
        val reloaded = SessionManager(store)
        assertTrue(reloaded.isAuthenticated)
        assertEquals(session, reloaded.currentSession)

        reloaded.clearSession()
        assertFalse(reloaded.isAuthenticated)
        assertNull(reloaded.currentSession)
    }

    @Test
    fun updateOrganizationUpdatesExistingSession() {
        val store = InMemorySessionStore()
        val manager = SessionManager(store)
        manager.saveSession(
            UserSession(
                accessToken = "jwt-xyz",
                userId = "u-2",
                fullName = "Sister Mary",
                role = "RECIPIENT"
            )
        )

        manager.updateOrganization("org-99", "Snehabhavan", "PENDING")
        val updated = manager.currentSession
        assertEquals("org-99", updated?.organizationId)
        assertEquals("Snehabhavan", updated?.organizationName)
        assertEquals("PENDING", updated?.verificationStatus)
    }

    @Test
    fun baseUrlNormalizationAndRetrofitDelegation() {
        val manager = SessionManager(InMemorySessionStore())
        RetrofitClient.init(manager)

        RetrofitClient.baseUrl = "http://192.168.1.10:8000"
        assertEquals("http://192.168.1.10:8000/", RetrofitClient.baseUrl)
        assertEquals("http://192.168.1.10:8000/", manager.getBaseUrl())

        RetrofitClient.authToken = "tok-1"
        RetrofitClient.userRole = "ADMIN"
        RetrofitClient.currentUserName = "Deepa Nambiar"
        assertEquals("tok-1", manager.currentSession?.accessToken)
        assertEquals("ADMIN", manager.currentSession?.role)
        assertEquals("Deepa Nambiar", manager.currentSession?.fullName)

        RetrofitClient.authToken = null
        assertFalse(manager.isAuthenticated)
    }
}
