package com.vinchord.player

import com.vinchord.player.cloud.CloudProviderType
import com.vinchord.player.cloud.CloudServerCodec
import com.vinchord.player.cloud.CloudServerConfig
import com.vinchord.player.cloud.JellyfinClient
import com.vinchord.player.cloud.SubsonicClient
import com.vinchord.player.cloud.WebDavClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudPhase1Test {

    @Test
    fun subsonicMd5Hex_matchesRfc1321Vector() {
        // RFC 1321: MD5("sesamec19b2d") for Subsonic token auth verification
        assertEquals("900150983cd24fb0d6963f7d28e17f72", SubsonicClient.md5Hex("abc"))
    }

    @Test
    fun subsonicBuildStreamUrl_usesRawFormatForLosslessAndMaxBitRateForCellular() {
        val srv = CloudServerConfig(
            id = "srv1",
            type = CloudProviderType.SUBSONIC,
            name = "Home Navidrome",
            baseUrl = "https://music.example.com/",
            username = "audiophile",
            password = "secret"
        )
        val rawUrl = SubsonicClient.buildStreamUrl(srv, songId = "track-42", maxBitrateKbps = 0)
        assertTrue(rawUrl.startsWith("https://music.example.com/rest/stream?"))
        assertTrue(rawUrl.contains("format=raw"))
        assertFalse(rawUrl.contains("maxBitRate="))
        assertFalse("Must never leak plaintext password in URL", rawUrl.contains("secret"))

        val cellUrl = SubsonicClient.buildStreamUrl(srv, songId = "track-42", maxBitrateKbps = 320)
        assertTrue(cellUrl.contains("maxBitRate=320"))
        assertFalse(cellUrl.contains("format=raw"))
    }

    @Test
    fun cloudServerCodec_roundTripsMultipleServersAndDetectsLanUrls() {
        val lan = CloudServerConfig(
            id = "lan1",
            type = CloudProviderType.SUBSONIC,
            name = "Home NAS",
            baseUrl = "http://192.168.1.50:4533/",
            username = "admin",
            password = "pw1",
            serverVersion = "Navidrome 0.53"
        )
        val remote = CloudServerConfig(
            id = "rem1",
            type = CloudProviderType.SUBSONIC,
            name = "Cloud",
            baseUrl = "https://navidrome.mydomain.io",
            username = "user",
            password = "pw2"
        )
        assertTrue(lan.isLocalLanUrl())
        assertFalse(remote.isLocalLanUrl())

        val decoded = CloudServerCodec.decodeList(CloudServerCodec.encodeList(listOf(lan, remote)))
        assertEquals(2, decoded.size)
        assertEquals("http://192.168.1.50:4533", decoded[0].baseUrl)
        assertEquals("Navidrome 0.53", decoded[0].serverVersion)
        assertEquals("Cloud", decoded[1].name)
    }

    @Test
    fun jellyfinBuildStreamUrl_usesStaticLosslessAndCellularUniversal() {
        val srv = CloudServerConfig(
            id = "jf1",
            type = CloudProviderType.JELLYFIN,
            name = "Home Jellyfin",
            baseUrl = "https://jf.example.com/",
            username = "u",
            password = "p",
            authToken = "tok123",
            userId = "usr99"
        )
        val raw = JellyfinClient.buildStreamUrl(srv, itemId = "item7", token = "tok123", maxBitrateKbps = 0)
        assertTrue(raw.contains("/Audio/item7/stream?static=true"))
        assertTrue(raw.contains("api_key=tok123"))

        val cell = JellyfinClient.buildStreamUrl(srv, itemId = "item7", token = "tok123", maxBitrateKbps = 320)
        assertTrue(cell.contains("/Audio/item7/universal?"))
        assertTrue(cell.contains("maxStreamingBitrate=320000"))
    }

    @Test
    fun webDavParsePropfindXml_extractsFoldersFlacAndCoverArt() {
        val srv = CloudServerConfig(
            id = "dav1",
            type = CloudProviderType.WEBDAV,
            name = "Nextcloud",
            baseUrl = "https://cloud.example.com/dav/Music",
            username = "u",
            password = "p"
        )
        val xml = """
            <d:multistatus xmlns:d="DAV:">
              <d:response><d:href>/dav/Music/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
              <d:response><d:href>/dav/Music/Bollywood/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
              <d:response><d:href>/dav/Music/cover.jpg</d:href><d:propstat><d:prop><d:resourcetype/></d:prop></d:propstat></d:response>
              <d:response><d:href>/dav/Music/01%20Starboy.flac</d:href><d:propstat><d:prop><d:resourcetype/></d:prop></d:propstat></d:response>
            </d:multistatus>
        """.trimIndent()
        val listing = WebDavClient.parsePropfindXml(srv, "https://cloud.example.com/dav/Music/", xml)
        assertEquals(1, listing.folders.size)
        assertEquals("Bollywood", listing.folders[0].name)
        assertEquals(1, listing.tracks.size)
        assertEquals("01 Starboy", listing.tracks[0].title)
        assertEquals("FLAC", listing.tracks[0].codec)
        assertEquals("https://cloud.example.com/dav/Music/cover.jpg", listing.tracks[0].artworkUri)
    }
}
