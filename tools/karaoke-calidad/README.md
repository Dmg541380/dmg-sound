# Comparación con la referencia de UVR (PC)
`uvr_ref.py MODELO.onnx entrada.pcm salida.npy` reproduce la ruta por defecto de Ultimate Vocal Remover
(SeperateMDX.demix/run_model y STFT de lib_v5/tfc_tdf_v3.py, MIT): bins 0-2 a cero, compensate 1.022 para el
hash 55657dd70583b0fedfba5f67df11d711, voz = mezcla de banda limitada − instrumental.
`cmp.py inst.wav voz.wav etiqueta` mide el SNR de nuestra salida contra esa referencia (sin los 8192 primeros/últimos).
Entrada: PCM 16 bits estéreo 44,1 kHz sin cabecera.
