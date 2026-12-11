// Comprueba que blit_rotate.frag + setOrientationHint(90) muestran la imagen vertical derecha.
// Uso: node tools/render-preview/rotation-check.js
const { chromium } = require('playwright'); const fs = require('fs');
const sh = (f) => fs.readFileSync(require('path').join(__dirname, '../../app/src/main/assets/shaders/') + f, 'utf8');
(async () => {
  const b = await chromium.launch({ args: ['--use-angle=swiftshader','--enable-unsafe-swiftshader'] });
  const p = await b.newPage();
  const res = await p.evaluate(([vs, fs]) => {
    // Imagen vertical 108x192: cuadrante superior-izquierdo rojo, inferior-derecho azul.
    const src = document.createElement('canvas'); src.width = 108; src.height = 192;
    const c = src.getContext('2d'); c.fillStyle = '#000'; c.fillRect(0,0,108,192);
    c.fillStyle = '#f00'; c.fillRect(0,0,30,30); c.fillStyle = '#00f'; c.fillRect(78,162,30,30);
    const cv = document.createElement('canvas'); cv.width = 192; cv.height = 108;
    const gl = cv.getContext('webgl2', { preserveDrawingBuffer: true });
    const mk = (t, s) => { const o = gl.createShader(t); gl.shaderSource(o, s); gl.compileShader(o); if (!gl.getShaderParameter(o, gl.COMPILE_STATUS)) throw gl.getShaderInfoLog(o); return o; };
    const pr = gl.createProgram(); gl.attachShader(pr, mk(gl.VERTEX_SHADER, vs)); gl.attachShader(pr, mk(gl.FRAGMENT_SHADER, fs)); gl.linkProgram(pr); gl.useProgram(pr);
    const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t);
    // Como una textura de FBO de GL: fila 0 = parte INFERIOR de la imagen.
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, src);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
    const vb = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, vb); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1,1,-1,-1,1,1,1]), gl.STATIC_DRAW);
    gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    gl.viewport(0,0,192,108); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    // Imagen almacenada (filas de arriba a abajo, como la vería el codificador).
    const px = new Uint8Array(192*108*4); gl.readPixels(0,0,192,108,gl.RGBA,gl.UNSIGNED_BYTE,px);
    const at = (x, yTop) => { const i = ((107 - yTop) * 192 + x) * 4; return [px[i], px[i+1], px[i+2]]; };
    // El reproductor gira +90° horario: el píxel mostrado (X,Y) de 108x192 viene de stored(x=Y, y=107-X).
    const shown = (X, Y) => at(Y, 107 - X);
    return { topLeft: shown(5,5), bottomRight: shown(102,186), topRight: shown(102,5), bottomLeft: shown(5,186) };
  }, [sh('fullscreen.vert'), sh('blit_rotate.frag')]);
  await b.close();
  const ok = res.topLeft[0] > 200 && res.bottomRight[2] > 200 && res.topRight.every((v) => v < 30) && res.bottomLeft.every((v) => v < 30);
  console.log((ok ? 'OK' : 'FALLO') + ' rotación 90° (blit_rotate.frag + marca MP4 horaria): ' + JSON.stringify(res));
  if (!ok) process.exit(1);
})();
