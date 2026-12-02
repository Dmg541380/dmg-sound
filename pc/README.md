# DMG Sound PC

La versión de escritorio de DMG Sound. Viene de dos formas:

- **App de Windows** (`pc/app`): ventana propia, icono en el menú Inicio y **YouTube Music** dentro.
  Se instala con `DMG-Sound-PC-1.2.0-instalador.exe`.
- **Un solo archivo HTML** (`DMG-Sound-PC.html`): se abre en Chrome sin instalar nada, con la música
  del equipo. Es la misma interfaz, sin YouTube Music.

![DMG Sound PC](../docs/pc-1.jpg)

<sub>Captura real de la app, con el banco de pruebas de audio cargado.</sub>

## Instalar en Windows

1. Ejecuta `DMG-Sound-PC-1.2.0-instalador.exe`.
2. Windows mostrará el aviso de «editor desconocido» (el instalador no está firmado: firmar cuesta
   dinero y hay que hacerlo con un certificado a tu nombre). Pulsa **Más información › Ejecutar de
   todas formas**.
3. Elige la carpeta si quieres cambiarla y termina. Queda en el menú Inicio y en el escritorio.

Para desinstalar: Configuración › Aplicaciones › DMG Sound.

## Qué trae

- **Biblioteca** desde cualquier carpeta del equipo, con búsqueda, cola, aleatorio y repetición.
  La app recuerda la carpeta y la vuelve a leer al abrir.
- **YouTube Music**: busca canciones, reproduce, y al terminar sigue sola con canciones parecidas.
- **Listas sugeridas**: por momento (deporte, trabajo, descanso, gamer, fiesta, carretera, romántica,
  estudio), por género (clásicos del rock, rock en español, pop, techno, reggaetón, salsa, vallenato,
  hip-hop, baladas, electrónica) y «lo nuevo». Al abrir la app por primera vez pregunta tu edad —se
  puede dejar sin responder— y con ella añade la música de tus años: la de cuando tenías 16, la de tu
  década y la de tu infancia. La edad se queda en el equipo. Cada lista es una búsqueda, no una lista
  fija de canciones, así que siempre trae lo que hay ahora.
- **Etiquetas ID3** leídas del propio archivo: título, artista, álbum y carátula.
- **Interfaz de vidrio** igual que en el teléfono: carátula en esfera, anillo de tiempo con la bolita
  de luz que late con la música, mandos circulares de volumen y sonido, botón con el haz girando y
  barra inferior esmerilada.
- **Temas de color**: arcoíris, uno o varios colores, o el color dominante de la carátula.
- **Motor de sonido DMG** con los tres modos del teléfono.
- **Teclas de medios** de Windows y atajos propios (espacio, flechas, N, P, S, R, F).

Formatos: mp3, m4a/aac, wav, ogg/opus y flac.

## Cómo está hecha

| Pieza | Qué hace |
|---|---|
| `app/main.js` | Abre la ventana y levanta un servidor local en `127.0.0.1`. Ese servidor sirve la interfaz, los archivos del equipo y el audio de YouTube Music, todo con rangos para poder mover la canción. |
| `app/preload.js` | Lo único que la interfaz puede pedirle al sistema: elegir carpeta, buscar en YouTube Music y los botones de la ventana. |
| `DMG-Sound-PC.html` | Toda la interfaz y el motor de audio. Es el mismo archivo en la app y en el navegador; en el navegador simplemente no aparece YouTube Music. |

El audio pasa por el servidor local (y no por `file://`) para que el motor de sonido pueda procesar
igual la música del equipo y la de YouTube Music.

Para compilar el instalador hace falta Node 20 o más nuevo:

```bash
cd pc/app
npm install
npm run dist        # deja el instalador en pc/dist
```

## YouTube Music y NewPipe

En Android, DMG Sound usa **NewPipe Extractor**, que es una librería **Java** compilada dentro del
APK. En el PC la app es Electron (JavaScript), así que esa librería no se puede cargar tal cual:
habría que meter un Java entero dentro del instalador solo para ella.

El equivalente en JavaScript es **[youtubei.js](https://github.com/LuanRT/YouTube.js)**, que habla
con la misma API interna de YouTube que usa NewPipe. Va **integrada en la app**, no se instala ni se
elige aparte.

Si YouTube cambia algo por su lado, la búsqueda o la reproducción pueden fallar hasta que se
actualice esa librería (`npm update youtubei.js` y volver a compilar). Es lo mismo que le pasa a
NewPipe en el teléfono.

## Karaoke y letra

**Letra sincronizada**: viene de [LRCLIB](https://lrclib.net), la misma fuente que la app de Android.
La línea que suena se ilumina, el texto se desplaza solo y al pulsar cualquier verso la canción salta
a ese punto. Si la canción solo tiene letra sin sincronizar, se muestra como texto.

**Karaoke con IA**: separa la voz del acompañamiento con el modelo
[UVR MDX-Net Inst_HQ_3](https://github.com/Anjok07/ultimatevocalremovergui), el mismo del teléfono.
Se descarga la primera vez (unos 64 MB) y se comprueba su SHA-256. Al terminar quedan tres botones
—Original, Pista y Voz— que se cambian sin perder el punto de la canción.

El separador es el código del teléfono (`AiSeparator.java` y `MixedFft.java`) portado a JavaScript:
la misma FFT mezclada de 6144 puntos, la misma ventana y el mismo factor de compensación de UVR. La
FFT nueva se comparó con la de Java y da los mismos números. Separando una pista de prueba,
acompañamiento + voz reconstruyen la mezcla con −57,1 dB de error, que es el recorte de subgraves
del propio UVR más el redondeo a 16 bits.

Corre con ONNX Runtime para navegador, en un hilo aparte, así que la ventana sigue respondiendo y
se puede cancelar. **Tarda**: en la máquina donde se compiló (dos núcleos flojos) unos 45 segundos
por cada 5,5 segundos de canción; con más núcleos baja bastante. La barra dice el porcentaje y el
tiempo que falta.

El motor nativo de ONNX sería varias veces más rápido (4,2 s por ventana en esa misma máquina),
pero se cae dentro de Electron en todas las combinaciones probadas: versiones 1.31 y 1.20 del
motor, Electron 33 y 38, en el proceso principal y en uno hijo, con uno y con dos hilos.

## Lo que todavía no tiene

- Descargas ni listas guardadas de YouTube Music.

## El motor de sonido en el PC

En Android el motor es código propio (`DmgAudioProcessor`, `LiveDsp`, `HifiChain`,
`LookaheadLimiter`). En el PC está **rehecho sobre Web Audio** buscando la misma curva, no la misma
implementación:

| Modo | Qué hace en el PC |
|---|---|
| **PURE** | Nada: la señal va del archivo a la salida sin tocarla. |
| **HI-FI** | Corte de subgraves a 22 Hz, realce suave de graves y aire, bajada leve en 320 Hz, compresor 2.2:1 y recuperación de nivel. |
| **POWER** | Protección del altavoz a 28 Hz, cruce de 3 bandas (200 Hz / 3.2 kHz) con pendiente de 4.º orden, armónicos en los graves, estéreo abierto por mid/side, compresor 3:1 y limitador a −1.2 dBFS. |

Medido con ruido blanco a la salida real de la app (promedio de 30 lecturas del analizador,
valores 0–255 por banda):

| Modo | Graves 40–180 Hz | Medios 0.4–2.5 kHz | Agudos 6–14 kHz | Pico |
|---|---|---|---|---|
| PURE | 154.7 | 157.3 | 157.5 | 0.299 |
| HI-FI | 169.3 | 166.0 | 172.1 | 0.528 |
| POWER | 183.7 | 167.1 | 170.3 | 0.590 |

PURE sale plano, HI-FI sube unos 4 dB en graves y aire, y POWER unos 7.5 dB en graves con el
limitador conteniendo el pico. Son medidas del analizador, no una valoración de oído.
