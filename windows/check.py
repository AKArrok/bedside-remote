"""Offline check for the packaged runtimes. No Roon, firewall or user data access."""
import asyncio
import os
from pathlib import Path
import socket
import subprocess
import sys
import tkinter

from desktop import launcher, panel, radio
from server import local_lyrics
import mutagen

root = Path(__file__).resolve().parent
assert sys.flags.isolated and Path(sys.executable).parent == root / 'python'
assert Path(launcher.NODE) == root / 'node.exe'
assert asyncio.get_event_loop_policy() and socket.AF_BLUETOOTH and socket.BTPROTO_RFCOMM
assert local_lyrics.mutagen and Path(mutagen.__file__).is_relative_to(root)
window = tkinter.Tk()
window.withdraw()
window.iconbitmap(str(root / 'bedside.ico'))
view = panel.PairingPanel(window, window.destroy, lambda: None)
window.update_idletasks()
window.destroy()
subprocess.run([os.environ['BEDSIDE_PYTHON'], '-I', '-B', 'server/local_lyrics.py'],
               input=b'{}', check=True, stdout=subprocess.PIPE, creationflags=subprocess.CREATE_NO_WINDOW)
subprocess.run([launcher.NODE, '--input-type=module', '-e', """
    import {createRequire} from 'node:module';
    import {readFileSync} from 'node:fs';
    import {localLyrics} from './server/lyrics.mjs';
    import './server/library.mjs';
    import './server/roon.mjs';
    import './desktop/updates.mjs';
    const require=createRequire(import.meta.url);
    const QR=require('./node_modules/npm/node_modules/qrcode-terminal/vendor/QRCode');
    const qr=new QR(-1,0);
    qr.addData('Bedside');qr.make();
    if(!qr.modules.length || !readFileSync('web/remote.html','utf8').includes('Bedside'))process.exit(1);
    await localLyrics({});
"""], check=True, creationflags=subprocess.CREATE_NO_WINDOW)
