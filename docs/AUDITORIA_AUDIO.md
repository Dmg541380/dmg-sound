# DMG Sound — Auditoría del motor de audio (v8.5)

Fecha: 27-nov-2026. Copia de seguridad previa: `backup_src_v8.4` (código fuente de la v8.4, fuera del zip).
Pruebas: `tools/audit/run.sh` (JVM de PC, **clases reales de la app**; Media3 sustituido por sus fuentes 1.4.1).
**Ninguna prueba se ejecutó en hardware (S24, Honor Choice, Bluetooth, USB).**

## 1. Ruta real del audio
Fuente → ExoPlayer (decodificador) → `ToInt16PcmAudioProcessor` (de Media3, convierte 24/32 bits/float a 16 bits) →
`DmgAudioProcessor` → `LiveDsp` (cadena HI-FI = `HifiChain`, cadena POWER = EQ 15 bandas + `PremiumChain` + limitador) → salida.
`PlaybackService` fija `setEnableFloatOutput(false)` a propósito (los efectos del sistema esperan PCM 16 bits): **no lo cambié**.
Consecuencia conocida: los archivos de más de 16 bits pierden resolución antes del DSP.
`Spectrum`, `Meters` y `SignalPath` leen la señal sin modificarla. No hay procesamiento duplicado.
Solo mono y estéreo se procesan; más de 2 canales pasan sin tocar.

## 2. Problemas detectados y corregidos
| # | Problema (prueba que lo reveló) | Corrección | Archivo |
|---|---|---|---|
| 1 | **Clics al cambiar de modo** (salto de 0,64 con un seno de 0,25): la cadena nueva arrancaba en frío y en HI-FI→PURE se desvanecía con la cadena equivocada | Compuerta de volumen: baja 8 ms, cambia de cadena con filtros nuevos, espera la latencia de la cadena (12 ms HI-FI / 60 ms POWER) y sube 8 ms. Salto máximo medido ahora: 0,06 | `DmgAudioProcessor`, `LiveDsp.chain` |
| 2 | **Silencio total en POWER por debajo de 18 kHz de muestreo** (12/16/17 kHz): un filtro a 9 kHz sobre Nyquist daba NaN que el convertidor a 16 bits volvía 0 | Todo filtro limita su frecuencia a 0,45·fs (también protege las bandas altas del EQ/AutoEQ a 22,05 kHz) | `AudioDsp` |
| 3 | **Un NaN/Infinito en audio float contaminaba los filtros para siempre** (176 400 muestras inválidas 1 s después) | Se sanean las muestras de entrada; si alguna etapa llegara a dar NaN/Inf, se reinicia la cadena | `DmgAudioProcessor` |
| 4 | **A/B «Igualado» no igualaba**: limitado a −6 dB/+3,5 dB (POWER suena +8,6 dB más fuerte; HI-FI −4 dB más bajo) | Rango 0,1×…hasta donde los picos permitan sin recortar. Medido: diferencia con el original 0,07 dB (POWER) y 0,01 dB (HI-FI) | `DmgAudioProcessor` |
| 5 | `HifiSettings.peq()` podía ser null si el motor arrancaba antes de `init()` (NullPointerException en el hilo de audio) | Nunca devuelve null (preset de referencia) | `HifiSettings` |
| 6 | Copia de la señal original en cada bloque aunque solo se oyera la procesada | Solo se copia cuando se necesita para A/B | `DmgAudioProcessor` |

## 3. Resultados de las pruebas (JVM de PC, 14 grupos, todas pasan)
- Silencio: salida exactamente 0 en los 3 modos.
- Señal baja (−80 dBFS): finita; HI-FI −84,2 (preamp −4 dB), POWER −70,7 (sube +9 dB: compensación del compresor).
- PURE: bit a bit idéntico.
- Señal fuerte (seno 1 k y 11 k, 50 Hz, ruido blanco ±1, cuadrada 100 Hz a 0 dBFS, con graves/compresor al máximo): 0 muestras recortadas; picos −8,5…−4,9 dBFS (HI-FI) y −7,7…−1,8 dBFS (POWER), bajo el techo.
- HI-FI plano (EQ/compresor/graves apagados): ganancia 0,000 dB y THD+N −151,6 dB a 100 Hz, 1 kHz y 10 kHz (transparente).
- Estéreo: HI-FI no mezcla canales (−240 dB de fuga). POWER sí: −17,6 dB (efecto espacial, intencional). Mono: estable en ambos modos.
- Frecuencias de muestreo 8, 16, 22,05, 32, 44,1, 48, 88,2, 96, 176,4 y 192 kHz: estables, sin NaN.
- Conmutar modo/A-B cada 5 bloques durante 400 bloques: salto máximo 0,06.
- Editar EQ, compresor y graves en vivo (cada 3 bloques): salto máximo 0,08.
- Reinicio (flush), cambio 44,1→48 kHz y estéreo→mono en caliente: sin excepciones, sin cola de la señal anterior.
- Entrada con NaN, Inf y ±1e30: se recupera.
- Memoria: **0 bytes asignados por bloque** en régimen, en PURE, HI-FI y POWER.
- CPU (PC x86, no el S24): PURE 236×, HI-FI 40×, POWER 27× tiempo real por núcleo.
- Regresión de la versión anterior (EQ de referencia, compresor −3,97 dB/15 ms, limitador true-peak −1,00 dBFS, armónicos de graves): igual que antes.

## 4. Hallazgos que NO cambié (decisión tuya)
- **POWER distorsiona y sube volumen por diseño**: +8 a +15 dB con señales de −20 dBFS y THD+N de −28 a −48 dB (≈ 1–4 %), por el recorte suave (tanh) sobre 250 Hz y la compensación del compresor. Es el «volumen turbo» pedido antes; no cumple «sin distorsión innecesaria» si lo quieres limpio. HI-FI sí es limpio (−104 a −145 dB).
- **Realce de graves**: genera armónicos a propósito (THD ≈ −13 dB a 60 Hz con intensidad 0,3). Está apagado por defecto.
- **Latencia**: POWER ≈ 50 ms, HI-FI ≈ 5 ms. No afecta música; sí sincronía con video.
- **Código sin uso en `LiveDsp`**: `limLo`, `limHi`, `splitLp`, `dlyL/dlyR`, `pushGain`, `softLimit`. No lo borré (sin riesgo, sin ganancia).
- **Compresor de POWER** calcula log10/pow por muestra (coste moderado; sin glitches en PC).
- A/B: la señal original no está alineada en latencia con la procesada; durante el fundido de 40 ms puede notarse un filtro peine suave.

## 5. Clasificación
| Función | Estado |
|---|---|
| Ruta de audio y `DmgAudioProcessor` | CORREGIDA Y VERIFICADA (en PC) |
| Cambio de modo sin clics | CORREGIDA Y VERIFICADA (en PC) |
| HifiChain: preamp, EQ paramétrico, compresor, limitador true-peak | VERIFICADA (en PC) |
| BassEnhancer, DynComp, LookaheadLimiter, Meters | VERIFICADA (en PC) |
| A/B con volumen igualado | CORREGIDA Y VERIFICADA (en PC) |
| Robustez NaN / muestreos bajos | CORREGIDA Y VERIFICADA (en PC) |
| PremiumChain / POWER | VERIFICADA (estabilidad, techo); distorsión alta por diseño |
| HeadphoneEq / AutoEQ (descarga, perfiles) | IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE (filtros verificados en PC; descarga desde GitHub no probada en el teléfono) |
| Binaural / espacial | IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE (sin prueba auditiva) |
| AiSeparator: STFT/ISTFT (Java vs numpy), modelo MDX-Net en ONNX Runtime de escritorio | VERIFICADA en PC |
| AiSeparator en Android (ORT 1.17.1, RAM, tiempo, temperatura) | IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE |
| AiKaraoke (cola, caché, mezcla de voz guía, siguiente canción) | IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE |
| Bluetooth, USB bit-perfect, salida en hardware | IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE |
| Mejora de voz con IA dedicada | NO IMPLEMENTADA (la voz se mejora con EQ; no hay modelo de realce) |
| Audio de más de 16 bits al DSP | INCOMPLETA (se reduce a 16 bits a propósito) |
| Surround (> 2 canales) | NO IMPLEMENTADA (pasa sin procesar) |

## 6. Compilación
- `javac` contra android-34.jar con stubs: **0 errores** en los 81 archivos de la app.
- **No se generó APK**: aquí no hay acceso a Maven Central/Google Maven, así que Gradle no puede resolver Media3, ONNX Runtime ni NewPipe. Hay que compilar en Code on the Go o Android Studio.
- Pendiente tras compilar: probar en el S24 (modos, A/B, karaoke, Bluetooth).
