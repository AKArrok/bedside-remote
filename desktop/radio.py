"""Private RFCOMM transport for Bedside. No LAN listener or system pairing changes."""
import ctypes as ct
import http.client
import json
import re
import socket
import struct
import threading
import uuid
from contextlib import contextmanager

SERVICE = uuid.UUID('7ff3833a-efa7-4e70-99dc-f04938edb012')
POST = {'/pair', '/challenge', '/resume', '/command', '/library', '/collection', '/lyrics'}
GET = re.compile(r'/(state|collection|(?:art|queue|signal)/[A-Za-z0-9_%~.:-]{1,512}|thumb/[\w-]{16}/\d{1,7})')
HEADERS = {'Authorization', 'X-Pair-Code', 'X-Bedside-Key', 'X-Bedside-Id', 'X-Bedside-Signature'}


def dispatch(frame, port):
    path = frame['path']
    payload = frame.get('body')
    headers = frame['headers']
    if not isinstance(headers, dict) or not headers.keys() <= HEADERS:
        raise ValueError()
    if not all(isinstance(v, str) and v.isascii() and v.isprintable() and len(v) <= 250 for v in headers.values()):
        raise ValueError()
    if not isinstance(path, str):
        raise ValueError()
    if payload is None:
        if not GET.fullmatch(path):
            raise ValueError()
    elif path not in POST or not isinstance(payload, str) or len(payload.encode()) > 800:
        raise ValueError()
    conn = http.client.HTTPConnection('127.0.0.1', port, timeout=20)
    try:
        headers = {**headers, 'Origin': f'http://127.0.0.1:{port}', 'X-Bedside-Client': 'android',
                   'X-Bedside-Transport': 'bluetooth', 'Content-Type': 'application/json'}
        conn.request('GET' if payload is None else 'POST', path,
                     None if payload is None else payload.encode(), headers)
        response = conn.getresponse()
        data = response.read(4194305)
        if len(data) > 4194304:
            raise ValueError()
        return response.status, data
    finally:
        conn.close()


def handle(peer, handler):
    with peer, peer.makefile('rb') as incoming:
        peer.settimeout(35)
        while True:
            head = incoming.read(4)
            if not head:
                return
            size, = struct.unpack('!I', head)
            if not 0 < size <= 4096:
                raise ValueError()
            frame = json.loads(incoming.read(size))
            if not isinstance(frame, dict):
                raise ValueError()
            code, answer = handler(frame)
            peer.sendall(struct.pack('!II', code, len(answer)) + answer)


class Address(ct.Structure):
    _fields_ = [('address',ct.c_void_p), ('length',ct.c_int)]


class Endpoints(ct.Structure):
    _fields_ = [('local',Address), ('remote',Address), ('kind',ct.c_int), ('protocol',ct.c_int)]


class Query(ct.Structure):
    _fields_ = [('size',ct.c_uint32), ('name',ct.c_wchar_p), ('service',ct.c_void_p),
                ('version',ct.c_void_p), ('comment',ct.c_void_p), ('namespace',ct.c_uint32),
                ('provider',ct.c_void_p), ('context',ct.c_void_p), ('protocol_count',ct.c_uint32),
                ('protocols',ct.c_void_p), ('query',ct.c_void_p), ('count',ct.c_uint32),
                ('addresses',ct.POINTER(Endpoints)), ('flags',ct.c_uint32), ('blob',ct.c_void_p)]


@contextmanager
def advertised(channel):
    # Windows SOCKADDR_BTH is packed to one byte. The SDP service is process-scoped.
    addr = ct.create_string_buffer(struct.pack('<HQ16sI', socket.AF_BLUETOOTH, 0, bytes(16), channel))
    guid = ct.create_string_buffer(SERVICE.bytes_le)
    endpoints = Endpoints(Address(ct.addressof(addr),30), Address(),socket.SOCK_STREAM,socket.BTPROTO_RFCOMM)
    query = Query(size=ct.sizeof(Query), name='Bedside Remote', service=ct.addressof(guid),
                  namespace=16, count=1, addresses=ct.pointer(endpoints))
    ws = ct.WinDLL('ws2_32')
    def change(operation):
        if ws.WSASetServiceW(ct.byref(query),operation,0):
            raise ct.WinError(ws.WSAGetLastError())
    change(0)
    try:
        yield
    finally:
        change(2)


@contextmanager
def listen():
    with socket.socket(socket.AF_BLUETOOTH,socket.SOCK_STREAM,socket.BTPROTO_RFCOMM) as server:
        server.setsockopt(3,-2147483647,1)  # SO_BTH_AUTHENTICATE
        server.setsockopt(3,2,1)            # SO_BTH_ENCRYPT
        server.bind(('00:00:00:00:00:00',-1))
        server.listen(1)
        with advertised(server.getsockname()[1]):
            yield server


def serve(events, port):
    try:
        with listen() as server:
            while True:
                events.put('Bluetooth ready')
                peer, _ = server.accept()
                try:
                    handle(peer, lambda frame: dispatch(frame, port))
                except (OSError, KeyError, TypeError, ValueError, struct.error, http.client.HTTPException):
                    pass
    except (OSError, AttributeError) as e:
        events.put('Bluetooth error ' + str(getattr(e, 'winerror', '') or ''))
