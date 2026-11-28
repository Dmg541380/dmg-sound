import sys, numpy as np, wave
def rd(f):
    w=wave.open(f); return np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(np.float64).reshape(-1,2).T/32768
ref=np.load("ref.npy"); I=rd(sys.argv[1]); V=rd(sys.argv[2])
n=min(I.shape[1],ref.shape[2]); a=8192; b=n-8192
def snr(x,r): return 10*np.log10(np.sum(r[:,a:b]**2)/np.sum((x[:,a:b]-r[:,a:b])**2))
print("%-28s instrumental SNR vs UVR %.1f dB | voz SNR vs UVR %.1f dB | ganancia inst %+.3f dB"%(sys.argv[3],snr(I[:,:n],ref[0][:,:n]),snr(V[:,:n],ref[1][:,:n]),10*np.log10(np.sum(I[:,a:b]**2)/np.sum(ref[0][:,a:b]**2))))
print("   picos: inst %.3f, voz %.3f, muestras recortadas inst %d"%(np.abs(I).max(),np.abs(V).max(),int((np.abs(I)>=32767/32768).sum())))
