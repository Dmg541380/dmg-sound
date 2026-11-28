import sys, numpy as np, time, resource, onnxruntime as ort
S="/tmp/claude-0/-home-claude/56279ed2-d422-56bd-8a7a-f08c51f0b639/scratchpad/mdx/Inst_HQ_3.onnx"
mode=sys.argv[1]
so=ort.SessionOptions(); so.intra_op_num_threads=2
if mode in("noarena","noarena_nopattern"): so.enable_cpu_mem_arena=False
if mode in("nopattern","noarena_nopattern"): so.enable_mem_pattern=False
if mode=="seq": so.execution_mode=ort.ExecutionMode.ORT_SEQUENTIAL
sess=ort.InferenceSession(S,so,providers=["CPUExecutionProvider"])
x=(np.random.randn(1,4,3072,256)*0.1).astype(np.float32)
ts=[]
for i in range(4):
    t0=time.time(); sess.run(None,{"input":x}); ts.append(time.time()-t0)
print("%-20s tiempos %s  RAM pico %.0f MB"%(mode,[round(t,2) for t in ts],resource.getrusage(resource.RUSAGE_SELF).ru_maxrss/1024))
