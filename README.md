<p align="center">
  <img src="docs/banner.gif" alt="DMG Sound: reproductor de música para Android" width="100%">
</p>

<p align="center">
  Reproductor de música para Android, hecho en Java, con una interfaz de vidrio minimalista<br>
  y un motor de sonido propio que procesa el audio en tiempo real.
</p>

<p align="center">
  <a href="#descargar"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fraw.githubusercontent.com%2FDmg541380%2Fdmg-sound%2Fmain%2Fdescargas%2Fversion.json&query=%24.android.versionName&label=Android&logo=android&logoColor=white&color=3DDC84" alt="Versión de Android"></a>
  <a href="#en-el-pc"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fraw.githubusercontent.com%2FDmg541380%2Fdmg-sound%2Fmain%2Fdescargas%2Fversion.json&query=%24.pc.version&label=Windows&logo=windows&logoColor=white&color=0078D4" alt="Versión de Windows"></a>
  <img src="https://img.shields.io/badge/Android-7%2B-555" alt="Necesita Android 7 o más nuevo">
  <a href="LICENSE"><img src="https://img.shields.io/badge/licencia-GPL--3.0-blue" alt="Licencia GPL-3.0"></a>
</p>

<p align="center">
  <a href="https://github.com/Dmg541380/dmg-sound/releases/download/V9.21/Dmg.sound.v9.21.apk"><b>⬇ Descargar para Android (APK)</b></a> ·
  <a href="descargas/DMG-Sound-PC-1.6.0-instalador.exe?raw=1"><b>⬇ Descargar para Windows</b></a>
</p>

<p align="center">
  <b>Diego García</b> · gratis y de código abierto ·
  <a href="#donaciones">Donar por Nequi</a>
</p>

<p align="center"><sub><b>English:</b> DMG Sound is a free, open-source music player for Android and Windows,
with YouTube Music, its own real-time sound engine and AI karaoke with synced lyrics.
Use the download links above; the app is in Spanish.</sub></p>

<p align="center">
  <img src="docs/pantalla-1.jpg" alt="Reproductor con la carátula redonda y su anillo de tiempo" width="30%">
  <img src="docs/pantalla-2.jpg" alt="El mismo reproductor con la carátula cuadrada" width="30%">
  <img src="docs/pantalla-3.jpg" alt="Modo karaoke con la letra sincronizada" width="30%">
</p>

<p align="center"><sub>Maquetas del diseño, dibujadas con las medidas y los colores reales de la app.</sub></p>

<p align="center">Si te gusta la app, dale una estrella (<b>Star</b>, arriba a la derecha): así GitHub se la muestra a más gente.</p>

---

## Qué hace

- **Reproduce tu música y la de YouTube Music**: búsqueda, listas, favoritos, descargas y cola.
- **Motor de sonido DMG** en tiempo real, con tres modos:
  - **PURE**: la señal original, sin tocar nada.
  - **HI-FI**: ecualizador paramétrico, compresor y realce de graves, fiel y limpio.
  - **POWER**: potencia, graves profundos, sonido inmersivo y espacial.
  - Debajo: cruce Linkwitz-Riley de 3 bandas con fase alineada, limitador con mirada adelantada
    (true peak), detectores con filtro lateral, protección del altavoz del teléfono y ajuste
    automático según la salida (altavoz, audífonos, Bluetooth).
- **Karaoke con IA**: separa la voz del acompañamiento en el teléfono con el modelo
  [UVR MDX-Net Inst_HQ_3](https://github.com/Anjok07/ultimatevocalremovergui) (ONNX Runtime) y
  muestra la letra sincronizada de [LRCLIB](https://lrclib.net). Trabaja en segundo plano con un
  servicio en primer plano, así puedes salir de la app sin que se corte.
- **Interfaz de vidrio**: carátula grande —**redonda** con su anillo de tiempo o **cuadrada** con la
  línea debajo, a elegir en Ajustes—, una bolita de luz que late con la música y marca por dónde va
  la canción (se arrastra para buscar), y barra inferior de vidrio esmerilado. Nada más en pantalla:
  los controles secundarios van recogidos en una cápsula bajo el botón de reproducir.
- **Mini reproductor flotante** sobre otras apps, con varios estilos.
- **Listas sugeridas**: en la búsqueda aparecen listas por momento (deporte, trabajo, descanso,
  gamer, fiesta, carretera) y por género (clásicos del rock, pop, techno, reggaetón, salsa,
  vallenato…), más «lo nuevo». Si le dices tu edad, te arma además la música de tus años. Cada
  lista es una búsqueda en YouTube Music, así que nunca se queda vieja.
- **Cinco aspectos del reproductor**: vidrio, disco, vinilo, cinta y mínimo, cada uno con el
  ecualizador de DMG dibujado dentro. Se cambian en Ajustes.
- **Temas y colores**: eliges uno o varios colores y tiñen toda la interfaz.
- **Modo fiesta**, temporizador de descanso, mezcla entre canciones y perfiles de audífonos.
- **Se actualiza sola**: al abrirla comprueba si hay una versión nueva, la baja con el gestor de
  descargas del teléfono y abre el instalador. También se puede buscar a mano desde Ajustes.

## Capturas

Capturas reales de la app en el teléfono.

<p align="center">
  <img src="docs/captura-1.jpg" alt="Pantalla de bienvenida de DMG Sound: creado por Diego García" width="30%">
  <img src="docs/captura-2.jpg" alt="Reproductor de DMG Sound sonando una canción" width="30%">
  <img src="docs/captura-3.jpg" alt="Ruta de la señal y modo fiesta" width="30%">
  <img src="docs/captura-4.jpg" alt="Medidores del audio y Sound Lab" width="30%">
  <img src="docs/captura-5.jpg" alt="Ajustes: temas del reproductor y color de la app" width="30%">
  <!-- más capturas: docs/captura-6.jpg… -->
</p>

## Descargar

**[Descargar DMG Sound 9.21 (APK, 36 MB)](https://github.com/Dmg541380/dmg-sound/releases/download/V9.21/Dmg.sound.v9.21.apk)**

Es un APK para instalar fuera de Play Store: al abrirlo, Android pedirá permiso para instalar apps
de esa fuente. Necesita Android 7 o más nuevo. El modelo del karaoke (unos 60 MB) se descarga solo
la primera vez que lo usas.

Desde la 9.15 la app avisa sola cuando hay una versión nueva, la baja y abre el instalador, así que
este enlace solo hace falta la primera vez.

**Si YouTube bloquea tu conexión** («confirma que no eres un bot»), desde la 9.21 puedes iniciar
sesión en Ajustes › Cuenta de YouTube: escribes tus datos en la página de Google y la app solo guarda
la sesión, cifrada en tu teléfono. Si prefieres, usa una cuenta aparte.

## En el PC

**[Descargar DMG Sound PC 1.6.0 para Windows (instalador, 80 MB)](descargas/DMG-Sound-PC-1.6.0-instalador.exe?raw=1)**

<p align="center">
  <img src="docs/pc-1.jpg" alt="DMG Sound PC en Windows" width="80%">
</p>

App de escritorio con ventana propia, la misma interfaz de vidrio, los tres modos de sonido,
**YouTube Music**, karaoke con letra sincronizada y cinco aspectos del reproductor. Al minimizarla
sale un **mini reproductor** siempre visible, con la carátula, el anillo de tiempo y los mandos. Se
instala solo para tu usuario, sin permisos de administrador; Windows mostrará «editor desconocido»
porque no está firmado. También avisa sola de las versiones nuevas y las descarga.

Si prefieres no instalar nada, [`pc/DMG-Sound-PC.html`](pc/DMG-Sound-PC.html) es un solo archivo que
se abre en Chrome y reproduce la música del equipo (sin YouTube Music). Todo en
[`pc/README.md`](pc/README.md).

## Compilar

Necesitas Android Studio (o Code on the Go) con el SDK de Android 34.

```bash
git clone https://github.com/Dmg541380/dmg-sound.git
cd dmg-sound
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

La primera compilación descarga las dependencias; **NewPipe Extractor** viene de JitPack y puede
tardar varios minutos la primera vez. Si falla por tiempo de espera, repite la compilación.

- `compileSdk` / `targetSdk`: 34 · `minSdk`: 24 (Android 7)
- Para firmar las versiones que repartes, y que las actualizaciones se puedan instalar encima:
  [`docs/firma.md`](docs/firma.md)
- El modelo de karaoke (unos 60 MB) no está en el repositorio: la app lo descarga y verifica su
  SHA-256 la primera vez que lo usas.

## Guarda copia de la clave de firma

La app se firma con la clave de depuración del teléfono (`debug.keystore`). Android solo deja
instalar una versión encima de otra si **las dos llevan la misma clave**, y esa clave no se puede
volver a generar: si se pierde (cambio de teléfono, reinstalar Code on the Go, borrar sus datos),
ninguna actualización se podrá instalar y habrá que desinstalar la app.

1. Busca `debug.keystore` en el teléfono (en Code on the Go está dentro de los archivos de la
   herramienta, normalmente en una carpeta `.android`).
2. Cópialo a dos sitios fuera del teléfono, por ejemplo Google Drive y el PC.
3. **No lo subas a GitHub**: quien lo tenga puede firmar apps como si fueran DMG Sound.

Los pasos completos, y cómo usarla en el proyecto, están en [docs/firma.md](docs/firma.md).

## Estructura

| Carpeta | Qué hay |
|---|---|
| `app/src/main/java/com/dmg/sound` | Todo el código de la app (vistas dibujadas a mano, sin XML de layout) |
| `tools/audit` | Pruebas del motor de audio que corren en el PC |
| `tools/dsp-lab` | Laboratorio de medidas del DSP (barridos, THD, picos reales) |
| `tools/karaoke-f0`, `tools/karaoke-fgs`, `tools/karaoke-calidad` | Pruebas del karaoke y del servicio |
| `tools/ui-test` | Pruebas de la barra de tiempo y las maquetas de la interfaz |
| `pc` | La app de escritorio (Electron) y el reproductor de un solo archivo |
| `descargas` | `version.json`, donde las apps miran si hay versión nueva, y los instaladores de la 9.16 y la PC 1.6.0. Las versiones nuevas van en [Releases](https://github.com/Dmg541380/dmg-sound/releases) |
| `docs` | Informes técnicos de cada versión y la guía de firma |

## Librerías y créditos

- [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media) — Apache 2.0
- [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) — GPL-3.0
- [ONNX Runtime](https://github.com/microsoft/onnxruntime) — MIT
- [Ultimate Vocal Remover (modelo MDX-Net)](https://github.com/Anjok07/ultimatevocalremovergui)
- [LRCLIB](https://lrclib.net) para las letras

Agradecimientos: Camilo Gómez · Claude.

## Donaciones

Si la app te sirve y quieres apoyar el proyecto, puedes dejar una propina por **Nequi**:

<img src="docs/nequi-qr.png" alt="Código QR de Nequi / Bre-B de Diego García" width="220">

Escanea el QR desde **Nequi** o desde cualquier banco por **Bre-B**. Sale a nombre de Diego García.

Gracias de corazón: cada aporte ayuda a seguir mejorando la app.

## Licencia

- **App de Android**: GPL-3.0, ver [LICENSE](LICENSE). Usa NewPipe Extractor, que es GPL-3.0, y
  esa licencia obliga a que la app que lo incluye también lo sea: el código sigue abierto y quien
  reparta el APK tiene que dar también el código.
- **App de PC** (`pc/`): MIT, ver [pc/LICENSE](pc/LICENSE). No usa NewPipe.
