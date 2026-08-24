package io.github.nmbr6.records.spotify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SpotifyShareParserTest {
    @Test
    fun `canonicalizes an album share and removes tracking parameters`() {
        val result = SpotifyShareParser.parse(
            "Listen to this https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy?si=secret",
        )

        val supported = assertIs<SpotifyLinkParseResult.Supported>(result)
        assertEquals(SpotifyEntityType.ALBUM, supported.link.entityType)
        assertEquals(
            "https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy",
            supported.link.canonicalUrl,
        )
    }

    @Test
    fun `accepts playlist links with an international prefix`() {
        val result = SpotifyShareParser.parse(
            "https://open.spotify.com/intl-he/playlist/37i9dQZF1DXcBWIGoYBM5M",
        )

        val supported = assertIs<SpotifyLinkParseResult.Supported>(result)
        assertEquals(SpotifyEntityType.PLAYLIST, supported.link.entityType)
    }

    @Test
    fun `converts a Spotify URI to a public web link`() {
        val result = SpotifyShareParser.parse("spotify:album:4aawyAB9vmqN3uQ7FjRGTy")

        val supported = assertIs<SpotifyLinkParseResult.Supported>(result)
        assertEquals(
            "https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy",
            supported.link.canonicalUrl,
        )
    }

    @Test
    fun `marks short links for network resolution`() {
        val result = SpotifyShareParser.parse("https://spotify.link/example?si=abc")

        assertIs<SpotifyLinkParseResult.ShortLink>(result)
    }

    @Test
    fun `marks open spotify s links for network resolution`() {
        val result = SpotifyShareParser.parse("https://open.spotify.com/s/yM6i3hH?si=abc")

        val shortLink = assertIs<SpotifyLinkParseResult.ShortLink>(result)
        assertEquals("https://open.spotify.com/s/yM6i3hH?si=abc", shortLink.url)
    }

    @Test
    fun `accepts the canonical entity from an oembed iframe`() {
        val result = SpotifyShareParser.parse(
            "https://open.spotify.com/embed/album/0K5FvRzJl6iTKikI9tMdAB?utm_source=oembed",
        )

        val supported = assertIs<SpotifyLinkParseResult.Supported>(result)
        assertEquals(
            "https://open.spotify.com/album/0K5FvRzJl6iTKikI9tMdAB",
            supported.link.canonicalUrl,
        )
    }

    @Test
    fun `rejects tracks because the MVP only supports albums and playlists`() {
        val result = SpotifyShareParser.parse(
            "https://open.spotify.com/track/11dFghVXANMlKmJXsNCbNl",
        )

        assertIs<SpotifyLinkParseResult.NoSupportedLink>(result)
    }

    @Test
    fun `rejects lookalike hosts`() {
        val result = SpotifyShareParser.parse(
            "https://open.spotify.com.attacker.example/album/4aawyAB9vmqN3uQ7FjRGTy",
        )

        assertIs<SpotifyLinkParseResult.NoSupportedLink>(result)
    }
}
