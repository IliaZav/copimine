"""Minimal RCON client for the isolated local stand. Never used on production."""
import socket, struct, sys

def packet(pid, kind, body):
    payload = struct.pack('<ii', pid, kind) + body.encode('utf-8') + b'\x00\x00'
    return struct.pack('<i', len(payload)) + payload

def read(sock):
    raw = sock.recv(4)
    if len(raw) != 4:
        raise SystemExit('short rcon header')
    length = struct.unpack('<i', raw)[0]
    data = b''
    while len(data) < length:
        chunk = sock.recv(length - len(data))
        if not chunk:
            raise SystemExit('short rcon body')
        data += chunk
    return struct.unpack('<ii', data[:8]), data[8:-2].decode('utf-8', 'replace')

def main():
    if len(sys.argv) < 2:
        raise SystemExit('usage: rcon_test.py <command>')
    command = ' '.join(sys.argv[1:])
    port = int(sys.argv[0] and __import__('os').environ.get('RCON_PORT', '25600'))
    password = __import__('os').environ.get('RCON_PASSWORD', 'test-rcon')
    with socket.create_connection(('127.0.0.1', port), timeout=20) as sock:
        sock.sendall(packet(1, 3, password))
        print(read(sock)[1])
        sock.sendall(packet(2, 2, command))
        print(read(sock)[1])

if __name__ == '__main__':
    main()