package dev.bunnyloader.steam

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamWorkshopTest {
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

    private fun page(data: String, extra: String = """{"state":{"data":null},"queryKey":["AOWarningCookie"]}"""): String {
        val queries = """{"queries":[
            $extra,
            {"state":{"data":$data},"queryKey":["workshop_browse",{"appid":105600},1]}
        ]}"""
        val root = """{"renderContext":{"queryData":${JsonPrimitive(queries)}}}"""
        return """<a href="https://steamcommunity.com/sharedfiles/filedetails/?id=999">cited</a>
            <script type="application/json" id="valve-ssr-data" nonce="x">$root</script><script>1</script>"""
    }

    @Test fun readsTheExactResultListInsteadOfCitedLinks() {
        val found = SteamWorkshopBrowse.parseResults(page(
            """{"current_page":1,"total_pages":7,"total_count":206,
                "results":[{"publishedfileid":"111"},{"publishedfileid":"222"},{"publishedfileid":"111"}]}""",
        ))!!
        assertEquals(listOf("111", "222"), found.ids)
        assertEquals(206, found.total)
        assertEquals(false, found.last)
        assertTrue(SteamWorkshopBrowse.parseResults(page(
            """{"current_page":7,"total_pages":7,"total_count":206,"results":[{"publishedfileid":"5"}]}""",
        ))!!.last)
    }

    @Test fun emptySearchEndsTheListAndUnknownPageFallsBackToLinks() {
        val empty = SteamWorkshopBrowse.parseResults(page(
            """{"current_page":0,"total_pages":0,"total_count":0,"results":[]}""",
        ))!!
        assertEquals(emptyList<String>(), empty.ids)
        assertEquals(0, empty.total)
        assertTrue(empty.last)
        assertEquals(null, SteamWorkshopBrowse.parseResults("<html>other layout</html>"))
        assertEquals(null, SteamWorkshopBrowse.parseResults(page("null")))
    }

    @Test fun listingCarriesDescriptionAuthorAndDate() {
        val html = page(
            """{"current_page":1,"total_pages":1,"total_count":1,"results":[{"publishedfileid":"111"}]}""",
            """{"state":{"data":{"public_data":{"steamid":"7","persona_name":"Ana"}}},"queryKey":["PlayerLinkDetails","7"]}""",
        )
        val found = SteamWorkshopBrowse.parseResults(html)!!
        assertEquals(mapOf("7" to "Ana"), found.authors)
        val body = """{"response":{"result":1,"publishedfiledetails":[
          {"publishedfileid":"111","result":1,"consumer_app_id":105600,"title":"A","file_size":"9","creator":"7",
           "visibility":0,"banned":0,"time_updated":1797763452,"description":" [b]hi[/b] "}]}}"""
        val item = SteamWorkshopBrowse.parseListings(body, setOf("111"), found.authors).single()
        assertEquals("Ana", item.author)
        assertEquals("[b]hi[/b]", item.description)
        assertEquals(1797763452L, item.updatedSeconds)
        assertEquals("", SteamWorkshopBrowse.parseListings(body, setOf("111")).single().author)
    }

    @Test fun browseUrlCarriesTextTagsAndOrder() {
        val plain = SteamWorkshopBrowse.browseUrl(SteamWorkshop.Search(), 1)
        assertTrue(plain, "browsesort=trend&actualsort=trend&days=7" in plain)
        assertTrue(plain, "searchtext" !in plain && "requiredtags" !in plain)
        assertTrue(plain, "excludedtags%5B%5D=Golf+Worlds" in plain)

        val filtered = SteamWorkshopBrowse.browseUrl(
            SteamWorkshop.Search(" calamity & co ", setOf(SteamTag.MUSIC, SteamTag.FUN)), 3)
        assertTrue(filtered, "p=3&browsesort=textsearch&actualsort=textsearch&searchtext=calamity+%26+co" in filtered)
        assertTrue(filtered, "requiredtags%5B%5D=Music&requiredtags%5B%5D=Fun%2FSilly" in filtered)

        val popular = SteamWorkshopBrowse.browseUrl(
            SteamWorkshop.Search("ui", sort = SteamWorkshop.Sort.POPULAR), 1)
        assertTrue(popular, "browsesort=totaluniquesubscribers" in popular && "searchtext=ui" in popular)
    }
}
