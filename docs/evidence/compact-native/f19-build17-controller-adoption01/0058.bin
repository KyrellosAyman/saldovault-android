package com.saldovault.app

import androidx.test.runner.AndroidJUnitRunner

/** Establish the normal-suite prerequisite; explicit first-run tests clear this themselves. */
class VaultTestRunner:AndroidJUnitRunner() {
    override fun onStart() {
        targetContext.getSharedPreferences(AccessPlan.preferences,0).edit().putInt("completed",AccessPlan.version).commit()
        super.onStart()
    }
}
