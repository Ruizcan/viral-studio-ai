import os
SPACE = os.environ['CB_SPACE_SRC']; CKPT = os.environ['CB_CKPT']; OUT = os.environ['CB_OUT']; REF = os.environ['CB_REF']; OCS = os.environ.get('CB_OCS', '')
import sys, torch, numpy as np, time
sys.path.insert(0,SPACE)
import perth; perth.PerthImplicitWatermarker=perth.DummyWatermarker
from chatterbox.tts import ChatterboxTTS
m = ChatterboxTTS.from_local(CKPT,'cpu',t3_filename='t3_es_mx_latam.safetensors',s3gen_filename='s3gen_v3.pt')
m.prepare_conditionals(REF + '/es_mx_f1.wav'); g=m.conds.gen
del m.t3, m.ve; import gc; gc.collect()  # sólo hace falta s3gen
sys.path.insert(0,OCS)
import chatterbox_to_onnx_conversion_script as ocs
from chatterbox_to_onnx_conversion_script import make_pad_mask
D = ocs.ConditionalDecoder(m).eval()
out=OUT
class Enc(torch.nn.Module):
    def __init__(s): super().__init__(); s.d=D
    def forward(s, speech_tokens, speaker_embeddings, speaker_features):
        tl = torch.full((1,), speech_tokens.size(1), dtype=torch.long)
        mask = (~make_pad_mask(tl)).unsqueeze(-1)
        l1, l2, mu, spks, cond = s.d.flow_forward(speech_tokens, tl, mask, speaker_embeddings, speaker_features)
        return mu.transpose(1,2).contiguous(), spks, cond
class Est(torch.nn.Module):
    def __init__(s): super().__init__(); s.d=D
    def forward(s, x, mask, mu, t, spks, cond): return s.d.cond_forward(x, mask, mu, t, spks, cond)
class Voc(torch.nn.Module):
    def __init__(s): super().__init__(); s.d=D
    def forward(s, speech_feat):
        d=s.d
        f0 = d.f0_predictor(speech_feat)
        sx = d.f0_upsamp(f0[:, None]).transpose(1, 2)
        sx, _, _ = d.m_source(sx)
        src = sx.transpose(1, 2).squeeze(1)
        spec = torch.stft(src, d.n_fft, d.hop_len, d.n_fft, window=d.stft_window, return_complex=False)
        src = torch.cat([spec[..., 0], spec[..., 1]], dim=1)
        mag, ph = d.decode(x=speech_feat, s_stft=src)
        mag = torch.clip(mag, max=1e2)
        w = d.istft(torch.cat([mag*torch.cos(ph), mag*torch.sin(ph)], dim=1))
        return w
toks = torch.cat([g['prompt_token'], torch.randint(0,6561,(1,60))],1)
with torch.no_grad():
    mu, spks, cond = Enc()(toks, g['embedding'], g['prompt_feat'])
    print('enc', mu.shape, spks.shape, cond.shape)
    torch.onnx.export(Enc(), (toks, g['embedding'], g['prompt_feat']), f'{out}/s3gen_encoder.onnx', opset_version=17, dynamo=False,
        input_names=['speech_tokens','speaker_embeddings','speaker_features'], output_names=['mu','spks','cond'],
        dynamic_axes={'speech_tokens':{1:'n'},'speaker_features':{1:'f'},'mu':{2:'m'},'cond':{2:'m'}})
    M=mu.shape[2]
    a=(torch.randn(2,80,M), torch.ones(2,1,M), torch.cat([mu,torch.zeros_like(mu)]), torch.tensor([0.1,0.1]), torch.cat([spks,torch.zeros_like(spks)]), torch.cat([cond,torch.zeros_like(cond)]))
    torch.onnx.export(Est(), a, f'{out}/s3gen_estimator.onnx', opset_version=17, dynamo=False,
        input_names=['x','mask','mu','t','spks','cond'], output_names=['dphi'],
        dynamic_axes={k:{2:'m'} for k in ['x','mask','mu','cond','dphi']})
    torch.onnx.export(Voc(), (torch.randn(1,80,120),), f'{out}/hift.onnx', opset_version=17, dynamo=False,
        input_names=['speech_feat'], output_names=['waveform'], dynamic_axes={'speech_feat':{2:'m'},'waveform':{1:'s'}})
print('ok')
