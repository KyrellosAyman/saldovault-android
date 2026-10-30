package com.saldovault.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.saldovault.app.data.JsonCodec
import com.saldovault.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.time.Instant

/** Private unexecuted existing-API proposal. Read-only, no context/setup/database fixtures. */
@RunWith(AndroidJUnit4::class)
class JsonCodecReferencesAndFxTest {
    private val at=Instant.parse("2026-08-15T09:00:00Z")
    private fun fx()=FxSnapshot("fx:strict-decimal","Synthetic fractional quotes",at,at.plusSeconds(1),at.plusSeconds(86400),
        mapOf(Currency.USD to BigDecimal.ONE,Currency.EUR to BigDecimal("0.925"),Currency.EGP to BigDecimal("50.125")))
    private fun entry()=JsonCodec.entry(JournalEntry("entry","key",EntryKind.ADJUSTMENT,at,"Synthetic refs",
        listOf(Posting("asset",1,Currency.EGP),Posting("equity",-1,Currency.EGP))))

    private fun change(target:JSONObject,key:String,value:Any) {
        val previous=target.get(key)
        val neighbors=JSONObject(target.toString()).also { it.remove(key) }.toString()
        assertNotEquals("Mutation must change its target value or JSON type",previous,value)
        target.put(key,value)
        assertEquals(value,target.get(key))
        assertEquals("Mutation changed a neighboring field",neighbors,JSONObject(target.toString()).also { it.remove(key) }.toString())
    }

    @Test fun writerProducedFxRetainsFractionalDecimalQuotesExactly() {
        val expected=fx();val j=JsonCodec.fx(expected)
        assertTrue(j.getJSONObject("quotes").get("EGP") is String)
        assertTrue(j.getJSONObject("quotes").get("EUR") is String)
        assertEquals("50.125",j.getJSONObject("quotes").getString("EGP"))
        assertEquals("0.925",j.getJSONObject("quotes").getString("EUR"))
        assertEquals(expected,JsonCodec.readFx(JSONObject(j.toString())))
    }

    @Test fun fractionalFxTimesAreRejected() {
        for(field in listOf("effective","fetched","next")) {
            val expected=fx();val j=JsonCodec.fx(expected)
            assertEquals(expected,JsonCodec.readFx(JSONObject(j.toString())))
            change(j,field,j.getLong(field).toDouble()+0.5)
            assertThrows(field,Exception::class.java) { JsonCodec.readFx(j) }
        }
    }

    @Test fun numericStringFxTimesAreRejected() {
        for(field in listOf("effective","fetched","next")) {
            val expected=fx();val j=JsonCodec.fx(expected)
            assertEquals(expected,JsonCodec.readFx(JSONObject(j.toString())))
            change(j,field,j.getLong(field).toString())
            assertThrows(field,Exception::class.java) { JsonCodec.readFx(j) }
        }
    }

    @Test fun oversizedFxTimesOnTheWireAreRejected() {
        for(field in listOf("effective","fetched","next")) {
            // Keep ordinary FX time-order constraints valid after today's coercion.
            val fixture=if(field=="effective")fx().copy(effectiveAt=Instant.ofEpochMilli(Long.MAX_VALUE-1),fetchedAt=Instant.ofEpochMilli(Long.MAX_VALUE),nextUpdateAt=null)else fx()
            val limit=Instant.ofEpochMilli(Long.MAX_VALUE)
            val validNeighbor=when(field){"effective"->fixture.copy(effectiveAt=limit);"fetched"->fixture.copy(fetchedAt=limit);else->fixture.copy(nextUpdateAt=limit)}
            assertEquals(validNeighbor,JsonCodec.readFx(JSONObject(JsonCodec.fx(validNeighbor).toString())))
            val j=JsonCodec.fx(fixture)
            assertEquals(fixture,JsonCodec.readFx(JSONObject(j.toString())))
            change(j,field,"OVERSIZED")
            assertEquals(1,Regex(Regex.escape("\"OVERSIZED\"")).findAll(j.toString()).count())
            val wire=j.toString().replace("\"OVERSIZED\"","9223372036854775808")
            assertEquals(1,Regex("9223372036854775808").findAll(wire).count())
            assertFalse(wire.contains("OVERSIZED"))
            val malformed=JSONObject(wire)
            assertThrows(field,Exception::class.java) { JsonCodec.readFx(malformed) }
        }
    }

    @Test fun absentOrNullNextFxTimeRemainsSupported() {
        val expected=fx().copy(nextUpdateAt=null)
        val omitted=JsonCodec.fx(expected);omitted.remove("next")
        assertFalse(omitted.has("next"))
        assertEquals(expected,JsonCodec.readFx(omitted))
        omitted.put("next",JSONObject.NULL)
        assertTrue(omitted.has("next")&&omitted.isNull("next"))
        assertEquals(expected,JsonCodec.readFx(omitted))
    }

    @Test fun optionalJournalReferencesSupportNullOmissionAndStrings() {
        for(field in listOf("fx","evidence","reverses")) {
            val j=entry();j.remove(field)
            assertFalse(j.has(field))
            val absent=JsonCodec.readEntry(j)
            j.put(field,JSONObject.NULL)
            assertTrue(j.has(field)&&j.isNull(field))
            assertEquals(absent,JsonCodec.readEntry(j))
            val value="synthetic-reference"
            change(j,field,value)
            val present=JsonCodec.readEntry(j)
            assertEquals(value,when(field){"fx"->present.fxSnapshotId;"evidence"->present.evidenceId;else->present.reversesId})
        }
    }

    @Test fun numericJournalReferencesAreRejected() {
        for(field in listOf("fx","evidence","reverses")) {
            val j=entry().put(field,"synthetic-reference")
            change(j,field,123)
            assertThrows(field,Exception::class.java) { JsonCodec.readEntry(j) }
        }
    }

    @Test fun booleanJournalReferencesAreRejected() {
        for(field in listOf("fx","evidence","reverses")) {
            val j=entry().put(field,"synthetic-reference")
            change(j,field,true)
            assertThrows(field,Exception::class.java) { JsonCodec.readEntry(j) }
        }
    }

    @Test fun requiredJournalAndPostingStringsRequireActualStrings() {
        val baseline=entry()
        val posting=baseline.getJSONArray("postings").getJSONObject(0)
        assertFalse(posting.has("category"))
        val omitted=JsonCodec.readEntry(JSONObject(baseline.toString()))
        assertNull(omitted.postings.first().categoryId)
        posting.put("category",JSONObject.NULL)
        assertTrue(posting.has("category")&&posting.isNull("category"))
        assertEquals(omitted,JsonCodec.readEntry(JSONObject(baseline.toString())))
        change(posting,"category","synthetic-category")
        val named=JsonCodec.readEntry(JSONObject(baseline.toString()))
        assertEquals("synthetic-category",named.postings.first().categoryId)
        named.validate(mapOf("asset" to Account("asset","Synthetic asset",Currency.EGP,AccountType.ASSET),
            "equity" to Account("equity","Synthetic equity",Currency.EGP,AccountType.EQUITY)))
        // Enum-name cases are existing refusal controls after the coercible strings.
        for(field in listOf("id","key","note","posting.account","posting.category","kind","posting.currency")) {
            for(value in listOf<Any>(123,true)) {
                val raw=JSONObject(baseline.toString())
                assertEquals(named,JsonCodec.readEntry(JSONObject(raw.toString())))
                val target=if(field.startsWith("posting."))raw.getJSONArray("postings").getJSONObject(0)else raw
                change(target,field.substringAfter("posting."),value)
                assertThrows(field,Exception::class.java) { JsonCodec.readEntry(raw) }
            }
        }
    }

    @Test fun fxIdentityProviderAndQuotesRequireActualStrings() {
        val expected=fx()
        val baseline=JsonCodec.fx(expected)
        assertEquals(expected,JsonCodec.readFx(JSONObject(baseline.toString())))
        for(currency in Currency.entries) {
            val value=baseline.getJSONObject("quotes").get(currency.name)
            assertTrue(value is String)
            assertEquals(expected.perUsd.getValue(currency).toPlainString(),value)
        }
        for(field in listOf("id","provider")) {
            for(value in listOf<Any>(123,true)) {
                val raw=JSONObject(baseline.toString())
                assertEquals(expected,JsonCodec.readFx(JSONObject(raw.toString())))
                change(raw,field,value)
                assertThrows(field,Exception::class.java) { JsonCodec.readFx(raw) }
            }
        }
        for((currency,number) in listOf(Currency.USD to 1.0,Currency.EUR to 0.925,Currency.EGP to 50.125)) {
            val validNeighbor=expected.copy(perUsd=expected.perUsd+(currency to BigDecimal.valueOf(number)))
            assertEquals(validNeighbor,JsonCodec.readFx(JSONObject(JsonCodec.fx(validNeighbor).toString())))
            // Boolean quotes already fail decimal parsing; numeric quotes expose coercion.
            for(value in listOf<Any>(number,true)) {
                val raw=JSONObject(baseline.toString())
                assertEquals(expected,JsonCodec.readFx(JSONObject(raw.toString())))
                change(raw.getJSONObject("quotes"),currency.name,value)
                assertThrows(currency.name,Exception::class.java) { JsonCodec.readFx(raw) }
            }
        }
    }
}
