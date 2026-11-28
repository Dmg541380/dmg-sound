# DMG Sound 8.8 — mejoras por bloques

Etiquetas: [MED] medido en PC (no Android) · [PUB] fuente publicada · [S24] falta probar en el teléfono.
Compilación: solo `javac` contra android.jar 34 real y stubs de ORT/Media3. **No hay compilación Gradle ni APK** (Maven bloqueado aquí).

## 1. Separación vocal (mismo modelo Inst_HQ_3, sin cambiarlo)
Se alineó la ruta con la implementación de referencia de UVR (separate.py y tfc_tdf_v3.py, MIT) [PUB]:
- UVR identifica el modelo por MD5 de sus últimos 10.000 KiB: `55657dd7…` → `compensate: 1.022`. Se aplica a la pista.
- Bins 0–2 (DC a ~14 Hz) a cero antes de la red, como UVR.
- Voz = mezcla de banda limitada − pista compensada (como UVR), en vez de original − pista.
Resultado [MED, señal sintética de 24 s, mismo modelo, frente a un port de la ruta por defecto de UVR]:
| | instrumental vs UVR | voz vs UVR | ganancia |
|---|---|---|---|
| v8.7 | 27,1 dB | 26,1 dB | −0,186 dB |
| v8.8 | 28,8 dB | 27,3 dB | +0,002 dB |
| UVR contra sí mismo con la rejilla desplazada | 29,1 dB | — | — |
La entrada a la red es idéntica a la de UVR (−137 dB). El resto de diferencia es la variabilidad propia del modelo según dónde cae cada ventana. Es equivalencia con la referencia, no una medida de calidad perceptiva (no hay stems reales aquí).
Coste: una ISTFT extra por ventana y +14 MB de RAM.

## 2. DSP: distorsión [MED, seno estable, últimos 2 s de 8 s, armónicos 2–10]
| Caso | v8.7 | v8.8 |
|---|---|---|
| POWER 100 %, 1 kHz, −8 dBFS | THD −25,6 dB (H3 −26) | −61,9 dB |
| POWER 50 %, 1 kHz, −8 dBFS | −28,9 dB | −77,0 dB |
| POWER 100 %, 4 kHz, −8 dBFS | −25,9 dB | −78,8 dB |
| POWER, 60 Hz | −40 a −43 dB | igual (2.º armónico deliberado del «bajo virtual», ≈1 %) |
| HI-FI + realce de graves 30 %, 60 Hz | −10 a −13 dB | −16 a −19 dB |
- Causa principal: el recortador `tanh` de POWER (>250 Hz) actuaba sobre toda la señal. Ahora es lineal hasta el 75 % del mismo tope y solo redondea los picos.
- Retención de pico en los detectores del compresor (LiveDsp 25 ms; PremiumChain 25/5/1 ms): la ganancia ya no ondula con la forma de onda.
- Realce de graves de HI-FI (opcional, apagado por defecto): armónicos −6 dB.
Regresión del arnés de audio T1–T14: 54/54 PASS (techo, saturación, clics, NaN, A/B igualado, asignaciones).

## 3. Servicio y estabilidad
- `onTimeout(int, int)` de Android 15 y `onTimeout(int)`: cancelan el trabajo con motivo, sueltan el wake lock y detienen el servicio. Con targetSdk 34 el límite de 6 h de dataSync aún no aplica; queda preparado.
- `cancelJob(motivo)`.
- El progreso solo avisa a la interfaz y a la notificación cuando cambia el porcentaje (antes ~1.000 avisos durante la descarga del modelo).
- Se cierra `SessionOptions` de ORT; búfer de escritura reutilizado en la decodificación.

## Archivos
Modificados: `AiSeparator.java`, `AiKaraoke.java`, `KaraokeService.java`, `LiveDsp.java`, `PremiumChain.java`, `BassEnhancer.java`, `SettingsPage.java` (versión), `app/build.gradle` (8.8 / 65).
Nuevos: `tools/karaoke-calidad/*`, `tools/audit/test/ThdSteady.java`, este informe.

## Pruebas ejecutadas (PC)
Servicio/estado (40/40), resampleador (34/34), descargador (12/12), benchmark con el `runModel` nuevo (5 ventanas, cancelación, sin temporales), separador contra UVR (tabla), DSP T1–T14 (54/54), THD antes y después.

## Pendientes y riesgos
- Sin compilación Gradle real ni APK.
- Las pistas ya guardadas en caché se hicieron con la ruta anterior; las nuevas usan la de UVR. Para rehacer una, borra la caché del Karaoke.
- El cambio de sonido de POWER es real: menos «densidad» en voces fuertes. Si se echa de menos, se ajusta el umbral (75 %), no se vuelve a la tanh completa.
- `startForegroundService` desde segundo plano puede ser rechazado por Android 12+; entonces el trabajo sigue sin notificación.

## Pruebas en el Samsung S24
1. Karaoke: separar una canción con la app en segundo plano y la pantalla apagada; notificación, Cancelar y que no se reinicie sola.
2. Comparar la misma canción antes y después (voz guía al 25 %): menos instrumental en la voz guía.
3. POWER al 100 % con voces fuertes: sin aspereza; graves sin «bombeo».
4. Ajustes › Rendimiento del Karaoke IA: copiar el informe (tiempo, PSS, temperatura).
5. Bluetooth (Honor Choice) y altavoz: cambio de modo sin clics.
