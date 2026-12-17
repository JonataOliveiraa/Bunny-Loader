package dev.bunnyloader.mods

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamWorkshopTest {
    @Test fun parsesIdAndLinks() {
        assertEquals("3798222774", SteamWorkshop.parseId("3798222774"))
        assertEquals("3798222774", SteamWorkshop.parseId(" 3798222774 "))
        assertEquals(
            "3798222774",
            SteamWorkshop.parseId(
                "https://steamcommunity.com/sharedfiles/filedetails/?id=3798222774&searchtext=x",
            ),
        )
        assertEquals(
            "3798222774",
            SteamWorkshop.parseId(
                "https://www.steamcommunity.com/workshop/filedetails/?id=3798222774",
            ),
        )
        assertEquals(
            "3798222774",
            SteamWorkshop.parseId("steam://url/CommunityFilePage/3798222774"),
        )
    }

    @Test fun rejectsOtherLinksAndIds() {
        for (input in listOf(
            "",
            "abc",
            "0",
            "https://example.com/sharedfiles/filedetails/?id=123",
            "https://steamcommunity.com/profiles/123",
            "https://steamcommunity.com/sharedfiles/filedetails/?id=abc",
            "javascript:alert(1)",
        )) {
            assertThrows(input, SteamWorkshop.SteamException::class.java) {
                SteamWorkshop.parseId(input)
            }
        }
    }

    private fun details(
        appId: Long = 105600,
        fileUrl: String = "https://steamusercontent-a.akamaihd.net/ugc/1/pack.zip",
        fileSize: String = "\"12345\"",
        result: Long = 1,
        visibility: Long = 0,
        banned: Long = 0,
        hcontent: String = "\"0\"",
        previewUrl: String = "https://images.steamusercontent.com/ugc/1/preview.jpg",
    ) = """{"response":{"result":1,"publishedfiledetails":[{
        "publishedfileid":"3798222774","result":$result,
        "consumer_app_id":$appId,"creator_app_id":$appId,
        "title":"Pack","filename":"pack.zip","file_size":$fileSize,
        "file_url":"$fileUrl","hcontent_file":$hcontent,"visibility":$visibility,"banned":$banned,
        "preview_url":"$previewUrl"
    }]}}"""

    @Test fun acceptsTerrariaItemAndUpgradesHttpCdn() {
        val item = SteamWorkshopDetails.parse(details(), "3798222774")
        assertEquals("Pack", item.title)
        assertEquals(12345L, item.fileSize)
        assertTrue(item.fileUrl.startsWith("https://steamusercontent-a.akamaihd.net/"))
        assertEquals(
            "https://images.steamusercontent.com/ugc/1/preview.jpg",
            item.previewUrl,
        )
        val upgraded = SteamWorkshopDetails.parse(
            details(fileUrl = "http://cloud-3.steamusercontent.com/ugc/1/pack.zip"),
            "3798222774",
        )
        assertEquals(
            "https://cloud-3.steamusercontent.com/ugc/1/pack.zip",
            upgraded.fileUrl,
        )
    }

    @Test fun acceptsMissingFileUrlWithManifestForSteamPipe() {
        val item = SteamWorkshopDetails.parse(
            details(fileUrl = "", hcontent = "\"4547282046461278747\""),
            "3798222774",
        )
        assertEquals("", item.fileUrl)
        assertEquals(4547282046461278747L, item.manifestId)
    }

    @Test fun rejectsWrongAppPrivateBannedAndMissingFileUrl() {
        val cases = listOf(
            details(appId = 550),
            details(result = 9),
            details(visibility = 2),
            details(banned = 1),
            details(fileUrl = ""),
            details(fileSize = "\"0\""),
            details(fileSize = "\"999999999999\""),
            details(fileUrl = "https://evil.example.com/pack.zip"),
            details(fileUrl = "https://steamusercontent.com.evil.example.com/pack.zip"),
            details(fileUrl = "file:///etc/passwd"),
        )
        for (body in cases) {
            assertThrows(body, SteamWorkshop.SteamException::class.java) {
                SteamWorkshopDetails.parse(body, "3798222774")
            }
        }
        assertThrows(SteamWorkshop.SteamException::class.java) {
            SteamWorkshopDetails.parse(details(), "111")
        }
        assertThrows(SteamWorkshop.SteamException::class.java) {
            SteamWorkshopDetails.parse("not json", "3798222774")
        }
    }

    @Test fun parsesBrowseIdsOnceAndFiltersListings() {
        val html = """
            <a href="https://steamcommunity.com/sharedfiles/filedetails/?id=111">A</a>
            <a href="https://steamcommunity.com/sharedfiles/filedetails/?id=222">World</a>
            <a href="https://steamcommunity.com/sharedfiles/filedetails/?id=111">again</a>
            <a href="https://example.com/sharedfiles/filedetails/?id=333">other</a>
        """.trimIndent()
        // IDs só viram item depois da validação em lote; host do HTML não importa.
        assertEquals(listOf("111", "222", "333"), SteamWorkshopBrowse.parseBrowseIds(html))
        val body = """{"response":{"result":1,"publishedfiledetails":[
          {"publishedfileid":"111","result":1,"consumer_app_id":105600,"title":"Font Pack",
           "file_size":"1234","subscriptions":"55","visibility":0,"banned":0,
           "preview_url":"https://images.steamusercontent.com/ugc/1/preview.jpg",
           "tags":[{"tag":"Other Packs"}]},
          {"publishedfileid":"222","result":1,"consumer_app_id":105600,"title":"World",
           "file_size":"1234","visibility":0,"banned":0,
           "preview_url":"https://evil.example.com/x.jpg",
           "tags":[{"tag":"Adventure Worlds"}]},
          {"publishedfileid":"333","result":1,"consumer_app_id":550,"title":"Other game",
           "file_size":"1234","visibility":0,"banned":0,"tags":[]}
        ]}}"""
        val listings = SteamWorkshopBrowse.parseListings(body, setOf("111", "222", "333"))
        assertEquals(1, listings.size)
        assertEquals("Font Pack", listings.single().title)
        assertEquals(55L, listings.single().subscriptions)
        assertTrue(listings.single().previewUrl.startsWith("https://images.steamusercontent.com/"))
        assertThrows(SteamWorkshop.SteamException::class.java) {
            SteamWorkshopBrowse.checkedPreviewUrl("https://steamusercontent.com.evil.example.com/x.jpg")
        }
    }
}
