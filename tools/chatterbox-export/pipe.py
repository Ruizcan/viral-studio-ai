"""Tubería de referencia en Python (ONNX + numpy) equivalente al motor Kotlin; sólo para comparar.
Uso: CB_OUT=... CB_CKPT=... python pipe.py <lm.onnx> <salida.wav> [semilla] [_int8] [pasos] [recorte_s] [voz]"""
import sys, numpy as np, onnxruntime as ort, time, resource, soundfile as sf
from tokenizers import Tokenizer
lm_path, out_wav = sys.argv[1], sys.argv[2]; seed=int(sys.argv[3]) if len(sys.argv)>3 else 0
q = sys.argv[4] if len(sys.argv)>4 else ''
STEPS = int(sys.argv[5]) if len(sys.argv)>5 else 10
TRIM = int(sys.argv[6]) if len(sys.argv)>6 else 0
import os
E=os.environ['CB_OUT']
text = "¿Sabías que tu corazón late unas cien mil veces al día? Cada latido empuja la sangre por casi cien mil kilómetros de vasos. Y lo más curioso: nunca descansa, ni siquiera mientras duermes."
def punc_norm(t):
    t=" ".join(t.split())
    if t[0].islower(): t=t[0].upper()+t[1:]
    for a,b in [("...",", "),("…",", "),(":",","),(" - ",", "),(";",", "),("—","-"),("–","-"),(" ,",","),("“",'"'),("”",'"'),("‘","'"),("’","'")]: t=t.replace(a,b)
    t=t.rstrip(" ")
    if not any(t.endswith(p) for p in ".!?-,"): t+="."
    return t
tok=Tokenizer.from_file(os.environ['CB_CKPT']+'/grapheme_mtl_merged_expanded_v1.json')
ids=[255]+tok.encode("[es]"+punc_norm(text).replace(' ','[SPACE]')).ids+[0]
T={k:v.astype(np.float16).astype(np.float32) for k,v in np.load(f'{E}/tables.npz').items()}; V=np.load(f'{E}/voice_'+(sys.argv[7] if len(sys.argv)>7 else 'es_mx_f1')+'.npz')
exag, cfgw, temp, minp, topp, rep = 0.5, 0.5, 0.8, 0.05, 1.0, 1.2
t0=time.time()
so=ort.SessionOptions(); so.intra_op_num_threads=4
lm=ort.InferenceSession(lm_path, so); load=time.time()-t0
cond=np.concatenate([V['cond'], (exag*T['emotion'])[None]],0)
te=T['text_emb'][ids]+T['text_pos'][np.arange(len(ids))]
tu=T['text_pos'][np.arange(len(ids))]
bos=T['speech_emb'][6561]+T['speech_pos'][0]
e0=np.concatenate([cond,te,bos[None],bos[None]]); e1=np.concatenate([cond,tu,bos[None],bos[None]])
x=np.stack([e0,e1]).astype(np.float32)
past={f'past.{i}.{kv}':np.zeros((2,16,0,64),np.float32) for i in range(30) for kv in ('key','value')}
rng=np.random.default_rng(seed); gen=[6561]; t1=time.time()
for i in range(1000):
    o=lm.run(None,{'inputs_embeds':x,**past})
    l=o[0][0]+cfgw*(o[0][0]-o[0][1])
    u=np.unique(gen); s=l[u]; l[u]=np.where(s<0,s*rep,s/rep)
    l=l/temp; p=np.exp(l-l.max()); p/=p.sum()
    p[p<minp*p.max()]=0
    if topp<1:
        idx=np.argsort(-p); c=np.cumsum(p[idx])/p.sum(); cut=idx[1:][c[:-1]>=topp]; p[cut]=0
    p/=p.sum(); nt=int(rng.choice(len(p),p=p)); gen.append(nt)
    if nt==6562: break
    e=(T['speech_emb'][nt]+T['speech_pos'][i+1]).astype(np.float32)
    x=np.stack([e,e])[:,None,:]
    past={f'past.{j}.{kv}':o[1+2*j+(kv=='value')] for j in range(30) for kv in ('key','value')}
lmt=time.time()-t1
sp=[t for t in gen[1:] if t<6561]
del lm
t2=time.time(); np.save(f"tok_{seed}.npy",np.array(sp))
enc=ort.InferenceSession(f'{E}/s3gen_encoder{q}.onnx', so); est=ort.InferenceSession(f'{E}/s3gen_estimator{q}.onnx', so); voc=ort.InferenceSession(f'{E}/hift.onnx', so)
pt=V['prompt_token']; pf=V['prompt_feat']
if TRIM: pt=pt[-TRIM*25:]; pf=pf[-TRIM*50:]
toks=np.concatenate([pt,np.array(sp,np.int64)])[None]
mu,spks,cond=enc.run(None,{'speech_tokens':toks,'speaker_embeddings':V['embedding'][None],'speaker_features':pf[None]})
M=mu.shape[2]; nr=np.random.default_rng(seed+7); x=nr.standard_normal((1,80,M)).astype(np.float32)
ts=1-np.cos(np.linspace(0,1,STEPS+1)*0.5*np.pi)
mask=np.ones((2,1,M),np.float32); mu2=np.concatenate([mu,np.zeros_like(mu)]); sp2=np.concatenate([spks,np.zeros_like(spks)]); c2=np.concatenate([cond,np.zeros_like(cond)])
for k in range(STEPS):
    d=est.run(None,{'x':np.concatenate([x,x]),'mask':mask,'mu':mu2,'t':np.array([ts[k],ts[k]],np.float32),'spks':sp2,'cond':c2})[0]
    x=(x+(ts[k+1]-ts[k])*(1.7*d[0:1]-0.7*d[1:2])).astype(np.float32)
feat=x[:,:,pf.shape[0]:].astype(np.float32)
w=voc.run(None,{'speech_feat':feat})[0][0]
n=480; w[:n]=0; w[n:2*n]*=(np.cos(np.linspace(np.pi,0,n))+1)/2
w=w[:max(1,len(sp)-1)*960]; dt=time.time()-t2
sf.write(out_wav,w,24000)
print(f'{lm_path.split("/")[-1]} semilla {seed}: carga {load:.1f}s, tokens {len(sp)} en {lmt:.1f}s ({len(sp)/lmt:.1f} tok/s), decodificador {dt:.1f}s, audio {len(w)/24000:.1f}s, pico {resource.getrusage(resource.RUSAGE_SELF).ru_maxrss/1024:.0f} MB')
