package com.saldovault.core

data class AudioWindow(val session:String,val sequence:Int,val bytes:Int,val status:String,val sha256:String)
object AudioManifest {
    fun validate(windows:List<AudioWindow>) {
        require(windows.size<=20000)
        windows.groupBy { it.session }.forEach { (session,rows)->
            require(Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}").matches(session))
            val sorted=rows.sortedBy { it.sequence }
            require(sorted.map { it.sequence }==(0 until sorted.size).toList()) { "Original audio has a missing or duplicate window" }
            var queued=false
            sorted.forEach { row->
                require(row.bytes in 2..288000&&row.bytes%2==0&&(row.sequence==0||row.bytes>32000)) { "Invalid original audio window" }
                require(Regex("[a-f0-9]{64}").matches(row.sha256))
                require(row.status in setOf("queued","done"))
                if(row.status=="queued")queued=true else require(!queued) { "Processed audio is out of order" }
            }
        }
    }
}
