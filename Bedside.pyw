"""Windows pairing panel. The QR and session link stay on this PC."""
import json
import queue
import subprocess
import sys
import threading
import tkinter as tk
from pathlib import Path

root = tk.Tk()
root.title('Bedside Remote')
root.configure(bg='#101512')
root.resizable(False, False)
root.attributes('-topmost', True)
root.after(4500, lambda: root.attributes('-topmost', False))

def label(text, size, color='#f4edda', font='Microsoft YaHei UI'):
    item = tk.Label(root, text=text, font=(font,size), bg='#101512', fg=color)
    item.pack(pady=5)
    return item

label('Bedside', 23, '#efc08b', 'Georgia')
label('安卓手机扫码，或在浏览器输入下方网址', 12)
canvas = tk.Canvas(root, width=330, height=330, bg='white', highlightthickness=0)
canvas.pack(padx=34,pady=10)
address = label('', 10, '#b1bbb1')
pin = label('', 15, '#efc08b')
status = label('正在连接 Roon…', 12)
phone = label('等待手机扫码 · 请勿分享二维码', 10, '#efc08b')
events = queue.Queue()
proc = None

def shutdown():
    if proc is not None and proc.poll() is None:
        proc.terminate()
    root.destroy()

def monitor():
    for line in proc.stdout:
        events.put(line.strip())
    events.put('stopped')

def update():
    while not events.empty():
        line = events.get()
        if line.startswith('PANEL '):
            data = json.loads(line[6:])
            matrix = data['matrix']
            n = len(matrix)
            step = min(9, max(3, (root.winfo_screenheight()-385)//(n+8)))
            size = (n+8)*step
            canvas.configure(width=size,height=size)
            for y,row in enumerate(matrix):
                for x,on in enumerate(row):
                    if on:
                        a,b = (x+4)*step,(y+4)*step
                        canvas.create_rectangle(a,b,a+step,b+step,fill='black',outline='')
            address.configure(text=data['base'])
            pin.configure(text='配对码   '+data['pin'])
        elif line.startswith('Ready.'):
            status.configure(text='Roon 已连接  ·  播放区 '+line.split()[-1],fg='#a2d6ad')
        elif line.startswith('Roon >') and 'Bedside Library' in line:
            status.configure(text='曲库需在 Roon 设置 → 扩展启用 Bedside Library',fg='#efc08b')
        elif line == 'Library ready':
            status.configure(text='Roon 已连接  ·  曲库已启用',fg='#a2d6ad')
        elif line.startswith('Roon >'):
            status.configure(text='请在 Roon 设置 → 扩展中启用 Bedside')
        elif line.startswith('Waiting for'):
            status.configure(text='正在等待电脑上的 Roon',fg='#efc08b')
        elif line == 'Mobile connected':
            root.title('Bedside Remote · 已连接手机')
            phone.configure(text='手机已接入  ·  请保留此窗口',fg='#a2d6ad')
        elif line=='stopped':
            canvas.delete('all')
            status.configure(text='服务已停止，请检查端口或用 Start.cmd 启动')
            phone.configure(text='')
            return
    root.after(250,update)

tk.Button(root,text='停止遥控并退出',command=shutdown,relief='flat',bg='#303b33',
          fg='white',font=('Microsoft YaHei UI',11),padx=28,pady=6).pack(pady=14)
root.protocol('WM_DELETE_WINDOW',shutdown)
try:
    proc = subprocess.Popen(['node','server.mjs',sys.argv[1] if len(sys.argv)>1 else '1','--panel',*sys.argv[2:3]],
        cwd=Path(__file__).resolve().parent, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        text=True,encoding='utf8',creationflags=subprocess.CREATE_NO_WINDOW)
    threading.Thread(target=monitor,daemon=True).start()
    root.after(200,update)
    root.mainloop()
finally:
    if proc is not None and proc.poll() is None:
        proc.terminate()
