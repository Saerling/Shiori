#!/usr/bin/env python3
"""Genera app/src/main/assets/fuentes_conocidas.txt: id|idioma|nombre de las fuentes que han existido.

Se corre a mano, solo cuando se quiera poner al día; la app nunca hace este trabajo.
  python3 -I nombres_fuentes.py SALIDA --indice index.json ... --codigo repo-extensions-source ...
Los índices dan el id tal cual. Del historial del código salen el nombre, el idioma y la versión de las retiradas,
y el id se calcula como Mihon: los 8 primeros bytes del MD5 de «nombre/idioma/versión», sin el signo.
"""
import argparse, collections, hashlib, json, re, subprocess

def id_de(nombre, lang, version=1):
    return int.from_bytes(hashlib.md5(f"{nombre.lower()}/{lang}/{version}".encode()).digest()[:8], "big") & (2**63 - 1)

def limpio(s): return re.sub(r"[\s|]+", " ", s).strip()

def de_indice(ruta, tabla):
    d = json.load(open(ruta, encoding="utf-8"))
    exts = d if isinstance(d, list) else d["extensionList"]["extensions"]
    for e in exts:
        for s in e.get("sources") or []:
            i, n = int(s["id"]), limpio(s.get("name") or "")
            if i > 1 and n: tabla.setdefault(i, (s.get("lang") or s.get("language") or "", n))

NOMBRE = re.compile(r'''override val name(?:\s*:\s*String)?\s*(?:=|get\(\)\s*=)\s*"([^"$]{2,60})"|extName\s*=\s*['"]([^'"$]{2,60})['"]|^\+\s*name\s*=\s*"([^"$]{2,60})"''')
CLASE = re.compile(r'\)?\s*:?\s*[A-Z]\w+\(\s*"([^"$]{2,60})",\s*"https?://')
SOLO = re.compile(r'SingleLang\(\s*"([^"$]+)",\s*"[^"]*",\s*"([^"]+)"')
MULTI = re.compile(r'MultiLang\(\s*"([^"$]+)",\s*"[^"]*",\s*(?:listOf|arrayOf)\(([^)]*)\)')
VERSION = re.compile(r'(?:override val )?versionId\s*(?::\s*Int)?\s*=\s*(\d+)')
ID = re.compile(r'override val id(?:\s*:\s*Long)?\s*=\s*([\d_]{6,})L?')
RUTA = re.compile(r'^\+\+\+ b/(?:src|multisrc/overrides|lib-multisrc)/([^/]+)/([^/]+)/')

def de_codigo(repo, tabla):
    p = subprocess.Popen(["git", "-C", repo, "log", "--all", "-p", "-U0", "--no-renames", "--format=", "--", "*.kt", "*.gradle", "*.kts"],
                         stdout=subprocess.PIPE, text=True, errors="ignore")
    nombres, versiones, sueltos = collections.defaultdict(set), collections.defaultdict(lambda: {1}), set()
    clave = None
    for l in p.stdout:
        if l.startswith("+++ "):
            m = RUTA.match(l); clave = m.groups() if m else None
        elif l.startswith("+"):
            for n, la in SOLO.findall(l): sueltos.add((n, la))
            for n, ls in MULTI.findall(l): sueltos.update((n, la) for la in re.findall(r'"([^"]+)"', ls))
            if clave:
                for g in NOMBRE.findall(l): nombres[clave].add(next(x for x in g if x))
                nombres[clave].update(CLASE.findall(l))
                versiones[clave].update(int(v) for v in VERSION.findall(l) if int(v) < 20)
    for (lang, slug), ns in nombres.items():
        if not re.fullmatch(r"all|other|[a-z]{2,3}", lang): continue
        langs = [lang] if lang != "pt" else ["pt-BR", "pt"]
        if lang == "zh": langs = ["zh", "zh-Hans", "zh-Hant"]
        for n in ns:
            for la in langs:
                for v in versiones[(lang, slug)]: tabla.setdefault(id_de(n, la, v), (la, limpio(n)))
    for n, la in sueltos: tabla.setdefault(id_de(n, la), (la, limpio(n)))

a = argparse.ArgumentParser()
a.add_argument("salida"); a.add_argument("--indice", nargs="*", default=[]); a.add_argument("--codigo", nargs="*", default=[])
a = a.parse_args()
tabla = {}
for i in a.indice: de_indice(i, tabla); print(i, len(tabla))
for c in a.codigo: de_codigo(c, tabla); print(c, len(tabla))
with open(a.salida, "w", encoding="utf-8", newline="\n") as f:
    f.writelines(f"{i}|{la}|{n}\n" for i, (la, n) in sorted(tabla.items(), key=lambda x: (x[1][1].lower(), x[1][0], x[0])))
