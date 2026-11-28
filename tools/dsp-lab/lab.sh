#!/bin/bash
# uso: lab.sh <raíz del proyecto> <dir de salida> [métricas]
SRC=$1; OUT=$2; S=/tmp/claude-0/-home-claude/56279ed2-d422-56bd-8a7a-f08c51f0b639/scratchpad; P=$SRC/app/src/main/java/com/dmg/sound
rm -rf $OUT; mkdir -p $OUT
EXTRA=$(ls $P/OutputRoute.java $P/Diag.java 2>/dev/null)
javac -proc:none -nowarn -source 17 -target 17 -d $OUT -cp "$S/sdk/android-34.jar:/opt/gradle-8.14.3/lib/guava-33.4.6-jre.jar" $(find /tmp/aud/stub -name '*.java') $P/{DmgAudioProcessor,LiveDsp,PremiumChain,AudioDsp,LookaheadLimiter,SoundSettings,HeadphoneEq,HifiChain,HifiSettings,DynComp,BassEnhancer,Meters,Spectrum,VocalRemover}.java $EXTRA $S/snd/stub/com/dmg/sound/AiKaraoke.java /tmp/aud/t/AuditTest.java /tmp/aud/t/DspLab.java 2>&1 | grep -A3 "error" | head -20
java -cp "$OUT:$S/sdk/android-34.jar:/opt/gradle-8.14.3/lib/guava-33.4.6-jre.jar" com.dmg.sound.DspLab ${3:-all} 2>&1 | grep -v JAVA_TOOL
