package com.orca.music.core.playback.auto

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.File

sealed interface ArtworkRequest {
    data class Remote(val url: String) : ArtworkRequest
    data class Local(val target: String) : ArtworkRequest
}

object AutoArtworkUris {
    fun authority(context: Context): String = "${context.packageName}.artwork"

    fun resourceUri(context: Context, resId: Int): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName)
        .path(resId.toString())
        .build()

    fun artworkUriFor(context: Context, rawUrlOrPath: String?, localArtworkPath: String? = null): Uri? {
        val local = localArtworkPath?.takeIf { it.isNotBlank() }?.let { path ->
            if (path.startsWith("content://") || path.startsWith("file://")) Uri.parse(path)
            else Uri.fromFile(File(path))
        }
        if (local != null) return local
        val raw = rawUrlOrPath?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return if (raw.startsWith("http://") || raw.startsWith("https://") || raw.startsWith("content://") || raw.startsWith("file://")) {
            Uri.parse(raw)
        } else {
            Uri.fromFile(File(raw))
        }
    }

    fun parseArtworkRequest(pathSegments: List<String>?): ArtworkRequest? {
        if (pathSegments.isNullOrEmpty()) return null
        return when (pathSegments.firstOrNull()) {
            "remote" -> pathSegments.getOrNull(1)?.let { ArtworkRequest.Remote(Uri.decode(it)) }
            "local" -> pathSegments.getOrNull(1)?.let { ArtworkRequest.Local(Uri.decode(it)) }
            else -> null
        }
    }
}
