from pathlib import Path
import os
import re
import socket
import subprocess
import sys
import time

app = 'app.aster.vpn'
sdk = Path(os.environ['LOCALAPPDATA']) / 'Android/Sdk'
adb = [str(sdk / 'platform-tools/adb.exe'), '-s', 'emulator-5582']
log_tag = 'ClickHideSidecarQA'
mode, apk, *protocols = sys.argv[1:]

def run(*args):
    return subprocess.run(adb + list(args), check=True, capture_output=True,
                          encoding='utf-8', errors='replace', timeout=30).stdout.strip()

def wait_for(description, check, timeout=20):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = check()
        if result:
            return result
        time.sleep(.15)
    raise AssertionError(description)

def rows():
    return [line.split(maxsplit=3) for line in run('shell','ps','-A','-o','PID,PPID,NAME,ARGS').splitlines()[1:]]

def socks_alive(port):
    try:
        with socket.create_connection(('127.0.0.1',port), timeout=.5) as connection:
            connection.sendall(b'\x05\x01\x02')
            return connection.recv(2) == b'\x05\x02'
    except OSError:
        return False

assert run('shell','getprop','ro.kernel.qemu') == '1'
assert run('shell','getprop','sys.boot_completed') == '1'
assert 'Success' in run('install','--no-incremental','-r',apk)
for protocol in protocols or ['xray','mieru']:
    run('logcat','-c')
    instrument = subprocess.Popen(adb+['shell','am','instrument','-w','-r','-e','protocol',
                                       protocol,app+'/.SidecarDeathTest'],
                                  stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    port = None
    try:
        ready = wait_for('No readiness marker',lambda: re.search(
            'READY '+protocol+r' (\d+) (\d+)',run('logcat','-d','-s',log_tag)))
        parent, remote_port = ready.groups()
        native = wait_for('Could not locate native child',lambda: next((
            row[0] for row in rows() if row[1] == parent and ('lib'+protocol+'.so') in row[3]),None))
        port = int(run('forward','tcp:0','tcp:'+remote_port))
        wait_for('Authenticated SOCKS port did not accept a greeting',lambda: socks_alive(port),3)
        wait_for('Parent did not reach SIGKILL',lambda: 'KILL '+parent in run('logcat','-d','-s',log_tag),10)
        wait_for('Parent still running',lambda: all(row[0] != parent for row in rows()),5)
        time.sleep(.6)
        child_alive = any(row[0] == native and ('lib'+protocol+'.so') in row[3] for row in rows())
        port_alive = socks_alive(port)
        print(f'{mode} {protocol}: parent killed, native process alive={child_alive}, SOCKS responds={port_alive}',flush=True)
        if mode == 'candidate':
            assert not child_alive and not port_alive
        elif child_alive and port_alive:
            print(f'REPRODUCED {protocol} orphan',flush=True)
    except BaseException:
        print(run('logcat','-d','-s',log_tag),flush=True)
        raise
    finally:
        if port is not None:
            run('forward','--remove','tcp:'+str(port))
        if instrument.poll() is None:
            instrument.kill()
        instrument.communicate(timeout=5)
