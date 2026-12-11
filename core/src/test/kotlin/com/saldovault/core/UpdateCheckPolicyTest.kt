package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class UpdateCheckPolicyTest {
    @Test fun foregroundChecksAfterOneMinuteNotSixHours() {
        assertTrue(UpdateCheckPolicy.due(1000,0))
        assertFalse(UpdateCheckPolicy.due(60999,1000))
        assertTrue(UpdateCheckPolicy.due(61000,1000))
        assertTrue(UpdateCheckPolicy.due(1000,100000))
    }
    @Test fun newVersionAndPermissionRecoveryCanNotifyWithoutSpamming() {
        assertTrue(UpdateCheckPolicy.remind(1000,0,false,false))
        assertTrue(UpdateCheckPolicy.remind(1000,900,true,true))
        assertFalse(UpdateCheckPolicy.remind(1000,900,false,false))
        assertFalse(UpdateCheckPolicy.remind(2_000_000,900,false,true))
        assertTrue(UpdateCheckPolicy.remind(2_000_000,900,false,false))
    }
}
