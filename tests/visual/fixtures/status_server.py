"""A stand-in for two Minecraft servers' status pings on 127.0.0.1, for the menus capture scene
(scenarios/ui6port-p6.txt). Loopback only; needs Pillow; quits after the seconds given (default 1500)."""
import base64
import io
import json
import socket
import struct
import sys
import threading
import time

from PIL import Image, ImageDraw

SERVERS = {25601: ('A test server for screenshots', 128, 500, (61, 153, 246)),
           25602: ('Survival, season 3', 4, 20, (86, 180, 110))}


def favicon(colour):
    image = Image.new('RGBA', (64, 64), colour + (255,))
    draw = ImageDraw.Draw(image)
    draw.ellipse((16, 16, 48, 48), fill=(255, 255, 255, 255))
    out = io.BytesIO()
    image.save(out, 'PNG')
    return 'data:image/png;base64,' + base64.b64encode(out.getvalue()).decode()


def read(sock, count):
    data = b''
    while len(data) < count:
        more = sock.recv(count - len(data))
        if not more:
            raise EOFError
        data += more
    return data


def varint(data, at):
    value = shift = 0
    while True:
        byte = data[at]
        at += 1
        value |= (byte & 0x7F) << shift
        shift += 7
        if not byte & 0x80:
            return value, at


def encode(value):
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        out.append(byte | (0x80 if value else 0))
        if not value:
            return bytes(out)


def packet(sock):
    length = shift = 0
    while True:
        byte = read(sock, 1)[0]
        length |= (byte & 0x7F) << shift
        shift += 7
        if not byte & 0x80:
            return read(sock, length)


def send(sock, body):
    sock.sendall(encode(len(body)) + body)


def serve(sock, motd, online, most, colour):
    with sock:
        sock.settimeout(10)
        try:
            hello = packet(sock)
            _, at = varint(hello, 0)
            protocol, _ = varint(hello, at)
            packet(sock)
            status = json.dumps({'version': {'name': '26.3', 'protocol': protocol},
                                 'players': {'max': most, 'online': online},
                                 'description': motd, 'favicon': favicon(colour)}).encode()
            send(sock, b'\x00' + encode(len(status)) + status)
            ping = packet(sock)
            send(sock, ping)
        except (EOFError, OSError, IndexError, struct.error):
            pass


def listen(port, info):
    server = socket.socket()
    server.bind(('127.0.0.1', port))
    server.listen()
    while True:
        sock, _ = server.accept()
        threading.Thread(target=serve, args=(sock,) + info, daemon=True).start()


for number, details in SERVERS.items():
    threading.Thread(target=listen, args=(number, details), daemon=True).start()
# ends by itself, in case nobody stops it
time.sleep(float(sys.argv[1]) if len(sys.argv) > 1 else 1500)
