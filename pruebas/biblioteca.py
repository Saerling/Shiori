"""Copia .tachibk con 60 mangas de las fuentes de prueba, con portada, categorías e historial: python3 biblioteca.py salida.tachibk
A cada manga le falta el último capítulo que da el servidor: al buscar capítulos nuevos salen novedades de verdad."""
import gzip, hashlib, struct, sys, time

TITULOS = ["El villano loco", "Las conspiraciones", "La leyenda del faro", "El demonio celestial", "Restaurante del mago", "El pintor ciego",
           "Ciudad de papel", "La torre 99", "Regresé con mis recuerdos de la vida anterior y esta vez no pienso ser el héroe de nadie", "Solo", "Ñandú & Compañía",
           "The Extra's Academy Survival Guide", "Ámbar", "Un romance de oficina con mi jefe que en secreto es un dragón"]

def v(n):
    b = b""
    while n > 127: b += bytes([n & 127 | 128]); n >>= 7
    return b + bytes([n])
def num(c, n): return v(c << 3) + v(n)
def dat(c, b): b = b.encode() if isinstance(b, str) else b; return v(c << 3 | 2) + v(len(b)) + b
def flo(c, x): return v(c << 3 | 5) + struct.pack("<f", x)
def fuente(g): return int.from_bytes(hashlib.md5(f"prueba {g}/es/1".encode()).digest()[:8], "big") & 0x7FFFFFFFFFFFFFFF

if __name__ == "__main__":
    ahora = int(time.time() * 1000); dia = 86_400_000; out = b""
    grupos = [1001, 1002, 1004]
    for i in range(60):
        g = grupos[i % 3]; m = num(1, fuente(g)) + dat(2, f"/m/lib{i}") + dat(3, TITULOS[i % 14] + (f" {i // 14 + 1}" if i > 13 else "")) + dat(5, "Lee Do-gyeom")
        m += dat(6, "Un espadachín despierta el día antes de su caída y recuerda cada error. Esta vez piensa leer el final antes de que llegue.")
        for t in ("Acción", "Fantasía", "Artes marciales", "Regresión"): m += dat(7, t)
        m += num(8, 1 + i % 2) + dat(9, f"http://10.0.2.2:8000/img/portada/{g}0/lib{i}") + num(13, ahora - i * dia)
        for c in range(39, 0, -1):
            m += dat(16, dat(1, f"/c/lib{i}/{c}") + dat(2, f"Capítulo {c}") + dat(3, "Olympus") + num(4, int(c <= i % 40)) + num(6, 5 if c == i % 40 + 1 else 0) + num(8, ahora - (40 - c) * 7 * dia) + flo(9, c) + num(10, 40 - c))
        m += num(17, i % 3) + num(100, 1)
        if i < 24: m += dat(104, dat(1, f"/c/lib{i}/{i % 40 + 1}") + num(2, ahora - i * dia // 3 - 600_000))
        out += dat(1, m)
    for o, c in enumerate(["Leyendo", "Pendientes", "Terminados de hace mucho"]): out += dat(2, dat(1, c) + num(2, o) + num(3, o + 1))
    for g in grupos: out += dat(101, dat(1, f"Prueba {g}") + num(2, fuente(g)))
    open(sys.argv[1], "wb").write(gzip.compress(out))
