package io.github.nmbr6.records.spotify

import java.net.URI

object SpotifyShareParser {
    private val webUrlPattern = Regex("""https?://[^\s<>\"']+""", RegexOption.IGNORE_CASE)
    private val spotifyUriPattern =
        Regex("""spotify:(album|playlist):([A-Za-z0-9]{10,64})""", RegexOption.IGNORE_CASE)
    private val entityIdPattern = Regex("[A-Za-z0-9]{10,64}")
    private val shortLinkTokenPattern = Regex("[A-Za-z0-9_-]{5,128}")
    private val trailingPunctuation = charArrayOf('.', ',', ';', '!', '?', ')', ']', '}', '>')

    fun parse(sharedText: String?): SpotifyLinkParseResult {
        if (sharedText.isNullOrBlank()) return SpotifyLinkParseResult.NoSupportedLink

        webUrlPattern.findAll(sharedText).forEach { match ->
            when (val result = parseWebUrl(match.value.trimEnd(*trailingPunctuation))) {
                SpotifyLinkParseResult.NoSupportedLink -> Unit
                else -> return result
            }
        }

        val spotifyUriMatch = spotifyUriPattern.find(sharedText)
            ?: return SpotifyLinkParseResult.NoSupportedLink
        val type = SpotifyEntityType.entries.first {
            it.pathSegment.equals(spotifyUriMatch.groupValues[1], ignoreCase = true)
        }
        return SpotifyLinkParseResult.Supported(
            SpotifyContentLink(type, spotifyUriMatch.groupValues[2]),
        )
    }

    private fun parseWebUrl(rawUrl: String): SpotifyLinkParseResult {
        val uri = runCatching { URI(rawUrl) }.getOrNull()
            ?: return SpotifyLinkParseResult.NoSupportedLink
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return SpotifyLinkParseResult.NoSupportedLink
        }
        if (uri.userInfo != null || (uri.port != -1 && uri.port != 443)) {
            return SpotifyLinkParseResult.NoSupportedLink
        }

        return when (uri.host?.lowercase()) {
            "spotify.link" -> SpotifyLinkParseResult.ShortLink(
                URI(
                    "https",
                    null,
                    "spotify.link",
                    -1,
                    uri.rawPath,
                    uri.rawQuery,
                    null,
                ).toASCIIString(),
            )

            "open.spotify.com", "www.open.spotify.com" -> parseOpenSpotifyUrl(uri)
            else -> SpotifyLinkParseResult.NoSupportedLink
        }
    }

    private fun parseOpenSpotifyUrl(uri: URI): SpotifyLinkParseResult {
        val pathParts = uri.path.split('/').filter(String::isNotBlank)
        var entityOffset = if (pathParts.firstOrNull()?.startsWith("intl-") == true) 1 else 0
        if (pathParts.size < entityOffset + 2) return SpotifyLinkParseResult.NoSupportedLink

        if (pathParts[entityOffset].equals("s", ignoreCase = true)) {
            val token = pathParts[entityOffset + 1]
            if (pathParts.size != entityOffset + 2 || !shortLinkTokenPattern.matches(token)) {
                return SpotifyLinkParseResult.NoSupportedLink
            }
            return SpotifyLinkParseResult.ShortLink(
                URI(
                    "https",
                    null,
                    "open.spotify.com",
                    -1,
                    uri.rawPath,
                    uri.rawQuery,
                    null,
                ).toASCIIString(),
            )
        }

        if (pathParts[entityOffset].equals("embed", ignoreCase = true)) {
            entityOffset += 1
            if (pathParts.size < entityOffset + 2) return SpotifyLinkParseResult.NoSupportedLink
        }

        val type = SpotifyEntityType.entries.firstOrNull {
            it.pathSegment.equals(pathParts[entityOffset], ignoreCase = true)
        } ?: return SpotifyLinkParseResult.NoSupportedLink
        val entityId = pathParts[entityOffset + 1]
        if (!entityIdPattern.matches(entityId)) return SpotifyLinkParseResult.NoSupportedLink

        return SpotifyLinkParseResult.Supported(SpotifyContentLink(type, entityId))
    }
}
