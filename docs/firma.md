# Firmar DMG Sound para que las actualizaciones se instalen

Android solo deja instalar una versión encima de otra si **las dos están firmadas con la
misma clave**. Si cambia la clave, la instalación falla con «Instalación fallida» y hay que
desinstalar la app (y se pierden ajustes y descargas).

La app instalada hoy está firmada con la **clave de depuración** de Android
(`CN=Android Debug`, huella SHA-256 `12d911689c493ae5…`). Esa clave la crea sola la
herramienta de compilación, así que conviene guardarla y usarla siempre a propósito.

## Lo recomendado: fijar tu clave actual (sin desinstalar nada)

1. **Busca el archivo `debug.keystore`** en el teléfono. Suele estar en `~/.android/debug.keystore`
   (en Code on the Go, busca `debug.keystore` dentro de los archivos de la herramienta).
2. **Cópialo** al proyecto como `app/firma/dmg.jks`.
3. **Copia** `app/firma.properties.ejemplo` a `app/firma.properties`. No hay que cambiar nada:
   las contraseñas de una clave de depuración son siempre `android` y el alias `androiddebugkey`.
4. **Compila en modo Release.** El APK sale firmado con esa misma clave y se instala encima de
   la versión que ya tienes.
5. **Guarda una copia del `.jks`** en Drive o donde no se pierda. Es la única pieza que no se
   puede volver a generar: sin ella no podrás actualizar la app nunca más.

`app/firma.properties` y `app/firma/` están en `.gitignore`, así que la clave no sube al
repositorio. Quien tenga ese archivo puede firmar apps como si fuera DMG Sound.

## Si prefieres una clave nueva tuya

Vale la pena si quieres una clave con tu nombre y una contraseña propia, pero **obliga a
desinstalar la app una vez** (se pierden los ajustes y las descargas); a partir de ahí todo
sigue igual.

```sh
keytool -genkeypair -v -keystore app/firma/dmg.jks -alias dmg \
        -keyalg RSA -keysize 4096 -validity 10000 \
        -dname "CN=Diego Garcia, O=DMG Sound, C=CO"
```

Pide una contraseña dos veces; ponla luego en `app/firma.properties`:

```
storeFile=app/firma/dmg.jks
storePassword=TU_CONTRASENA
keyAlias=dmg
keyPassword=TU_CONTRASENA
```

## Qué hace el `build.gradle`

- Si existe `app/firma.properties` y la clave está donde dice, las compilaciones de **release**
  se firman con ella.
- Si no existe, se firman con la de depuración, como hasta ahora: compilar nunca falla por esto.
  (En la salida de Gradle aparece un aviso si el archivo está pero la clave no.)
- Release va con `debuggable false` y sin ofuscar: NewPipe y ONNX usan reflexión y R8 los
  rompería.

## Al sacar una versión nueva

1. Sube `versionCode` y `versionName` en `app/build.gradle`.
2. Compila en Release.
3. En GitHub, abre **Releases → Draft a new release**, crea la etiqueta (por ejemplo `v9.17`),
   arrastra el APK y pulsa **Publish release**. No lo subas a `descargas/`: cada APK guardado en
   el código engorda el repositorio para siempre.
4. Actualiza `descargas/version.json` (`versionCode`, `versionName` y el enlace `apk`). El enlace
   queda así: `https://github.com/Dmg541380/dmg-sound/releases/download/v9.17/DMG-Sound-9.17.apk`.
   Para el PC es igual con el `.exe` y el campo `exe`.

Las apps miran ese archivo al arrancar y avisan solas.
