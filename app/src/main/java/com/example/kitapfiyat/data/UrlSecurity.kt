package com.example.kitapfiyat.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI
import java.net.URISyntaxException

object UrlSecurity {
    fun sanitizeHttpsUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val upgraded = if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.substring(7)
        } else {
            trimmed
        }

        if (!upgraded.startsWith("https://", ignoreCase = true)) {
            return null
        }

        return try {
            val uri = URI(upgraded)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.trim().orEmpty()
            if (scheme == "https" && host.isNotEmpty() && !host.contains(" ")) {
                uri.toASCIIString()
            } else {
                null
            }
        } catch (_: URISyntaxException) {
            null
        }
    }

    fun isValidHttpsUrl(rawUrl: String?): Boolean {
        return sanitizeHttpsUrl(rawUrl) != null
    }

    fun openExternalHttpsUrl(context: Context, rawUrl: String): Boolean {
        val safeUrl = sanitizeHttpsUrl(rawUrl) ?: return false
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
