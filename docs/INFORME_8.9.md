# DMG Sound 8.9 — informe

Compilación: solo `javac` contra android.jar 34 real + stubs de ORT/Media3 (0 errores). **Sin Gradle ni APK** (Maven bloqueado aquí). Todas las pruebas son en PC.

## Correcciones
**Servicio rechazado o perdido (antes: la IA seguía sin protección, en silencio)**
- Si Android rechaza `startForegroundService`, la IA no arranca. Mensaje: «Android no permitió proteger la IA en segundo plano: abre DMG Sound…». Se reintenta sola al volver la app a primer plano (`MainActivity.onResume`), sin bucle de rechazos mientras sigue en segundo plano.
- Si el servicio no llega a primer plano (falla `startForeground`, no arranca en 10 s o el sistema lo detiene a mitad), el trabajo se cancela y queda en espera de la app, no bloqueado.
- En una canción adelantada rechazada no se muestra error.

**Estados atascados**
- Cancelación por trabajo: un hilo viejo ya no puede recibir ni anular la del siguiente.
- Perro guardián (cada 10 s desde el servicio): 5 min sin avance → cancela; 60 s más sin terminar → abandona el hilo. El estado queda libre, se suelta el wake lock, se para el servicio y el hilo viejo ya no toca nada.
- Decodificador que nunca entrega el fin de flujo (archivos dañados): antes, bucle infinito con CPU y wake lock. Ahora, tras ~1.000 vueltas sin movimiento, sigue con lo decodificado o da un error claro.

**Revisión de la v8.8**
- Sin errores concretos en el DSP.
- En las pistas de 16 bits, el recorte duro pasa a rodilla suave solo por encima de ±0,97. La compensación 1,022 puede llevar un máster muy alto por encima de 0 dBFS. Por debajo de 0,97 el resultado es idéntico: el separador es bit a bit igual a la 8.8 en la prueba. También en la mezcla con voz guía.

**Diagnóstico**
- Ajustes › Diagnóstico › «Generar informe del dispositivo» (se copia solo). Incluye:
  - dispositivo y temperatura;
  - memoria (sistema, heap, nativa, PSS) y almacenamiento (modelo verificado, caché, temporales);
  - permisos (notificaciones, batería, restricción en segundo plano);
  - Karaoke (estado, contadores de la sesión, último trabajo con mediana por ventana) y servicio (estado, último rechazo);
  - DSP (modo, ajustes, perfil de audífonos, formato de entrada, medidores, recortes) y salida de audio;
  - errores, último benchmark y registro de los últimos 40 eventos.
- El registro de eventos se guarda: un «inicia» sin «termina» antes de «— app iniciada —» delata que Android cerró la app a mitad.
- La tarjeta Diagnóstico ahora está siempre visible.

## Archivos
Modificados: `AiKaraoke.java`, `KaraokeService.java`, `AiSeparator.java`, `Diag.java`, `AiBenchmark.java`, `MainActivity.java` (onResume), `SettingsPage.java` (tarjeta Diagnóstico y versión), `app/build.gradle` (8.9 / 66).
Nuevo: `DeviceReport.java`. Pruebas actualizadas en `tools/karaoke-fgs/`.

## Pruebas ejecutadas (PC)
| Suite | Resultado |
|---|---|
| Servicio y estado (`AiKaraoke` real, servicio simulado) | 54/54. Nuevas: rechazo, sin bucle, reintento al volver, adelantada sin error, protección perdida, verificación a 10 s, guardián cancela y abandona, hilo abandonado no toca el trabajo nuevo, 16 bits, eventos |
| DSP T1–T14 | 54/54 |
| Resampleador / descargador | 34/34 / 12/12 |
| Benchmark | OK |
| Separador | Idéntico bit a bit a la 8.8 |
| Compilación del proyecto (javac + stubs) | 0 errores |

En la primera ejecución fallaron 2 comprobaciones nuevas: la prueba contaba también la canción adelantada. Corregí la prueba, no el código.

## No verificado / pendientes
- El `KaraokeService` real y `DeviceReport` solo se compilaron. No ejecuté notificación, `onTimeout`, rechazo real de Android, wake lock ni el informe en un teléfono.
- La protección del decodificador no se probó (requiere MediaCodec).
- Abandonar un hilo libera el estado, pero el hilo sigue vivo hasta que termine solo; Java no permite matarlo.
- Umbrales (5 min / 60 s / 1.000 vueltas) elegidos a criterio, no medidos en el S24.

## Pruebas en el S24
1. Ajustes › Diagnóstico › Generar informe: pegármelo (sirve de base).
2. Karaoke con la app en segundo plano y pantalla apagada; luego el informe (eventos, último trabajo).
3. Forzar el rechazo: bloquear la pantalla con música, saltar a una canción no separada, abrir la app y ver que se reintenta.
4. Cancelar desde la notificación y desde la app; el informe debe mostrar «cancelados».
5. Un archivo de audio dañado: debe dar error, no quedarse procesando.
