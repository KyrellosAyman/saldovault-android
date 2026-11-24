# Rules for the release-targeted androidTest APK only (applied via
# testProguardFiles in the release buildType; the app APK never sees them).
#
# The four -dontwarn entries are verbatim the rules AGP/R8 generated at
# app/build/outputs/mapping/releaseAndroidTest/missing_rules.txt on run
# 45384899222. They are adopted with per-class verification, not on R8's
# authority (full evidence in the round-2 analysis report):
#
#  - com.google.errorprone.annotations.CanIgnoreReturnValue and
#    com.google.errorprone.annotations.MustBeClosed are CLASS-retention
#    annotations (verified in error_prone_annotations-2.36.0.jar), and every
#    use site in androidx.test:monitor:1.8.0 (Checks, Tracer, Tracer$Span,
#    Tracing, AndroidXTracer) is runtime-INVISIBLE (verified in the class
#    bytes). Runtime-invisible annotations are never resolved by ART.
#
#  - kotlinx.serialization.SealedSerializationApi is an opt-in marker
#    referenced from kotlinx-serialization-json 1.8.1's JsonDecoder. The
#    class exists in core-jvm 1.8.1 but the build resolves core 1.7.3
#    (verified jar contents), so R8 cannot see it. Nothing in the test suite
#    or the release app references kotlinx-serialization-json (test source
#    scan + release class inventory both empty), and ART skips unresolvable
#    annotation types when parsing runtime-visible annotations. The latent
#    json 1.8.1 / core 1.7.3 skew is flagged in the report for any future
#    compose-test or serialization use.
#
#  - androidx.concurrent.futures.SuspendToFutureAdapter is a real code
#    reference from TWO androidx.test.core.view capture paths, both cold:
#    ViewCapture.captureToBitmapAsync(View,Rect) and (the R8 "1 other
#    context") WindowCapture.captureRegionToBitmapAsync. Constant-pool
#    scans of every jar on the test runtime classpath (androidx.test
#    core/monitor/runner/espresso, compose ui-test 1.9.4, room-testing,
#    kotlin/kotlinx libraries) find the method names
#    'captureToBitmapAsync' and 'captureRegionToBitmapAsync' ONLY inside
#    their own declaring classes: zero external call sites, no
#    test-source reference, no reflective name strings. Compose ui-test
#    references WindowCapture only via PixelCopyHelper and friends, which
#    carry neither async method name. The class exists in no resolved
#    artifact (concurrent-futures 1.1.0 and concurrent-futures-ktx 1.1.0
#    jars both verified not to contain it; it entered the 1.2.x line).
#    The {strictly 1.1.0} pin on concurrent-futures-ktx is injected by
#    the build toolchain on the androidTest configurations (NOT declared
#    in any project build file: root, app and core build files plus
#    settings were read in full and contain no constraints), so a
#    dependency bump would mean forcing against a toolchain pin - a
#    second mechanism change this patch deliberately avoids.
-dontwarn androidx.concurrent.futures.SuspendToFutureAdapter
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.MustBeClosed
-dontwarn kotlinx.serialization.SealedSerializationApi

# Bootstrap/discovery keeps for the minified test APK.
# VaultTestRunner is referenced by NAME from the test manifest's
# instrumentation declaration; AGP's manifest-derived keeps should already
# cover it, but a rename is fatal to instrumentation bootstrap, so the keep
# is made explicit.
-keep class com.saldovault.app.VaultTestRunner { *; }
# AndroidJUnitRunner discovers test classes by class-NAME scanning of the
# test DEX (*Test name pattern); a renamed test class silently yields a
# zero-test run. The test class is not referenced from any manifest or code,
# so only an explicit keep preserves its name.
-keep class com.saldovault.app.VoicePipelineAcceptanceTest { *; }
