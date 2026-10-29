package com.saldovault.app.speech

import android.content.pm.ServiceInfo
import android.os.Build

object SpeechForeground {
    fun type(processing:Boolean,sdk:Int=Build.VERSION.SDK_INT):Int=when {
        sdk<29->0
        !processing->if(sdk>=30)ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        sdk>=35->ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        else->ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    }
}
