# Karaoke IA — servicio en primer plano (8.7)

Solo esto: modelo, DSP y pantallas sin cambios. Sin reanudación por checkpoints ni multi-motor.

## Qué hace
`KaraokeService` (nuevo) NO ejecuta la separación: el trabajo sigue en `AiKaraoke` (un solo estado compartido con la interfaz).
El servicio mantiene el proceso en primer plano, muestra la notificación («Karaoke IA · 47 %», fase, canción, botón **Cancelar**),
mantiene la CPU despierta (wake lock parcial, tope 90 min, se libera al terminar) y se cierra solo 1,5 s después del último trabajo.
Si termina con fallo real, deja un aviso normal (descartable). Si Android no permite arrancarlo en segundo plano, el trabajo sigue como antes, sin notificación.

## Permisos y Android
- Nuevo: `FOREGROUND_SERVICE_DATA_SYNC` y `<service android:exported="false" foregroundServiceType="dataSync">`.
- `FOREGROUND_SERVICE`, `POST_NOTIFICATIONS` y `WAKE_LOCK` ya estaban; el permiso de notificaciones ya se pedía al abrir la app. Sin él el servicio funciona, pero la notificación no se ve.
- Tipo `dataSync` porque `mediaProcessing` exige compileSdk 35. En Android 15 el sistema limita `dataSync` a unas 6 h acumuladas por día; no se maneja `onTimeout`.

## Cambios en AiKaraoke (reutilizados)
- `cancelJob()` (lo usa el botón de la notificación); apagar el karaoke en la app sigue cancelando como antes.
- Un solo trabajo a la vez con candado (`JOB_LOCK`); `Runner` inyectable para pruebas (en la app es el separador real).
- **Error previo corregido:** si un trabajo fallaba o terminaba sin dejar la pista, `sync()` lo relanzaba sin parar. Ahora un fallo o una cancelación bloquean el reintento automático hasta apagar y encender el karaoke. Lo mismo para la canción adelantada.
- Un trabajo que no deja el WAV cuenta como fallo.
- No arranca mientras corre el benchmark (evita dos sesiones de ORT).

## Archivos
Nuevos: `KaraokeService.java`, `KaraokeProgress.java`, `res/drawable/ic_stat_karaoke.xml`, `tools/karaoke-fgs/*`, este informe.
Modificados: `AiKaraoke.java`, `AndroidManifest.xml`, `app/build.gradle` (8.7 / 64), `SettingsPage.java` (solo el texto de versión).

## Pruebas ejecutadas (PC, 40 comprobaciones, todas OK tras corregir el arnés)
Con el `AiKaraoke` real, un reproductor falso y un separador simulado: iniciar y pedir el servicio una vez; progreso monótono; estado y listeners; segundas peticiones y 16 hilos simultáneos → 1 trabajo; cancelar con `cancelJob` (35 a 40 ms), sin temporales, el siguiente trabajo corre completo; cancelar apagando el karaoke; tras cancelar no se relanza sola; apagar/encender reintenta; cambio de canción; fallo registrado una sola vez; fallo persistente → 1 intento (antes bucle); trabajo sin pista; adelantado fallido sin bucle; limpieza de huérfanos; `separate()` real con el modelo real verificado por SHA-256 deja el disco limpio tras un fallo del decodificador; 40 ciclos iniciar/cancelar; reglas de notificación (porcentaje, fases, límite de actualización).
Regresión: arnés de audio (DSP) completo OK; `AiSeparator`, resampleador, descargador y modelo no se tocaron en esta entrega.

## NO verificado (necesita el S24)
Compilación con las dependencias reales (Gradle, Media3, ONNX Runtime): **no se pudo**; solo `javac` contra el android.jar real y stubs. El `KaraokeService` real nunca se ejecutó: ni la notificación ni la barra de progreso, el botón Cancelar, el wake lock, ni `startForegroundService` desde segundo plano (puede ser rechazado en Android 12+). Tampoco: salir de la pantalla, navegar, segundo plano, pantalla apagada, ni el aviso de fallo.

## Prueba en el S24
1. Reproduce una canción descargada, activa Karaoke (🎤) y sal a la pantalla de inicio. Debe aparecer «Karaoke IA · N %».
2. Navega por otras pantallas y vuelve: el chip y la notificación deben coincidir.
3. Pulsa Cancelar en la notificación: debe desaparecer y el chip decir «Procesamiento cancelado»; no debe reiniciarse sola.
4. Repite apagando el karaoke desde la app. 5. Déjalo terminar con la pantalla apagada.
Si falla, copia Ajustes › Diagnóstico.
