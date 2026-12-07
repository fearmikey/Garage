package com.fearmikey.garage.data.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavSyncOverlapTest {
    private val sync = GarageSyncSettings(enabled = true, serverUrl = "http://192.168.1.20:8080", username = "mike")

    @Test
    fun sameHostAndPortIsTheSameServer() {
        assertTrue(WebDavSyncOverlap.sameServer("http://192.168.1.20:8080/dav/", "http://192.168.1.20:8080"))
        assertTrue(WebDavSyncOverlap.sameServer("https://Garage.Example.com/dav/garage-backup.zip", "https://garage.example.com/"))
        assertTrue(WebDavSyncOverlap.sameServer("https://garage.example.com:443/dav", "https://garage.example.com"))
        assertTrue(WebDavSyncOverlap.sameServer("garage.lan:8080/dav", "http://garage.lan:8080"))
    }

    @Test
    fun differentHostPortOrSchemeIsAnotherServer() {
        assertFalse(WebDavSyncOverlap.sameServer("https://nextcloud.example.com/remote.php/dav", "https://garage.example.com"))
        assertFalse(WebDavSyncOverlap.sameServer("http://192.168.1.20:8081/dav", "http://192.168.1.20:8080"))
        assertFalse(WebDavSyncOverlap.sameServer("http://garage.example.com/dav", "https://garage.example.com"))
        assertFalse(WebDavSyncOverlap.sameServer("", "https://garage.example.com"))
        assertFalse(WebDavSyncOverlap.sameServer("not a url ::", "https://garage.example.com"))
    }

    @Test
    fun pausedOnlyWhileSyncIsOnForThatServer() {
        val dav = "http://192.168.1.20:8080/dav/"
        assertTrue(WebDavSyncOverlap.paused(sync, dav))
        assertFalse(WebDavSyncOverlap.paused(sync.copy(enabled = false), dav)) // sync off: backups resume
        assertFalse(WebDavSyncOverlap.paused(sync.copy(username = ""), dav)) // not set up
        assertFalse(WebDavSyncOverlap.paused(sync, "https://nextcloud.example.com/remote.php/dav"))
    }
}
