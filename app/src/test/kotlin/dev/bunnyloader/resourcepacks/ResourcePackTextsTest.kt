package dev.bunnyloader.resourcepacks

import dev.bunnyloader.steam.SteamTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourcePackTextsTest {
    @Test fun onlyTextsAndTheCoverIsTextOnly() {
        assertTrue(ResourcePackTexts.isTextOnly(
            listOf("pack.json", "Icon.png", "workshop.json", "Content\\Localization\\ko-KR.json", "Localization/a.csv"),
        ))
    }

    @Test fun anyUsableFileLetsThePackIn() {
        val texts = "Content/Localization/en-US.json"
        for (file in listOf("Content/Images/Item_1.png", "Content/Fonts/Mouse_Text.xnb", "Content/Sounds/Item_1.XNB",
            "Content/Music/Music_1.ogg", "loose.png")) {
            assertFalse(file, ResourcePackTexts.isTextOnly(listOf("pack.json", "icon.png", texts, file)))
        }
        // empty pack keeps the old message
        assertFalse(ResourcePackTexts.isTextOnly(listOf("pack.json", "icon.png")))
    }

    @Test fun theLanguageTagIsNotAFilterButKeepsItsLabel() {
        assertFalse(SteamTag.LANGUAGE in SteamTag.FILTERS)
        assertEquals(SteamTag.entries.size - 1, SteamTag.FILTERS.size)
        assertEquals(SteamTag.LANGUAGE, SteamTag.of("Language/Translations"))
    }
}
