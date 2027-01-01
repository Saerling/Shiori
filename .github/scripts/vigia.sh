#!/bin/bash
# vigia.sh <pid>: si el emulador se apaga solo, lo dice, cuenta por qué (memoria del servidor y avisos del núcleo) y termina la prueba.
# Sin esto, adb se quedaba esperándolo una hora.
mal=0; adb wait-for-device; (while kill -0 $1 2>/dev/null; do adb logcat -v time >> logcat-entero.txt 2>/dev/null; sleep 2; done) & B=$!
(sudo apt-get update -qq; sudo apt-get install -y -qq gdb) >/dev/null 2>&1; P=$(pgrep -f qemu-system | head -1); EX=$(readlink /proc/$P/exe)
sudo sysctl -qw kernel.core_pattern=/mnt/core.%p kernel.core_uses_pid=0; sudo chmod 777 /mnt; sudo prlimit --pid $P --core=unlimited
mal=0
while sleep 5 && kill -0 $1 2>/dev/null; do
  echo "$(date +%T) usada/libre MB $(free -m | awk 'NR==2{print $3"/"$7}') emulador MB $(ps -eo rss,args | awk '/qemu-system/ && !/awk/{s+=$1} END{print int(s/1024)}')" >> memoria-servidor.txt
  if timeout 4 adb get-state 2>/dev/null | grep -q device; then mal=0; else mal=$((mal+1)); fi
  if [ $mal -ge 9 ]; then
    echo "EL EMULADOR SE APAGÓ"; tail -16 memoria-servidor.txt; sudo dmesg | grep -iE "segfault|oom|killed process|qemu|traps" | tail -12
    echo "--- pila"; ls -la /mnt | tail -4; C=$(ls /mnt/core.* 2>/dev/null | head -1); [ -n "$C" ] && timeout 150 sudo gdb -batch -ex bt -ex 'x/4i $pc-9' -ex 'info registers rip rsi rdi rdx rcx rax' "$EX" "$C" > gdb.txt 2>&1; grep -nE "received signal|^#|^=>|^r[a-z]+ |^ +0x|^\* " gdb.txt | cut -c1-200 | head -45
    echo "--- app"; grep -vE "chatty|GC_|PackageManager" logcat-entero.txt | tail -25 | cut -c1-200
    grep -cE . gdb.txt; grep -m3 -i "terminated\|no such\|not found" gdb.txt; cp memoria-servidor.txt caps/ 2>/dev/null
    kill -9 $B $1 $(pgrep -P $1 | grep -v "^$$\$"); pkill -9 python3; pkill -9 adb; exit
  fi
done
