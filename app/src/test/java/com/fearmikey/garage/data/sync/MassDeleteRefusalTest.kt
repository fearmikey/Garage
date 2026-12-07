package com.fearmikey.garage.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MassDeleteRefusalTest {
    @Test
    fun parsesServerGuardRefusal() {
        val body = """{"error":"mass_delete","message":"Confirm","deletes":50,"liveRecords":84,"minDeletes":20}"""
        assertEquals(50, GarageSyncApi.massDeleteRefusal(body)?.deletes)
    }

    @Test
    fun otherConflictsAreNotRefusals() {
        assertNull(GarageSyncApi.massDeleteRefusal("""{"error":"something_else"}"""))
        assertNull(GarageSyncApi.massDeleteRefusal("not json"))
        assertNull(GarageSyncApi.massDeleteRefusal(""))
    }
}
