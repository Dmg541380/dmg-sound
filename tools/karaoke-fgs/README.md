# Pruebas del servicio en primer plano del Karaoke IA (PC, no Android)

Ejecutan el `AiKaraoke` real con shims mínimos de Android (`shim/`) y stubs de `Downloads`, `KaraokeService`
y `AiBenchmark` (`stubs/`). El `KaraokeService` real NO se ejecuta aquí: solo se compila contra el android.jar real.
Necesitan JDK 17+, android-34.jar, guava y el modelo Inst_HQ_3.onnx (para la prueba 6). Ver `ServicioKaraokeTest.java`.
Compilación usada: shims → /tmp/fgs/shimout; app (AiKaraoke, KaraokeProgress, AiSeparator) con
`-sourcepath stubs:app/src/main/java:<stub ORT>:<R stub>`; luego el test, con el modelo como argumento.
