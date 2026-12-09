import sys, torch, numpy as np
sys.path.insert(0,'/root/cb/space/chatterbox/src')
import perth; perth.PerthImplicitWatermarker=perth.DummyWatermarker
from chatterbox.tts import ChatterboxTTS
m = ChatterboxTTS.from_local('/root/cb/ckpt','cpu',t3_filename='t3_es_mx_latam.safetensors',s3gen_filename='s3gen_v3.pt')
out='/root/cb/export'
for path,name in [('/root/cb/es_mx_f1.wav','es_mx_f1'),('/root/cb/es_m1.flac','es_m1')]:
    m.prepare_conditionals(path, exaggeration=0.5)
    c=m.conds.t3; g=m.conds.gen
    with torch.no_grad():
        t3=m.t3
        pe = t3.speech_emb(c.cond_prompt_speech_tokens) + t3.speech_pos_emb(c.cond_prompt_speech_tokens)
        base = torch.cat([t3.cond_enc.spkr_enc(c.speaker_emb.view(-1,256))[:,None], t3.cond_enc.perceiver(pe)],1)[0].numpy()
    np.savez(f'{out}/voice_{name}.npz', cond=base.astype(np.float32), prompt_token=g['prompt_token'][0].detach().numpy().astype(np.int64),
             prompt_feat=g['prompt_feat'][0].detach().numpy().astype(np.float32), embedding=g['embedding'][0].detach().numpy().astype(np.float32))
    print(name, base.shape, g['prompt_token'].shape, g['prompt_feat'].shape)
