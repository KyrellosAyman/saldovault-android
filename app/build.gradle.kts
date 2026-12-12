import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("kapt")
    id("org.jetbrains.kotlin.plugin.compose")
}
val sawtRuntime = providers.gradleProperty("saldovaultSawtRuntime").map { file(it) }
val prebuiltNative = providers.gradleProperty("saldovaultPrebuiltNative").map { it.toBoolean() }.getOrElse(false)
if (prebuiltNative) {
    check(sawtRuntime.isPresent) { "A verified native runtime directory is required" }
    val manifest = JsonSlurper().parse(rootProject.file("docs/evidence/dev34-native-reuse.json")) as Map<*, *>
    val pins = manifest["files"] as Map<*, *>
    for ((name, value) in pins) {
        val pin = value as Map<*, *>
        check(verifiedInput(File(sawtRuntime.get(), name as String), (pin["bytes"] as Number).toLong(), pin["sha256"] as String)) {
            "Previously verified native speech input changed: $name"
        }
    }
}

android {
    namespace = "com.saldovault.app"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "com.saldovault.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 45
        versionName = "0.1.0-dev.45"
        buildConfigField("boolean", "SAWT_RUNTIME_ENABLED", sawtRuntime.isPresent.toString())
        testInstrumentationRunner = "com.saldovault.app.VaultTestRunner"
        if (!prebuiltNative) externalNativeBuild { cmake { cppFlags += "-std=c++17"; targets += listOf("vaultwhisper","moonshine-jni"); arguments += listOf("-DGGML_OPENMP=OFF", "-DGGML_NATIVE=OFF") } }
        kapt { arguments { arg("room.schemaLocation", "$projectDir/schemas") } }
    }
    buildFeatures { compose = true; buildConfig = true }
    splits { abi { isEnable=true;reset();include("arm64-v8a","x86_64");isUniversalApk=false } }
    if (!prebuiltNative) ndkVersion = "27.0.12077973"
    if (!prebuiltNative) externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildTypes {
        release { isMinifyEnabled=true;proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"),"proguard-rules.pro") }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    androidResources { noCompress += "bin" }
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/speechAssets"))
    // Optional pinned public fixture inputs are available to instrumentation only.
    // Stage before :app:assembleDebugAndroidTest for Firebase disposable devices.
    sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("generated/voiceRegressionAssets"))
    if (sawtRuntime.isPresent) {
        val runtime = sawtRuntime.get()
        for (abi in listOf("arm64-v8a", "x86_64")) {
            check(File(runtime, "$abi/libvaultsawt.so").isFile) { "Missing Sawt runtime for $abi" }
        }
        sourceSets.getByName("main").jniLibs.srcDir(runtime)
        // The immutable recipe is already checked into the app. Including both
        // asset directories produces a duplicate-resource packaging failure.
        // Require identical recipe bytes and reject unexpected runtime assets.
        val runtimeAssets = File(runtime, "assets")
        val relativeAssets = runtimeAssets.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(runtimeAssets).invariantSeparatorsPath }.toSet()
        check(relativeAssets == setOf("sawt/sawt-recipe.txt")) { "Unexpected Sawt runtime asset inventory" }
        val committedRecipe = file("src/main/assets/sawt/sawt-recipe.txt")
        val runtimeRecipe = File(runtimeAssets, "sawt/sawt-recipe.txt")
        check(committedRecipe.isFile && runtimeRecipe.isFile &&
            Files.mismatch(committedRecipe.toPath(), runtimeRecipe.toPath()) == -1L) {
            "Bundled Sawt recipe does not match the verified runtime recipe"
        }
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

// Recognition is a verified build input, shipped in the APK rather than downloaded by users.
val prepareBundledSpeech by tasks.registering {
    val folder=layout.buildDirectory.dir("generated/speechAssets")
    doLast {
        fun stage(model:String, size:Long, expected:String) {
            val target=folder.get().file(model).asFile
            fun valid(file:File):Boolean {
                if(!file.isFile||file.length()!=size)return false
                val digest=MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input->val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n)} }
                return digest.digest().joinToString(""){"%02x".format(it)}==expected
            }
            if(!valid(target)) {
                check(!gradle.startParameter.isOffline){"The pinned speech model must be cached before an offline build"}
                target.parentFile.mkdirs();val part=File(target.path+".partial")
                try {
                    if(model=="ggml-egyptian-q5_1.bin") {
                        val converter=rootProject.file("scripts/egyptian_model.py")
                        val tokenizer=folder.get().file("ggml-base-q5_1.bin").asFile
                        check(ProcessBuilder("python3",converter.absolutePath,tokenizer.absolutePath,part.absolutePath)
                            .inheritIO().start().waitFor()==0) { "Egyptian model conversion failed" }
                    } else {
                        val url=URI("https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/$model").toURL()
                        val connection=url.openConnection().apply { connectTimeout=15000;readTimeout=45000 }
                        connection.getInputStream().use { input->part.outputStream().use { out->
                            val buffer=ByteArray(65536);var count=0L
                            while(true){val n=input.read(buffer);if(n<0)break;count+=n;check(count<=size);out.write(buffer,0,n)}
                        } }
                    }
                    check(valid(part)){"Pinned bundled speech model failed integrity verification"}
                    Files.move(part.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING)
                }finally{part.delete()}
            }
        }
        stage("ggml-base-q5_1.bin",59707625L,"422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898")
        stage("ggml-egyptian-q5_1.bin",190085487L,"932a7076513c5eced3dcb1353d1722c2eca090d47a290abe4b7709958875ca71")
    }
}
tasks.named("preBuild").configure { dependsOn(prepareBundledSpeech) }
fun verifiedInput(file:File,bytes:Long,sha:String):Boolean {
    if(!file.isFile||file.length()!=bytes)return false
    val digest=MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input->val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n)} }
    return digest.digest().joinToString(""){"%02x".format(it)}==sha
}
val prepareArabicSpeech by tasks.registering {
    doLast {
        val manifest=JsonSlurper().parse(file("src/main/assets/speech-ar/manifest.json")) as Map<*,*>
        val models=manifest["files"] as List<*>;check(models.size==8)
        for(item in models) {
            val row=item as Map<*,*>;val name=row["file"] as String
            check(Regex("[a-z_.]+").matches(name))
            val target=layout.buildDirectory.file("generated/speechAssets/speech-ar/$name").get().asFile
            val bytes=(row["bytes"] as Number).toLong();val sha=row["sha256"] as String
            if(verifiedInput(target,bytes,sha))continue
            check(!gradle.startParameter.isOffline){"Cache the pinned Arabic speech files before an offline build"}
            target.parentFile.mkdirs();val part=File(target.path+".partial")
            try {
                val connection=URI(row["url"] as String).toURL().openConnection().apply { connectTimeout=15000;readTimeout=45000 }
                connection.getInputStream().use { input->part.outputStream().use { out->
                    val buffer=ByteArray(65536);var count=0L
                    while(true){val n=input.read(buffer);if(n<0)break;count+=n;check(count<=bytes);out.write(buffer,0,n)}
                } }
                check(verifiedInput(part,bytes,sha)){"Pinned Arabic speech input failed validation"}
                Files.move(part.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING)
            }finally{part.delete()}
        }
    }
}
val moonshineArchive by configurations.creating { isCanBeConsumed=false;isTransitive=false }
val moonshineInputs=layout.buildDirectory.dir("generated/moonshineRuntime")
val prepareMoonshineRuntime by tasks.registering {
    inputs.files(moonshineArchive);outputs.dir(moonshineInputs)
    doLast {
        val archive=moonshineArchive.singleFile
        check(verifiedInput(archive,24321396L,"ee2d95c21150683c743db8f3aef66281fd5408bcefc94be3ca1d2545ada1f571")){"Pinned Moonshine runtime failed validation"}
        val root=moonshineInputs.get().asFile;root.mkdirs()
        ZipFile(archive).use { zip->
            ZipOutputStream(File(root,"moonshine-java.aar").outputStream()).use { out->
                for(entry in zip.entries()) {
                    if(entry.name.startsWith("jni/"))continue
                    out.putNextEntry(ZipEntry(entry.name).apply { time=0L })
                    if(!entry.isDirectory)zip.getInputStream(entry).use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
            for(abi in listOf("arm64-v8a","x86_64"))for(name in listOf("libmoonshine.so","libonnxruntime.so")) {
                val target=File(root,"$abi/$name");target.parentFile.mkdirs()
                zip.getInputStream(requireNotNull(zip.getEntry("jni/$abi/$name"))).use { input->target.outputStream().use { input.copyTo(it) } }
            }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(prepareArabicSpeech,prepareMoonshineRuntime) }

dependencies {
    add(moonshineArchive.name,"ai.moonshine:moonshine-voice:0.1.5@aar")
    implementation(files(moonshineInputs.map { it.file("moonshine-java.aar") }).builtBy(prepareMoonshineRuntime))
    implementation(project(":core"))
    implementation("org.jsoup:jsoup:1.24.1")
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.room:room-runtime:2.8.3")
    implementation("androidx.room:room-ktx:2.8.3")
    kapt("androidx.room:room-compiler:2.8.3")
    implementation("net.zetetic:sqlcipher-android:4.19.1@aar")
    implementation("androidx.sqlite:sqlite:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("com.google.android.gms:play-services-auth:22.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.room:room-testing:2.8.3")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
}

