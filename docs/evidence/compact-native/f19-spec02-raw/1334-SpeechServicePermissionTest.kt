package com.saldovault.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.ComponentName
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.speech.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SpeechServicePermissionTest {
    @Test fun bundledProcessingResumesWithoutMicrophoneDespiteLegacyModelSetting()=runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext;val repo=(context.applicationContext as VaultApp).repository
        assertNotEquals(PackageManager.PERMISSION_GRANTED,context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        val service=context.packageManager.getServiceInfo(ComponentName(context,DiaryService::class.java),0)
        if(android.os.Build.VERSION.SDK_INT>=29)assertTrue(service.foregroundServiceType and SpeechForeground.type(true)>0)
        val id=UUID.randomUUID().toString();val old=repo.snapshot().setting("speechModel","ACCURATE");val before=repo.snapshot().entries.size
        repo.setting("speechModel","BALANCED");repo.setting("appLock","false")
        repo.dao.document(DocumentRow(id,"voice",JSONObject().put("status","interrupted").put("startedAt",System.currentTimeMillis()).put("transcript","").toString()))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario->
                scenario.onActivity { it.startForegroundService(Intent(it,DiaryService::class.java).setAction("resume").putExtra("session",id)) }
                withTimeout(60000){while(JSONObject(repo.dao.document(id)!!.payload).optString("status")=="interrupted")delay(10)}
                assertEquals("Model loading must expose a busy state before any transcript", "processing",JSONObject(repo.dao.document(id)!!.payload).optString("status"))
                withTimeout(60000){while(JSONObject(repo.dao.document(id)!!.payload).optString("status")!="ready")delay(250)}
                assertEquals(before,repo.snapshot().entries.size)
            }
        }finally{repo.setting("speechModel",old);repo.dao.deleteDocument(id)}
    }
}
