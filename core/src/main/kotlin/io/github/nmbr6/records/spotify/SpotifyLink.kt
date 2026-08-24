package io.github.nmbr6.records.spotify

enum class SpotifyEntityType(val pathSegment: String) {
    ALBUM("album"),
    PLAYLIST("playlist"),
}

data class SpotifyContentLink(
    val entityType: SpotifyEntityType,
    val entityId: String,
) {
    val canonicalUrl: String =
        "https://open.spotify.com/${entityType.pathSegment}/$entityId"
}

sealed interface SpotifyLinkParseResult {
    data class Supported(val link: SpotifyContentLink) : SpotifyLinkParseResult

    /** Spotify short links must be resolved before their entity and canonical URL are known. */
    data class ShortLink(val url: String) : SpotifyLinkParseResult

    data object NoSupportedLink : SpotifyLinkParseResult
}
