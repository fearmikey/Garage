package com.fearmikey.garage.data.sync

import java.net.URI

/**
 * Owner decision (Dec 7 2026): while Garage Server sync is on, WebDAV backups to the same server
 * stop (the server already has the data through sync, and an uploaded backup would only be kept as
 * history). Local auto-backups keep running. Nothing is switched off in the WebDAV settings, so
 * backups resume by themselves when sync is turned off or pointed at another server.
 *
 * Pure Kotlin, unit-tested on the JVM.
 */
object WebDavSyncOverlap {

    /** True when WebDAV backups should pause because sync already covers that server. */
    fun paused(sync: GarageSyncSettings, webdavUrl: String): Boolean =
        sync.enabled && sync.configured && sameServer(webdavUrl, sync.serverUrl)

    /**
     * Same host and port (default ports filled in from the scheme), ignoring case, paths
     * (`/dav/...` vs `/`) and credentials. A different address for the same machine (LAN IP vs a
     * Tailscale or proxy name) can't be detected and counts as a different server.
     */
    fun sameServer(a: String, b: String): Boolean {
        val x = endpoint(a) ?: return false
        val y = endpoint(b) ?: return false
        return x == y
    }

    private fun endpoint(url: String): Pair<String, Int>? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val withScheme = if ("://" in trimmed) trimmed else "http://$trimmed"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.trimEnd('.')?.removePrefix("[")?.removeSuffix("]")?.takeIf { it.isNotEmpty() } ?: return null
        val port = when {
            uri.port != -1 -> uri.port
            uri.scheme.equals("https", ignoreCase = true) -> 443
            uri.scheme.equals("http", ignoreCase = true) -> 80
            else -> return null
        }
        return host to port
    }
}
