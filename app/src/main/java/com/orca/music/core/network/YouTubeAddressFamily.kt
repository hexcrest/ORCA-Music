package com.orca.music.core.network

import android.content.Context
import android.content.SharedPreferences
import com.orca.music.core.utils.OrcaLog
import okhttp3.Interceptor
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-network IPv4 pinning with automatic trial & recovery for YouTube media hosts.
 * Prevents dual-stack IPv6/IPv4 client-vs-CDN address mismatch HTTP 403 refusals.
 */
object YouTubeAddressFamily {

    private const val TAG = "YouTubeIPv4"
    private const val PREFS_NAME = "orca_yt_ipv4_prefs"
    private const val KEY_PINNED_NETWORKS = "pinned_networks"
    private const val TRIAL_COOLDOWN_MS = 30L * 60L * 1000L
    private const val MAX_REMEMBERED = 16
    const val UNKNOWN_NETWORK = "unknown"

    private val YOUTUBE_DOMAINS = listOf(
        "googlevideo.com",
        "youtube.com",
        "youtubei.googleapis.com",
        "youtube-nocookie.com",
    )

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    var networkKey: () -> String = { UNKNOWN_NETWORK }

    private val ipv4Networks = LinkedHashSet<String>()
    private val activeTrials = HashSet<String>()
    private val noHelpAt = ConcurrentHashMap<String, Long>()

    fun install(context: Context, keyProvider: () -> String = { AndroidNetworkKey.current() }) {
        networkKey = keyProvider
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val saved = runCatching { sp.getString(KEY_PINNED_NETWORKS, null) }.getOrNull().orEmpty()
            .lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        synchronized(this) {
            ipv4Networks.clear()
            ipv4Networks.addAll(saved)
        }
    }

    fun ipv4Only(): Boolean {
        val key = networkKey()
        return synchronized(this) { key in ipv4Networks }
    }

    fun isYouTubeHost(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        return YOUTUBE_DOMAINS.any { h == it || h.endsWith(".$it") }
    }

    fun filterForHost(host: String, addresses: List<InetAddress>): List<InetAddress> {
        if (!isYouTubeHost(host) || !ipv4Only()) return addresses
        return addresses.filterIsInstance<Inet4Address>().ifEmpty { addresses }
    }

    val connectGuard = Interceptor { chain ->
        try {
            chain.proceed(chain.request())
        } catch (e: ConnectException) {
            onConnectFailed(chain.request().url.host)
            throw e
        } catch (e: NoRouteToHostException) {
            onConnectFailed(chain.request().url.host)
            throw e
        }
    }

    fun beginTrial(): String? {
        val key = networkKey()
        val now = System.currentTimeMillis()
        noHelpAt[key]?.let { if (now - it < TRIAL_COOLDOWN_MS) return null }
        val started = synchronized(this) {
            if (key in ipv4Networks) false
            else {
                ipv4Networks += key
                activeTrials += key
                true
            }
        }
        if (!started) return null
        ORCADns.clearCache()
        runCatching { NetworkModule.sharedClient.connectionPool.evictAll() }
        OrcaLog.w(TAG, "Stream refused; pinning YouTube to IPv4 for network trial (${shortKey(key)})")
        return key
    }

    fun confirmTrialResult(played: Boolean) {
        val key = networkKey()
        if (played) {
            val toSave = synchronized(this) {
                if (!activeTrials.remove(key)) return
                confirmedJoined()
            }
            persist(toSave)
            OrcaLog.d(TAG, "IPv4 trial succeeded; remembered for network (${shortKey(key)})")
        } else {
            synchronized(this) {
                if (!activeTrials.remove(key)) return
                ipv4Networks -= key
            }
            noHelpAt[key] = System.currentTimeMillis()
            ORCADns.clearCache()
            runCatching { NetworkModule.sharedClient.connectionPool.evictAll() }
            OrcaLog.w(TAG, "IPv4 trial still refused; cleared pin (${shortKey(key)})")
        }
    }

    private fun onConnectFailed(host: String) {
        if (!isYouTubeHost(host)) return
        val key = networkKey()
        val toSave = synchronized(this) {
            if (key !in ipv4Networks) return
            ipv4Networks -= key
            activeTrials -= key
            confirmedJoined()
        }
        persist(toSave)
        noHelpAt[key] = System.currentTimeMillis()
        ORCADns.clearCache()
        OrcaLog.w(TAG, "IPv4 connect failed for $host; unpinned network (${shortKey(key)})")
    }

    private fun confirmedJoined(): String =
        (ipv4Networks - activeTrials - UNKNOWN_NETWORK).joinToString("\n")

    private fun persist(joined: String) {
        val kept = joined.lines().filter(String::isNotEmpty).takeLast(MAX_REMEMBERED)
        runCatching {
            prefs?.edit()?.putString(KEY_PINNED_NETWORKS, kept.joinToString("\n"))?.apply()
        }
    }

    private fun shortKey(key: String): String = key.hashCode().toUInt().toString(16)
}
