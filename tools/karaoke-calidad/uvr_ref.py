# Port numpy de la ruta por defecto de UVR (SeperateMDX.demix + run_model + STFT de tfc_tdf_v3), solo inferencia.
import sys, numpy as np, onnxruntime as ort
model, pcm, out = sys.argv[1], sys.argv[2], sys.argv[3]
x = np.fromfile(pcm, dtype='<i2').astype(np.float32).reshape(-1, 2).T / 32768.0
NF, HOP, DF, DT = 6144, 1024, 3072, 256
win = np.hanning(NF + 1)[:-1].astype(np.float32)          # torch.hann_window(periodic=True)
so = ort.SessionOptions(); so.intra_op_num_threads = 2
sess = ort.InferenceSession(model, so, providers=["CPUExecutionProvider"])
def stft(a):  # center=True reflect
    a = np.pad(a, (NF // 2, NF // 2), mode='reflect')
    n = 1 + (len(a) - NF) // HOP
    idx = np.arange(NF)[None, :] + HOP * np.arange(n)[:, None]
    return np.fft.rfft(a[idx] * win, axis=1).T              # bins x frames
def istft(Z, length):
    fr = np.fft.irfft(Z.T, n=NF, axis=1) * win
    L = NF + HOP * (fr.shape[0] - 1); o = np.zeros(L); w = np.zeros(L)
    for i in range(fr.shape[0]):
        o[i*HOP:i*HOP+NF] += fr[i]; w[i*HOP:i*HOP+NF] += win * win
    o /= np.maximum(w, 1e-8)
    return o[NF//2:NF//2 + length]
def run(chunk, match):
    S = [stft(chunk[c]) for c in range(2)]
    spek = np.stack([S[0].real, S[0].imag, S[1].real, S[1].imag])[:, :DF, :].astype(np.float32)
    spek[:, :3, :] = 0
    pred = spek if match else sess.run(None, {"input": spek[None]})[0][0]
    out = []
    for c in range(2):
        Z = np.zeros((NF // 2 + 1, pred.shape[-1]), np.complex64)
        Z[:DF] = pred[2*c] + 1j * pred[2*c+1]
        out.append(istft(Z, chunk.shape[1]))
    return np.stack(out)
def demix(mix, match):
    chunk_size = HOP * (DT - 1); trim = NF // 2; gen = chunk_size - 2 * trim
    pad = gen + trim - (mix.shape[-1] % gen)
    m = np.concatenate((np.zeros((2, trim), np.float32), mix, np.zeros((2, pad), np.float32)), 1)
    step = chunk_size - NF if not match else int((1 - 0.02) * chunk_size)
    res = np.zeros((2, m.shape[-1])); div = np.zeros((2, m.shape[-1]))
    for i in range(0, m.shape[-1], step):
        e = min(i + chunk_size, m.shape[-1]); n = e - i
        w = np.hanning(n)
        part = m[:, i:e]
        if e != i + chunk_size: part = np.concatenate((part, np.zeros((2, i + chunk_size - e), np.float32)), 1)
        t = run(part, match)
        t[:, :n] *= w; div[:, i:e] += w; res[:, i:e] += t[:, :e - i]
    r = res / div
    return r[:, trim:-trim][:, :mix.shape[-1]]
inst = demix(x, False) * 1.022
raw = demix(x, True)
voc = raw - inst
np.save(out, np.stack([inst, voc]))
print("ok", inst.shape)
