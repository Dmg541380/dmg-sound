# Laboratorio DSP (PC, señales sintéticas; no es Android ni música real)
`DspLab` mide con el `DmgAudioProcessor` real: M1 respuesta en frecuencia, M2 pumping (voz 1 kHz + bombo 50 Hz),
M3 IMD SMPTE (suelo de medida: −48 dB), M4 true peak (sobremuestreo ×8), M5 forma del bombo (caída a 200 ms),
M6 CPU. Extras: `xover` (suma del cruce), `route` (altavoz vs audífonos), `pumpdiag` (pumping por componente).
`KickSweep` (ataque/liberación del grave), `ThdSteady` (THD estable), `BandDiag`, `TpDiag`.
Uso: `lab.sh <raíz del proyecto> <dir salida> [all|fr|pump|imd|tp|kick|cpu|xover|route|pumpdiag]`
(requiere las stubs de Media3 del arnés de auditoría y android.jar). Resultados guardados: v8.9 y v9.0.
