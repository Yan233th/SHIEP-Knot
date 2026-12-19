package io.github.yan233th.shiepknot.campus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusWebProfilesTest {
    @Test fun accountRemovalTargetsOnlyThatProfileWhileClearWebDataIncludesGuests() {
        val first = CampusWebProfiles.nameFor("first")
        val second = CampusWebProfiles.nameFor("second")
        val guest = CampusWebProfiles.nameFor("")
        val profiles = listOf(first, "Default", second, guest)
        assertEquals(listOf(second), CampusWebProfiles.selected(profiles, "second"))
        assertEquals(emptyList<String>(), CampusWebProfiles.selected(profiles, "absent"))
        assertEquals(listOf(first, second, guest), CampusWebProfiles.selected(profiles, null))
    }

    @Test fun existingAndPreviouslyUsedAccountProfilesAreInScope() {
        val existing = "campus-2a97516c354b68848cdbd8f54a226a0a55b21ed138e207ad6c5cbb9c00aa5aea"
        assertEquals(existing, CampusWebProfiles.nameFor("demo"))
        assertTrue(CampusWebProfiles.owns(existing))
        assertTrue(CampusWebProfiles.owns(CampusWebProfiles.nameFor("other")))
    }

    @Test fun defaultAndUnrelatedProfilesAreNeverInScope() {
        val name = CampusWebProfiles.nameFor("demo")
        for (other in listOf("Default", "", "campus-", "campus-test", name.dropLast(1),
            name + "0", name.replaceFirst("campus-", "other-"), name.dropLast(1) + "z")) {
            assertFalse(CampusWebProfiles.owns(other))
        }
    }
}
