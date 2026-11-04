#!/system/bin/sh
set -eu
launcher=$1
case_name=$2
markers=$3
pidfile="$markers/$case_name"
child=''
parent=''
trap '[ -z "$child" ] || kill -KILL "$child" 2>/dev/null || true; [ -z "$parent" ] || kill -KILL "$parent" 2>/dev/null || true' EXIT
mkdir -p "$markers"
/system/bin/sh -c '
    if [ "$1" = guarded ]; then
        "$2" "$$" /system/bin/sleep 20 > "$3.pid" &
    else
        /system/bin/sleep 20 &
    fi
    echo "$$ $!" > "$3"
    wait
' child "$case_name" "$launcher" "$pidfile" &
parent=$!
for delay in 1 2 3 4 5; do
    [ ! -s "$pidfile" ] || break
    sleep 0.1
done
read actual_parent child < "$pidfile"
[ "$actual_parent" = "$parent" ]
if [ "$case_name" = guarded ]; then
    for delay in 1 2 3 4 5; do
        [ ! -s "$pidfile.pid" ] || break
        sleep 0.1
    done
    [ "$(cat "$pidfile.pid")" = "$child" ]
fi
[ "$(cat "/proc/$child/comm")" = sleep ]
kill -KILL "$parent"
wait "$parent" 2>/dev/null || true
sleep 0.4
if [ -r "/proc/$child/stat" ] && [ "$(awk '{print $3}' "/proc/$child/stat")" != Z ]; then
    [ "$case_name" = baseline ]
    echo "PASS baseline shell child survives SIGKILL when Android app cleanup is absent"
else
    [ "$case_name" = guarded ]
    echo "PASS guarded shell child dies after SIGKILL with no Android app cleanup"
    child=''
fi
