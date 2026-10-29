package com.saldovault.app

import com.saldovault.app.integration.retryAfter
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class FxRetryAfterTest {
    @Test fun secondsAndHttpDatesRetainTheServerDeadlineWithoutOverflow() {
        val now=Instant.parse("2026-10-28T12:00:00Z")
        assertEquals(now.plusSeconds(7200),retryAfter("7200",now))
        assertEquals(now.plusSeconds(7200),retryAfter("Wed, 28 Oct 2026 14:00:00 GMT",now))
        assertEquals(now,retryAfter("0",now));assertEquals(now,retryAfter("Wed, 28 Oct 2026 10:00:00 GMT",now))
        for(value in listOf(null,"","-1","not a date","999999999999999999999999999999","9223372036854775807"))assertNull(value,retryAfter(value,now))
    }
}
