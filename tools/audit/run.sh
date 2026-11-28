#!/bin/bash
# Pruebas del motor de audio en PC (JVM). Usa las clases reales de la app.
# Requisitos: JDK 17+, android.jar (API 34) y guava en ANDROID_JAR / GUAVA.
# Los archivos de stub/androidx/media3/common/audio son copias de Media3 1.4.1 (Apache-2.0).
# stub/com/dmg/sound/SignalPath.java y un AiKaraoke mínimo sustituyen clases que dependen de Android.
set -e
P=app/src/main/java/com/dmg/sound
mkdir -p /tmp/dmg_audit_out
cat > /tmp/AiKaraokeStub.java <<'EOS'
package com.dmg.sound; final class AiKaraoke { static volatile boolean stemActive; static boolean busy(){return false;} static int percent(){return 0;} }
EOS
javac -proc:none -nowarn -source 17 -target 17 -d /tmp/dmg_audit_out -cp "$ANDROID_JAR:$GUAVA" \
  $(find tools/audit/stub -name '*.java') \
  $P/{DmgAudioProcessor,LiveDsp,PremiumChain,AudioDsp,LookaheadLimiter,SoundSettings,HeadphoneEq,HifiChain,HifiSettings,DynComp,BassEnhancer,Meters,Spectrum,VocalRemover}.java \
  /tmp/AiKaraokeStub.java tools/audit/test/AuditTest.java
java -cp "/tmp/dmg_audit_out:$ANDROID_JAR:$GUAVA" com.dmg.sound.AuditTest
