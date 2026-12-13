package com.example.myplayer.ui.myplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MyPlayerRemoteNotificationTest {

    @Test
    fun endpointUrl_pointsToVercelAppNotificationsScope() {
        assertEquals(
            "https://myplayertelemetry.vercel.app/api/notifications?scope=app",
            MyPlayerRemoteNotificationManager.VERCEL_NOTIFS_API_URL
        )
    }

    @Test
    fun parseNotificationsPayload_parsesVercelApiResponse() {
        val payload = """
            {
              "notifications": [
                {
                  "id": 42,
                  "title": "New Release",
                  "message": "Update ready on Windows",
                  "category": "UPDATE",
                  "button_text": "Download",
                  "action_url": "https://myplayertelemetry.vercel.app/download",
                  "show_in_app": true,
                  "created_at": "2026-12-12T10:00:00Z"
                },
                {
                  "id": "silent_1",
                  "title": "Background Alert",
                  "message": "System tray only",
                  "show_in_app": false,
                  "showSystemNotification": true,
                  "createdAtMs": 1700000000000
                }
              ]
            }
        """.trimIndent()

        val list = MyPlayerRemoteNotificationManager.parseNotificationsPayload(payload)
        assertEquals(2, list.size)

        val first = list[0]
        assertEquals("42", first.id)
        assertEquals("New Release", first.title)
        assertEquals("Update ready on Windows", first.message)
        assertEquals("UPDATE", first.category)
        assertEquals("Download", first.buttonText)
        assertEquals("https://myplayertelemetry.vercel.app/download", first.actionUrl)
        assertTrue(first.showInAppPopup)
        assertTrue(first.showSystemNotification)
        assertTrue(first.createdAtMs > 1_700_000_000_000L)

        val second = list[1]
        assertEquals("silent_1", second.id)
        assertFalse(second.showInAppPopup)
        assertTrue(second.showSystemNotification)
        assertEquals(1_700_000_000_000L, second.createdAtMs)
    }
}
