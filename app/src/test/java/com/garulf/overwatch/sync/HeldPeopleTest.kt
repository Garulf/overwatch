package com.garulf.overwatch.sync

import com.garulf.overwatch.sync.data.Field
import com.garulf.overwatch.sync.data.ORDER
import com.garulf.overwatch.sync.data.Reconciliation
import com.garulf.overwatch.sync.data.SyncPreference
import com.garulf.overwatch.sync.data.Version
import com.garulf.overwatch.sync.data.YOUTUBE
import com.garulf.overwatch.sync.data.YouTubeGrant
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val TV1 = "00000000-0000-0000-0000-000000000001"
private const val TV2 = "00000000-0000-0000-0000-000000000002"

class HeldPeopleTest {
    private var store: String? = null
    private fun review() = Reconciliation("a1", "Ashley", TV1, SyncPreference.MERGE, null)
    private fun held() = HeldPeople({ store }, { store = it })

    @Test fun newerVersionWinsAndConcurrentAdditionsCombine() {
        val held = held()
        val v1 = Version.first(TV1)
        val v2 = v1.next(TV1)
        held.merge("a1", mapOf(ORDER to Field("[\"x\"]", v1)), null, review())
        held.merge("a1", mapOf(ORDER to Field("[\"y\"]", v2)), null, review())
        assertEquals("[\"y\"]", held.fields("a1").getValue(ORDER).field.value)
        held.merge("a1", mapOf(ORDER to Field("[\"x\"]", v1)), "peer", review())
        assertEquals("[\"y\"]", held.fields("a1").getValue(ORDER).field.value)
        val theirs = Version.first(TV2).next(TV2)
        held.merge("a1", mapOf(ORDER to Field("[\"z\"]", theirs)), "peer", review())
        assertEquals("[\"z\",\"y\"]", held.fields("a1").getValue(ORDER).field.value)
    }

    @Test fun survivesRestartAndRetainDropsPeopleNoLongerSeparate() {
        held().merge("a1", mapOf(ORDER to Field("[\"x\"]", Version.first(TV1))), null, review())
        held().merge("b1", mapOf(ORDER to Field("[\"y\"]", Version.first(TV1))), null, review())
        val restarted = held()
        assertEquals("[\"x\"]", restarted.fields("a1").getValue(ORDER).field.value)
        assertEquals("[\"y\"]", restarted.fields("b1").getValue(ORDER).field.value)
        restarted.retain(setOf("a1"))
        val again = held()
        assertEquals("[\"x\"]", again.fields("a1").getValue(ORDER).field.value)
        assertTrue(again.fields("b1").isEmpty())
    }

    @Test fun unchangedGrantKeepsWhereItCameFrom() {
        val held = held()
        val grant = Json.encodeToString(
            YouTubeGrant(GoogleOAuthClient("client", "client-secret"), YouTubeAccount("grant-ashley", "Ashley"), emptyList()),
        )
        val field = Field(grant, Version.first(TV2))
        held.merge("a1", mapOf(YOUTUBE to field), "peer", review())
        held.merge("a1", mapOf(YOUTUBE to field), null, review())
        assertEquals("peer", held.fields("a1").getValue(YOUTUBE).from)
        held.merge("a1", mapOf(ORDER to Field("[]", Version.first(TV2))), "peer", review())
        assertEquals(null, held.fields("a1").getValue(ORDER).from)
        held.forget("peer")
        assertEquals("", held().fields("a1").getValue(YOUTUBE).from)
    }

    @Test fun heldValuesNeverShowInLogs() {
        val held = HeldField(Field("secret-token", Version.first(TV1)), "peer")
        assertFalse(held.toString().contains("secret-token"))
        assertFalse(held.toString().contains("peer"))
    }
}
