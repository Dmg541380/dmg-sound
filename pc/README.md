# DMG Sound PC

La versión de escritorio de DMG Sound: un solo archivo HTML, sin instalar nada y sin internet.
Se abre en Chrome, Edge u Opera y reproduce la música que ya tienes en el PC.

![DMG Sound PC](../docs/pc-1.jpg)

<sub>Captura real de la app en Chromium, con el banco de pruebas de audio cargado.</sub>

## Cómo se usa

1. Abre `DMG-Sound-PC.html` (doble clic, o arrástralo a una ventana de Chrome).
2. Pulsa **Abrir carpeta** y elige la carpeta donde guardas tu música. También puedes arrastrar
   archivos o carpetas sobre la ventana.
3. Doble clic en una canción para reproducirla.

Nada sale del equipo: los archivos se leen y se procesan en el propio navegador.

Si la abres desde una dirección `https`, Chrome recuerda la carpeta y la vuelve a cargar sola la
próxima vez. Desde el archivo local hay que elegirla cada vez, porque el navegador no guarda permisos
en `file://`.

Para tenerla como una app con su propia ventana: ábrela en Chrome y usa el menú ⋮ ›
**Guardar y compartir › Crear acceso directo** (marcando «Abrir como ventana»).

## Qué trae

- **Biblioteca** desde cualquier carpeta, con búsqueda, cola, aleatorio y repetición.
- **Etiquetas ID3** leídas directamente del archivo: título, artista, álbum y carátula.
- **Interfaz de vidrio** igual que en el teléfono: carátula en esfera, anillo de tiempo con la bolita
  de luz que late con la música, mandos circulares de volumen y sonido, botón con el haz girando y
  barra inferior de vidrio esmerilado.
- **Temas de color**: arcoíris, uno o varios colores, o el color dominante de la carátula. Tiñen
  todo el vidrio.
- **Motor de sonido DMG** con los tres modos del teléfono.
- **Teclas de medios** de Windows (play/pausa, siguiente, anterior) y atajos propios.

Formatos: mp3, m4a/aac, wav, ogg/opus y flac, según lo que soporte el navegador.

## El motor de sonido en el PC

En Android el motor es código propio (`DmgAudioProcessor`, `LiveDsp`, `HifiChain`,
`LookaheadLimiter`). En el PC no se puede reutilizar ese código Java, así que está **rehecho sobre
Web Audio** buscando la misma curva, no la misma implementación:

| Modo | Qué hace en el PC |
|---|---|
| **PURE** | Nada: la señal va del archivo a la salida sin tocarla. |
| **HI-FI** | Corte de subgraves a 22 Hz, realce suave de graves y aire, bajada leve en 320 Hz, compresor 2.2:1 y recuperación de nivel. |
| **POWER** | Protección del altavoz a 28 Hz, cruce de 3 bandas (200 Hz / 3.2 kHz) con pendiente de 4.º orden, armónicos en los graves, estéreo abierto por mid/side, compresor 3:1 y limitador a −1.2 dBFS. |

Medido con ruido blanco a la salida real de la app (promedio de 30 lecturas del analizador,
valores 0–255 por banda, Chromium 1440×900):

| Modo | Graves 40–180 Hz | Medios 0.4–2.5 kHz | Agudos 6–14 kHz | Pico |
|---|---|---|---|---|
| PURE | 154.7 | 157.3 | 157.5 | 0.299 |
| HI-FI | 169.3 | 166.0 | 172.1 | 0.528 |
| POWER | 183.7 | 167.1 | 170.3 | 0.590 |

PURE sale plano (la misma señal que entra), HI-FI sube unos 4 dB en graves y aire, y POWER unos
7.5 dB en graves con el limitador conteniendo el pico. No está probado de oído: son medidas del
analizador, no una valoración del sonido.

## Lo que todavía no tiene

- Karaoke con IA (el modelo UVR pesa 60 MB y hoy solo está en la app de Android).
- YouTube Music ni descargas.
- Letras sincronizadas.
