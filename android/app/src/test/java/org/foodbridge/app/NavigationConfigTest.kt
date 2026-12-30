package org.foodbridge.app

import org.foodbridge.app.ui.navigation.RoleNavigationConfig
import org.foodbridge.app.ui.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationConfigTest {

    @Test
    fun homeRouteForAllRoles() {
        assertEquals(Screen.DonorHome.route, RoleNavigationConfig.homeRouteForRole("DONOR"))
        assertEquals(Screen.DonorHome.route, RoleNavigationConfig.homeRouteForRole("INDIVIDUAL"))
        assertEquals(Screen.RecipientHome.route, RoleNavigationConfig.homeRouteForRole("RECIPIENT"))
        assertEquals(Screen.RecipientHome.route, RoleNavigationConfig.homeRouteForRole("INDIVIDUAL_RECIPIENT"))
        assertEquals(Screen.VolunteerTaskFeed.route, RoleNavigationConfig.homeRouteForRole("VOLUNTEER"))
        assertEquals(Screen.AdminDashboard.route, RoleNavigationConfig.homeRouteForRole("ADMIN"))
        assertEquals(Screen.DonorHome.route, RoleNavigationConfig.homeRouteForRole("unknown"))
    }

    @Test
    fun roleTabsIncludeProfileAndCorrectRoutes() {
        assertEquals(4, RoleNavigationConfig.tabsForRole("DONOR").size)
        val individualTabs = RoleNavigationConfig.tabsForRole("INDIVIDUAL")
        assertEquals(4, individualTabs.size)
        assertEquals("Home", individualTabs[0].label)
        assertEquals("Donate", individualTabs[1].label)
        assertEquals(4, RoleNavigationConfig.tabsForRole("RECIPIENT").size)
        assertEquals(3, RoleNavigationConfig.tabsForRole("VOLUNTEER").size)
        assertEquals(5, RoleNavigationConfig.tabsForRole("ADMIN").size)
        assertTrue(RoleNavigationConfig.tabsForRole("ADMIN").any { it.route == Screen.ProfileSettings.route })
    }

    @Test
    fun nestedRoutesMatchParentTab() {
        assertTrue(RoleNavigationConfig.isRouteSelected(Screen.DonorHome.route, "donation_detail/don-1"))
        assertTrue(RoleNavigationConfig.isRouteSelected(Screen.AvailableFoodFeed.route, "partial_claim_selector/don-1"))
        assertTrue(RoleNavigationConfig.isRouteSelected(Screen.RecipientHome.route, "handover_verification/claim-1"))
        assertTrue(RoleNavigationConfig.isRouteSelected(Screen.VolunteerTaskFeed.route, "volunteer_assignment_detail/t-1"))
        assertFalse(RoleNavigationConfig.isRouteSelected(Screen.DonorHome.route, Screen.ImpactDashboard.route))
    }

    @Test
    fun loginRouteSupportsLogInAndCreateAccountTabs() {
        assertEquals("login?tab={tab}", Screen.Login.routePattern)
        assertEquals("login?tab=0", Screen.Login.createRoute(0))
        assertEquals("login?tab=1", Screen.Login.createRoute(1))
    }
}
