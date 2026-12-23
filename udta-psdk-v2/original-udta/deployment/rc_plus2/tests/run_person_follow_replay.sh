#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../.."
toolchain="${UDTA_MSDK_TOOLCHAIN:-/tmp/udta-msdk-toolchain}"
jdk="${JAVA_HOME:-$HOME/Android/jdk17}/bin"
test_dir="${UDTA_FOLLOW_TEST_DIR:-output/deployment/person_follow_fix_20261207}"
provided="${UDTA_DJI_PROVIDED_JAR:-}"
if [[ -z "$provided" ]]; then
    mapfile -t jars < <(rg --files "$toolchain/gradle-home/caches/modules-2/files-2.1/com.dji/dji-sdk-v5-aircraft-provided/5.20.1" -g '*.jar')
    provided="${jars[0]:-}"
fi
android="${UDTA_ANDROID_JAR:-$toolchain/android-sdk/platforms/android-35/android.jar}"
test -s "$provided"
test -s "$android"
mkdir -p "$test_dir/classes"
python3 deployment/rc_plus2/tests/person_follow_stubs.py "$test_dir/stubs"
mapfile -t stubs < <(rg --files "$test_dir/stubs" -g '*.java')
base=deployment/rc_plus2
"$jdk/javac" -encoding UTF-8 -classpath "$provided:$android" -d "$test_dir/classes" "${stubs[@]}" \
    "$base"/android/{AutoLock,GroundMarker,OverheadCheck,ImageFollow,UavObliqueMission,UavSight,CameraControl,MannequinApproach,MannequinAscent,GimbalFollow}.java \
    "$base"/msdk/src/main/java/org/udta/fieldvision/MannequinFlight.java \
    "$base"/tests/{AutoLockTest,ImageFollowTest,UavObliqueMissionTest,PersonFollowReplay}.java
classpath="$test_dir/classes:$provided:$android"
"$jdk/java" -classpath "$classpath" org.udta.fieldvision.AutoLockTest
"$jdk/java" -classpath "$classpath" org.udta.fieldvision.UavObliqueMissionTest
 "$jdk/java" -classpath "$classpath" org.udta.fieldvision.ImageFollowTest
"$jdk/java" -classpath "$classpath" org.udta.fieldvision.PersonFollowReplay "$@"
