"""Bedside's local, per-network Windows startup settings."""
import json
import os
import re
import subprocess
from ipaddress import IPv4Address, IPv4Network
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VERSION = (ROOT / 'windows' / 'VERSION').read_text('ascii').strip()
RELEASES = 'https://github.com/AKArrok/bedside-remote/releases'
SETTINGS = Path(os.environ.get('BEDSIDE_DATA_DIR') or ROOT / '.local') / 'startup.json'
NODE = str(ROOT / 'node.exe') if (ROOT / 'node.exe').is_file() else 'node.exe'
POWERSHELL = Path(os.environ.get('SystemRoot', '')) / 'System32/WindowsPowerShell/v1.0/powershell.exe'


def newer_release():
    version = subprocess.check_output([NODE, 'desktop/updates.mjs'], cwd=ROOT, timeout=10,
                                      creationflags=subprocess.CREATE_NO_WINDOW).decode('ascii').strip()
    if not re.fullmatch(r'[0-9]{1,6}\.[0-9]{1,6}\.[0-9]{1,6}', version):
        raise ValueError('Invalid release version')
    if tuple(map(int, version.split('.'))) > tuple(map(int, VERSION.split('.'))):
        return version
    return None


def network_command(mode, *args):
    return [str(POWERSHELL), '-NoProfile', '-NonInteractive', '-File',
            str(ROOT / 'desktop/network.ps1'), '-Mode', mode, *map(str, args)]


def inspect():
    version = subprocess.check_output([NODE, '--version'], creationflags=subprocess.CREATE_NO_WINDOW,
                                      timeout=6).decode().strip()
    if tuple(map(int, version.lstrip('v').split('.')[:2])) < (22, 16):
        raise RuntimeError('请安装 Node.js 22.16 或更高版本后重试')
    try:
        raw = subprocess.check_output(network_command('Inspect'), creationflags=subprocess.CREATE_NO_WINDOW,
                                      timeout=30)
    except subprocess.CalledProcessError as error:
        if error.returncode == 2:
            raise RuntimeError('正在运行的 Roon 路径已变化或无法读取，请重启 Bedside 重新检查') from error
        raise
    return json.loads(raw.decode('utf-8-sig'))


def accepts(card, phone):
    if not isinstance(phone, str):
        return False
    try:
        ip = IPv4Address(phone)
        subnet = IPv4Network((card['address'], card['prefix']), strict=False)
        return (ip in subnet and ip not in (subnet.network_address, subnet.broadcast_address)
                and str(ip) != card['address'])
    except ValueError:
        return False


def saved_pair(cards, path=SETTINGS):
    try:
        data = json.loads(path.read_text('utf8'))
        options = [card for card in cards if card['profile'] == data['profile']
                   and accepts(card, data['phone'])]
        for card in options:
            if card['address'] == data['address']:
                return card, data['phone']
        if len(options) == 1:
            return options[0], data['phone']
    except (ValueError, OSError, KeyError, TypeError):
        pass
    return None


def remember(card, phone, path=SETTINGS):
    if not accepts(card, phone):
        raise ValueError('Invalid phone address')
    path.parent.mkdir(exist_ok=True)
    path.write_text(json.dumps(dict(profile=card['profile'], address=card['address'], phone=phone)), 'utf8')


def offline_roots():
    from server.local_lyrics import music_directories
    probe = """$ErrorActionPreference='Stop'
    $names=[Diagnostics.Process]::GetProcesses().ProcessName
    if ($names -and !($names -like 'Roon*')) { 'offline' }"""
    try:
        result = subprocess.check_output([str(POWERSHELL), '-NoProfile', '-NonInteractive', '-Command', probe],
                                         creationflags=subprocess.CREATE_NO_WINDOW, timeout=3)
        if result.strip() == b'offline':
            roots = json.dumps(list(map(str, music_directories(os.environ))), ensure_ascii=False)
            if len(roots) < 16000:
                return roots
    except (OSError, subprocess.SubprocessError, ValueError):
        pass
    return None


def start_roon():
    app = Path(os.environ.get('BEDSIDE_ROON_DIR', '')) / 'Roon.exe'
    if not app.is_absolute() or not app.is_file():
        raise FileNotFoundError(app)
    roots = offline_roots()
    subprocess.Popen([str(app)], cwd=app.parent)
    return roots


def permit(server_id, card, phone, port, events):
    command = network_command('Request', '-ServerId', server_id, '-PanelId', os.getpid(),
                              '-Nic', card['nic'], '-Profile', card['profile'],
                              '-LocalIP', card['address'], '-Phone', phone, '-Port', port)
    try:
        with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                              creationflags=subprocess.CREATE_NO_WINDOW) as helper:
            if helper.stdout.readline().strip() == b'active':
                events.put('permitted')
                helper.wait()
                events.put('ended')
            else:
                events.put('declined' if helper.wait() == 2 else 'failed')
    except OSError:
        events.put('failed')
