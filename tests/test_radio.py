import json
import struct
import socket
import threading
import unittest
from unittest.mock import patch
from desktop import radio


class RadioTest(unittest.TestCase):
    def test_frames(self):
        client, peer = socket.socketpair()
        requests = []
        def receive(frame):
            requests.append(frame)
            return 200, b'{"ok":true}'
        worker = threading.Thread(target=radio.handle,args=(peer,receive))
        worker.start()
        with client, client.makefile('rb') as f:
            client.settimeout(3)
            for path in ['/challenge','/resume','/state','/queue/zone','/command','/art/example']:
                data = json.dumps({'path':path,'headers':{}}).encode()
                buf = struct.pack('!I',len(data)) + data
                client.sendall(buf[:2])
                client.sendall(buf[2:])
                code, size = struct.unpack('!II',f.read(8))
                self.assertEqual(code,200)
                self.assertTrue(json.loads(f.read(size))['ok'])
        worker.join(3)
        self.assertEqual(len(requests),6)
        self.assertFalse(worker.is_alive())

    @patch('desktop.radio.http.client.HTTPConnection')
    def test_relay(self, factory):
        response = factory.return_value.getresponse.return_value
        response.status = 200
        response.read.return_value = b'{}'
        for invalid in [{'path':'/command'}, {'path':'/other'}, {'path':'/state','headers':{'Host':'other'}}]:
            with self.assertRaises(ValueError):
                radio.dispatch({'headers':{},**invalid}, 52123)
        factory.assert_not_called()
        frame = dict(path='/command',headers={'Authorization':'Bearer test'},body='{}')
        self.assertEqual(radio.dispatch(frame, 52123),(200,b'{}'))
        factory.assert_called_once_with('127.0.0.1',52123,timeout=20)
        method, path, body, headers = factory.return_value.request.call_args.args
        self.assertEqual((method,path,body),('POST','/command',b'{}'))
        self.assertEqual(headers['Origin'],'http://127.0.0.1:52123')
        self.assertEqual(headers['X-Bedside-Client'],'android')
        self.assertEqual(headers['Authorization'],'Bearer test')


if __name__ == '__main__':
    unittest.main()
