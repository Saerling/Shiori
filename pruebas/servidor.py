"""Servidor de mentira para las medidas de consumo: 560 fuentes (400 extensiones) con catálogo, búsqueda, portadas y capítulos.

Rutas: /fN/lista, /fN/buscar, /fN/m/<serie>, /fN/c/<serie>/<cap> y /img/... Anota cada petición de imagen en
peticiones.txt para ver si la app pide dos veces la misma página. Al buscar imitan lo que pasa con cientos de webs: el 10 % pide la
verificación de Cloudflare (la mitad la deja pasar a los 4 s), el 5 % no contesta, el 5 % da error y el 25 % no tiene nada.
"""
import http.server, io, os, random, socketserver, sys, threading, time
from PIL import Image, ImageDraw, ImageFilter

SERIES = {  # título, páginas, ancho, alto
    "larga": ("Tira larga", 14, 900, 9000),
    "normal": ("Tira normal", 60, 800, 1700),
    "manga": ("Manga paginado", 30, 1600, 2300),
}
anotar = threading.Lock()


def dibujo(w, h, semilla, calidad=85):
    r = random.Random(semilla)
    # Grano suave + figuras y líneas: pesa y cuesta de abrir como una página de verdad.
    base = Image.effect_noise((w // 4, h // 4), 40).filter(ImageFilter.GaussianBlur(1)).resize((w, h)).convert("RGB")
    d = ImageDraw.Draw(base)
    for _ in range(max(12, h // 120)):
        x, y = r.randrange(w), r.randrange(h)
        a, b = r.randrange(40, max(60, w // 2)), r.randrange(40, 500)
        c = tuple(r.randrange(256) for _ in range(3))
        r.choice([d.rectangle, d.ellipse])([x, y, x + a, y + b], fill=c, outline=(0, 0, 0), width=4)
        for k in range(6):
            d.line([x, y + k * 14, x + a, y + k * 14], fill=(0, 0, 0), width=3)
    s = io.BytesIO(); base.save(s, "JPEG", quality=calidad); return s.getvalue()


IMGS = {}
for s, (_, n, w, h) in SERIES.items():
    # 6 dibujos distintos por serie, repetidos: basta para que cada dirección se abra aparte.
    IMGS[s] = [dibujo(w, h, f"{s}{i}") for i in range(6)]
PORTADAS = [dibujo(700, 1000, f"p{i}", 88) for i in range(12)]
if os.environ.get("BONITAS"):  # portadas que se entienden, para mirar las pantallas (auditoria.sh)
    def bonita(i):
        import colorsys
        c = lambda t, s, b: tuple(int(x * 255) for x in colorsys.hsv_to_rgb(t % 1, s, b))
        t = i / 12; im = Image.new("RGB", (480, 720)); d = ImageDraw.Draw(im); a, b = c(t, .5, .2 if i == 3 else .95), c(t + .1, .7, .1 if i == 3 else .45)
        for y in range(720): d.line([0, y, 480, y], fill=tuple(int(a[k] + (b[k] - a[k]) * y / 720) for k in range(3)))
        x = 110 + i * 67 % 250; d.ellipse([x - 80, 150, x + 80, 310], fill=c(t + .12, .25, 1))
        for n in range(3):
            q = 420 + n * 90; d.polygon([(0, 720), (0, q)] + [(k * 60, q - (90 if (k + n + i) % 2 else 10)) for k in range(1, 9)] + [(480, 720)], fill=c(t + .15 + n * .04, .6, .5 - n * .16))
        d.polygon([(190, 640), (224, 470), (276, 470), (322, 640)], fill=(12, 12, 20)); d.ellipse([216, 405, 284, 475], fill=(12, 12, 20))
        s = io.BytesIO(); im.save(s, "JPEG", quality=88); return s.getvalue()
    PORTADAS = [bonita(i) for i in range(12)]
from biblioteca import TITULOS
def titulo(serie): i = int(serie[3:]); return TITULOS[i % 14] + (f" {i // 14 + 1}" if i > 13 else "")
RELLENO = "<div class='pie'><span>texto de relleno</span><ul>" + "".join(f"<li class='x{i}'><b>{i}</b> enlace</li>" for i in range(3500)) + "</ul></div>"


class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a): pass
    def version_string(self): return "cloudflare" if self.server.server_port != 8000 else "prueba"

    def manda(self, cuerpo, tipo="text/html; charset=utf-8", codigo=200):
        self.send_response(codigo); self.send_header("Content-Type", tipo); self.send_header("Content-Length", str(len(cuerpo)))
        self.send_header("Cache-Control", "no-store"); self.end_headers(); self.wfile.write(cuerpo)

    def do_GET(self):
        try: self.atiende()
        except (BrokenPipeError, ConnectionResetError): pass

    def atiende(self):
        ruta = self.path.split("?")[0].strip("/").split("/")
        if ruta[0] == "img":
            with anotar, open("peticiones.txt", "a") as f: f.write(self.path + "\n")
            if ruta[1] == "portada":
                time.sleep(0.25); return self.manda(PORTADAS[sum(map(ord, self.path)) % 12], "image/jpeg")
            time.sleep(0.2); return self.manda(IMGS[ruta[1]][int(ruta[3]) % 6], "image/jpeg")
        n = int(ruta[0][1:]); que = ruta[1]
        g = n // 10
        if que in ("lista", "buscar"):
            vacia = False
            if que == "buscar":
                with anotar, open("peticiones.txt", "a") as f: f.write(self.path + "\n")
                if g % 10 == 3 and "cf_clearance=bien" not in self.headers.get("Cookie", ""):
                    with anotar, open("peticiones.txt", "a") as f: f.write(f"/verificar/{n}/{'web' if 'Sec-Fetch-Mode' in self.headers or 'X-Requested-With' in self.headers else 'red'}\n")
                    pasa = f"setTimeout(function(){{document.cookie='cf_clearance=bien;path=/f{n}';location.reload()}},4000);" if g % 20 == 3 else ""
                    # Lo que hace la página de verdad: cuentas sin parar mientras decide.
                    return self.manda(("<html><body><div id='challenge-error-text'>espera</div><script>" + pasa + "setInterval(function(){var t=performance.now();while(performance.now()-t<40)Math.sqrt(t)},100)</script></body></html>").encode(), codigo=403)
                if g % 20 == 7: time.sleep(40)
                time.sleep(0.3 + (n * 7 % 23) * 0.1)
                if g % 20 == 9: return self.manda(b"error", codigo=500)
                vacia = g % 4 == 0
            filas = [(f"/m/{s}", t[0], f"/img/portada/{n}/{s}") for s, t in SERIES.items()] if que == "lista" else []
            if not vacia: filas += [(f"/m/otro{i}", f"Resultado {i} de la fuente {n}", f"/img/portada/{n}/{i}") for i in range(20)]
            return self.manda(("<html><body>" + "".join(f"<div class='m'><a href='{u}'><img src='{p}'><h3>{t}</h3></a></div>" for u, t, p in filas) + RELLENO + "</body></html>").encode())
        serie = ruta[2]
        if que == "m":
            t = titulo(serie) if serie.startswith("lib") else SERIES.get(serie, (serie, 3, 0, 0))[0]
            return self.manda((f"<h1>{t}</h1><img src='/img/portada/{n}/{serie}'><p>Descripción de prueba.</p><ul>" + "".join(f"<li><a href='/c/{serie}/{c}'>Capítulo {c}</a></li>" for c in (range(40, 0, -1) if serie.startswith("lib") else (3, 2, 1))) + "</ul>").encode())
        s = serie if serie in SERIES else "normal"
        return self.manda(("".join(f"<img src='/img/{s}/{ruta[3]}/{i}'>" for i in range(SERIES[s][1]))).encode())


class S(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    request_queue_size = 64


open("peticiones.txt", "w").close()
print("listo", {k: [len(x) // 1024 for x in v] for k, v in IMGS.items()}, flush=True)
for p in range(8001, 8041): threading.Thread(target=S(("0.0.0.0", p), H).serve_forever, daemon=True).start()
S(("0.0.0.0", 8000), H).serve_forever()
