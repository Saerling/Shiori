"""Servidor de mentira para las medidas de consumo: 24 fuentes con catálogo, búsqueda, portadas y capítulos.

Rutas: /fN/lista, /fN/buscar, /fN/m/<serie>, /fN/c/<serie>/<cap> y /img/... Anota cada petición de imagen en
peticiones.txt para ver si la app pide dos veces la misma página. Las fuentes 11 y 22 no contestan nunca a una búsqueda.
"""
import http.server, io, random, socketserver, sys, threading, time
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
RELLENO = "<div class='pie'><span>texto de relleno</span><ul>" + "".join(f"<li class='x{i}'><b>{i}</b> enlace</li>" for i in range(900)) + "</ul></div>"


class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a): pass

    def manda(self, cuerpo, tipo="text/html; charset=utf-8"):
        self.send_response(200); self.send_header("Content-Type", tipo); self.send_header("Content-Length", str(len(cuerpo)))
        self.send_header("Cache-Control", "no-store"); self.end_headers(); self.wfile.write(cuerpo)

    def do_GET(self):
        try: self.atiende()
        except (BrokenPipeError, ConnectionResetError): pass

    def atiende(self):
        ruta = self.path.split("?")[0].strip("/").split("/")
        if ruta[0] == "img":
            with anotar, open("peticiones.txt", "a") as f: f.write(self.path + "\n")
            if ruta[1] == "portada":
                time.sleep(0.25); return self.manda(PORTADAS[hash(self.path) % 12], "image/jpeg")
            time.sleep(0.2); return self.manda(IMGS[ruta[1]][int(ruta[3]) % 6], "image/jpeg")
        n = int(ruta[0][1:]); que = ruta[1]
        if que in ("lista", "buscar"):
            if que == "buscar":
                with anotar, open("peticiones.txt", "a") as f: f.write(self.path + "\n")
                if n in (11, 22): time.sleep(40)
                time.sleep(0.6 + (n * 7 % 10) * 0.25)
            filas = [(f"/m/{s}", t[0], f"/img/portada/{n}/{s}") for s, t in SERIES.items()] if que == "lista" else []
            filas += [(f"/m/otro{i}", f"Resultado {i} de la fuente {n}", f"/img/portada/{n}/{i}") for i in range(20)]
            return self.manda(("<html><body>" + "".join(f"<div class='m'><a href='{u}'><img src='{p}'><h3>{t}</h3></a></div>" for u, t, p in filas) + RELLENO + "</body></html>").encode())
        serie = ruta[2]
        if que == "m":
            t = SERIES.get(serie, (serie, 3, 0, 0))[0]
            return self.manda((f"<h1>{t}</h1><img src='/img/portada/{n}/{serie}'><p>Descripción de prueba.</p><ul>" + "".join(f"<li><a href='/c/{serie}/{c}'>Capítulo {c}</a></li>" for c in (3, 2, 1)) + "</ul>").encode())
        s = serie if serie in SERIES else "normal"
        return self.manda(("".join(f"<img src='/img/{s}/{ruta[3]}/{i}'>" for i in range(SERIES[s][1]))).encode())


class S(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    request_queue_size = 64


open("peticiones.txt", "w").close()
print("listo", {k: [len(x) // 1024 for x in v] for k, v in IMGS.items()}, flush=True)
S(("0.0.0.0", int(sys.argv[1]) if len(sys.argv) > 1 else 8000), H).serve_forever()
