"""Build a self-contained x64 Windows desktop EXE from a clean CPython distribution."""
import argparse
import hashlib
import math
import os
from pathlib import Path
import struct
import subprocess
import zipfile
import zlib

HERE = Path(__file__).resolve().parent
BUILD = HERE / 'build'
NODE = 'node-v22.24.0-win-x64'
MUTAGEN = 'mutagen-1.48.1-py3-none-any.whl'
APP = """Bedside.pyw server.mjs windows/VERSION web/remote.html
desktop/launcher.py desktop/panel.py desktop/network.ps1 desktop/radio.py desktop/updates.mjs
server/listener.mjs server/local_lyrics.py server/display.mjs server/collection.mjs server/devices.mjs server/library.mjs server/lyrics.mjs server/roon.mjs server/signal.mjs server/sleep.mjs"""


def icon():
    # Bedside's five equalizer bars, in the same proportions as the Android mark.
    def chunk(kind, data):
        return struct.pack('>I',len(data)) + kind + data + struct.pack('>I',zlib.crc32(kind+data))

    def pixel(x,y):
        if math.hypot(max(0,abs(x)-34),max(0,abs(y)-34)) > 30:
            return bytes(4)
        for i, h in enumerate((3,7,10,5,2)):
            if math.hypot(x-(i-2)*16,max(0,abs(y)-h*3.5)) < 4.6:
                return bytes((255,194,146,255))
        return bytes((42,29,25,255))

    data = b''.join(b'\0' + b''.join(pixel(x-63.5,y-63.5) for x in range(128)) for y in range(128))
    png = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR',struct.pack('>IIBBBBB',128,128,8,6,0,0,0))
           + chunk(b'IDAT',zlib.compress(data)) + chunk(b'IEND',b''))
    return struct.pack('<HHHBBBBHHII',0,1,1,128,128,0,0,1,32,len(png),22) + png


def verified(path, digest):
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(f'Unexpected checksum for {path.name}')
    return zipfile.ZipFile(path)


def bundle(target, python, packages):
    with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED, compresslevel=6) as out:
        for name in APP.split():
            out.write(HERE.parent / name, name)
        for name in ('check.py','THIRD-PARTY.md'):
            out.write(HERE / name, name)
        out.write(BUILD / 'bedside.ico', 'bedside.ico')
        with verified(packages / (NODE+'.zip'), '4263b6f719b291ceec663d4416100e745429f3981e76eb97d362409e635e3366') as node:
            for file in node.namelist():
                name = file.removeprefix(NODE+'/')
                if name in ('node.exe','LICENSE') or (name.startswith('node_modules/npm/node_modules/qrcode-terminal/')
                        and name.endswith(('.js','LICENSE','package.json')) and '/example/' not in name):
                    out.writestr(name,node.read(file))
        for name in ('python.exe','pythonw.exe','python3.dll','python312.dll','LICENSE.txt',
                     'vcruntime140.dll','vcruntime140_1.dll'):
            out.write(python / name, 'python/'+name)
        # Explicit search paths isolate the package from any installed Python and user site.
        out.writestr('python/python312._pth', 'Lib\nDLLs\nLib/site-packages\n..\n')
        for name in ('_tkinter.pyd','tcl86t.dll','tk86t.dll','_ctypes.pyd','libffi-8.dll',
                     '_queue.pyd','_socket.pyd','_overlapped.pyd','_asyncio.pyd',
                     'select.pyd','_uuid.pyd','unicodedata.pyd',
                     '_decimal.pyd','_bz2.pyd','_lzma.pyd','_elementtree.pyd','pyexpat.pyd'):
            out.write(python / 'DLLs' / name, 'python/DLLs/'+name)
        for folder in ('Lib','tcl/tcl8.6','tcl/tk8.6'):
            for path in sorted((python/folder).rglob('*')):
                rel = path.relative_to(python)
                if not path.is_file() or set(rel.parts) & {'site-packages','__pycache__','demos','idlelib',
                                                           'ensurepip','turtledemo','test','tests'}:
                    continue
                if folder=='Lib' and path.suffix!='.py':
                    continue
                out.write(path, 'python/'+rel.as_posix())
        with verified(packages/MUTAGEN,'4f077fe87d3fc7fba259aa63d8c026b18382ca6a42ef37c61e16f1b1b5b82fe7') as wheel:
            for name in wheel.namelist():
                if name.startswith(('mutagen/','mutagen-1.48.1.dist-info/')):
                    out.writestr('python/Lib/site-packages/'+name,wheel.read(name))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--python',type=Path,required=True)
    parser.add_argument('--packages',type=Path,required=True)
    args = parser.parse_args()
    BUILD.mkdir(exist_ok=True)
    (BUILD/'bedside.ico').write_bytes(icon())
    target = BUILD/'bundle.zip'
    bundle(target,args.python,args.packages)
    (BUILD/'id.txt').write_text(hashlib.sha256(target.read_bytes()).hexdigest()[:20],encoding='ascii')
    compiler = Path(os.environ['SystemRoot'])/'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
    version = (HERE/'VERSION').read_text('ascii').strip()
    if f'AssemblyVersion("{version}.0")' not in (HERE/'Bedside.cs').read_text('utf8'):
        raise ValueError('Windows VERSION does not match AssemblyVersion')
    exe = f'Bedside-Windows-x64-{version}.exe'
    subprocess.run([str(compiler),'/nologo','/codepage:65001','/main:VersionTest','/r:System.Drawing.dll',
                    '/r:System.Windows.Forms.dll','/r:System.IO.Compression.dll','/r:System.IO.Compression.FileSystem.dll',
                    '/out:VersionTest.exe',str(HERE/'Bedside.cs'),str(HERE/'RoonPaths.cs'),str(HERE/'VersionTest.cs')],cwd=BUILD,check=True)
    subprocess.run([str(BUILD/'VersionTest.exe')],cwd=BUILD,check=True)
    subprocess.run([str(compiler),'/nologo','/target:winexe','/platform:x64','/optimize+','/codepage:65001','/r:System.Drawing.dll',
                    '/r:System.Windows.Forms.dll','/r:System.IO.Compression.dll','/r:System.IO.Compression.FileSystem.dll',
                    '/win32icon:bedside.ico','/resource:bundle.zip,bundle','/resource:id.txt,id',
                    '/out:'+exe,str(HERE/'Bedside.cs'),str(HERE/'RoonPaths.cs')],cwd=BUILD,check=True)
    print(BUILD/exe)


if __name__ == '__main__':
    main()
