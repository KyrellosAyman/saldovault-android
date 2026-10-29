package com.saldovault.core

import org.junit.Test
import org.junit.Assert.*

class TranscriptJoinerTest {
    @Test fun joinsCodeSwitchBoundary(){assertEquals("دفعت ٥٠ جنيه for coffee today",TranscriptJoiner.append("دفعت ٥٠ جنيه for coffee","for coffee today"))}
    @Test fun preservesDistinctEvents(){assertEquals("I paid fifty. I received fifty.",TranscriptJoiner.append("I paid fifty.","I received fifty."))}
    @Test fun shortRepeatedWordIsPreserved(){assertEquals("very very good",TranscriptJoiner.append("very","very good"))}
    @Test fun emptySegmentsAreSafe(){assertEquals("hello",TranscriptJoiner.append(""," hello "));assertEquals("hello",TranscriptJoiner.append("hello"," "))}
}
