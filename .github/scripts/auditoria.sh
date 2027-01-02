#!/bin/bash
# Recorre Shiori con una biblioteca llena y 400 extensiones y deja cada pantalla en el registro (IMG|nombre|n|webp en base64).
# $1 = escena: noche | dia (letra grande) | tablet | movimiento o movdia (animaciones 6 veces más lentas, en tiras de fotogramas).
bash .github/scripts/vigia.sh $$ &
E=$1; PKG=com.example.lector.silencio; ACT=$PKG/com.example.lector.MainActivity; OUT=auditoria.txt; : > $OUT; mkdir -p caps
AY="python3 -I .github/scripts/consumo.py"
poner() { adb push "$1" /data/local/tmp/x >/dev/null; adb shell chmod 644 /data/local/tmp/x; adb shell run-as $PKG cp /data/local/tmp/x "$2"; }
arbol() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml u.xml >/dev/null 2>&1; }
punto() { local i; for i in 1 2 3; do arbol; P=$($AY punto u.xml "$1" ${2:-0}); [ -n "$P" ] && return 0; sleep 1.5; done
  echo "  NO ENCONTRÉ «$1»; se ve: $(grep -oE '(text|content-desc)="[^"]+"' u.xml | cut -d'"' -f2 | head -16 | tr '\n' '|')" >> $OUT; return 1; }
tocar() { punto "$@" && adb shell input tap $P && sleep 2; }
mantener() { punto "$@" && adb shell input swipe $P $P 800 && sleep 2; }
cap() { if [ -z "$(adb shell pidof $PKG)" ]; then echo "$1: SE CERRÓ" >> $OUT; adb logcat -d | grep -A25 "FATAL EXCEPTION" | tail -26 >> $OUT; adb logcat -c; adb shell am start -n $ACT >/dev/null; sleep 8; fi
  adb exec-out screencap -p > "caps/$1.png"; }
ir() { adb shell "am start -n $ACT --es destino '$1'" >/dev/null; sleep ${2:-4}; }
atras() { adb shell input keyevent 4; sleep 2; }
bajar() { adb shell input swipe $((W/2)) $((H*75/100)) $((W/2)) $((H*30/100)) 350; sleep 1.5; }
arriba2() { for k in 1 2; do adb shell input swipe $((W/2)) $((H*35/100)) $((W/2)) $((H*80/100)) 200; done; sleep 1; }
pasear() { cap "$1"; bajar; cap "$1-2"; }

(BONITAS=1 PYTHONPATH=pruebas python3 pruebas/servidor.py > servidor.txt 2>&1 &)
adb root >/dev/null; sleep 3; adb wait-for-device
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed
[ $E = tablet ] && { adb shell wm size 1200x1920; adb shell wm density 240; }
[ $E = dia ] && adb shell settings put system font_scale 1.3
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural >/dev/null 2>&1
TAM=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${TAM%x*}; H=${TAM#*x}
adb push apk/ext /data/local/tmp/ >/dev/null
adb shell 'cd /data/local/tmp/ext && ls | xargs -n 1 -P 4 pm install -r >/dev/null 2>&1; rm -rf /data/local/tmp/ext'
adb install -r apk/ahora-prueba.apk >/dev/null; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
grep -q listo servidor.txt || sleep 20
adb logcat -c; ir 'probar-memoria:eu.kanade.tachiyomi.extension.es.prueba*|x||' 5
for i in $(seq 1 60); do adb logcat -d -s LectorPrueba | grep -q "memoria: " && break; sleep 4; done
adb shell am force-stop $PKG; adb exec-out run-as $PKG cat shared_prefs/lector.xml > lector.xml; $AY modos lector.xml
sed -i '/name="modo_tema"/d' lector.xml; case $E in *dia) T=CLARO;; *) T=NOCHE;; esac
sed -i "s#</map>#    <string name=\"modo_tema\">$T</string>\n</map>#" lector.xml; poner lector.xml shared_prefs/lector.xml
python3 pruebas/biblioteca.py b.tachibk; poner b.tachibk files/b.tachibk
ir "probar-restaurar:/data/user/0/$PKG/files/b.tachibk" 5
for i in $(seq 1 40); do adb logcat -d | grep -q "restaurar ms=" && break; sleep 3; done; echo "$(adb logcat -d | grep -o 'restaurar ms=.*' | tail -1)" >> $OUT
adb shell am force-stop $PKG; ir "" 10

pantallas() {
  cap inicio-portada; tocar Inicio; cap inicio; tocar "Añadir" && { cap inicio-anadir; atras; }; bajar; cap inicio-2; bajar; cap inicio-3; arriba2; arriba2
  mantener "El villano loco*|Las conspiraciones*|La leyenda del faro*" && { cap inicio-mantener; tocar "Escoger varias" && { cap inicio-varias; atras; }; }
  ir probar-pantalla:Library 5; pasear biblioteca; tocar "Filtrar y ordenar" && { cap biblioteca-filtro; atras; }; tocar "Más" && { cap biblioteca-menu; atras; }; ir probar-ruta:VistaBiblioteca; cap biblioteca-vista; atras
  ir probar-pantalla:Library; mantener "El villano loco|Las conspiraciones|La leyenda del faro" && { cap biblioteca-mantener; tocar "Escoger varias" && { cap biblioteca-varias; atras; }; }
  ir probar-pantalla:Library; mantener "El villano loco|Las conspiraciones" && tocar "Categorías" && { cap biblioteca-categorias; atras; }
  ir probar-pantalla:Updates; cap novedades-antes; adb shell input swipe $((W/2)) $((H*35/100)) $((W/2)) $((H*80/100)) 400; sleep 3; cap novedades-buscando; sleep 40; ir probar-pantalla:Updates; pasear novedades
  tocar "Filtr*" && { cap novedades-filtro; atras; }; ir probar-pantalla:Updates; tocar "Próximos*|Calendario*" && { cap novedades-proximos; atras; }
  ir probar-pantalla:History; pasear historial
  ir probar-pantalla:More; pasear mas
  for r in Categorias Estadisticas Datos Ajustes Apariencia AjBiblioteca AjSeguimiento AjVisor AjDescargas AjExplorar AjSeguridad AjAvanzado AcercaDe Descargas MigracionesRecientes ListadosExt; do ir "probar-ruta:$r"; cap "r-$r"; bajar; cap "r-$r-2"; bajar; bajar; cap "r-$r-3"; atras; done
  ir probar-ruta:Apariencia; tocar "Color de acento" && { cap aj-acento; atras; }; tocar "Intensidad del vidrio" && cap aj-vidrio; atras
  ir probar-ruta:Categorias; tocar "Leyendo*|Pendientes*" && { cap aj-categoria; atras; }; atras
  ir probar-pantalla:Updates; tocar "Descargar*"; ir probar-ruta:Descargas 3; cap r-Descargas-cola; atras
  ir probar-pantalla:Search; mantener "Prueba 1001" && { cap fuente-mantener; atras; }
  ir probar-pantalla:Search; tocar "Prueba 1001" && { sleep 5; cap catalogo; tocar "Ajustes de la fuente" && { cap catalogo-menu; atras; }; tocar "Al azar" && { sleep 3; cap catalogo-azar; }; bajar; cap catalogo-2; arriba2; mantener "Resultado*|Tira*|Manga pag*" && { cap catalogo-mantener; atras; }; }
  ir probar-pantalla:Search 5; pasear explorar; for t in Novedades Extensiones Migrar; do tocar "$t" && { sleep 4; pasear "explorar-$t"; adb shell input swipe $((W/2)) $((H*30/100)) $((W/2)) $((H*80/100)) 200; sleep 1; }; done
  ir probar-pantalla:Library; tocar "El villano loco|Las conspiraciones" && { sleep 4; pasear ficha; bajar; cap ficha-3
    for k in 1 2 3 4; do adb shell input swipe $((W/2)) $((H*30/100)) $((W/2)) $((H*80/100)) 200; done; sleep 1
    tocar "Seguimiento" && { cap ficha-seguimiento; atras; }
    bajar; tocar "Ordenar*" && { cap ficha-ordenar; atras; }
    mantener "Capítulo 3*" && { cap ficha-seleccion; atras; }
    for k in 1 2 3 4; do adb shell input swipe $((W/2)) $((H*30/100)) $((W/2)) $((H*80/100)) 200; done; sleep 1
    tocar "Más|Más opciones|Opciones" && { cap ficha-menu; atras; }; tocar "Descargar capítulos" && { cap ficha-descargar; atras; }; }
  ir probar-pantalla:Library; tocar "El villano loco|Las conspiraciones"; sleep 3; tocar "Continuar*|Empezar a leer|Reanudar*" && { sleep 6; cap lector; adb shell input tap $((W/2)) $((H/2)); sleep 2; cap lector-barras
    for m in Modo Orientación Compartir Ajustes; do tocar "$m|$m de*|$m del*" && { cap "lector-$m"; [ $m = Ajustes ] || { atras; sleep 1; }; }; done
    tocar "Todos los ajustes*" && { cap lector-ajustes; bajar; cap lector-ajustes-2; atras; }; atras; sleep 2; cap ficha-tras-leer; }
  ir 'abrir-url:prueba' 6; cap busqueda-empieza; sleep 25; pasear busqueda
  ir 'abrir-url:zzz' 3; adb shell svc wifi disable; adb shell svc data disable; ir probar-pantalla:Search; tocar "Prueba 1002" && { sleep 6; cap catalogo-sin-red; }; adb shell svc wifi enable; adb shell svc data enable
  adb shell am force-stop $PKG; ir "" 8; adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 4
  cap girado-inicio; for t in Library Updates More; do ir probar-pantalla:$t; cap "girado-$t"; done; ir probar-ruta:Apariencia; cap girado-aspecto; atras
  ir probar-pantalla:Library; tocar "El villano loco|Las conspiraciones" && { sleep 3; cap girado-ficha; }; }

tira() { # $1 nombre, $2.. orden de adb que dispara el movimiento
  local n=$1; shift; adb shell rm -f /sdcard/v.mp4; adb shell "screenrecord --time-limit ${SEG:-6} --size $((W/2))x$((H/2)) --bit-rate 6000000 /sdcard/v.mp4" & sleep 1.2; adb shell "$@"; wait $!; sleep .5
  adb pull /sdcard/v.mp4 v.mp4 >/dev/null; ffmpeg -v error -y -i v.mp4 -vf "mpdecimate=hi=200:lo=100:frac=0.02,scale=216:-2" -vsync vfr -frames:v 90 f-%03d.png
  # El mismo movimiento a su velocidad de verdad: se graba lento y se acelera, para que no dependa de lo rápido que dibuje el emulador.
  ffmpeg -v error -y -ss 1.1 -i v.mp4 -vf "setpts=(PTS-STARTPTS)/${VEL:-6},fps=40,scale=390:-2,tpad=stop_mode=clone:stop_duration=0.7" -c:v libx264 -crf 29 -preset slow -pix_fmt yuv420p -movflags +faststart -an "caps/vid-$n.mp4"
  python3 - "$n" <<'P'
import glob,sys,os
from PIL import Image
f=sorted(glob.glob('f-*.png')); n=min(14,len(f)); s=[f[round(i*(len(f)-1)/max(1,n-1))] for i in range(n)]
im=[Image.open(x).convert('RGB') for x in s]; w,h=im[0].size; c=(len(im)+1)//2
o=Image.new('RGB',(c*(w+4),2*(h+4)),'red')
for i,x in enumerate(im): o.paste(x,((i%c)*(w+4),(i//c)*(h+4)))
o.save(f'caps/mov-{sys.argv[1]}.png'); print(sys.argv[1],len(f),'fotogramas distintos'); [os.remove(x) for x in f]
P
}
# Solo los menús de mantener pulsado fuera de la Biblioteca (rápida, para probar un arreglo).
mantenidos() {
  ir probar-pantalla:Search; tocar "Prueba 1001" && { sleep 5; mantener "Resultado*|Tira*" && { cap catalogo-mantener; tocar "Añadir a la biblioteca" && cap catalogo-anadido; }; }
  ir 'abrir-url:prueba' 20; mantener "Resultado*|Tira*" && { cap busqueda-mantener; atras; cap busqueda-suelta; }
  ir probar-pantalla:Library; tocar "El villano loco|Las conspiraciones" && { sleep 4; tocar "Más opciones|Más" && tocar "Modo de lectura*" && { cap ficha-modo; tocar Webtoon && cap ficha-modo-aviso; }; }
  ir probar-pantalla:Library; mantener "El villano loco|Las conspiraciones" && tocar "Marcar como leído" && cap aviso
}
toca_tira() { punto "$2" && tira "$1" input tap $P; }
movimiento() {
  adb shell settings put global animator_duration_scale 6; adb shell am force-stop $PKG; ir "" 14
  toca_tira inicio-contenido Inicio; sleep 2; toca_tira a-biblioteca Biblioteca; sleep 3; toca_tira a-novedades Novedades; sleep 3
  ir probar-pantalla:Library 6; tira barra-se-recoge input swipe $((W/2)) $((H*75/100)) $((W/2)) $((H*35/100)) 300; sleep 3; tira barra-vuelve input swipe $((W/2)) $((H*35/100)) $((W/2)) $((H*75/100)) 300
  sleep 4; SEG=9 toca_tira abrir-ficha "El villano loco|Las conspiraciones"; sleep 6; tira ficha-baja input swipe $((W/2)) $((H*75/100)) $((W/2)) $((H*25/100)) 500
  sleep 3; tira volver-ficha input keyevent 4; sleep 5; toca_tira abrir-filtro "Filtrar y ordenar"; sleep 3; tira cerrar-filtro input keyevent 4
  sleep 4; punto "El villano loco|Las conspiraciones" && tira mantener-portada input swipe $P $P 900; sleep 2; adb shell settings put global animator_duration_scale 1; SEG=7 VEL=1 toca_tira aviso "Marcar como leído"; adb shell settings put global animator_duration_scale 6; sleep 4
  toca_tira a-historial Historial; sleep 3; toca_tira a-mas Más; sleep 3; toca_tira a-explorar Explorar; sleep 4; toca_tira sub-explorar Extensiones; sleep 3
  ir probar-pantalla:Library 6; tocar "El villano loco|Las conspiraciones"; sleep 6; toca_tira abrir-lector "Continuar*|Empezar a leer|Reanudar*"; sleep 6
  tira lector-barras input tap $((W/2)) $((H/2)); sleep 3; tira lector-barras-fuera input tap $((W/2)) $((H/2)); sleep 3; tira lector-pagina input tap $((W/2)) $((H*88/100)); sleep 3; tira volver-lector input keyevent 4
  ir probar-pantalla:More 6; bajar; SEG=9 toca_tira abrir-ajustes Ajustes; sleep 4; toca_tira abrir-aspecto Aspecto; sleep 4; toca_tira cambiar-dia Día; sleep 3; toca_tira cambiar-noche Noche; sleep 3; tira volver-ajustes input keyevent 4
  ir probar-pantalla:Search 6; tocar Fuentes; sleep 2; toca_tira abrir-catalogo "Prueba 1001"; sleep 8; tira catalogo-baja input swipe $((W/2)) $((H*75/100)) $((W/2)) $((H*20/100)) 200; sleep 3; tira volver-catalogo input keyevent 4
  ir probar-pantalla:History 6; tira historial-desliza input swipe $((W*80/100)) $((H*45/100)) $((W*20/100)) $((H*45/100)) 600
  ir probar-pantalla:Updates 6; tira novedades-tirar input swipe $((W/2)) $((H*35/100)) $((W/2)) $((H*80/100)) 700
  ir probar-ruta:Categorias 6; tira volver-gesto input swipe 2 $((H/2)) $((W*60/100)) $((H/2)) 500; }

# Volver de un manga a la búsqueda global: tiene que seguir donde iba.
volver_busqueda() { ir 'abrir-url:prueba' 40; cap 1-buscando; for i in 1 2 3 4 5 6; do adb shell input swipe $((W/2)) $((H*80/100)) $((W/2)) $((H*30/100)) 150; sleep 0.6; done; cap 2-abajo
  tocar "Resultado *" 4; echo "toqué en $P" >> $OUT; cap 3-toque; sleep 10; cap 4-manga; adb shell input keyevent 4; sleep 2; cap 5-vuelta; sleep 15; cap 6-sigue; adb shell input swipe $((W/2)) $((H*30/100)) $((W/2)) $((H*80/100)) 150; sleep 2; cap 7-arriba; }
case $E in mov*) movimiento;; busca) volver_busqueda;; mantener) mantenidos;; *) pantallas;; esac
adb logcat -d | grep -E "FATAL EXCEPTION|OutOfMemoryError|ANR in" -A12 | head -60 >> $OUT
cat $OUT
python3 - "$E" <<'P'
import base64,glob,io,os,sys
from PIL import Image
for f in sorted(glob.glob('caps/*.png')):
    n=os.path.basename(f)[:-4]
    try: im=Image.open(f).convert('RGB')
    except Exception as e: print('mala',n,e); continue
    if not n.startswith('mov-'):
        a=1100 if im.width>im.height or sys.argv[1]=='tablet' else 540; im=im.resize((a if im.width>im.height else min(a,700),round(im.height*(a if im.width>im.height else min(a,700))/im.width)),Image.LANCZOS)
    b=io.BytesIO(); im.save(b,'WEBP',quality=74,method=6); s=base64.b64encode(b.getvalue()).decode()
    for i in range(0,len(s),4000): print(f'IMG|{n}|{i//4000}|{s[i:i+4000]}')
for f in sorted(glob.glob('caps/vid-*.mp4')):
    n=os.path.basename(f)[:-4]; s=base64.b64encode(open(f,'rb').read()).decode()
    for i in range(0,len(s),4000): print(f'IMG|{n}|{i//4000}|{s[i:i+4000]}')
P
