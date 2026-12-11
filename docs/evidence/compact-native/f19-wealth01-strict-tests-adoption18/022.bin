package com.saldovault.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.saldovault.app.data.JsonCodec
import com.saldovault.core.Currency
import com.saldovault.core.EntryKind
import com.saldovault.core.JournalEntry
import com.saldovault.core.Posting
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/** Existing API regression: Android's real JSON implementation, no database or app singleton. */
@RunWith(AndroidJUnit4::class)
class JsonCodecStrictTypesTest {
    private fun entry()=JsonCodec.entry(JournalEntry(
        "strict-entry","strict-key",EntryKind.ADJUSTMENT,Instant.ofEpochMilli(1),"Synthetic codec boundary",
        listOf(Posting("asset",1,Currency.EGP),Posting("equity",-1,Currency.EGP))
    ))

    private fun rejectsMoney(value:Any) {
        val raw=entry()
        raw.getJSONArray("postings").getJSONObject(0).put("minor",value)
        assertThrows("Money must be an integer JSON number: $value",Exception::class.java) { JsonCodec.readEntry(raw) }
    }

    private fun rejectsTime(value:Any) {
        val raw=entry().put("at",value)
        assertThrows("Time must be an integer JSON number: $value",Exception::class.java) {
            JsonCodec.readEntry(raw)
        }
    }

    @Test fun fractionalMoneyIsRejected() { rejectsMoney(1.5) }
    @Test fun wholeFloatingMoneyIsRejected() { rejectsMoney(1.0) }
    @Test fun numericStringMoneyIsRejected() { rejectsMoney("1") }
    @Test fun booleanMoneyIsRejected() { rejectsMoney(true) }
    @Test fun fractionalTimeIsRejected() { rejectsTime(1.5) }
    @Test fun wholeFloatingTimeIsRejected() { rejectsTime(1.0) }
    @Test fun numericStringTimeIsRejected() { rejectsTime("1") }
    @Test fun booleanTimeIsRejected() { rejectsTime(true) }

    @Test fun oversizedMoneyOnTheWireIsRejected() {
        // Bind the mutation to the raw producer even when JSONObject key order changes.
        for(value in listOf("9223372036854775808","-9223372036854775809")) {
            val wire=entry().also { it.getJSONArray("postings").getJSONObject(0).put("minor","OVERSIZED") }
                .toString().replace("\"OVERSIZED\"",value)
            assertEquals(1,Regex(Regex.escape(value)).findAll(wire).count())
            val malformed=JSONObject(wire)
            assertThrows(Exception::class.java) { JsonCodec.readEntry(malformed) }
        }
    }

    @Test fun oversizedTimeOnTheWireIsRejected() {
        for(value in listOf("9223372036854775808","-9223372036854775809")) {
            val wire=entry().put("at","OVERSIZED").toString().replace("\"OVERSIZED\"",value)
            assertEquals(1,Regex(Regex.escape(value)).findAll(wire).count())
            val malformed=JSONObject(wire)
            assertThrows(Exception::class.java) { JsonCodec.readEntry(malformed) }
        }
    }

    @Test fun integerMoneyAndTimeBoundariesRoundTripExactly() {
        for(value in listOf(Long.MIN_VALUE,Int.MIN_VALUE.toLong(),0L,Int.MAX_VALUE.toLong(),Long.MAX_VALUE)) {
            val expected=JsonCodec.readEntry(entry()).copy(
                occurredAt=Instant.ofEpochMilli(value),
                postings=listOf(Posting("asset",value,Currency.EGP))
            )
            assertEquals(expected,JsonCodec.readEntry(JSONObject(JsonCodec.entry(expected).toString())))
        }
    }

    @Test fun actualIntAndLongJsonValuesRemainSupported() {
        for(value in listOf<Any>(Int.MIN_VALUE,Int.MAX_VALUE,Long.MIN_VALUE,Long.MAX_VALUE)) {
            val raw=entry().put("at",value)
            raw.getJSONArray("postings").getJSONObject(0).put("minor",value)
            val decoded=JsonCodec.readEntry(raw)
            assertEquals((value as Number).toLong(),decoded.occurredAt.toEpochMilli())
            assertEquals(value.toLong(),decoded.postings.first().signedMinor)
        }
    }
}
