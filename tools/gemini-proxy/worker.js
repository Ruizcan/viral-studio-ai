// Servidor propio y gratuito para Gemini TTS (Cloudflare Workers, plan Free).
// Guarda la clave de Gemini FUERA del teléfono y de la APK. La app sólo conoce APP_TOKEN,
// que puedes cambiar cuando quieras.
//
// Secretos (se configuran en el panel de Cloudflare, NUNCA en este archivo):
//   GEMINI_API_KEY  clave de un proyecto de Google AI Studio SIN facturación (nivel gratuito)
//   APP_TOKEN       una contraseña larga inventada por ti (la escribes también en la app)
//
// Sólo reenvía lo imprescindible para narrar:
//   POST /v1beta/interactions  (modelos TTS permitidos, salida de audio, texto ≤ 4000 caracteres)
//   GET  /v1beta/voices        (lista de voces)
// Cualquier otra ruta o modelo se rechaza. No guarda ni registra el texto.

const MODELS = ["gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts"];
const UPSTREAM = "https://generativelanguage.googleapis.com";
const MAX_TEXT = 4000;

function json(status, obj) {
  return new Response(JSON.stringify(obj), { status, headers: { "content-type": "application/json" } });
}

function sameToken(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

function textLength(body) {
  let n = 0;
  for (const turn of body.input || []) for (const c of turn.content || []) {
    if (c.type !== "text" || typeof c.text !== "string") return -1;
    n += c.text.length;
    for (const a of c.annotations || []) if (a.type === "speech_metadata" && typeof a.style === "string") n += a.style.length;
  }
  return n;
}

export default {
  async fetch(request, env) {
    if (!env.GEMINI_API_KEY || !env.APP_TOKEN) return json(500, { error: { status: "CONFIG", message: "Faltan los secretos GEMINI_API_KEY o APP_TOKEN en el Worker." } });
    const auth = request.headers.get("authorization") || "";
    if (!sameToken(auth.replace(/^Bearer\s+/i, ""), env.APP_TOKEN)) return json(401, { error: { status: "UNAUTHENTICATED", message: "Token de la app incorrecto." } });

    const url = new URL(request.url);
    const headers = { "x-goog-api-key": env.GEMINI_API_KEY, "content-type": "application/json" };

    if (request.method === "GET" && url.pathname === "/v1beta/voices") {
      return fetch(UPSTREAM + "/v1beta/voices" + url.search, { headers });
    }
    if (request.method === "POST" && url.pathname === "/v1beta/interactions") {
      let body;
      try { body = await request.json(); } catch { return json(400, { error: { status: "INVALID_ARGUMENT", message: "JSON no válido." } }); }
      if (!MODELS.includes(body.model)) return json(400, { error: { status: "INVALID_ARGUMENT", message: "Modelo no permitido por el servidor." } });
      if (!body.response_format || body.response_format.type !== "audio") return json(400, { error: { status: "INVALID_ARGUMENT", message: "Sólo se permite salida de audio." } });
      const n = textLength(body);
      if (n < 1 || n > MAX_TEXT) return json(400, { error: { status: "INVALID_ARGUMENT", message: "Texto vacío o demasiado largo." } });
      const clean = { model: body.model, input: body.input, response_format: body.response_format, generation_config: body.generation_config };
      return fetch(UPSTREAM + "/v1beta/interactions", { method: "POST", headers, body: JSON.stringify(clean) });
    }
    return json(404, { error: { status: "NOT_FOUND", message: "Ruta no permitida." } });
  },
};
