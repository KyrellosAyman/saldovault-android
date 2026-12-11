package com.saldovault.app.update

import com.saldovault.core.ApkDelta
import org.json.JSONObject

internal const val UPDATE_REPOSITORY = "KyrellosAyman/saldovault-android"
internal const val UPDATE_MANIFEST = "saldovault-update-v1.json"
internal const val RELEASE_CERT_V2 = "fe4ecf09d4a96f6213dd12b5db639ce1a074d118ba4445abb6a42309baf7b9af"
private val shaPattern = Regex("[0-9a-f]{64}")
internal val versionPattern = Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:-[A-Za-z0-9]+(?:[.-][A-Za-z0-9]+)*)?")
private val assetPattern = Regex("[A-Za-z0-9._-]{1,160}")

internal data class UpdateAsset(val name: String, val bytes: Long, val sha: String) {
    init { require(assetPattern.matches(name) && name != "." && name != ".." &&
        bytes in 1..ApkDelta.MAX_APK_BYTES && shaPattern.matches(sha)) }
    fun json() = JSONObject().put("name", name).put("bytes", bytes).put("sha256", sha)
    companion object {
        fun parse(row: JSONObject) = UpdateAsset(row.getString("name"), row.getLong("bytes"), row.getString("sha256"))
    }
}

internal data class PatchAsset(val file: UpdateAsset, val baseSha: String, val baseBytes: Long) {
    init { require(shaPattern.matches(baseSha) && baseBytes in 1..ApkDelta.MAX_APK_BYTES &&
        file.name.endsWith(".svd.gz")) }
    fun json() = file.json().put("baseSha256", baseSha).put("baseBytes", baseBytes)
    companion object {
        fun parse(row: JSONObject) = PatchAsset(UpdateAsset.parse(row), row.getString("baseSha256"), row.getLong("baseBytes"))
    }
}

internal data class UpdatePlan(val version: Int, val versionName: String, val tag: String,
                              val abi: String, val full: UpdateAsset, val patch: PatchAsset?,
                              val ownerTest: Boolean) {
    init {
        require(version > 0 && versionPattern.matches(versionName) && tag == "v$versionName")
        require(abi in setOf("arm64-v8a", "x86_64") && full.name.endsWith(".apk"))
        require(patch == null || patch.file.bytes < full.bytes)
    }
    fun url(name: String): String {
        require(assetPattern.matches(name) && name != "." && name != "..")
        return "https://github.com/$UPDATE_REPOSITORY/releases/download/$tag/$name"
    }
    fun json(): String = JSONObject().put("version", version).put("versionName", versionName).put("tag", tag)
        .put("abi", abi).put("full", full.json()).put("patch", patch?.json() ?: JSONObject.NULL)
        .put("ownerTest", ownerTest).toString()
    companion object {
        fun parse(json: String): UpdatePlan {
            val j = JSONObject(json)
            return UpdatePlan(j.getInt("version"), j.getString("versionName"), j.getString("tag"), j.getString("abi"),
                UpdateAsset.parse(j.getJSONObject("full")), j.optJSONObject("patch")?.let(PatchAsset::parse), j.getBoolean("ownerTest"))
        }
        /** Only use a patch if the exact installed signed APK bytes match its base. */
        fun fromManifest(manifest: JSONObject, tag: String, abi: String, installed: Int,
                         baseSha: String, baseBytes: Long, ownerTest: Boolean, assetSizes: Map<String, Long>): UpdatePlan? {
            require(manifest.getInt("schema") == 1 && manifest.getString("package") == "com.saldovault.app")
            val version = manifest.getInt("versionCode")
            if (version <= installed) return null
            val entry = manifest.getJSONObject("artifacts").optJSONObject(abi) ?: return null
            val full = UpdateAsset.parse(entry)
            require(assetSizes[full.name] == full.bytes)
            val patches = entry.getJSONArray("patches")
            require(patches.length() <= 100)
            val applicable = (0 until patches.length()).map { PatchAsset.parse(patches.getJSONObject(it)) }
                .filter { it.baseSha == baseSha && it.baseBytes == baseBytes && it.file.bytes < full.bytes && assetSizes[it.file.name] == it.file.bytes }
                .minByOrNull { it.file.bytes }
            return UpdatePlan(version, manifest.getString("versionName"), tag, abi, full, applicable, ownerTest)
        }
    }
}
