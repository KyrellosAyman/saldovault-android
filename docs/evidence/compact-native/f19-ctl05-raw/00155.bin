package com.saldovault.app

/** Main-thread state: settings reads and writes can finish after a lifecycle transition. */
internal class LockPreferenceState {
    var enabled=true
        private set
    var revision=0L
        private set
    private data class Pending(val token:Long,val previous:Boolean,val requested:Boolean)
    private var pending:Pending?=null

    fun begin(requested:Boolean):Long {
        val token=++revision
        pending=Pending(token,enabled,requested)
        // Enable protection immediately; disabling waits for a successful write.
        if(requested)enabled=true
        return token
    }
    fun confirm(token:Long):Boolean {
        val change=pending?.takeIf { it.token==token }?:return false
        enabled=change.requested;pending=null;revision++
        return true
    }
    fun reject(token:Long):Boolean {
        val change=pending?.takeIf { it.token==token }?:return false
        enabled=change.previous;pending=null;revision++
        return true
    }
    fun applySnapshot(startRevision:Long,stored:Boolean):Boolean {
        if(startRevision!=revision)return false
        if(pending==null)enabled=stored
        return true
    }
}
