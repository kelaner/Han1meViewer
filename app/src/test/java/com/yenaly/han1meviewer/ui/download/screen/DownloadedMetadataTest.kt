package com.yenaly.han1meviewer.ui.download.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadedMetadataTest {
    @Test
    fun readsArtistFieldsWithoutRequiringTheFullVideoModel() {
        val metadata = parseDownloadedMetadata(
            """{"title":"A video","artist":{"name":"  作者  ","genre":"  類型  "}}""",
        )

        assertEquals(DownloadedMetadata("作者", "類型"), metadata)
    }

    @Test
    fun ignoresBlankOrNonStringFieldsWithoutDiscardingKnownValues() {
        assertEquals(
            DownloadedMetadata(null, "類型"),
            parseDownloadedMetadata("""{"artist":{"name":" ","genre":"類型"}}"""),
        )
        assertEquals(
            DownloadedMetadata("作者", null),
            parseDownloadedMetadata("""{"artist":{"name":"作者","genre":42}}"""),
        )
    }

    @Test
    fun handlesUnreadableAndLegacyMetadata() {
        assertNull(parseDownloadedMetadata("{"))
        assertNull(parseDownloadedMetadata("[]"))
        assertNull(parseDownloadedMetadata("""{"title":"A video"}"""))
        assertNull(parseDownloadedMetadata("""{"artist":null}"""))
        assertNull(parseDownloadedMetadata("""{"artist":{"name":" ","genre":false}}"""))
    }
}
