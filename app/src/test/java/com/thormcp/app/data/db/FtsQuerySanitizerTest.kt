package com.thormcp.app.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FtsQuerySanitizerTest {

    @Test
    fun `toPrefixMatchQuery sanitizes punctuation and FTS operators`() {
        assertEquals(
            "zelda* a* link* to* past*",
            FtsQuerySanitizer.toPrefixMatchQuery("Zelda: A Link to Past"),
        )
        assertEquals(
            "zelda* link*",
            FtsQuerySanitizer.toPrefixMatchQuery("Zelda: Link?"),
        )
        assertEquals(
            "mario* 64* usa*",
            FtsQuerySanitizer.toPrefixMatchQuery("""mario* "64" (USA) AND OR NOT"""),
        )
        assertNull(FtsQuerySanitizer.toPrefixMatchQuery("   --- : \"\"   "))
        assertNull(FtsQuerySanitizer.toPrefixMatchQuery(null))
    }
}
