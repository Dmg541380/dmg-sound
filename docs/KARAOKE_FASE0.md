# Karaoke IA — Informe de la Fase 0 (DMG Sound 8.6)

Modelo sin cambios: MDX-Net Inst_HQ_3. Sin RoFormer, sin otros modelos, sin SeparatorEngine, sin overlap-add.

Etiquetas: **[MED]** medido o ejecutado aquí (servidor x86, no Android) · **[NV]** no verificado · **[S24]** necesita prueba en tu teléfono.

## 1. Cambios (uno por uno)

| # | Cambio | Archivos | Qué se comprobó de verdad | Qué falta |
|---|---|---|---|---|
| 1 | ORT sin CPU memory arena ni memory pattern, vía reflexión (si el método no existe no rompe la compilación) | `AiSeparator.java` | [MED] RAM pico 2.598 → 1.520 MB (−41 %) → 1.388 MB (−47 %); tiempo +8 % a +12 % sobre la mediana, con ruido. Salida del modelo idéntica bit a bit a la anterior | [S24] RAM y tiempo reales; [NV] que ORT 1.17.1 de Android tenga esos métodos (el benchmark lo informa) |
| 2 | Resampleador sinc/Kaiser en streaming, anti-alias | `Resampler.java` (nuevo), `AiSeparator.decode` | [MED] ver sección 3 | [S24] decodificar un M4A/Opus/FLAC real a 48/96 kHz con MediaCodec |
| 3 | Modelo verificado por tamaño y SHA-256 | `ModelDownloader.java` (nuevo), `AiSeparator.java` | [MED] el archivo de la release de GitHub tiene 66.759.214 bytes y SHA-256 `317554b0…b93432560c4ffd08792c30fddf9adc`; coincide | [S24] descarga real en el teléfono |
| 4 | Descarga con errores claros, reintentos (3), reanudación `Range`, espacio libre | `ModelDownloader.java` | [MED] 12 pruebas contra un servidor local: corte y reanudación, servidor sin Range, corrupción (1 bit), 404, redirección con Range, 503 temporal, cancelar y reanudar, .part sobredimensionado, bytes de más | [S24] red móvil real |
| 5 | Crédito a UVR en Ajustes › Acerca de | `SettingsPage.java` | Compila; texto revisado | [S24] verlo en pantalla |
| 6 | Benchmark integrado (Ajustes › Rendimiento del Karaoke IA) | `AiBenchmark.java` (nuevo), `AiSeparator.java`, `SettingsPage.java` | [MED] la lógica corre con el modelo real en PC: 5 ventanas, limpia temporales, cancela a mitad | [S24] todo lo que mide el teléfono (tiempo, RAM, temperatura) |
| 7 | Cancelación: comprobación extra tras la red; limpieza de temporales huérfanos de más de 1 h | `AiSeparator.java`, `AiKaraoke.java` | Compila; [MED] cancelación en el benchmark | [S24] |
| 8 | Segmentación: solo revisión y medición, sin cambios | — | [MED] ver sección 4 | [S24] música real con voz |
| 9 | Versión 8.6 (código 63) | `app/build.gradle`, `SettingsPage.java` | — | — |

Archivos nuevos: `Resampler.java`, `ModelDownloader.java`, `AiBenchmark.java`, `tools/karaoke-f0/*`, este informe.

## 2. Memoria de ORT [MED, servidor]

| Configuración | Tiempos por ventana (s) | RAM pico |
|---|---|---|
| Por defecto | 4,91 · 7,85 · 4,23 · 3,93 | 2.598 MB |
| Sin arena | 5,14 · 4,83 · 5,09 · 4,11 | 1.520 MB |
| Sin arena y sin memory pattern | 5,13 · 5,12 · 5,22 · 4,94 | 1.388 MB |

CPU 2 vCPU Xeon 2,1 GHz, ORT 1.29 x86, 2 hilos. No es Android: la RAM relativa es orientativa y los tiempos no se pueden trasladar al S24.

## 3. Resampleador [MED, PC]

- 44,1 kHz → 44,1 kHz: copia exacta.
- Longitud de salida correcta y ganancia de 1 kHz dentro de ±0,0003 dB para 8, 16, 22,05, 32, 47,999, 48, 88,2, 96 y 192 kHz.
- Aliasing, tono de 23 kHz a 48 kHz: antes −13,2 dBFS, ahora −98,6 dBFS. Tono de 30 kHz a 96 kHz: antes −8,9, ahora −115,8 dBFS.
- Banda de paso plana (error < 0,001 dB) hasta 19,5 kHz. La primera versión (corte al 90 %) fallaba con −1,98 dB a 19,5 kHz; se corrigió subiendo el corte al 95 %.
- Mismo resultado con bloques de 1 a 50.000 muestras, sin fuga entre canales, DC exacto, sin NaN.
- Velocidad en el servidor: 0,38 s por 60 s de audio de 48 kHz (≈ 1,3 s por canción de 3:30); con 96 kHz 0,9 s por 60 s. [S24]: sin medir.

Límite: no hay una prueba con MediaCodec; solo el filtro está probado.

## 4. Segmentación (sin cambios) [MED, señal sintética]

- Identidad STFT → ISTFT por ventanas: error máximo 1 LSB (−90,3 dBFS) en todo el audio, incluidos los bordes de ventana y los extremos del archivo.
- Modelo real, misma señal procesada con dos particiones distintas (desfase de 120·1024 muestras): la diferencia cerca de las costuras (mediana −52,4 dBFS) no supera la del interior (−52,7). No se ve concentración de error en las costuras.
- Los saltos grandes entre muestras en las costuras (hasta 0,39) también están en la entrada y en la salida sin costura: son de la señal.
- Conclusión: **no hay evidencia de artefactos de borde que justifiquen overlap-add**, por eso no se añade. Limitación importante: la señal es sintética (armónicos y ruido) y no tiene voz. En música real con voz puede haber diferencias que aquí no aparecen. [S24 / música real]
- Margen actual: 8.192 muestras (186 ms) a cada lado de cada ventana. No he podido comparar con los márgenes de otras herramientas [NV].

## 5. Cancelación y trabajo largo (evaluación)

- La cancelación sigue respondiendo por ventana, no al instante: no encontré una forma verificada de interrumpir una ejecución de ONNX Runtime con la API usada [NV]. Latencia esperada: lo que dure una ventana (≈ 4 s en el servidor [MED]; en el S24 sin medir).
- Hecho: se mira la cancelación justo después de la red; se limpian temporales huérfanos.
- **No hecho a propósito:** servicio en primer plano propio y reanudación por punto de control. Requieren cambiar el manifiesto, pedir permiso de notificaciones (Android 13+) y estado persistente: eso ya es cambio de arquitectura. Hoy el servicio de reproducción mantiene vivo el proceso mientras suena música, pero si pausas y sales, Android puede matar el trabajo. Decisión pendiente tuya.

## 6. Pruebas ejecutadas

| Prueba | Resultado |
|---|---|
| Resampleador (34 comprobaciones) | Todas OK tras corregir el corte |
| Descargador (12 casos) | 12/12 OK |
| Benchmark con modelo real en PC (5 ventanas, limpieza, cancelación) | OK |
| `runModel` nuevo vs anterior, mismo modelo y entrada | Idéntico bit a bit (2.116.800 muestras), dos veces |
| Arnés de auditoría de audio (DSP, T1–T14) | Todas pasan; la cadena no se tocó |
| Compilación de todo el proyecto con `javac` contra stubs | Sin errores |

**No se compiló el APK** (Maven Central y Google Maven están bloqueados aquí), así que no hay APK de prueba. Compilar con javac contra mis stubs no demuestra que compile contra ONNX Runtime 1.17.1 y Media3 reales.

## 7. Problemas detectados

1. Un fallo mío a mitad de camino: el filtro del resampleador cortaba demasiado pronto (−1,98 dB a 19,5 kHz). Corregido y verificado.
2. Dependencia del número de métodos de ORT: resuelto con reflexión.
3. Los tiempos del benchmark en el PC pasan por un stub con Python y no son rendimiento.
4. La señal de prueba de costuras es sintética.
5. Si el SHA-256 no coincide (por ejemplo, TRvlvr republica el modelo), la app rechazará la descarga hasta que se actualice la huella. Es deliberado, pero hay que saberlo.
6. Una instalación anterior con el modelo ya descargado: se verifica el SHA-256 una vez (unos 0,3 a 1 s en el teléfono [EST]) y, si coincide, se reutiliza sin volver a descargar.

## 8. Cómo medir en tu Samsung S24

1. Carga el teléfono al menos al 50 % y déjalo enfriar (sin juegos ni cámara antes). Wi-Fi activo.
2. Cierra otras apps y pausa la música.
3. Ajustes › **Rendimiento del Karaoke IA** › **Medir rendimiento**. Si el modelo no está, se descarga (64 MB) y se verifica; luego corre 5 ventanas (unos 30 a 90 s).
4. Al terminar toca **Copiar resultado** y pégamelo.
5. Repite una vez con el teléfono cargando y otra pasados 10 minutos, para ver el efecto del calor.
6. Si algo falla, copia también el texto de Ajustes › Diagnóstico.

Qué mira cada número: «Ventana 1» incluye calentamiento. «Mediana de ventanas 2 a 5» es el ritmo real. «Memoria de ORT» dice si los ajustes de memoria se aplicaron. «PSS pico» es la RAM del proceso.

## 9. Decisión

**Fase 0: terminada en código y en lo que se puede probar en el PC, pendiente de verificación en el S24.** No necesita correcciones de lo implementado. Quedan abiertas dos cosas que no se pueden cerrar desde aquí: (a) compilar y probar en el teléfono; (b) decidir si se quiere servicio en primer plano y reanudación (Fase 1 o una fase intermedia). No avanzo a la Fase 1.

Clasificación:
- ORT memoria: IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE (medida en PC).
- Resampleador: CORREGIDA Y VERIFICADA (filtro) · integración con MediaCodec: IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE.
- SHA-256 y descarga: CORREGIDA Y VERIFICADA (servidor local y release real) · IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE.
- Crédito UVR: IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE.
- Benchmark: IMPLEMENTADA PERO NO VERIFICADA EN HARDWARE.
- Cancelación mejorada: INCOMPLETA (solo mejora menor).
- Servicio en primer plano y reanudación por punto de control: NO IMPLEMENTADA.
- Overlap-add: NO IMPLEMENTADA (sin evidencia de que haga falta).
