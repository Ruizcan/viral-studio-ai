import os
SPACE = os.environ['CB_SPACE_SRC']; CKPT = os.environ['CB_CKPT']; OUT = os.environ['CB_OUT']; REF = os.environ['CB_REF']; OCS = os.environ.get('CB_OCS', '')
import sys, torch, numpy as np
sys.path.insert(0,SPACE)
import perth; perth.PerthImplicitWatermarker=perth.DummyWatermarker
from chatterbox.tts import ChatterboxTTS
m = ChatterboxTTS.from_local(CKPT,'cpu',t3_filename='t3_es_mx_latam.safetensors',s3gen_filename='s3gen_v3.pt')
out=OUT
for path,name in [(REF + '/es_mx_f1.wav','es_mx_f1'),(REF + '/es_m1.flac','es_m1')]:
    m.prepare_conditionals(path, exaggeration=0.5)
    c=m.conds.t3; g=m.conds.gen
    with torch.no_grad():
        t3=m.t3
        pe = t3.speech_emb(c.cond_prompt_speech_tokens) + t3.speech_pos_emb(c.cond_prompt_speech_tokens)
        base = torch.cat([t3.cond_enc.spkr_enc(c.speaker_emb.view(-1,256))[:,None], t3.cond_enc.perceiver(pe)],1)[0].numpy()
    np.savez(f'{out}/voice_{name}.npz', cond=base.astype(np.float32), prompt_token=g['prompt_token'][0].detach().numpy().astype(np.int64),
             prompt_feat=g['prompt_feat'][0].detach().numpy().astype(np.float32), embedding=g['embedding'][0].detach().numpy().astype(np.float32))
    print(name, base.shape, g['prompt_token'].shape, g['prompt_feat'].shape)
t3=m.t3
np.savez(f'{out}/tables.npz', text_emb=t3.text_emb.weight.detach().numpy(), text_pos=t3.text_pos_emb.emb.weight.detach().numpy(),
    speech_emb=t3.speech_emb.weight.detach().numpy(), speech_pos=t3.speech_pos_emb.emb.weight.detach().numpy(),
    emotion=t3.cond_enc.emotion_adv_fc.weight.detach().numpy()[:,0])
from onnxruntime.quantization import quantize_dynamic, QuantType
# reduce_range (pesos de 7 bits): evita la saturación int8 de x86 sin VNNI; en ARM no cambia nada.
for n in ['t3_lm', 's3gen_encoder', 's3gen_estimator']:
    quantize_dynamic(f'{out}/{n}.onnx', f'{out}/{n}_int8.onnx', weight_type=QuantType.QInt8, per_channel=True, reduce_range=True, op_types_to_quantize=['MatMul', 'Gemm'])
print('tablas y cuantización listas')
