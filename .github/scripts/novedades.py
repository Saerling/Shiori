"""Novedades inventadas para medir: `novedades.py N prefs lector.xml` las mete en las preferencias (hasta la 0.87);
`novedades.py N archivo novedades.txt` escribe el archivo de la 0.88 en adelante."""
import json, sys, time
from xml.sax.saxutils import escape

n, modo, ruta = int(sys.argv[1]), sys.argv[2], sys.argv[3]
ahora = int(time.time() * 1000)
filas = []
for i in range(n):
    tanda = i // 3                      # tres capítulos por manga y revisión
    m = tanda * 7 % 260                 # 260 mangas distintos
    url = f"/manga/{m}-una-serie-con-nombre-largo-numero-{m}"
    filas.append(dict(
        fuente=6247824327199706550, manga=url, titulo=f"Una serie con nombre largo, número {m}",
        portada=f"https://no-existe.invalid/wp-content/uploads/portadas/2026/{m}/portada-grande-{m}.webp",
        cap=f"{url}/capitulo-{n - i}", nombre=f"Capítulo {n - i}: el título del capítulo", numero=float(n - i),
        fecha=ahora - tanda * 7_200_000, scan="Un grupo cualquiera", detectado=ahora - tanda * 7_200_000))
if modo == "prefs":
    x = open(ruta, encoding="utf-8").read()
    corte = x.rindex("</map>")
    nodo = f'<string name="actualizaciones">{escape(json.dumps(filas, ensure_ascii=False))}</string>\n'
    open(ruta, "w", encoding="utf-8").write(x[:corte] + nodo + x[corte:])
else:
    with open(ruta, "w", encoding="utf-8") as f:
        for a in filas:
            f.write("\t".join(str(a[k]) for k in ("fuente", "manga", "titulo", "portada", "cap", "nombre", "numero", "fecha", "scan", "detectado")) + "\n")
