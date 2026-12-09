# Instalar el modelo de IA local y las voces (solo con el teléfono)

Viral Studio AI **no tiene permiso de Internet**: nunca descarga nada por sí misma ni envía
datos. El modelo y las voces se descargan **una vez** con el navegador y los ajustes del
propio teléfono. Después, todo funciona en modo avión. No hace falta computador, cuenta de
pago, Claude Pro ni ninguna API.

## 1. Modelo de IA (una sola vez, con Wi-Fi)

Espacio necesario: unos **3,5 GB libres** (1,6 GB del archivo descargado + 1,6 GB de la
copia que hace la app; después puedes borrar el de *Descargas*).

1. Abre **Viral Studio AI** › pestaña **Fábrica** › botón **Modelo de IA**.
2. En la tarjeta *Qwen2.5-1.5B-Instruct (8 bits, LiteRT-LM)* pulsa **Abrir página oficial**.
   Se abre el navegador en
   `https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/tree/main`
   (repositorio oficial `litert-community`, licencia Apache-2.0, sin iniciar sesión).
3. En la lista de archivos toca el que **termina en `.litertlm`** y pesa unos **1,6 GB**
   (si hay varios, el que lleva `q8` en el nombre). En la página del archivo pulsa el icono
   de **descarga** (flecha hacia abajo). No descargues `.tflite`, `.task` ni `.bin`: la app
   solo acepta `.litertlm`.
4. Espera a que el navegador termine (queda en la carpeta **Descargas**).
5. Vuelve a la app › **Modelo de IA** › **Importar archivo descargado (.litertlm)** › elige el archivo en
   *Descargas*. La app lo copia a su almacenamiento privado (barra de progreso) y lo marca
   como **en uso**.
6. Pulsa **Probar modelo (mide tokens/s y memoria)**: carga el modelo de verdad, escribe un guion de prueba, lo
   compila y muestra **tokens por segundo, tiempo de carga y memoria** medidos en tu
   teléfono. Estos datos aparecen también en *Copiar diagnóstico completo*.
7. (Opcional) Borra el archivo de *Descargas* desde la app *Archivos* para recuperar espacio.

**Alternativa más ligera** (teléfonos con 4 GB de RAM): *Gemma 3 1B IT (int4, 529 MB)*.
Su página exige iniciar sesión en Hugging Face y aceptar la licencia Gemma antes de
descargar; el resto de pasos es igual. Genera guiones de menor calidad.

Si la importación falla, el mensaje dice el motivo (extensión distinta de `.litertlm`,
tamaño fuera de 50 MB–3 GB o falta de espacio). Si **Probar modelo** falla al cargar, el
diagnóstico incluye el error exacto del motor LiteRT-LM.

## 2. Voces en español latino sin conexión (una sola vez)

La narración usa el motor de voz del sistema (gratuito, ya instalado).

**Teléfonos con Google (Xiaomi, Motorola, Pixel…):**

1. *Ajustes* › *Sistema* (o *Ajustes adicionales*) › *Idiomas e introducción de texto* ›
   **Salida de texto a voz**. En Xiaomi/HyperOS también se encuentra buscando
   «texto a voz» en el buscador de Ajustes.
2. *Motor preferido*: **Servicios de voz de Google** (si no está, instálalo desde Play Store:
   «Servicios de voz de Google»).
3. Toca el engranaje ⚙ del motor › **Instalar datos de voz** › **Español (Estados Unidos)**
   (es el español latino) y/o **Español (México)** › pulsa la descarga. Elige una voz.
4. *Idioma*: Español (Estados Unidos).

**Samsung:** *Ajustes* › *Administración general* › *Idioma y entrada* › *Texto a voz* ›
motor **Samsung** o **Google** › engranaje › *Instalar datos de voz* › Español (Estados
Unidos/México).

Después, en la app: **Fábrica** › sección **Voz en español** › despliega la lista (las que **no** dicen
*requiere conexión* funcionan en modo avión; aparecen primero) › ajusta velocidad y tono › **Escuchar voz**.
El botón **Voces sin Internet** de la app repite estos pasos.

## 3. Comprobación final (modo avión)

1. Activa el **modo avión**.
2. **Fábrica** › tipo *Animación narrativa 2D*, escribe una idea o activa *Ideas automáticas*, duración
   15 s, 1 video › **Generar video**.
3. El panel muestra las 10 etapas, el tiempo y los fps reales. Al terminar, el video está en
   *Películas/ViralStudio* y en la pestaña **Videos**.
4. Si algo falla: **Copiar diagnóstico completo** y pégalo en el informe.

## Lo que todavía no se ha comprobado en un teléfono

La carga del modelo, sus tokens/s, la RAM usada, la calidad de los guiones, las voces y el
tiempo total de un lote **no se han medido en un dispositivo real**: el entorno de
desarrollo no tiene emulador. Las cifras de la tarjeta del modelo son las publicadas por
Google para otro teléfono; las de tu teléfono las da *Probar modelo*.
