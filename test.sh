#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$(realpath "$0")")"
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
p=app/src/main/java/com/terraincognitakr/sec/usbc/fmtuner
if [ -n "${EO_ECJ_JAR:-}" ]; then
  java -jar "$EO_ECJ_JAR" -encoding UTF-8 -source 8 -target 8 -proc:none -d "$tmp" "$p/Protocol.java" "$p/RdsDecoder.java" "$p/StationRules.java" "$p/SignalQuality.java" "$p/SignalReading.java" "$p/SignalSchedule.java" "$p/TunerDiagnostics.java" "$p/CaptureSignal.java" "$p/StationBackup.java" tests/CaptureSignalTest.java tests/StationBackupTest.java "$p/VersionTap.java" "$p/PlaybackPolicy.java" tests/VersionTapTest.java tests/PlaybackPolicyTest.java tests/SignalScheduleTest.java tests/TunerDiagnosticsTest.java tests/SignalReadingTest.java tests/ProtocolTest.java tests/StationRulesTest.java tests/SignalQualityTest.java
else
  javac -encoding UTF-8 --release 8 -d "$tmp" "$p/Protocol.java" "$p/RdsDecoder.java" "$p/StationRules.java" "$p/SignalQuality.java" "$p/SignalReading.java" "$p/SignalSchedule.java" "$p/TunerDiagnostics.java" "$p/CaptureSignal.java" "$p/StationBackup.java" tests/CaptureSignalTest.java tests/StationBackupTest.java "$p/VersionTap.java" "$p/PlaybackPolicy.java" tests/VersionTapTest.java tests/PlaybackPolicyTest.java tests/SignalScheduleTest.java tests/TunerDiagnosticsTest.java tests/SignalReadingTest.java tests/ProtocolTest.java tests/StationRulesTest.java tests/SignalQualityTest.java
fi
java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.ProtocolTest

java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.StationRulesTest
java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.SignalQualityTest
java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.SignalReadingTest

java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.SignalScheduleTest
java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.TunerDiagnosticsTest

java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.CaptureSignalTest
java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.StationBackupTest

java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.VersionTapTest
java -cp "$tmp" com.terraincognitakr.sec.usbc.fmtuner.PlaybackPolicyTest
