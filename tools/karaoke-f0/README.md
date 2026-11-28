# Pruebas de la Fase 0 del Karaoke IA (se ejecutan en el PC, no en Android)

Requisitos: JDK 17+. `ort_memoria.py` además necesita Python con `onnxruntime` y `numpy`, y el modelo
`UVR-MDX-NET-Inst_HQ_3.onnx` (SHA-256 `317554b07fe1ea5279a77f2b1520a41ea4b93432560c4ffd08792c30fddf9adc`).

Desde la raíz del proyecto (`P=app/src/main/java/com/dmg/sound`):

    mkdir -p /tmp/k0
    # Resampleador (no depende de Android)
    javac -d /tmp/k0 $P/Resampler.java tools/karaoke-f0/ResamplerTest.java && java -cp /tmp/k0 com.dmg.sound.ResamplerTest
    # Descargador contra un servidor local con cortes, corrupción, 404, redirección, etc.
    javac -d /tmp/k0 $P/ModelDownloader.java tools/karaoke-f0/DownloaderTest.java && \
      java -Dhttp.nonProxyHosts="127.*|localhost" -cp /tmp/k0 com.dmg.sound.DownloaderTest
    # Memoria de ONNX Runtime: python3 tools/karaoke-f0/ort_memoria.py default|noarena|noarena_nopattern

`BenchmarkTest.java` ejercita la lógica del benchmark con un `Probe` falso. Necesita las stubs de ONNX
Runtime y Android del arnés de auditoría, así que se usa como referencia más que como prueba autónoma.

Lo que estas pruebas NO cubren: MediaCodec, ONNX Runtime para Android, la interfaz y cualquier medida en el S24.
