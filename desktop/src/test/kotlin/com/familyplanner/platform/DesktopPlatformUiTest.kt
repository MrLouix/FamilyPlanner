package com.familyplanner.platform

import com.familyplanner.ui.common.invitationText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI
import java.net.URLDecoder

class DesktopPlatformUiTest {

    @Test
    fun `mailto encode sujet et corps sans perte`() {
        val body = invitationText("Les Martin & co", "abc@group.calendar.google.com")
        val uri = mailtoUri("Invitation FamilyPlanner", body)
        assertTrue(uri.startsWith("mailto:?subject=Invitation%20FamilyPlanner&body="))
        URI(uri) // URI valide
        val decoded = URLDecoder.decode(uri.substringAfter("&body="), Charsets.UTF_8)
        assertEquals(body, decoded)
    }

    @Test
    fun `le texte d'invitation contient le code`() {
        val text = invitationText("Famille", "code-123")
        assertTrue(text.contains("« Famille »"))
        assertTrue(text.lines().last() == "code-123")
    }
}
