"""Windows pairing panel. The QR and session link stay on this PC."""
import ctypes
import json
import os
import queue
import subprocess
import sys
import threading
import tkinter as tk
from tkinter import ttk, messagebox
from desktop.panel import PairingPanel, BG, UI, TEXT, SUBTLE, ACCENT, WARN, GREEN
from desktop import launcher

radio = sys.argv[1:] == ['127.0.0.1', '--bluetooth']
auto = sys.argv[1:] == ['--auto']
if auto:
    kernel = ctypes.windll.kernel32
    kernel.CreateMutexW.restype = ctypes.c_void_p
    mutex = kernel.CreateMutexW(None, False, 'Local\\BedsideAutoPanel')
    if mutex and kernel.GetLastError() == 183:
        user = ctypes.windll.user32
        user.FindWindowW.restype = ctypes.c_void_p
        hwnd = user.FindWindowW('TkTopLevel', 'Bedside · 手机遥控')
        if hwnd:
            user.ShowWindow(ctypes.c_void_p(hwnd), 9)
            user.SetForegroundWindow(ctypes.c_void_p(hwnd))
        sys.exit()
ctypes.windll.user32.SetProcessDPIAware()
root = tk.Tk()
root.title('Bedside · 手机遥控' if auto else 'Bedside Remote')
if (launcher.ROOT / 'bedside.ico').is_file():
    root.iconbitmap(str(launcher.ROOT / 'bedside.ico'))
root.configure(bg=BG)
root.resizable(False, False)
try:
    dark = ctypes.c_int(1)
    hwnd = ctypes.windll.user32.GetParent(root.winfo_id())
    ctypes.windll.dwmapi.DwmSetWindowAttribute(hwnd, 20, ctypes.byref(dark), ctypes.sizeof(dark))
except OSError:
    pass

events = queue.Queue()
proc = current = None
connected = online = False
release_results = queue.Queue()
checking = open_after_check = False
available = None
style = ttk.Style(root)
style.theme_use('clam')
style.configure('TCombobox',fieldbackground='#292627',background='#292627',foreground=TEXT,
                bordercolor='#383332',lightcolor='#292627',darkcolor='#292627',arrowcolor=ACCENT)
style.map('TCombobox',fieldbackground=[('readonly','#292627')],foreground=[('readonly',TEXT)],
          selectbackground=[('readonly','#292627')],selectforeground=[('readonly',TEXT)])
root.option_add('*TCombobox*Listbox.background','#292627')
root.option_add('*TCombobox*Listbox.foreground',TEXT)

def button(parent,text,command,primary=False):
    btn = tk.Button(parent,text=text,command=command,relief='flat',bd=0,
                    bg=ACCENT if primary else '#292627',fg=BG if primary else TEXT,
                    activebackground='#dba679',activeforeground=BG,cursor='hand2',
                    font=(UI,10),padx=18,pady=7)
    btn.pack(pady=5,fill='x')
    return btn

def background(task,*args):
    threading.Thread(target=task,args=args,daemon=True).start()

def clear_options():
    for widget in options.winfo_children():
        widget.destroy()

def screen(title, detail='', color=SUBTLE):
    panel.pack_forget()
    clear_options()
    intro.configure(text=title)
    status.configure(text=detail,fg=color)
    form.pack(padx=p(28),pady=p(26),fill='both')

def setup(manual=False):
    global proc, events, connected, online, current
    if proc is not None and proc.poll() is None:
        proc.terminate()
        proc.wait()
    proc = current = None
    connected = online = False
    events = queue.Queue()
    screen('Bedside','正在检查网络…')
    def detect(target):
        try:
            target.put(('setup', launcher.inspect(), manual))
        except RuntimeError as exc:
            target.put(('error', str(exc)))
        except (ValueError, OSError, subprocess.SubprocessError):
            target.put(('error', '无法读取网络，请检查 Windows PowerShell 和 Node.js'))
    background(detect,events)

def problem(reason):
    screen('启动未完成',reason,WARN)
    if auto:
        button(options,'重新检测',setup,True)

def configure(info, manual):
    cards = info['networks']
    if not cards:
        problem('未找到专用网络，请接入可信网络。')
        return
    pair = launcher.saved_pair(cards)
    if pair and not manual:
        connect(*pair, info['roon'])
        return
    screen('连接设置','请输入手机 Wi-Fi 的 IPv4 地址')
    select = ttk.Combobox(options,state='readonly',font=(UI,10),
                          values=[f"{c['name']}  ·  {c['address']}" for c in cards])
    select.current(cards.index(pair[0]) if pair else 0)
    select.pack(fill='x',pady=5,ipady=4)
    entry = tk.Entry(options,font=('Segoe UI',13),bg='#292627',fg=TEXT,insertbackground=ACCENT,
                     relief='flat',highlightthickness=1,highlightbackground='#383332',highlightcolor=ACCENT)
    if pair:
        entry.insert(0,pair[1])
        entry.selection_range(0,'end')
    entry.pack(fill='x',pady=6,ipady=6)
    entry.focus_set()
    def save():
        card, ip = cards[select.current()], entry.get().strip()
        if not launcher.accepts(card,ip):
            status.configure(text='请填写同网段的手机地址',fg=WARN)
            return
        try:
            launcher.remember(card,ip)
        except OSError:
            problem('请解压到可写的文件夹后重试')
            return
        connect(card,ip,info['roon'])
    entry.bind('<Return>',lambda event: save())
    button(options,'保存并启动',save,True)
    tk.Label(options,text='明文 HTTP · 仅限可信网络',font=(UI,9),fg=SUBTLE,bg=BG).pack(pady=6)

def connect(card,ip,running):
    global current
    current = (card,ip)
    screen('Bedside','正在连接 Roon…')
    roots = None
    if not running:
        try:
            roots = launcher.start_roon()
        except OSError:
            problem('无法启动已检查的 Roon，请检查安装位置并重启 Bedside')
            return
    try:
        start_service([card['address'],'--managed',ip], roots)
    except OSError:
        problem('无法启动 Node.js，请检查安装')

def request_access():
    panel.message('请确认 Windows 临时放行')
    panel.settings.configure(text='连接设置',command=settings)
    background(launcher.permit,proc.pid,*current,panel.port,events)

def show_panel():
    form.pack_forget()
    panel.pack()

def settings():
    if not current:
        return
    card, ip = current
    screen('连接设置',f"{card['name']}  ·  {card['address']}\n手机  ·  {ip}")
    def edit():
        if messagebox.askokcancel('更换手机地址','更改会断开遥控并取消睡眠定时。'):
            setup(True)
    button(options,'更换手机地址',edit)
    button(options,'返回配对',show_panel,True)
    tk.Label(options,text='仅限当前手机地址 · 退出后撤销放行',font=(UI,9),fg=SUBTLE,bg=BG).pack(pady=6)

def shutdown():
    if proc is not None and proc.poll() is None:
        proc.terminate()
    root.destroy()

def monitor(child, target):
    for line in child.stdout:
        target.put(line.strip())
    target.put('occupied' if child.wait()==98 else 'stopped')

def start_service(args, roots=None):
    global proc
    env = os.environ.copy()
    env.pop('BEDSIDE_MUSIC_ROOTS', None)
    if roots:
        env['BEDSIDE_MUSIC_ROOTS'] = roots
    proc = subprocess.Popen([launcher.NODE,'server.mjs',*args],
        cwd=launcher.ROOT, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        stdin=subprocess.PIPE if auto else None,
        text=True,encoding='utf8',creationflags=subprocess.CREATE_NO_WINDOW)
    background(monitor,proc,events)

def refresh_status():
    if online:
        panel.status('Roon · 手机已接入' if connected else 'Roon 在线',GREEN)
    else:
        panel.status('等待 Roon')

def release_label(text, color=SUBTLE):
    for link in update_links:
        link.configure(text=text, fg=color)

def open_release():
    url = launcher.RELEASES + '/tag/v' + available
    try:
        os.startfile(url)
    except OSError:
        messagebox.showerror('无法打开浏览器', '请手动访问 GitHub 发布页\n' + url)

def check_release(manual=True):
    global checking, open_after_check
    if available:
        if manual:
            open_release()
        return
    if manual:
        root.after_cancel(startup_check)
        open_after_check = True
        release_label('检查中…')
    if checking:
        return
    checking = True
    def lookup():
        try:
            release_results.put((True, launcher.newer_release()))
        except (OSError, ValueError, subprocess.SubprocessError):
            release_results.put((False, None))
    background(lookup)

def finish_release_check():
    global checking, open_after_check, available
    ok, available = release_results.get_nowait()
    manual = open_after_check
    checking = open_after_check = False
    if available:
        release_label('更新 ' + available + ' ↗', ACCENT)
        if manual:
            open_release()
    elif manual:
        release_label('已是最新版' if ok else '检查失败，重试', GREEN if ok else WARN)
        root.after(4000, lambda: release_label('检查更新') if not checking and not available else None)

def update():
    global connected, online
    if not release_results.empty():
        finish_release_check()
    while not events.empty():
        line = events.get()
        if isinstance(line,tuple):
            if line[0]=='setup':
                configure(*line[1:])
            else:
                problem(line[1])
        elif line.startswith('PANEL '):
            data=json.loads(line[6:])
            panel.display(data, radio)
            show_panel()
            if radio:
                from desktop.radio import serve
                panel.message('正在启动蓝牙…')
                background(serve,events,data['port'])
            elif auto:
                panel.port=data['port']
                request_access()
        elif auto and line in ('permitted','declined','failed','ended') and proc.poll() is None:
            if line=='permitted':
                panel.message()
            else:
                panel.message({'declined':'未确认临时放行','failed':'放行失败，请检查网络和权限',
                               'ended':'网络已变更，请重新启动'}[line])
                panel.settings.configure(text='重试放行',command=request_access)
        elif line=='Bluetooth ready':
            panel.message()
        elif line.startswith('Bluetooth error'):
            panel.message('请打开蓝牙并重启窗口')
        elif line.startswith('Ready.') or line=='Library ready':
            online = True
            refresh_status()
        elif line.startswith('Roon >'):
            panel.status('请启用曲库扩展' if 'Bedside Library' in line else '请启用遥控扩展')
        elif line.startswith('Waiting for'):
            online = False
            refresh_status()
        elif line=='Mobile connected':
            connected = True
            refresh_status()
        elif line=='occupied':
            problem('请先关闭其他 Bedside 窗口，再启动蓝牙或局域网。')
        elif line=='stopped':
            problem('服务已停止，请检查网络连接。')
    root.after(250,update)

panel = PairingPanel(root,shutdown,settings)
if not auto:
    panel.settings.master.pack_forget()
p = panel.px
form = tk.Frame(root,bg=BG)
tk.Frame(form,width=p(310),height=1,bg=BG).pack()
intro = tk.Label(form,fg=TEXT,bg=BG,font=(UI,-p(23),'bold'),anchor='w')
intro.pack(fill='x')
status = tk.Label(form,fg=SUBTLE,bg=BG,font=(UI,-p(14)),width=1,wraplength=p(306),
                  anchor='w',justify='left')
status.pack(fill='x',pady=p(10))
options = tk.Frame(form,bg=BG)
options.pack(fill='x')
about = tk.Frame(form,bg=BG)
about.pack(pady=(p(9),0))
tk.Label(about,text='Bedside '+launcher.VERSION+'  · ',font=(UI,-p(13)),fg=SUBTLE,bg=BG).pack(side='left')
update_links = []
for parent in (about,panel.bar):
    link = tk.Button(parent,text='检查更新',command=check_release,relief='flat',bd=0,
                     highlightthickness=0,activebackground=BG,activeforeground=ACCENT,
                     font=(UI,-p(13)),fg=SUBTLE,bg=BG,cursor='hand2')
    link.pack(side='left' if parent is about else 'top',expand=True)
    update_links.append(link)
root.protocol('WM_DELETE_WINDOW',shutdown)
try:
    if auto:
        setup()
    else:
        screen('Bedside','正在启动蓝牙…' if radio else '正在启动…')
        start_service([sys.argv[1] if len(sys.argv)>1 else '1','--bluetooth' if radio else '--panel',*([] if radio else sys.argv[2:3])])
    root.after(200,update)
    startup_check = root.after(1200,check_release,False)
    root.mainloop()
finally:
    if proc is not None and proc.poll() is None:
        proc.terminate()
