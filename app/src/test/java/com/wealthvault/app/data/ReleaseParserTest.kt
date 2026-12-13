package com.wealthvault.app.data

import com.wealthvault.app.data.update.ReleaseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** GitHub Releases' answer, made up but shaped like the real one. */
class ReleaseParserTest {
    private val json = """
        {"tag_name":"v1.0.112","name":"WealthVault 1.0.112",
         "body":"Add in-app updates\n\nsigning: fixed\ncertificate SHA-256: 00aa11bb",
         "assets":[
           {"id":555001,"name":"wealthvault-1.0.112.apk","size":9000000},
           {"id":555002,"name":"wealthvault-1.0.112-debug.apk","size":12000000}
         ]}
    """.trimIndent()

    @Test fun readsTheNormalAppFile() {
        val r = ReleaseParser.latest(json)!!
        assertEquals(112, r.versionCode)
        assertEquals("1.0.112", r.versionName)
        assertEquals(555001L, r.assetId)
        assertEquals("wealthvault-1.0.112.apk", r.assetName)
        assertTrue(r.fixedKey)
        assertEquals("Add in-app updates", r.notes)
    }

    @Test fun debugAppReadsTheDebugFile() {
        val r = ReleaseParser.latest(json, debug = true)!!
        assertEquals(555002L, r.assetId)
        assertEquals(112, r.versionCode)
    }

    @Test fun missingFileOrOtherKey() {
        assertFalse(ReleaseParser.latest(json.replace("signing: fixed", "signing: throwaway"))!!.fixedKey)
        assertNull(ReleaseParser.latest("""{"tag_name":"v1.0.113","assets":[]}"""))
        assertNull(ReleaseParser.latest("not json"))
        assertEquals(7, ReleaseParser.buildNumber("v1.0.7"))
    }
}
