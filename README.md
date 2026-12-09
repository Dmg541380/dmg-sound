<p align="center">
  <img src="docs/banner.gif" alt="DMG Sound: reproductor de música para Android" width="100%">
</p>

<p align="center">
  Reproductor de música para Android, hecho en Java, con una interfaz de vidrio minimalista<br>
  y un motor de sonido propio que procesa el audio en tiempo real.
</p>

<p align="center">
  <b>Diego García</b> · versión 9.15 ·
  <a href="#donaciones">Donar por Nequi</a>
</p>

<p align="center">
  <img src="docs/pantalla-1.jpg" alt="Reproductor con los mandos circulares" width="30%">
  <img src="docs/pantalla-2.jpg" alt="El reproductor con los colores del tema" width="30%">
  <img src="docs/pantalla-3.jpg" alt="Modo karaoke con la letra sincronizada" width="30%">
</p>

<p align="center"><sub>Maquetas del diseño, dibujadas con las medidas y los colores reales de la app.</sub></p>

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
- **Interfaz de vidrio**: carátulas en esfera, anillo de tiempo con una bolita de luz que late con
  la música, mandos circulares de volumen y sonido, y barra inferior de vidrio esmerilado.
- **Mini reproductor flotante** sobre otras apps, con varios estilos.
- **Listas sugeridas**: en la búsqueda aparecen listas por momento (deporte, trabajo, descanso,
  gamer, fiesta, carretera) y por género (clásicos del rock, pop, techno, reggaetón, salsa,
  vallenato…), más «lo nuevo». Si le dices tu edad, te arma además la música de tus años. Cada
  lista es una búsqueda en YouTube Music, así que nunca se queda vieja.
- **Cinco aspectos del reproductor**: vidrio, disco, vinilo, cinta y mínimo, cada uno con el
  ecualizador de DMG dibujado dentro. Se cambian en Ajustes.
- **Temas y colores**: eliges uno o varios colores y tiñen toda la interfaz.
- **Modo fiesta**, temporizador de descanso, mezcla entre canciones y perfiles de audífonos.

## Descargar

**[Descargar DMG Sound 9.15 (APK, 36 MB)](descargas/DMG-Sound-9.15.apk?raw=1)**

Es un APK para instalar fuera de Play Store: al abrirlo, Android pedirá permiso para instalar apps
de esa fuente. Necesita Android 7 o más nuevo. El modelo del karaoke (unos 60 MB) se descarga solo
la primera vez que lo usas.

Desde la 9.15 la app avisa sola cuando hay una versión nueva, la baja y abre el instalador, así que
este enlace solo hace falta la primera vez.

## En el PC

**[Descargar DMG Sound PC 1.5.0 para Windows (instalador, 80 MB)](descargas/DMG-Sound-PC-1.5.0-instalador.exe?raw=1)**

App de escritorio con ventana propia, la misma interfaz de vidrio, los tres modos de sonido,
**YouTube Music**, karaoke con letra sincronizada y cinco aspectos del reproductor. Se instala solo
para tu usuario, sin permisos de administrador; Windows mostrará «editor desconocido» porque no está
firmado. También avisa sola de las versiones nuevas y las descarga.

Si prefieres no instalar nada, [`pc/DMG-Sound-PC.html`](pc/DMG-Sound-PC.html) es un solo archivo que
se abre en Chrome y reproduce la música del equipo (sin YouTube Music). Todo en
[`pc/README.md`](pc/README.md).

## Compilar

Necesitas Android Studio (o Code on the Go) con el SDK de Android 34.

```bash
git clone https://github.com/<usuario>/dmg-sound.git
cd dmg-sound
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

La primera compilación descarga las dependencias; **NewPipe Extractor** viene de JitPack y puede
tardar varios minutos la primera vez. Si falla por tiempo de espera, repite la compilación.

- `compileSdk` / `targetSdk`: 34 · `minSdk`: 26
- El modelo de karaoke (unos 60 MB) no está en el repositorio: la app lo descarga y verifica su
  SHA-256 la primera vez que lo usas.

## Estructura

| Carpeta | Qué hay |
|---|---|
| `app/src/main/java/com/dmg/sound` | Todo el código de la app (vistas dibujadas a mano, sin XML de layout) |
| `tools/audit` | Pruebas del motor de audio que corren en el PC |
| `tools/dsp-lab` | Laboratorio de medidas del DSP (barridos, THD, picos reales) |
| `tools/karaoke-f0`, `tools/karaoke-fgs`, `tools/karaoke-calidad` | Pruebas del karaoke y del servicio |
| `tools/ui-test` | Pruebas de la barra de tiempo y las maquetas de la interfaz |
| `docs` | Informes técnicos de cada versión |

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

Escanea el QR desde **Nequi** o desde tu banco (**Bre-B**), o envía a la llave:

| | |
|---|---|
| **Llave Bre-B** | `@nequidie8602` |
| **Nequi** | `3003176025` |

A nombre de Diego García.

Gracias de corazón: cada aporte ayuda a seguir mejorando la app.

## Licencia

MIT — ver [LICENSE](LICENSE).

Ten en cuenta que la app enlaza con NewPipe Extractor, que es GPL-3.0: si distribuyes el **APK
compilado**, ese binario queda sujeto a la GPL-3.0.
