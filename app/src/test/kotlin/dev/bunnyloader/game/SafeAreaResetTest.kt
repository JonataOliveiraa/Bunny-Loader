package dev.bunnyloader.game

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeAreaResetTest {
    private val margin = "  \"SafeXMinRatio\": 0.0306944624,\r\n  \"SafeXMaxRatio\": 9.0E-1,\r\n" +
        "  \"SafeYMinRatio\": 0.0,\r\n  \"SafeYMaxRatio\": 1.0"

    @Test fun removesOnlyTheMargin() = assertEquals(
        "{\r\n  \"FrameSkip\": true,\r\n  \"SecretSeeds\": \"[]\"\r\n}",
        SafeAreaReset.withoutMargin("{\r\n  \"FrameSkip\": true,\r\n$margin,\r\n  \"SecretSeeds\": \"[]\"\r\n}"),
    )

    @Test fun staysValidWhenTheMarginComesLast() = assertEquals(
        "{\r\n  \"FrameSkip\": true\r\n}",
        SafeAreaReset.withoutMargin("{\r\n  \"FrameSkip\": true,\r\n$margin\r\n}"),
    )

    @Test fun removesTheOldPixelKeysOnOneLine() = assertEquals(
        "{\"A\":1,\"SafeMode\":true}",
        SafeAreaReset.withoutMargin("{\"A\":1,\"SafeXMin\":77,\"SafeYMax\":1080,\"SafeMode\":true}"),
    )

    @Test fun leavesAConfigWithoutMarginAlone() {
        val json = "{\"A\": [1,2,],}"
        assertEquals(json, SafeAreaReset.withoutMargin(json))
    }

    @Test fun keepsTheOtherBytesOfTheFile() {
        val dir = Files.createTempDirectory("config").toFile()
        try {
            val config = File(dir, "config.json")
            assertFalse(SafeAreaReset.reset(config))
            val name = "\uFEFF{\n  \"Name\": \"João 🐰\"".toByteArray()
            config.writeBytes(name + ",\n$margin\n}".toByteArray())
            assertTrue(SafeAreaReset.reset(config))
            assertArrayEquals(name + "\n}".toByteArray(), config.readBytes())
            assertFalse(SafeAreaReset.reset(config))
            assertEquals(listOf("config.json"), dir.list()!!.toList())
        } finally {
            dir.deleteRecursively()
        }
    }
}
