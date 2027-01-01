#!/bin/bash
# vigia.sh <pid>: si el emulador se apaga solo, lo dice, cuenta por qué (memoria del servidor y avisos del núcleo) y termina la prueba.
# Sin esto, adb se quedaba esperándolo una hora.
mal=0; adb wait-for-device; (while kill -0 $1 2>/dev/null; do adb logcat -v time >> logcat-entero.txt 2>/dev/null; sleep 2; done) &
P=$(pgrep -f qemu-system | head -1); sudo apt-get install -y -qq gdb >/dev/null 2>&1
sudo gdb -p $P -batch -ex 'set pagination off' -ex 'handle all nostop noprint pass' -ex 'handle SIGSEGV SIGABRT SIGILL SIGBUS SIGFPE SIGTRAP stop print pass' -ex c -ex 'info threads' -ex bt > gdb.txt 2>&1 &
mal=0
while sleep 5 && kill -0 $1 2>/dev/null; do
  echo "$(date +%T) usada/libre MB $(free -m | awk 'NR==2{print $3"/"$7}') emulador MB $(ps -eo rss,args | awk '/qemu-system/ && !/awk/{s+=$1} END{print int(s/1024)}')" >> memoria-servidor.txt
  if timeout 4 adb get-state 2>/dev/null | grep -q device; then mal=0; else mal=$((mal+1)); fi
  if [ $mal -ge 9 ]; then
    echo "EL EMULADOR SE APAGÓ"; tail -16 memoria-servidor.txt; sudo dmesg | grep -iE "segfault|oom|killed process|qemu|traps" | tail -12
    echo "--- pila"; grep -nE "received signal|^#|^\* " gdb.txt | cut -c1-200 | head -45
    echo "--- app"; grep -vE "chatty|GC_|PackageManager" logcat-entero.txt | tail -25 | cut -c1-200
    H=$(pgrep -P $1 | grep -v "^$$\$"); kill -9 $1 $H 2>/dev/null; exit
  fi
done
