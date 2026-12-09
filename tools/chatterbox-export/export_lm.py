import os
SPACE = os.environ['CB_SPACE_SRC']; CKPT = os.environ['CB_CKPT']; OUT = os.environ['CB_OUT']; REF = os.environ['CB_REF']; OCS = os.environ.get('CB_OCS', '')
import sys, torch, torch.nn as nn, torch.nn.functional as F, time
sys.path.insert(0,SPACE)
import perth; perth.PerthImplicitWatermarker=perth.DummyWatermarker
from chatterbox.tts import ChatterboxTTS
m = ChatterboxTTS.from_local(CKPT,'cpu',t3_filename='t3_es_mx_latam.safetensors',s3gen_filename='s3gen_v3.pt')
t3 = m.t3.eval(); L = t3.tfmr
del m.s3gen, m.ve; import gc; gc.collect()  # menos memoria (runners de 7 GB)
NL, H, D = 30, 16, 64

class LM(nn.Module):
    def __init__(s):
        super().__init__()
        s.layers = L.layers; s.norm = L.norm; s.head = t3.speech_head
        s.register_buffer('inv_freq', L.rotary_emb.inv_freq.clone().float())
        s.scale = getattr(L.rotary_emb,'attention_scaling',1.0)
    def forward(s, inputs_embeds, *past):
        B, S, _ = inputs_embeds.shape
        P = past[0].shape[2]
        pos = torch.arange(S, dtype=torch.float32) + P
        fr = pos[:, None] * s.inv_freq[None, :]
        emb = torch.cat([fr, fr], -1)
        cos = (emb.cos()*s.scale)[None, None]; sin = (emb.sin()*s.scale)[None, None]
        def rot(x):
            x1, x2 = x[..., :D//2], x[..., D//2:]
            return torch.cat([-x2, x1], -1)
        qpos = torch.arange(S) + P; kpos = torch.arange(P + S)
        mask = torch.where(kpos[None, :] > qpos[:, None], torch.tensor(float('-inf')), torch.tensor(0.0))
        h = inputs_embeds; pres = []
        for i, ly in enumerate(s.layers):
            a = ly.self_attn; x = ly.input_layernorm(h)
            q = a.q_proj(x).view(B, S, H, D).transpose(1, 2)
            k = a.k_proj(x).view(B, S, H, D).transpose(1, 2)
            v = a.v_proj(x).view(B, S, H, D).transpose(1, 2)
            q = q*cos + rot(q)*sin; k = k*cos + rot(k)*sin
            k = torch.cat([past[2*i], k], 2); v = torch.cat([past[2*i+1], v], 2)
            pres += [k, v]
            att = torch.softmax((q @ k.transpose(-1, -2)) / (D ** 0.5) + mask, -1) @ v
            h = h + a.o_proj(att.transpose(1, 2).reshape(B, S, H*D))
            h = h + ly.mlp(ly.post_attention_layernorm(h))
        logits = s.head(s.norm(h[:, -1:, :]))
        return (logits[:, 0, :], *pres)

lm = LM().eval()
# check vs HF
with torch.no_grad():
    x = torch.randn(2, 40, 1024)*0.05
    ref = t3.speech_head(L(inputs_embeds=x).last_hidden_state)[:, -1]
    empty = [torch.zeros(2, H, 0, D) for _ in range(2*NL)]
    out = lm(x, *empty)
    print('prefill maxdiff', (out[0]-ref).abs().max().item())
    # incremental: 39 prefill + 1 step
    o1 = lm(x[:, :39], *empty)
    o2 = lm(x[:, 39:], *o1[1:])
    print('step maxdiff', (o2[0]-ref).abs().max().item())
names_in = ['inputs_embeds'] + [f'past.{i}.{kv}' for i in range(NL) for kv in ('key','value')]
names_out = ['logits'] + [f'present.{i}.{kv}' for i in range(NL) for kv in ('key','value')]
dyn = {'inputs_embeds': {0:'batch',1:'seq'}, 'logits': {0:'batch'}}
for n in names_in[1:]: dyn[n] = {0:'batch',2:'past'}
for n in names_out[1:]: dyn[n] = {0:'batch',2:'total'}
past = [torch.zeros(2, H, 3, D) for _ in range(2*NL)]
t=time.time()
torch.onnx.export(lm, (torch.randn(2, 5, 1024), *past), OUT + '/t3_lm.onnx', input_names=names_in, output_names=names_out,
    dynamic_axes=dyn, opset_version=17, dynamo=False, external_data=True)
print('export', time.time()-t)
