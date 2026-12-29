"""Ayudas de consumo.sh.
  consumo.py modos <lector.xml>            pone en tira vertical las dos series de prueba (como si se eligiera en el lector)
  consumo.py punto <ui.xml> <texto> [n]    centro del elemento con ese texto o descripción (n = -1, el último)
  consumo.py buscadas <peticiones.txt> _   cuántas fuentes se preguntaron y cuántas veces de más
  consumo.py pedidas <peticiones.txt> <serie>   páginas distintas pedidas y cuántas veces se repitió alguna
"""
import hashlib, re, sys
from collections import Counter

orden, archivo = sys.argv[1:3]
if orden == "modos":
    # Mismo identificador que calcula HttpSource.generateId.
    h = hashlib.md5(b"prueba 1001/es/1").digest()
    fid = int.from_bytes(h[:8], "big") & 0x7FFFFFFFFFFFFFFF
    s = open(archivo, encoding="utf-8").read()
    poner = "".join(f'    <string name="visor_{fid}|/m/{x}">WEBTOON</string>\n' for x in ("larga", "normal"))
    open(archivo, "w", encoding="utf-8").write(s.replace("</map>", poner + "</map>"))
elif orden == "punto":
    t = re.escape(sys.argv[3]).replace(r"\*", '[^"]*').replace(r"\|", "|"); n = int(sys.argv[4]) if len(sys.argv) > 4 else 0
    x = open(archivo, encoding="utf-8").read()
    r = re.findall(rf'(?:text|content-desc)="(?:{t})"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
    if r:
        a, b, c, d = map(int, r[n]); print((a + c) // 2, (b + d) // 2)
elif orden == "buscadas":
    c = Counter(l.strip() for l in open(archivo) if "/buscar" in l); w = sum("/web" in l for l in open(archivo))
    print(f"{len(c)} fuentes preguntadas, {sum(c.values()) - len(c)} repetidas, {w} cargas en el navegador invisible, {sum('/portada/' in l for l in open(archivo))} portadas")
elif orden == "pedidas":
    c = Counter(l.strip() for l in open(archivo) if f"/img/{sys.argv[3]}/" in l)
    print(f"{len(c)} páginas distintas, {sum(c.values()) - len(c)} pedidas de más" + "".join(f" {k}×{v}" for k, v in c.items() if v > 1))
