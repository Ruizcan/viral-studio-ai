// Arnés WebGL2 que reproduce las pasadas de SceneRenderer.kt con LOS MISMOS shaders
// (app/src/main/assets/shaders) y los datos evaluados por el motor Kotlin.
// Sirve para verificar visualmente el render en CI / en un contenedor sin GPU ni emulador.
/* global window, document */
window.setupHarness = function (shaders, data, width, height) {
  const canvas = document.createElement('canvas');
  canvas.width = width; canvas.height = height;
  document.body.appendChild(canvas);
  const gl = canvas.getContext('webgl2', { antialias: false, preserveDrawingBuffer: true, depth: true, alpha: false });
  if (!gl) throw new Error('WebGL2 no disponible');
  const scene = JSON.parse(data.sceneJson);

  function program(vs, fs) {
    const mk = (type, src) => {
      const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s));
      return s;
    };
    const p = gl.createProgram();
    gl.attachShader(p, mk(gl.VERTEX_SHADER, shaders[vs])); gl.attachShader(p, mk(gl.FRAGMENT_SHADER, shaders[fs]));
    gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
    const loc = {};
    const L = (n) => (n in loc ? loc[n] : (loc[n] = gl.getUniformLocation(p, n)));
    return {
      use: () => gl.useProgram(p),
      f1: (n, v) => gl.uniform1f(L(n), v), i1: (n, v) => gl.uniform1i(L(n), v),
      f2: (n, x, y) => gl.uniform2f(L(n), x, y), f3: (n, v) => gl.uniform3f(L(n), v[0], v[1], v[2]),
      m4: (n, m) => gl.uniformMatrix4fv(L(n), false, m), m3: (n, m) => gl.uniformMatrix3fv(L(n), false, m),
    };
  }
  function mesh(verts, sizes, indices) {
    const vao = gl.createVertexArray(); gl.bindVertexArray(vao);
    const vbo = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(verts), gl.STATIC_DRAW);
    const stride = sizes.reduce((a, b) => a + b, 0); let off = 0;
    sizes.forEach((s, i) => { gl.enableVertexAttribArray(i); gl.vertexAttribPointer(i, s, gl.FLOAT, false, stride * 4, off * 4); off += s; });
    let count = verts.length / stride;
    if (indices) { const ibo = gl.createBuffer(); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ibo); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(indices), gl.STATIC_DRAW); count = indices.length; }
    gl.bindVertexArray(null);
    return { draw: (mode) => { gl.bindVertexArray(vao); if (indices) gl.drawElements(mode, count, gl.UNSIGNED_SHORT, 0); else gl.drawArrays(mode, 0, count); gl.bindVertexArray(null); } };
  }
  // Misma esfera UV que Geometry.uvSphere(128, 64)
  function sphere(seg, rings) {
    const v = [], idx = [];
    for (let r = 0; r <= rings; r++) { const th = r / rings * Math.PI; for (let s = 0; s <= seg; s++) { const ph = s / seg * 2 * Math.PI;
      v.push(Math.sin(th) * Math.sin(ph), Math.cos(th), Math.sin(th) * Math.cos(ph), s / seg, r / rings); } }
    const st = seg + 1;
    for (let r = 0; r < rings; r++) for (let s = 0; s < seg; s++) { const a = r * st + s, b = a + st; idx.push(a, b, a + 1, a + 1, b, b + 1); }
    return mesh(v, [3, 2], idx);
  }

  const P = {
    bg: program('fullscreen.vert', 'background.frag'), star: program('stars.vert', 'stars.frag'),
    planet: program('planet.vert', 'planet.frag'), atmo: program('planet.vert', 'atmosphere.frag'),
    part: program('particles.vert', 'particles.frag'), sun: program('fullscreen.vert', 'sunglow.frag'),
    vig: program('fullscreen.vert', 'vignette.frag'), title: program('title.vert', 'title.frag'),
  };
  const quad = mesh([-1, -1, 1, -1, -1, 1, 1, 1], [2]);
  const sph = sphere(128, 64);
  const starEls = scene.elements.filter((e) => e.type === 'starfield');
  const ringEls = scene.elements.filter((e) => e.type === 'particleRing');
  const planetEls = scene.elements.filter((e) => e.type === 'planet');
  const titleEls = scene.elements.filter((e) => e.type === 'title');
  const bg = scene.elements.find((e) => e.type === 'background');
  const starMeshes = data.stars.map((s) => mesh(s, [3, 3]));
  const ringMeshes = data.rings.map((r) => mesh(r, [4, 2]));
  const c3 = (c) => [c.r, c.g, c.b];

  // Títulos: aproximación con Canvas 2D del navegador (en Android se usa StaticLayout).
  const titleTex = titleEls.map((t) => {
    const W = 1080, maxW = W * 0.86, pad = 32, gap = t.subtitle ? 24 : 0;
    const c = document.createElement('canvas'); const ctx = c.getContext('2d');
    const titleH = 110, subH = t.subtitle ? 56 : 0;
    c.width = W; c.height = pad * 2 + titleH + gap + subH;
    ctx.textAlign = 'center'; ctx.textBaseline = 'top';
    ctx.shadowColor = 'rgba(0,0,0,0.8)'; ctx.shadowBlur = 18; ctx.shadowOffsetY = 4;
    ctx.fillStyle = '#fff'; ctx.font = 'bold 96px sans-serif';
    ctx.fillText(t.text.toUpperCase(), W / 2, pad, maxW);
    if (t.subtitle) { ctx.fillStyle = `rgb(${t.accent.r * 255},${t.accent.g * 255},${t.accent.b * 255})`; ctx.font = '46px sans-serif'; ctx.fillText(t.subtitle.toUpperCase(), W / 2, pad + titleH + gap, maxW); }
    const tex = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, tex);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, c);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    return { tex, w: c.width, h: c.height };
  });

  window.renderFrame = function (fi) {
    const fs = data.frames[fi];
    const aspect = width / height, res = height / 1920;
    gl.viewport(0, 0, width, height);
    gl.depthMask(true); gl.clearColor(0, 0, 0, 1); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    gl.disable(gl.CULL_FACE); gl.disable(gl.DEPTH_TEST); gl.disable(gl.BLEND);
    const e = fs.eye; const yaw = Math.atan2(e[0], e[2]); const pitch = Math.atan2(e[1], Math.hypot(e[0], e[2]));
    P.bg.use(); P.bg.f3('uTop', c3(bg.topColor)); P.bg.f3('uBottom', c3(bg.bottomColor)); P.bg.f3('uNebula', c3(bg.nebulaColor));
    P.bg.f1('uNebulaIntensity', bg.nebulaIntensity); P.bg.f1('uTime', fs.time); P.bg.f1('uSeed', bg.seed % 997); P.bg.f1('uAspect', aspect);
    P.bg.f2('uParallax', -yaw * 0.35, -pitch * 0.35); quad.draw(gl.TRIANGLE_STRIP);

    gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE); gl.depthMask(false);
    starEls.forEach((s, i) => { P.star.use(); P.star.m4('uViewProj', fs.skyViewProj); P.star.f1('uTime', fs.time); P.star.f1('uPointScale', Math.max(res, 0.35)); P.star.f1('uTwinkle', s.twinkle); starMeshes[i].draw(gl.POINTS); });

    gl.enable(gl.DEPTH_TEST); gl.depthFunc(gl.LESS); gl.depthMask(true); gl.disable(gl.BLEND); gl.enable(gl.CULL_FACE); gl.cullFace(gl.BACK);
    planetEls.forEach((p, i) => {
      const st = fs.planets[i]; const q = P.planet; q.use();
      q.m4('uModel', st.model); q.m4('uViewProj', fs.viewProj); q.m3('uNormalMat', st.normalMat); q.f1('uShellScale', 1);
      q.f3('uSunDir', fs.sunDir); q.f3('uSunColor', c3(scene.sun.color)); q.f1('uSunIntensity', scene.sun.intensity); q.f3('uCamPos', fs.eye);
      q.f1('uTime', fs.time); q.f1('uSeed', p.seed % 997); q.f1('uCloudCoverage', p.cloudCoverage); q.f1('uCityLights', p.cityLights); q.f1('uExposure', scene.exposure);
      q.f3('uOceanDeep', c3(p.oceanDeep)); q.f3('uOceanShallow', c3(p.oceanShallow)); q.f3('uLandLow', c3(p.landLow)); q.f3('uLandHigh', c3(p.landHigh)); q.f3('uAtmo', c3(p.atmosphereColor));
      sph.draw(gl.TRIANGLES);
    });

    gl.disable(gl.CULL_FACE); gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE); gl.depthMask(false);
    ringEls.forEach((r, i) => {
      const st = fs.rings[i]; if (st.opacity <= 0) return; const q = P.part; q.use();
      q.m4('uModel', st.model); q.m4('uViewProj', fs.viewProj); q.f1('uTime', fs.time); q.f1('uSizePx', r.sizePx); q.f1('uResScale', res);
      q.f1('uOpacity', st.opacity); q.f3('uColorA', c3(r.colorA)); q.f3('uColorB', c3(r.colorB)); ringMeshes[i].draw(gl.POINTS);
    });

    gl.enable(gl.CULL_FACE); gl.cullFace(gl.FRONT);
    planetEls.forEach((p, i) => {
      const st = fs.planets[i]; const shell = 1 + Math.min(Math.max(p.atmosphereThickness, 0.01), 0.3); const q = P.atmo; q.use();
      q.m4('uModel', st.model); q.m4('uViewProj', fs.viewProj); q.m3('uNormalMat', st.normalMat); q.f1('uShellScale', shell);
      q.f3('uSunDir', fs.sunDir); q.f3('uCamPos', fs.eye); q.f3('uAtmo', c3(p.atmosphereColor)); q.f1('uEdge', Math.sqrt(1 - 1 / (shell * shell))); q.f1('uIntensity', 1);
      sph.draw(gl.TRIANGLES);
    });
    gl.disable(gl.CULL_FACE); gl.disable(gl.DEPTH_TEST);

    if (fs.sunVis > 0.001 && scene.sun.glow > 0) {
      const q = P.sun; q.use(); q.f2('uSun', fs.sunNdc[0], fs.sunNdc[1]); q.f1('uAspect', aspect); q.f1('uVisibility', fs.sunVis); q.f1('uGlow', scene.sun.glow); q.f3('uColor', c3(scene.sun.color));
      quad.draw(gl.TRIANGLE_STRIP);
    }
    if (scene.vignette > 0) { gl.blendFunc(gl.ZERO, gl.SRC_COLOR); P.vig.use(); P.vig.f1('uAmount', Math.min(scene.vignette, 1)); P.vig.f1('uAspect', aspect); quad.draw(gl.TRIANGLE_STRIP); }

    gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    titleEls.forEach((t, i) => {
      const st = fs.titles[i]; if (st.opacity <= 0) return; const tt = titleTex[i]; const q = P.title; q.use();
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, tt.tex); q.i1('uTex', 0); q.f1('uOpacity', st.opacity);
      q.f2('uHalfSize', tt.w / 1080 * st.scale, tt.h * aspect / 1080 * st.scale); q.f2('uCenter', 0, t.y + st.offsetY);
      quad.draw(gl.TRIANGLE_STRIP);
    });
    gl.disable(gl.BLEND); gl.depthMask(true);
    const err = gl.getError(); if (err !== gl.NO_ERROR) throw new Error('GL error ' + err);
    return canvas.toDataURL('image/png');
  };
  return data.frames.length;
};
