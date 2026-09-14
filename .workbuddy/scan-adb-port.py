import socket
import concurrent.futures

HOST = "10.192.115.246"
LO, HI = 30000, 45001


def probe(port):
    s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    s.settimeout(0.35)
    try:
        rc = s.connect_ex((HOST, port))
        return port if rc == 0 else None
    except Exception:
        return None
    finally:
        try:
            s.close()
        except Exception:
            pass


open_ports = []
with concurrent.futures.ThreadPoolExecutor(max_workers=300) as ex:
    for r in ex.map(probe, range(LO, HI)):
        if r:
            open_ports.append(r)

print("OPEN PORTS:", open_ports)
