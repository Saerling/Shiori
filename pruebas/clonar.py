"""Saca N extensiones de mentira de una (prueba1000): cambia el número en el manifiesto y vuelve a firmar.
  clonar.py <base.apk> <carpeta> <cuantas> <build-tools> <llave>
"""
import subprocess, sys, zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

base, salida, n, bt, llave = sys.argv[1], Path(sys.argv[2]), int(sys.argv[3]), Path(sys.argv[4]), sys.argv[5]
salida.mkdir(parents=True, exist_ok=True)
z = zipfile.ZipFile(base)
piezas = [(i.filename, z.read(i), i.compress_type) for i in z.infolist() if not i.filename.startswith("META-INF/")]


def una(g):
    crudo, apk = salida / f"{g}.zip", salida / f"prueba{g}.apk"
    with zipfile.ZipFile(crudo, "w") as o:
        for nombre, datos, comp in piezas:
            if nombre == "AndroidManifest.xml":
                antes = len(datos)
                for t in ("prueba", "Prueba "):
                    for c in ("utf-8", "utf-16-le"): datos = datos.replace((t + "1000").encode(c), (t + str(g)).encode(c))
                assert len(datos) == antes and (f"prueba{g}".encode("utf-16-le") in datos or f"prueba{g}".encode() in datos)
            o.writestr(zipfile.ZipInfo(nombre), datos, comp)
    subprocess.run([bt / "zipalign", "-f", "4", crudo, apk], check=True)
    subprocess.run([bt / "apksigner", "sign", "--ks", llave, "--ks-pass", "pass:android", "--v1-signing-enabled", "false", apk], check=True)
    crudo.unlink()


with ThreadPoolExecutor(4) as e: list(e.map(una, range(1001, 1001 + n)))
print(len(list(salida.glob("*.apk"))), "extensiones")
