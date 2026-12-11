package com.saldovault.app

import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.content.FileProvider
import com.saldovault.app.update.*
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class UpdateProtocolTest {
    private val sha = "a".repeat(64)
    private val full = "b".repeat(64)
    private val patch = "c".repeat(64)
    private val version = BuildConfig.VERSION_CODE + 1
    private val tag = "v0.1.0-dev.$version"
    private val sizes = mapOf("full.apk" to 1000L, "delta.svd.gz" to 100L)
    private fun manifest() = JSONObject("""{"schema":1,"package":"com.saldovault.app","versionCode":$version,"versionName":"0.1.0-dev.$version","artifacts":{"arm64-v8a":{"name":"full.apk","bytes":1000,"sha256":"$full","patches":[{"name":"delta.svd.gz","bytes":100,"sha256":"$patch","baseSha256":"$sha","baseBytes":900}]}}}""")
    @Test fun exactBaseGetsDeltaAndOtherBaseGetsFull() {
        val plan = UpdatePlan.fromManifest(manifest(), tag, "arm64-v8a", version-1, sha, 900, true, sizes)!!
        assertEquals(100L, plan.patch?.file?.bytes)
        assertEquals(plan, UpdatePlan.parse(plan.json()))
        assertEquals(null, UpdatePlan.fromManifest(manifest(), tag, "arm64-v8a", version-1, full, 900, true, sizes)!!.patch)
        assertEquals(null, UpdatePlan.fromManifest(manifest(), tag, "arm64-v8a", version-1, sha, 901, true, sizes)!!.patch)
    }
    @Test fun rejectsDowngradeWrongPackageWrongTagAndUnknownAbi() {
        assertNull(UpdatePlan.fromManifest(manifest(), tag, "arm64-v8a", version, sha, 900, false, sizes))
        assertNull(UpdatePlan.fromManifest(manifest(), tag, "x86_64", version-1, sha, 900, false, sizes))
        assertTrue(runCatching { UpdatePlan.fromManifest(manifest().put("package","other"),tag,"arm64-v8a",version-1,sha,900,false,sizes) }.isFailure)
        assertTrue(runCatching { UpdatePlan.fromManifest(manifest(),"wrong","arm64-v8a",version-1,sha,900,false,sizes) }.isFailure)
        assertTrue(runCatching { UpdateAsset("../wallet",1,sha) }.isFailure)
        assertTrue(runCatching { UpdatePlan.fromManifest(manifest(),tag,"arm64-v8a",version-1,sha,900,false,mapOf("full.apk" to 100L)) }.isFailure)
    }
    @Test fun providerOnlySharesUpdateDirectory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fake = File(GithubUpdates.directory(context), "qa-fixture.apk").apply { writeText("fixture") }
        val outside = File(context.filesDir, "qa-private-fixture").apply { writeText("private") }
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", fake)
            assertEquals("content", uri.scheme)
            assertTrue(runCatching { FileProvider.getUriForFile(context, "${context.packageName}.updates", outside) }.isFailure)
        } finally { fake.delete(); outside.delete() }
    }
}
