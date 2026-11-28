# DMG Sound 9.0 — sonido, karaoke y reproductor

Compilación: solo `javac` contra android.jar 34 real + stubs de ORT/Media3 (0 errores). **Sin Gradle ni APK.**
Métricas: laboratorio en PC con el `DmgAudioProcessor` real y señales **sintéticas**. No son escucha de música real ni medidas en el S24.

## 1. Cadena DSP (cambios con evidencia)
| Cambio | Por qué (medido) |
|---|---|
| Cruce Linkwitz-Riley de 4.º orden en las 3 bandas de POWER (+ paso-todo de fase) | El cruce por resta dejaba pasar el bombo de 50 Hz a la banda de medios a −6 dB: su compresor bajaba la voz. Con LR4 la fuga es de −38 dB y la suma sigue plana (≤ 0,02 dB por encima de 250 Hz) |
| Paso-alto de 4.º orden (150 Hz) en el detector del compresor «boost» y de 2.º orden (120 Hz) en el del compresor HI-FI | El bajo disparaba los compresores de banda ancha (pumping) |
| **Recortador suave de POWER eliminado** | Con música sintética: +0,1 dB de sonoridad a cambio de THD de −17 a −23 dB en voces y platillos fuertes. Sin él: misma sonoridad (−13,7 dBFS RMS) y −80/−87 dB |
| Detector true-peak de 24 taps Kaiser (antes 12 Blackman) | Error del detector con ruido de banda ancha: 0,70 → 0,28 dB |
| Grave: +2,4 dB de «cuerpo» explícito | El cruce antiguo sumaba ≈ +2,3 dB en 50–125 Hz por interferencia de fase. Se repone de forma limpia para no perder grave |
| Ataque del grave 40 ms y liberación del limitador de graves 500 ms (antes 20/320) | Barrido medido: conserva mejor el golpe del bombo, sin cambio de THD. Probé 140 ms y lo empeoraba; descartado |
| Salida detectada (`OutputRoute`): altavoz → paso-alto 4.º orden en 110 Hz antes del limitador y armónicos del grave ×1,8; audífonos/BT → armónicos ×0,5 | En el altavoz, el 50 Hz baja ~28 dB (no suena y gastaba margen). En audífonos, THD a 60 Hz −47,9 dB (antes ~−42) |

**Descartado tras medir:** reparto de margen grave/voz. No redujo el pumping (−2,83 dB igual) y hundía más el bajo. No se dejó el código.

### Resultados (v8.9 → v9.0)
| Métrica | Configuración | v8.9 | v9.0 |
|---|---|---|---|
| Voz que baja con cada bombo | POWER por defecto | −1,45 dB (oscila 2,5) | −0,06 dB (0,1) |
| | POWER 100 % | −7,0 dB (oscila 14,5) | −0,79 dB (1,4) |
| | HI-FI + compresor | −1,75 dB | 0,00 dB |
| Forma del bombo (caída a 200 ms; 0 = intacta) | por defecto / 100 % | −0,6 / −3,8 dB | −0,3 / −2,3 dB |
| THD tono fuerte (−3 dBFS) | POWER por defecto 1 kHz / 4 kHz | −23 / −17 dB | −80 / −87 dB |
| True peak multitono (techo −1,5) | POWER por defecto | −1,08 dBTP | −1,50 dBTP |
| Voz con grave fuerte | POWER 100 % | +6,4 dB | +10,2 dB |
| Grave relativo a 1 kHz (63 Hz) | por defecto / 100 % | +1,8 / +7,0 dB | +1,6 / +8,1 dB |
| CPU (servidor) | POWER por defecto | 722 ns/cuadro | 814 ns/cuadro (+13 %) |
| THD 60 Hz | POWER 100 % (sin salida conocida) | −40 dB | −38 a −39 dB (algo peor; con audífonos −43) |
IMD SMPTE: todas en el suelo de medida (−48 dB), no se detecta intermodulación.
Regresión del arnés de audio T1–T14: 54/54 PASS.

## 2. Karaoke: evaluación de alternativas
Se mantiene UVR MDX-Net Inst_HQ_3, porque no hay reemplazo viable:
- **Mini-BS-RoFormer 46,8 M:** CC BY-NC (no comercial). Entrenado con el *test* de MUSDB18-HQ: SDR no comparable.
- **Mini-BS-RoFormer 18 M:** se anuncia como MIT, pero está entrenado con MUSDB18-HQ train + test (términos académicos). SDR contaminado; sin ONNX.
- **Moises-Light** (~5 M de parámetros por stem): no publica pesos.
- **RoFormer completos y SubRoformer:** ver la propuesta anterior (coste ~5× y licencias sin verificar).
- La v8.8 ya alineó la ruta con la referencia de UVR (compensate 1,022).

## 3. Reproductor: nueva barra de progreso (`SilkSeek`)
- Avance continuo interpolado al milisegundo (antes saltaba de segundo en segundo).
- Pista fina con el degradado del tema que fluye despacio. Al tocar crece; aparece el cabezal con halo y una burbuja con el tiempo destino y la diferencia (+0:38).
- Búsqueda fina alejando el dedo hacia arriba (½×, ¼×) con aviso háptico. Toque para buscar con deslizamiento suave.
- Muestra lo ya cargado en streaming. Tocar el tiempo de la derecha alterna restante/total. Cifras de ancho fijo.
- Accesibilidad TalkBack: posición, ±10 s y valor exacto.
- Quitadas las barritas aleatorias: simulaban una forma de onda que no existía. El brillo late solo con el grave real del espectro.
- Redibujo adaptativo (~11 fps en una canción de 3 min, 60 fps solo al tocar) y sin crear degradados por fotograma.
- `tools/ui-test`: 13 pruebas de la lógica, todas OK. La maqueta PNG es una representación en PC con la misma geometría, no una captura.

## 4. Otros
- Agradecimientos: «Camilo Gómez · Claude» (quitado ChatGPT).
- El informe del dispositivo muestra la salida detectada.

## Archivos
Nuevos: `OutputRoute.java`, `SilkSeek.java`, `SeekMath.java`, `tools/dsp-lab/*`, `tools/ui-test/*`, este informe.
Modificados: `PremiumChain.java`, `LiveDsp.java`, `HifiChain.java`, `LookaheadLimiter.java`, `AudioDsp.java`, `NowPlayingPage.java`, `App.java`, `DeviceReport.java`, `SettingsPage.java`, `app/build.gradle` (9.0 / 67).
Eliminado: `PulseSeek.java` (reemplazado).

## Limitaciones y pendientes
- Nada de esto se escuchó ni se midió en el S24; las métricas son con señales sintéticas.
- El cambio de sonido es real: POWER suena más limpio, pero menos «denso» en picos (sin recortador), y algo más de presencia en 2,5–4 kHz, porque el cruce ya no la atenúa.
- La detección de salida usa los dispositivos conectados: con Bluetooth conectado pero sonando por el altavoz, se clasifica como Bluetooth.
- `SilkSeek` solo compilado; su aspecto real y el tacto se validan en el teléfono.
