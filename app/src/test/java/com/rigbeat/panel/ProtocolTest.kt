package com.rigbeat.panel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test
    fun parsesLayoutAndIgnoresUnknownFields() {
        val layout = Protocol.parse(
            """{"type":"layout","title":"RIG","columns":4,"future":true,
               "theme":{"accent":"#112233"},
               "tiles":[{"id":"cpu.temp","label":"CPU","kind":"gauge","unit":"°C","warn":80,"extra":1}]}""",
        ) as PanelLayout
        assertEquals("RIG", layout.title)
        assertEquals(4, layout.columns)
        assertEquals("#112233", layout.theme.accent)
        assertEquals("#05070A", layout.theme.background)
        assertEquals("gauge", layout.tiles.single().kind)
        assertEquals(80.0, layout.tiles.single().warn!!, 0.0)
    }

    @Test
    fun parsesValuesWithNullsAndStrings() {
        val values = Protocol.parse("""{"type":"values","t":42,"v":{"a":48,"b":null,"c":1.5},"s":{"name":"Ryzen"}}""") as Values
        assertEquals(42L, values.time)
        assertEquals(48.0, values.numbers["a"]!!, 0.0)
        assertTrue(values.numbers.containsKey("b"))
        assertNull(values.numbers["b"])
        assertEquals("Ryzen", values.strings["name"])
    }

    @Test
    fun ignoresBlankMalformedAndUnknownMessages() {
        assertNull(Protocol.parse(""))
        assertNull(Protocol.parse("{not json"))
        assertNull(Protocol.parse("""{"type":"someday"}"""))
        assertNull(Protocol.parse("""[1,2]"""))
    }

    @Test
    fun parsesCommands() {
        val command = Protocol.parse("""{"type":"command","name":"brightness","value":0.4}""") as Command
        assertEquals("brightness", command.name)
        assertEquals(0.4, command.value!!, 1e-9)
    }

    @Test
    fun encodesHelloWithType() {
        val line = Protocol.encode(
            PanelHello(serial = "S1", model = "M", manufacturer = "X", sdk = 35, app = "1", width = 10, height = 5, kiosk = "none"),
        )
        assertTrue(line.contains("\"type\":\"hello\""))
        assertTrue(line.contains("\"serial\":\"S1\""))
    }

    @Test
    fun packsTilesIntoRowsBySpan() {
        val tiles = listOf(Tile("a"), Tile("b", span = 2.0), Tile("c"), Tile("d", span = 9.0))
        val packed = rows(tiles, 3).map { row -> row.map { it.id } }
        assertEquals(listOf(listOf("a", "b"), listOf("c"), listOf("d")), packed)
    }

    @Test
    fun portraitUsesAboutHalfTheColumns() {
        assertEquals(3, columnsFor(3, landscape = true))
        assertEquals(2, columnsFor(3, landscape = false))
        assertEquals(1, columnsFor(1, landscape = false))
    }

    @Test
    fun fractionClampsToScale() {
        val tile = Tile("t", min = 20.0, max = 100.0)
        assertEquals(0.5f, fraction(tile, 60.0), 1e-6f)
        assertEquals(1f, fraction(tile, 500.0), 0f)
        assertEquals(0f, fraction(tile, null), 0f)
    }

    @Test
    fun parsesRichLayoutWithRowsStatsAndLog() {
        val layout = Protocol.parse(
            """{"type":"layout","title":"RIG","orientation":"landscape","header":{"clock":true},
               "log":{"lines":3},
               "rows":[{"weight":2.5,"tiles":[
                 {"kind":"card","id":"cpu.load","label":"CPU","icon":"cpu","caption":"cpu.name","chart":true,
                  "stats":[{"label":"TEMP","id":"cpu.temp","unit":"°C","warn":80},
                           {"label":"MEM","id":"ram.used","of":"ram.total","unit":"GB","decimals":1}]},
                 {"kind":"io","label":"NET","rows":[{"label":"RX","id":"net.rx","format":"bits-rate"}]}]}]}""",
        ) as PanelLayout
        assertEquals(3, layout.log!!.lines)
        assertEquals(1, layout.rows.size)
        assertEquals(2.5, layout.rows[0].weight, 0.0)
        val card = layout.rows[0].tiles[0]
        assertEquals("card", card.kind)
        assertEquals(2, card.stats.size)
        assertEquals("ram.total", card.stats[1].of)
        assertEquals(setOf("cpu.load", "net.rx"), layout.trackedIds())
    }

    @Test
    fun parsesLogLines() {
        val line = Protocol.parse("""{"type":"log","t":1000,"level":"WARN","src":"cpu","msg":"hot"}""") as LogLine
        assertEquals("WARN", line.level)
        assertEquals("cpu", line.source)
        assertEquals("hot", line.message)
        assertNull(Protocol.parse("""{"type":"log","level":"INFO"}"""))
    }

    @Test
    fun formatsRatesInDecimalSteps() {
        assertEquals(Formatted("2.18", "GB/s"), formatBytesRate(2_180_000_000.0))
        assertEquals(Formatted("512", "B/s"), formatBytesRate(512.0))
        assertEquals(Formatted("21.8", "MB/s"), formatBytesRate(21_800_000.0))
        assertEquals(Formatted("119", "Mb/s"), formatBitsRate(118_600_000.0))
        assertEquals(Formatted("24.3", "Kb/s"), formatBitsRate(24_300.0))
    }

    @Test
    fun formatsDurations() {
        assertEquals("12d 04h 37m", formatDuration(1_053_420.0))
        assertEquals("4h 37m 12s", formatDuration(16_632.0))
        assertEquals("0m 05s", formatDuration(5.0))
    }

    @Test
    fun formatsStatsWithScaleAndPairs() {
        val clock = Stat(id = "cpu.clock", unit = "GHz", scale = 0.001, decimals = 2)
        val values = Values(0, mapOf("cpu.clock" to 5100.0, "ram.used" to 6.84, "ram.total" to 24.0, "gone" to null), emptyMap())
        assertEquals(Formatted("5.10", "GHz"), clock.text(values))
        val memory = Stat(id = "ram.used", of = "ram.total", unit = "GB", decimals = 1)
        assertEquals(Formatted("6.8 / 24.0", "GB"), memory.text(values))
        assertEquals(Formatted("—", ""), Stat(id = "gone", unit = "W").text(values))
        assertEquals(Formatted("—", ""), Stat(id = "missing", unit = "W").text(values))
    }

    @Test
    fun parsesAppsAndDetailStats() {
        val apps = Protocol.parse("""{"type":"apps","items":[{"name":"Chrome","cpu":12.5,"icon":"AAAA"},{"name":"Code","cpu":3}]}""") as AppsMessage
        assertEquals(listOf("Chrome", "Code"), apps.items.map { it.name })
        assertEquals("AAAA", apps.items[0].icon)
        assertEquals(null, apps.items[1].icon)

        val layout = Protocol.parse("""{"type":"layout","apps":3,"rows":[{"tiles":[{"kind":"card","id":"cpu.load","more":[{"label":"THREADS","id":"cpu.threads"}]}]}]}""") as PanelLayout
        assertEquals(3, layout.apps)
        assertEquals("THREADS", layout.rows[0].tiles[0].more[0].label)
    }

    @Test
    fun formatsSizesAndDates() {
        assertEquals("3.17", formatBytes(3_170_000_000.0).text)
        assertEquals("GB", formatBytes(3_170_000_000.0).unit)
        assertEquals("812", formatBytes(812.0).text)
    }
}
