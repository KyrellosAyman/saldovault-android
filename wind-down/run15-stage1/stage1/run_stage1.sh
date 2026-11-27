#!/bin/bash
# Reproduces Stage 1 local JVM evidence. Needs: kotlinc (/tmp/kc2/kotlinc), JDK 11, junit-4.13.2 + hamcrest-core-1.3 (/tmp/jl), kotlinx-serialization jars (~/saldo/jars).
set -u
REPO=${REPO:-$HOME/saldo/clone-scratch}; KC=/tmp/kc2/kotlinc; J=/tmp/jl; SJ=$HOME/saldo/jars
SER=$SJ/kotlinx-serialization-core-jvm-1.8.1.jar:$SJ/kotlinx-serialization-json-jvm-1.8.1.jar
W=${W:-/tmp/stage1build}; rm -rf $W; mkdir -p $W/main $W/test $W/ctl $W/mut
echo "== commit: $(git -C $REPO rev-parse --short HEAD)"
echo "== 1. compile core main (production source, unchanged)"
$KC/bin/kotlinc -nowarn -cp $SER $(find $REPO/core/src/main -name '*.kt') -d $W/main 2>&1 | grep -v warning
CP=$W/main:$W/test:$J/junit-4.13.2.jar:$J/hamcrest-core-1.3.jar:$SER:$KC/lib/kotlin-stdlib.jar
echo "== 2. compile ALL core tests"
$KC/bin/kotlinc -nowarn -cp $W/main:$J/junit-4.13.2.jar:$SER $(find $REPO/core/src/test -name '*.kt') -d $W/test 2>&1 | grep -v warning
CL=$(cd $W/test && find . -name '*Test.class' | sed 's#^\./##; s#\.class$##; s#/#.#g' | grep -v '\$' | sort)
echo "== 3. FULL core JVM suite"
java -Dfile.encoding=UTF-8 -cp $CP org.junit.runner.JUnitCore $CL 2>&1 | grep -v '^\sat '
echo "== 4. NEW tests only (names)"
java -Dfile.encoding=UTF-8 -cp $CP org.junit.runner.JUnitCore com.saldovault.core.SpeechWindowsCandidateBTest com.saldovault.core.MultiWindowTranscriptRegressionTest 2>&1 | grep -v '^\sat '
echo "   test methods:"; grep -ho "@Test fun [A-Za-z0-9_]*" $REPO/core/src/test/kotlin/com/saldovault/core/{SpeechWindowsCandidateBTest,MultiWindowTranscriptRegressionTest}.kt | sed 's/@Test fun /   - /'
echo "== 5. strict matcher self-tests (MultiEntrySpec.controls, file compiled as-is)"
cat > $W/ctl.kt <<'KT'
package com.saldovault.app
fun main(){ val bad=MultiEntrySpec.controls(); println("MultiEntrySpec.controls failures="+bad.size+" "+bad) }
KT
$KC/bin/kotlinc -nowarn -cp $W/main $REPO/app/src/androidTest/java/com/saldovault/app/MultiEntrySpec.kt $W/ctl.kt -d $W/ctl 2>&1 | grep -v warning
java -Dfile.encoding=UTF-8 -cp $W/ctl:$CP com.saldovault.app.CtlKt
echo "== 6. MUTATION: candidate B quiet rule 22 -> 21 (new window tests must FAIL)"
sed 's/SpeechWindows(32000, 22)/SpeechWindows(32000, 21)/' $REPO/core/src/test/kotlin/com/saldovault/core/SpeechWindowsCandidateBTest.kt > $W/SpeechWindowsCandidateBTest.kt
$KC/bin/kotlinc -nowarn -cp $W/main:$J/junit-4.13.2.jar $W/SpeechWindowsCandidateBTest.kt -d $W/mut 2>&1 | grep -v warning
java -Dfile.encoding=UTF-8 -cp $W/mut:$CP org.junit.runner.JUnitCore com.saldovault.core.SpeechWindowsCandidateBTest 2>&1 | grep -v '^\sat ' | grep -E '^[0-9]+\)|AssertionError|Tests run|^OK'
echo "== 7. MUTATION: shipped floor 64000 -> 32000 in SpeechWindows default (new control tests must FAIL)"
mkdir -p $W/mut2src $W/mut2; sed 's/minPauseCutSamples:Int=64000/minPauseCutSamples:Int=32000/' $REPO/core/src/main/kotlin/com/saldovault/core/SpeechWindows.kt > $W/mut2src/SpeechWindows.kt
grep -c "Int=32000" $W/mut2src/SpeechWindows.kt
$KC/bin/kotlinc -nowarn -cp $W/main $W/mut2src/SpeechWindows.kt -d $W/mut2 2>&1 | grep -v warning
java -Dfile.encoding=UTF-8 -cp $W/mut2:$CP org.junit.runner.JUnitCore com.saldovault.core.SpeechWindowsCandidateBTest com.saldovault.core.SpeechWindowsTest 2>&1 | grep -v '^\sat ' | grep -E '^[0-9]+\)|Tests run|^OK'
