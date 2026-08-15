package io.github.nmbr6.records.spotify

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.nmbr6.records.spotify.SpotifyContentLink
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.net.ssl.HttpsURLConnection

data class SpotifyPreview(
    val title: String,
    val thumbnailUrl: String,
    val thumbnail: Bitmap,
)

class SpotifyOEmbedClient {
    fun fetchPreview(link: SpotifyContentLink): SpotifyPreview {
        val encodedUrl = URLEncoder.encode(link.canonicalUrl, StandardCharsets.UTF_8.name())
        val metadataUrl = "https://open.spotify.com/oembed?url=$encodedUrl"
        val metadataBytes = getBytes(metadataUrl, MAX_METADATA_BYTES, "application/json")
        val json = JSONObject(String(metadataBytes, StandardCharsets.UTF_8))

        check(json.optString("provider_name") == "Spotify") {
            "Unexpected metadata provider"
        }
        val title = json.getString("title").trim()
        val thumbnailUrl = json.getString("thumbnail_url")
        validateThumbnailUrl(thumbnailUrl)
        val thumbnailBytes = getBytes(thumbnailUrl, MAX_IMAGE_BYTES, "image/")
        val bitmap = BitmapFactory.decodeByteArray(thumbnailBytes, 0, thumbnailBytes.size)
            ?: error("Spotify returned an unreadable cover image")

        return SpotifyPreview(
            title = title,
            thumbnailUrl = thumbnailUrl,
            thumbnail = bitmap,
        )
    }

    private fun getBytes(url: String, maximumBytes: Int, expectedContentType: String): ByteArray {
        val connection = URI(url).toURL().openConnection() as HttpsURLConnection
        return try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = false
            val accept = if (expectedContentType == "image/") "image/*" else expectedContentType
            connection.setRequestProperty("Accept", accept)
            connection.setRequestProperty("User-Agent", "rEcords/0.4")
            connection.connect()

            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "Spotify returned HTTP ${connection.responseCode}"
            }
            val contentType = connection.contentType.orEmpty().lowercase()
            check(contentType.startsWith(expectedContentType)) {
                "Spotify returned unexpected content type"
            }
            check(connection.contentLengthLong <= maximumBytes || connection.contentLengthLong < 0) {
                "Spotify response is too large"
            }

            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    check(total <= maximumBytes) { "Spotify response is too large" }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun validateThumbnailUrl(rawUrl: String) {
        val uri = URI(rawUrl)
        check(uri.scheme.equals("https", ignoreCase = true)) { "Cover URL is not HTTPS" }
        check(uri.userInfo == null && uri.port == -1) { "Cover URL is not supported" }
        val host = uri.host?.lowercase().orEmpty()
        check(
            host == "scdn.co" || host.endsWith(".scdn.co") ||
                host == "spotifycdn.com" || host.endsWith(".spotifycdn.com"),
        ) { "Cover URL is not hosted by Spotify" }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
        const val MAX_METADATA_BYTES = 256 * 1024
        const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
    }
}
