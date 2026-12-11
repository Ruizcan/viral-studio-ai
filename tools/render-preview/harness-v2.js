// Arnés WebGL2 del motor v2: ejecuta las MISMAS pasadas que ProjectRenderer.kt (Android) con
// los MISMOS shaders (app/src/main/assets/shaders/v2) sobre los FrameScene evaluados por el
// motor Kotlin (ProjectHarnessExportTest). Sirve para verificar el render sin GPU ni emulador.
/* global window, document */
window.setupV2 = function (shaders, data, W, H) {
  const canvas = document.createElement('canvas');
  canvas.width = W; canvas.height = H;
  document.body.appendChild(canvas);
  const gl = canvas.getContext('webgl2', { antialias: false, preserveDrawingBuffer: true, depth: true, alpha: false });
  if (!gl) throw new Error('WebGL2 no disponible');
  const Q = data.quality;
  const SW = Math.round(W * Q.renderScale / 2) * 2, SH = Math.round(H * Q.renderScale / 2) * 2;

  // ---- shaders (mismo preprocesado que ShaderSource.kt)
  function pre(name, defines) {
    const lines = shaders[name].split('\n');
    const out = [];
    lines.forEach((l, i) => {
      const m = l.match(/^\s*#include\s+"([^"]+)"/);
      out.push(m ? shaders[m[1]] : l);
      if (i === 0) defines.forEach((d) => out.push('#define ' + d));
    });
    return out.join('\n');
  }
  function program(vs, fs, defines = []) {
    const mk = (type, src, n) => {
      const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(n + ': ' + gl.getShaderInfoLog(s));
      return s;
    };
    const p = gl.createProgram();
    gl.attachShader(p, mk(gl.VERTEX_SHADER, pre(vs, defines), vs)); gl.attachShader(p, mk(gl.FRAGMENT_SHADER, pre(fs, []), fs));
    gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
    const loc = {};
    const L = (n) => (n in loc ? loc[n] : (loc[n] = gl.getUniformLocation(p, n)));
    return {
      use: () => gl.useProgram(p),
      f1: (n, v) => gl.uniform1f(L(n), v), i1: (n, v) => gl.uniform1i(L(n), v),
      f2: (n, x, y) => gl.uniform2f(L(n), x, y), f3: (n, v) => gl.uniform3f(L(n), v[0], v[1], v[2]),
      f4: (n, v) => gl.uniform4f(L(n), v[0], v[1], v[2], v[3]),
      f3v: (n, v) => gl.uniform3fv(L(n), v), f4v: (n, v) => gl.uniform4fv(L(n), v),
      m4: (n, m) => gl.uniformMatrix4fv(L(n), false, m), m3: (n, m) => gl.uniformMatrix3fv(L(n), false, m),
      m4v: (n, m) => gl.uniformMatrix4fv(L(n), false, m),
    };
  }
  const P = {
    std: program('std.vert', 'std.frag'), stdSkin: program('std.vert', 'std.frag', ['SKINNED']), stdInst: program('std.vert', 'std.frag', ['INSTANCED']),
    depth: program('std.vert', 'depth.frag'), depthSkin: program('std.vert', 'depth.frag', ['SKINNED']), depthInst: program('std.vert', 'depth.frag', ['INSTANCED']),
    atmo: program('std.vert', 'atmo.frag'), env: program('fullscreen.vert', 'env.frag'), part: program('particles.vert', 'particles.frag'),
    bake: program('fullscreen.vert', 'bake.frag'), bright: program('fullscreen.vert', 'bright.frag'), blur: program('fullscreen.vert', 'blur.frag'),
    comp: program('fullscreen.vert', 'composite.frag'), trans: program('fullscreen.vert', 'transition.frag'), blit: program('fullscreen.vert', 'blit.frag'),
    text: program('text.vert', 'text.frag'),
  };

  // ---- recursos
  const b64 = (s, T) => { const bin = atob(s); const u = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) u[i] = bin.charCodeAt(i); return new T(u.buffer); };
  const quad = gl.createVertexArray(); gl.bindVertexArray(quad);
  const qb = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, qb); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
  gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 8, 0); gl.bindVertexArray(null);
  const drawQuad = () => { gl.bindVertexArray(quad); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); gl.bindVertexArray(null); };

  const meshes = {};
  function mesh(key) {
    if (meshes[key]) return meshes[key];
    const d = data.meshes[key];
    const v = b64(d.v, Float32Array), idx = b64(d.i, Uint32Array);
    const stride = d.skinned ? 16 : 8;
    const vbo = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, vbo); gl.bufferData(gl.ARRAY_BUFFER, v, gl.STATIC_DRAW);
    const ibo = gl.createBuffer(); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ibo); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, idx, gl.STATIC_DRAW);
    const mkVao = (inst) => {
      const vao = gl.createVertexArray(); gl.bindVertexArray(vao);
      gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
      const attr = (loc, n, off) => { gl.enableVertexAttribArray(loc); gl.vertexAttribPointer(loc, n, gl.FLOAT, false, stride * 4, off * 4); };
      attr(0, 3, 0); attr(1, 3, 3); attr(2, 2, 6);
      if (d.skinned) { attr(3, 4, 8); attr(4, 4, 12); }
      gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ibo);
      let ib = null;
      if (inst) {
        ib = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, ib);
        for (let c = 0; c < 4; c++) { gl.enableVertexAttribArray(5 + c); gl.vertexAttribPointer(5 + c, 4, gl.FLOAT, false, 64, c * 16); gl.vertexAttribDivisor(5 + c, 1); }
      }
      gl.bindVertexArray(null);
      return { vao, ib };
    };
    const m = { count: idx.length, skinned: d.skinned, plain: mkVao(false), inst: null, mkVao };
    meshes[key] = m;
    return m;
  }
  const chk = (w) => { if (window.V2_DEBUG) { const e = gl.getError(); if (e) throw new Error('WebGL 0x' + e.toString(16) + ' en ' + w); } };
  window.chk = chk;
  function drawMesh(m, instances) {
    if (instances) {
      if (!m.inst) m.inst = m.mkVao(true);
      gl.bindVertexArray(m.inst.vao);
      gl.bindBuffer(gl.ARRAY_BUFFER, m.inst.ib); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(instances), gl.DYNAMIC_DRAW);
      gl.drawElementsInstanced(gl.TRIANGLES, m.count, gl.UNSIGNED_INT, 0, instances.length / 16);
    } else {
      gl.bindVertexArray(m.plain.vao);
      gl.drawElements(gl.TRIANGLES, m.count, gl.UNSIGNED_INT, 0);
    }
    chk('drawMesh ' + gl.getParameter(gl.FRAMEBUFFER_BINDING) + ' inst=' + !!instances + ' skin=' + m.skinned);
    gl.bindVertexArray(null);
  }
  const particleBufs = {};
  function particles(key) {
    if (particleBufs[key]) return particleBufs[key];
    const v = b64(data.particles[key], Float32Array);
    const vao = gl.createVertexArray(); gl.bindVertexArray(vao);
    const vbo = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, vbo); gl.bufferData(gl.ARRAY_BUFFER, v, gl.STATIC_DRAW);
    gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 32, 0);
    gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, gl.FLOAT, false, 32, 12);
    gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 2, gl.FLOAT, false, 32, 24);
    gl.bindVertexArray(null);
    return (particleBufs[key] = { vao, count: v.length / 8 });
  }

  function texture2D(w, h, opts = {}) {
    const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t);
    gl.texStorage2D(gl.TEXTURE_2D, opts.levels || 1, opts.format || gl.RGBA8, w, h);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, opts.min || gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, opts.wrapS || gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, opts.wrapT || gl.CLAMP_TO_EDGE);
    return t;
  }
  function target(w, h, depth) {
    const tex = texture2D(w, h);
    const fb = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, fb);
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, tex, 0);
    if (depth) { const rb = gl.createRenderbuffer(); gl.bindRenderbuffer(gl.RENDERBUFFER, rb); gl.renderbufferStorage(gl.RENDERBUFFER, gl.DEPTH_COMPONENT24, w, h); gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.RENDERBUFFER, rb); }
    gl.bindFramebuffer(gl.FRAMEBUFFER, null);
    return { fb, tex, w, h };
  }

  // Texturas procedurales horneadas en GPU (bake.frag), una vez por tipo.
  const SPHERE_KINDS = new Set([0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 23, 24]);
  const baked = {};
  function bakedTex(kind) {
    if (baked[kind]) return baked[kind];
    const sph = SPHERE_KINDS.has(kind);
    const w = sph ? Q.bakeSize : Q.bakeSize / 2, h = sph ? Q.bakeSize / 2 : Q.bakeSize / 2;
    const levels = Math.floor(Math.log2(Math.max(w, h))) + 1;
    const t = texture2D(w, h, { levels, min: gl.LINEAR_MIPMAP_LINEAR, wrapS: gl.REPEAT, wrapT: sph ? gl.CLAMP_TO_EDGE : gl.REPEAT });
    const fb = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, fb);
    gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0);
    gl.viewport(0, 0, w, h); gl.disable(gl.BLEND); gl.disable(gl.DEPTH_TEST);
    P.bake.use(); P.bake.i1('uKind', kind); P.bake.f1('uSeed', 0.0); drawQuad();
    gl.bindTexture(gl.TEXTURE_2D, t); gl.generateMipmap(gl.TEXTURE_2D);
    gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.deleteFramebuffer(fb);
    return (baked[kind] = t);
  }
  const white = texture2D(1, 1); gl.bindTexture(gl.TEXTURE_2D, white); gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, new Uint8Array([255, 255, 255, 255]));

  // Sombras: textura de profundidad con comparación (PCF por hardware)
  const shadowTex = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, shadowTex);
  gl.texStorage2D(gl.TEXTURE_2D, 1, gl.DEPTH_COMPONENT24, Q.shadowSize, Q.shadowSize);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_COMPARE_MODE, gl.COMPARE_REF_TO_TEXTURE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_COMPARE_FUNC, gl.LEQUAL);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  const shadowFb = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, shadowFb);
  gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.TEXTURE_2D, shadowTex, 0);
  gl.bindFramebuffer(gl.FRAMEBUFFER, null);

  // Escena: MSAA (renderbuffers) + resolución a textura
  const samples = Math.min(Q.msaa, gl.getParameter(gl.MAX_SAMPLES));
  let msFb = null;
  if (samples > 1) {
    msFb = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, msFb);
    const c = gl.createRenderbuffer(); gl.bindRenderbuffer(gl.RENDERBUFFER, c); gl.renderbufferStorageMultisample(gl.RENDERBUFFER, samples, gl.RGBA8, SW, SH);
    gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.RENDERBUFFER, c);
    const d = gl.createRenderbuffer(); gl.bindRenderbuffer(gl.RENDERBUFFER, d); gl.renderbufferStorageMultisample(gl.RENDERBUFFER, samples, gl.DEPTH_COMPONENT24, SW, SH);
    gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.RENDERBUFFER, d);
    gl.bindFramebuffer(gl.FRAMEBUFFER, null);
  }
  const sceneRT = target(SW, SH, samples <= 1);
  const halfA = target(SW / 2, SH / 2), halfB = target(SW / 2, SH / 2);
  const qW = Math.max(2, Math.round(SW / 4)), qH = Math.max(2, Math.round(SH / 4));
  const quartA = target(qW, qH), quartB = target(qW, qH);
  const outA = target(W, H), outB = target(W, H);

  // ---- textos (Canvas 2D; en Android: StaticLayout con los mismos parámetros)
  const textCache = {};
  function rgba(c, a = 1) { return `rgba(${Math.round(c[0] * 255)},${Math.round(c[1] * 255)},${Math.round(c[2] * 255)},${(c[3] === undefined ? 1 : c[3]) * a})`; }
  function wrap(ctx, text, maxW) {
    const words = text.split(/\s+/); const lines = []; let line = '';
    for (const w of words) { const t = line ? line + ' ' + w : w; if (ctx.measureText(t).width > maxW && line) { lines.push(line); line = w; } else line = t; }
    if (line) lines.push(line);
    return lines;
  }
  function textTexture(look) {
    const key = JSON.stringify(look);
    if (textCache[key]) return textCache[key];
    const REF = 1080; const maxW = REF * look.maxWidth;
    const c = document.createElement('canvas'); const ctx = c.getContext('2d');
    const font = (size, bold) => `${bold ? 'bold ' : ''}${size}px sans-serif`;
    ctx.font = font(look.sizePx, look.bold); ctx.letterSpacing = (look.letterSpacing * look.sizePx) + 'px';
    const lines = wrap(ctx, look.text, maxW);
    ctx.font = font(look.subtitleSizePx, false);
    const sub = look.subtitle ? wrap(ctx, look.subtitle, maxW) : [];
    const lh = look.sizePx * 1.15, slh = look.subtitleSizePx * 1.2;
    const padX = look.box ? look.sizePx * 0.5 : 24, padY = look.box ? look.sizePx * 0.32 : 20;
    const textH = lines.length * lh + (sub.length ? sub.length * slh + look.sizePx * 0.25 : 0);
    c.width = REF; c.height = Math.ceil(textH + padY * 2 + 16);
    ctx.textBaseline = 'top';
    const align = look.align === 1 ? 'left' : look.align === 2 ? 'right' : 'center';
    ctx.textAlign = align;
    const x = align === 'left' ? (REF - maxW) / 2 : align === 'right' ? (REF + maxW) / 2 : REF / 2;
    if (look.box) {
      ctx.font = font(look.sizePx, look.bold); ctx.letterSpacing = (look.letterSpacing * look.sizePx) + 'px';
      let bw = 0; lines.forEach((l) => { bw = Math.max(bw, ctx.measureText(l).width); });
      ctx.font = font(look.subtitleSizePx, false); sub.forEach((l) => { bw = Math.max(bw, ctx.measureText(l).width); });
      const bx = align === 'left' ? x - padX : align === 'right' ? x - bw - padX : REF / 2 - bw / 2 - padX;
      ctx.fillStyle = rgba(look.box); ctx.beginPath(); ctx.roundRect(bx, 8, bw + padX * 2, textH + padY * 2, look.sizePx * 0.35); ctx.fill();
    }
    let y = 8 + padY;
    // Dos pasadas con sombra difusa (halo legible sobre fondos claros) + pasada limpia.
    const passes = look.shadow ? 3 : 1;
    const y0 = y;
    for (let k = 0; k < passes; k++) {
      const last = k === passes - 1;
      if (look.shadow) { ctx.shadowColor = last ? 'rgba(0,0,0,0)' : 'rgba(0,0,0,0.85)'; ctx.shadowBlur = look.sizePx * (k === 0 ? 0.45 : 0.15); ctx.shadowOffsetY = look.sizePx * 0.04; }
      y = y0;
      ctx.font = font(look.sizePx, look.bold); ctx.letterSpacing = (look.letterSpacing * look.sizePx) + 'px'; ctx.fillStyle = rgba(look.color);
      lines.forEach((l) => { ctx.fillText(l, x, y); y += lh; });
      if (sub.length) { y += look.sizePx * 0.25; ctx.font = font(look.subtitleSizePx, false); ctx.letterSpacing = '0px'; ctx.fillStyle = rgba(look.accent); sub.forEach((l) => { ctx.fillText(l, x, y); y += slh; }); }
    }
    const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, c);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    return (textCache[key] = { tex: t, w: c.width, h: c.height });
  }

  // ---- pasadas
  const texAlphaMode = (k) => (k === 0 ? 1 : (k === 25 || k === 24 || k === 35) ? 2 : 0);
  const texColored = (k) => (k >= 0 && k <= 9 ? 1 : 0);
  function normalMat(m) {
    const a = m[0], b = m[4], c = m[8], d = m[1], e = m[5], f = m[9], g = m[2], h = m[6], i = m[10];
    const A = e * i - f * h, B = -(d * i - f * g), C = d * h - e * g;
    const det = a * A + b * B + c * C; const inv = Math.abs(det) < 1e-12 ? 0 : 1 / det;
    return [A * inv, -(b * i - c * h) * inv, (b * f - c * e) * inv, B * inv, (a * i - c * g) * inv, -(a * f - c * d) * inv, C * inv, -(a * h - b * g) * inv, (a * e - b * d) * inv];
  }
  // ---- motion graphics: mismas reglas que render/OverlayRasterizer.kt (Android Canvas)
  const ovCanvas = document.createElement('canvas'); const ovCtx = ovCanvas.getContext('2d');
  const ovTex = gl.createTexture();
  const dv = (v, d) => (v === undefined || v === null ? d : v);
  function argbCss(c, a) {
    c = c >>> 0; const al = ((c >>> 24) / 255) * a;
    return `rgba(${(c >>> 16) & 255},${(c >>> 8) & 255},${c & 255},${Math.max(0, Math.min(1, al))})`;
  }
  function drawOverlay(ops, w, h) {
    ovCanvas.width = w; ovCanvas.height = h;
    const c = ovCtx; c.clearRect(0, 0, w, h); c.save(); c.scale(w / 1080, h / 1920);
    c.lineCap = 'round'; c.lineJoin = 'round';
    for (const op of ops) {
      const alpha = dv(op.alpha, 1);
      const fill = dv(op.fill, 0), stroke = dv(op.stroke, 0), sw = dv(op.sw, 0);
      const x = dv(op.x, 0), y = dv(op.y, 0), ww = dv(op.w, 0), hh = dv(op.h, 0), r = dv(op.r, 0);
      switch (op.op) {
        case 0: c.beginPath(); c.roundRect(x, y, ww, hh, Math.min(r, ww / 2, hh / 2));
          if (fill) { c.fillStyle = argbCss(fill, alpha); c.fill(); }
          if (stroke && sw > 0) { c.setLineDash([]); c.strokeStyle = argbCss(stroke, alpha); c.lineWidth = sw; c.stroke(); }
          break;
        case 6: c.beginPath(); c.arc(x, y, r, 0, Math.PI * 2);
          if (fill) { c.fillStyle = argbCss(fill, alpha); c.fill(); }
          if (stroke && sw > 0) { c.setLineDash([]); c.strokeStyle = argbCss(stroke, alpha); c.lineWidth = sw; c.stroke(); }
          break;
        case 2: { const a0 = dv(op.a0, 0), a1 = dv(op.a1, 0); if (!a1) break;
          c.beginPath(); c.arc(x, y, r, a0 * Math.PI / 180, (a0 + a1) * Math.PI / 180, a1 < 0);
          c.setLineDash([]); c.strokeStyle = argbCss(stroke, alpha); c.lineWidth = sw; c.stroke(); break; }
        case 1: { const p = op.pts; if (!p || p.length < 4) break;
          c.beginPath(); c.moveTo(p[0], p[1]); for (let i = 2; i < p.length; i += 2) c.lineTo(p[i], p[i + 1]);
          const dash = dv(op.dash, 0); c.setLineDash(dash > 0 ? [dash, dash * 0.8] : []);
          c.strokeStyle = argbCss(stroke, alpha); c.lineWidth = sw; c.stroke(); c.setLineDash([]);
          const ar = dv(op.arrow, 0);
          if (ar > 0) { const n = p.length; const ang = Math.atan2(p[n - 1] - p[n - 3], p[n - 2] - p[n - 4]);
            c.beginPath(); c.moveTo(p[n - 2] + Math.cos(ang) * ar * 0.5, p[n - 1] + Math.sin(ang) * ar * 0.5);
            c.lineTo(p[n - 2] + Math.cos(ang + 2.5) * ar, p[n - 1] + Math.sin(ang + 2.5) * ar);
            c.lineTo(p[n - 2] + Math.cos(ang - 2.5) * ar, p[n - 1] + Math.sin(ang - 2.5) * ar); c.closePath();
            c.fillStyle = argbCss(stroke, alpha); c.fill(); }
          break; }
        case 4: c.save(); c.beginPath(); c.rect(x, y, ww, hh); c.clip(); break;
        case 5: c.restore(); break;
        case 3: drawRuns(c, op); break;
      }
    }
    c.restore();
    gl.bindTexture(gl.TEXTURE_2D, ovTex);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, ovCanvas);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  }
  function drawRuns(c, op) {
    const runs = op.runs || []; if (!runs.length) return;
    const size = op.size, bold = dv(op.bold, true), spacing = dv(op.spacing, 0), maxW = op.maxW, align = dv(op.align, 0), alpha0 = dv(op.alpha, 1);
    const font = (s) => `${bold ? 'bold ' : ''}${s}px sans-serif`;
    const setF = (s) => { c.font = font(s); c.letterSpacing = (spacing * s) + 'px'; };
    setF(size); const space = c.measureText(' ').width;
    const lines = []; let cur = [], curW = 0;
    for (const r of runs) { setF(size * dv(r.s, 1)); const w = c.measureText(r.t).width;
      if (cur.length && curW + space + w > maxW) { lines.push(cur); cur = []; curW = 0; }
      curW += (cur.length ? space : 0) + w; cur.push([r, w]); }
    if (cur.length) lines.push(cur);
    const lh = size * 1.18; let top = dv(op.y, 0) - lines.length * lh / 2;
    c.textAlign = 'left'; c.textBaseline = 'alphabetic';
    for (const line of lines) {
      const lw = line.reduce((a, [, w]) => a + w, 0) + space * (line.length - 1);
      let x = align === 1 ? op.x : align === 2 ? op.x - lw : dv(op.x, 0) - lw / 2;
      const base = top + lh * 0.8;
      for (const [r, w] of line) {
        const al = alpha0 * dv(r.a, 1), s = dv(r.s, 1);
        if (al > 0.003) {
          setF(size * s); const yy = base + dv(r.dy, 0);
          if (dv(r.bg, 0)) { const pad = size * 0.12; c.beginPath(); c.roundRect(x - pad, yy - size * s * 0.86, w + pad * 2, size * s * 1.1, size * 0.18); c.fillStyle = argbCss(r.bg, al); c.fill(); }
          const boxed = !!dv(r.bg, 0);
          if (op.shadow && !boxed) { c.shadowColor = argbCss(0xB3000000, al); c.shadowBlur = size * 0.25; c.shadowOffsetY = size * 0.05; c.fillStyle = argbCss(0xB3000000, al); c.fillText(r.t, x, yy); c.shadowColor = 'rgba(0,0,0,0)'; c.shadowBlur = 0; c.shadowOffsetY = 0; }
          if (dv(op.outline, 0) && dv(op.ow, 0) > 0 && !boxed) { c.lineWidth = op.ow * 2; c.strokeStyle = argbCss(op.outline, al); c.strokeText(r.t, x, yy); }
          c.fillStyle = argbCss(r.c, al); c.fillText(r.t, x, yy);
        }
        x += w + space;
      }
      top += lh;
    }
  }

  const isTransparent = (d) => d.material.opacity < 0.999 || texAlphaMode(d.material.texture) === 2;

  function setStd(p, sf, d, shadowOn) {
    const m = d.material, cam = sf.camera, L = sf.lights;
    p.m4('uModel', d.model); p.m3('uNormalMat', normalMat(d.model)); p.m4('uViewProj', cam.viewProj);
    p.m4('uLightViewProj', sf.shadow ? sf.shadow.lightViewProj : new Float32Array(16));
    p.f3('uCamPos', cam.position); p.f4('uColor', m.color); p.f1('uMetallic', m.metallic); p.f1('uRoughness', m.roughness);
    p.f3('uEmissive', m.emissive); p.i1('uUnlit', m.unlit ? 1 : 0);
    const hasTex = m.texture >= 0;
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, hasTex ? bakedTex(m.texture) : white);
    p.i1('uTex', 0); p.i1('uHasTex', hasTex ? 1 : 0); p.i1('uTexAlpha', hasTex ? texAlphaMode(m.texture) : 0);
    p.i1('uTexColored', texColored(m.texture)); p.f1('uTexScale', m.textureScale);
    gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, m.clouds > 0 ? bakedTex(24) : white);
    p.i1('uClouds', 1); p.f1('uCloudAmount', m.clouds); p.f1('uCloudShift', m.cloudShift);
    p.f1('uRim', m.rim); p.f3('uRimColor', m.rimColor);
    p.i1('uDirCount', L.dirCount);
    const dd = [], dc = []; for (let i = 0; i < 2; i++) { dd.push(L.dirs[i * 6], L.dirs[i * 6 + 1], L.dirs[i * 6 + 2]); dc.push(L.dirs[i * 6 + 3], L.dirs[i * 6 + 4], L.dirs[i * 6 + 5]); }
    p.f3v('uDirDir', dd); p.f3v('uDirColor', dc);
    p.i1('uPointCount', L.pointCount);
    const pp = [], pc = []; for (let i = 0; i < 4; i++) { pp.push(L.points[i * 8], L.points[i * 8 + 1], L.points[i * 8 + 2], L.points[i * 8 + 3]); pc.push(L.points[i * 8 + 4], L.points[i * 8 + 5], L.points[i * 8 + 6]); }
    p.f4v('uPointPos', pp); p.f3v('uPointColor', pc);
    p.f3('uSky', L.sky); p.f3('uGround', L.ground);
    gl.activeTexture(gl.TEXTURE2); gl.bindTexture(gl.TEXTURE_2D, shadowTex);
    p.i1('uShadowMap', 2); p.i1('uShadowOn', shadowOn ? 1 : 0); p.f1('uShadowTexel', 1 / Q.shadowSize); p.i1('uPcf', Q.pcf);
    p.f3('uFogColor', sf.env.fogColor); p.f1('uFogDensity', sf.env.fogDensity); p.f1('uExposure', 1.0);
    p.f1('uFocus', cam.focus); p.f1('uAperture', cam.aperture); p.f1('uOpacity', m.opacity);
    p.i1('uTransparent', isTransparent(d) ? 1 : 0); p.i1('uDoubleSided', m.doubleSided ? 1 : 0);
    if (d.joints) p.m4v('uJoints', d.joints);
  }
  const progFor = (d, base) => (d.instances ? base.inst : d.skinned ? base.skin : base.plain);
  const STD = { plain: P.std, skin: P.stdSkin, inst: P.stdInst }, DEPTH = { plain: P.depth, skin: P.depthSkin, inst: P.depthInst };

  function renderScene(sf, frame, out) {
    // 0) hornear antes de enlazar FBO (el horneado cambia FBO y viewport)
    for (const d of sf.draws) { if (d.material.texture >= 0) bakedTex(d.material.texture); if (d.material.clouds > 0) bakedTex(24); }
    // 1) sombras
    const shadowOn = !!sf.shadow;
    if (shadowOn) {
      gl.bindFramebuffer(gl.FRAMEBUFFER, shadowFb); gl.viewport(0, 0, Q.shadowSize, Q.shadowSize);
      gl.clear(gl.DEPTH_BUFFER_BIT); gl.enable(gl.DEPTH_TEST); gl.depthMask(true); gl.disable(gl.BLEND); gl.disable(gl.CULL_FACE);
      for (const d of sf.draws) {
        if (!d.castShadow || isTransparent(d)) continue;
        const p = progFor(d, DEPTH); p.use();
        p.m4('uModel', d.model); p.m3('uNormalMat', normalMat(d.model)); p.m4('uViewProj', sf.shadow.lightViewProj); p.m4('uLightViewProj', sf.shadow.lightViewProj);
        if (d.joints) p.m4v('uJoints', d.joints);
        drawMesh(mesh(d.mesh), d.instances);
      }
    }
    // 2) escena
    gl.bindFramebuffer(gl.FRAMEBUFFER, msFb || sceneRT.fb); gl.viewport(0, 0, SW, SH);
    gl.clearColor(0, 0, 0, 0); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    gl.disable(gl.DEPTH_TEST); gl.disable(gl.BLEND); gl.disable(gl.CULL_FACE);
    const e = sf.env; const pe = P.env; pe.use();
    pe.m4('uInvViewProj', sf.camera.invViewProj); pe.i1('uType', e.type); pe.f3('uTop', e.top); pe.f3('uBottom', e.bottom); pe.f3('uHorizon', e.horizon);
    pe.f1('uStars', e.stars); pe.f1('uNebula', e.nebula); pe.f3('uNebulaColor', e.nebulaColor); pe.f1('uSeed', e.seed); pe.f3('uSunDir', e.sunDir);
    pe.i1('uHasImage', 0); pe.f1('uImageAspect', 1); pe.f1('uScreenAspect', W / H); pe.f1('uAperture', sf.camera.aperture);
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, white); pe.i1('uImage', 0);
    drawQuad(); chk('env');
    gl.enable(gl.DEPTH_TEST); gl.depthMask(true); gl.depthFunc(gl.LEQUAL);
    const transparent = [];
    for (const d of sf.draws) {
      if (isTransparent(d)) { transparent.push(d); continue; }
      if (d.material.doubleSided) gl.disable(gl.CULL_FACE); else { gl.enable(gl.CULL_FACE); gl.cullFace(gl.BACK); }
      const p = progFor(d, STD); p.use(); setStd(p, sf, d, shadowOn);
      drawMesh(mesh(d.mesh), d.instances);
    }
    // halos atmosféricos (aditivos, caras traseras)
    gl.enable(gl.BLEND); gl.blendFuncSeparate(gl.ONE, gl.ONE, gl.ZERO, gl.ONE); gl.depthMask(false);
    gl.enable(gl.CULL_FACE); gl.cullFace(gl.FRONT);
    for (const a of sf.atmospheres) {
      const p = P.atmo; p.use();
      p.m4('uModel', a.model); p.m3('uNormalMat', normalMat(a.model)); p.m4('uViewProj', sf.camera.viewProj); p.m4('uLightViewProj', new Float32Array(16));
      p.f3('uCamPos', sf.camera.position); p.f3('uAtmoColor', a.color); p.f1('uStrength', a.strength);
      p.i1('uHasLight', sf.lights.dirCount > 0 ? 1 : 0); p.f3('uLightDir', [sf.lights.dirs[0], sf.lights.dirs[1], sf.lights.dirs[2]]);
      drawMesh(mesh(a.mesh), null);
    }
    gl.cullFace(gl.BACK);
    // transparentes, de atrás hacia delante
    const cp = sf.camera.position;
    const dist = (d) => { const x = d.model[12] - cp[0], y = d.model[13] - cp[1], z = d.model[14] - cp[2]; return x * x + y * y + z * z; };
    transparent.sort((a, b) => dist(b) - dist(a));
    gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
    for (const d of transparent) {
      if (d.material.doubleSided) gl.disable(gl.CULL_FACE); else gl.enable(gl.CULL_FACE);
      const p = progFor(d, STD); p.use(); setStd(p, sf, d, shadowOn);
      drawMesh(mesh(d.mesh), d.instances);
    }
    // partículas
    gl.disable(gl.CULL_FACE);
    for (const pd of sf.particles) {
      const b = particles(pd.key); const p = P.part; p.use();
      if (pd.additive) gl.blendFuncSeparate(gl.ONE, gl.ONE, gl.ZERO, gl.ONE); else gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
      p.m4('uModel', pd.model); p.m4('uViewProj', sf.camera.viewProj); p.f1('uTime', pd.time); p.f1('uLifetime', pd.lifetime); p.f1('uSize', pd.size);
      p.f3('uGravity', pd.gravity.length === 3 ? pd.gravity : [0, 0, 0]); p.f1('uSwirl', pd.swirl); p.f1('uViewportH', SH); p.f1('uProjY', sf.camera.proj[5]);
      p.f3('uColor', pd.color); p.f3('uColor2', pd.color2); p.f1('uOpacity', pd.opacity); p.i1('uAdditive', pd.additive ? 1 : 0);
      gl.bindVertexArray(b.vao); gl.drawArrays(gl.POINTS, 0, b.count); gl.bindVertexArray(null); chk('particles');
    }
    gl.depthMask(true); gl.disable(gl.BLEND); gl.disable(gl.DEPTH_TEST);
    if (msFb) {
      gl.bindFramebuffer(gl.READ_FRAMEBUFFER, msFb); gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, sceneRT.fb);
      gl.blitFramebuffer(0, 0, SW, SH, 0, 0, SW, SH, gl.COLOR_BUFFER_BIT, gl.NEAREST);
      gl.bindFramebuffer(gl.READ_FRAMEBUFFER, null); gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, null);
    }
    chk('resolve');
    // 3) postproceso
    const post = sf.post;
    const dof = Q.dof && sf.camera.aperture > 0;
    const pass = (prog, dst, src, setup) => {
      gl.bindFramebuffer(gl.FRAMEBUFFER, dst.fb); gl.viewport(0, 0, dst.w, dst.h); prog.use();
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, src); prog.i1('uTex', 0); setup(prog); drawQuad();
    };
    if (dof) {
      pass(P.blur, halfA, sceneRT.tex, (p) => p.f2('uDir', 1.5 / SW, 0));
      pass(P.blur, halfB, halfA.tex, (p) => p.f2('uDir', 0, 3 / SH));
      pass(P.blur, halfA, halfB.tex, (p) => p.f2('uDir', 3 / SW, 0));
      pass(P.blur, halfB, halfA.tex, (p) => p.f2('uDir', 0, 3 / SH));
    }
    const bloom = Q.bloom && post.bloom > 0;
    if (bloom) {
      pass(P.bright, quartA, sceneRT.tex, (p) => { p.f2('uTexel', 1 / SW, 1 / SH); p.f1('uThreshold', post.bloomThreshold); });
      for (let i = 0; i < 2; i++) {
        pass(P.blur, quartB, quartA.tex, (p) => p.f2('uDir', (1 + i) / qW, 0));
        pass(P.blur, quartA, quartB.tex, (p) => p.f2('uDir', 0, (1 + i) / qH));
      }
    }
    gl.bindFramebuffer(gl.FRAMEBUFFER, out ? out.fb : null); gl.viewport(0, 0, W, H);
    const c = P.comp; c.use();
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, sceneRT.tex); c.i1('uScene', 0);
    gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, halfB.tex); c.i1('uBlurred', 1);
    gl.activeTexture(gl.TEXTURE2); gl.bindTexture(gl.TEXTURE_2D, quartA.tex); c.i1('uBloom', 2);
    c.i1('uDof', dof ? 1 : 0); c.i1('uBloomOn', bloom ? 1 : 0); c.f1('uBloomStrength', post.bloom);
    c.f1('uExposure', post.exposure); c.f1('uSaturation', post.saturation); c.f1('uContrast', post.contrast);
    c.f1('uVignette', post.vignette); c.f1('uGrain', post.grain); c.f3('uTint', post.tint); c.f1('uFrame', frame); c.f1('uAspect', W / H);
    drawQuad(); chk('composite');
    // 4) textos
    gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    for (const t of sf.texts) {
      const tt = textTexture(t.look); const p = P.text; p.use();
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, tt.tex); p.i1('uTex', 0); p.f1('uOpacity', t.opacity);
      p.f2('uHalfSize', (tt.w / 1080) * t.scale, (tt.h / 1080) * (W / H) * t.scale);
      p.f2('uCenter', t.x * 2 - 1, 1 - t.y * 2);
      drawQuad();
    }
    gl.disable(gl.BLEND);
    // 5) motion graphics
    if (sf.overlay && sf.overlay.length) {
      drawOverlay(sf.overlay, W, H);
      gl.bindFramebuffer(gl.FRAMEBUFFER, out ? out.fb : null); gl.viewport(0, 0, W, H);
      gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
      const p = P.text; p.use();
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, ovTex); p.i1('uTex', 0); p.f1('uOpacity', 1);
      p.f2('uHalfSize', 1, 1); p.f2('uCenter', 0, 0);
      drawQuad();
      gl.disable(gl.BLEND);
    }
  }

  window.renderV2 = function (i) {
    const fs = data.frames[i];
    if (fs.transition) {
      renderScene(fs.primary, fs.frame, outA);
      if (fs.secondary) renderScene(fs.secondary, fs.frame, outB);
      const tr = fs.transition; const p = P.trans;
      gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.viewport(0, 0, W, H); p.use();
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, outA.tex); p.i1('uA', 0);
      gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, fs.secondary ? outB.tex : outA.tex); p.i1('uB', 1);
      p.i1('uType', tr.type); p.f1('uProgress', tr.progress); p.f2('uDirVec', tr.dirX, tr.dirY); p.f3('uColor', tr.color); p.f2('uTexel', 1 / W, 1 / H);
      drawQuad();
    } else {
      renderScene(fs.primary, fs.frame, null);
    }
    const err = gl.getError();
    if (err) throw new Error('Error WebGL 0x' + err.toString(16) + ' en frame ' + i);
    return canvas.toDataURL('image/png');
  };
  return data.frames.length;
};
