"""Native Windows pairing view. The QR is rendered on integral device pixels."""
import math
import tkinter as tk

BG, TEXT, SUBTLE, ACCENT = '#101011', '#fdf9f3', '#c9c3bd', '#ffc292'
GREEN, WARN = '#a1e7c2', '#ffb69c'
UI = 'Microsoft YaHei UI'


class PairingPanel(tk.Frame):
    def __init__(self, master, stop, settings):
        super().__init__(master, bg=BG)
        self.scale = min(master.winfo_fpixels('1i')/96, (master.winfo_screenheight()-100)/526,
                         (master.winfo_screenwidth()-20)/366)
        p = self.px
        self.width = p(366)
        self.board = c = tk.Canvas(self, bg=BG, width=self.width, height=p(420),
                                   highlightthickness=0, bd=0)
        c.pack()
        # Match the warm radial light and equalizer mark on Android's connection screen.
        colors = [bytes(int(base + (tint-base)*(1-i/255)) for base,tint in
                        ((16,105),(16,52),(17,22))) for i in range(256)]
        w,h = self.width,p(420)
        xs = [(x-w*.74)**2 for x in range(w)]
        pixels = bytearray()
        for y in range(h):
            dy = (y-p(106))**2
            pixels.extend(b''.join(colors[min(255,int(math.sqrt(dx+dy)*255/p(318)))] for dx in xs))
        self.light = tk.PhotoImage(data=f'P6\n{w} {h}\n255\n'.encode()+pixels, format='ppm')
        c.create_image(0,0,image=self.light,anchor='nw')
        for i, height in enumerate([3,7,10,5,2]):
            x = p(25+i*5)
            c.create_line(x,p(34-height),x,p(34+height),fill=ACCENT,width=p(2.7),capstyle='round')
        self.text(56,33,'Bedside',22,TEXT,'w','Segoe UI','bold')
        self.state = self.text(342,34,'',13,SUBTLE,'e')
        self.dot = c.create_oval(0,0,0,0,outline='')
        self.notice = tk.Label(self,bg=BG,fg=WARN,font=(UI,-p(13)),wraplength=p(330))
        self.bar = tk.Frame(self,bg=BG)
        self.bar.pack(fill='x',padx=p(23))
        tk.Frame(self.bar,bg='#343031',height=1).pack(fill='x')
        self.settings = self.button('连接设置',settings,'left')
        self.button('停止遥控',stop,'right')
        self.status('连接 Roon…')

    def px(self, n):
        return round(n*self.scale)

    def text(self,x,y,value,size,color,anchor='center',font=UI,weight='normal'):
        return self.board.create_text(self.px(x),self.px(y),text=value,anchor=anchor,
                                      font=(font,-self.px(size),weight),fill=color)

    def button(self,title,action,side):
        p = self.px
        box = tk.Frame(self.bar,bg=BG)
        box.pack(side=side,pady=p(11))
        icon = tk.Canvas(box,width=p(18),height=p(18),bg=BG,bd=0,highlightthickness=0,cursor='hand2')
        icon.pack(side='left',padx=(0,p(4)))
        ink = ACCENT if side=='left' else SUBTLE
        if side=='left':
            for x,y in ((6,5),(12,13)):
                icon.create_line(p(1),p(y),p(17),p(y),fill=ink,width=p(1.4),capstyle='round')
                icon.create_oval(p(x-2.4),p(y-2.4),p(x+2.4),p(y+2.4),width=p(1.4),outline=ink,fill=BG)
        else:
            icon.create_arc(p(2),p(2),p(16),p(16),start=120,extent=300,style='arc',outline=ink,width=p(1.4))
            icon.create_line(p(9),p(1),p(9),p(8),fill=ink,width=p(1.4),capstyle='round')
        btn = tk.Button(box,text=title,command=action,bg=BG,fg=ink,relief='flat',bd=0,
                        highlightthickness=0,activebackground=BG,activeforeground=ACCENT,
                        cursor='hand2',font=(UI,-self.px(14)),pady=self.px(7),padx=0)
        btn.bind('<Enter>',lambda e: btn.configure(fg=ACCENT))
        btn.bind('<Leave>',lambda e: btn.configure(fg=ink))
        icon.bind('<Button-1>',lambda e: btn.invoke())
        btn.pack(side='left')
        return btn

    def status(self, value, color=ACCENT):
        c = self.board
        c.itemconfigure(self.state,text=value)
        x = c.bbox(self.state)[0]-self.px(10)
        y,r = self.px(34),self.px(3.5)
        c.coords(self.dot,x-r,y-r,x+r,y+r)
        c.itemconfigure(self.dot,fill=color)

    def message(self,value=''):
        if value:
            self.notice.configure(text=value)
            self.notice.pack(before=self.bar,pady=(0,self.px(12)))
        else:
            self.notice.pack_forget()

    def display(self, data, bluetooth=False):
        p,c = self.px,self.board
        c.delete('pair')
        initial = set(c.find_all())
        matrix = data.get('matrix',[])
        n = len(matrix)
        if n:
            step = max(1, round(p(228)/(n+8)))
            size = (n+8)*step
            x,y = (self.width-size)//2,p(192)-size//2
            r = p(18)
            paper = '#fffaf4'
            for a in (x,x+size-2*r):
                for b in (y,y+size-2*r):
                    c.create_oval(a,b,a+2*r,b+2*r,fill=paper,outline='')
            c.create_rectangle(x+r,y,x+size-r,y+size,fill=paper,outline='')
            c.create_rectangle(x,y+r,x+size,y+size-r,fill=paper,outline='')
            for row,bits in enumerate(matrix):
                for col,on in enumerate(bits):
                    if on:
                        a,b = x+(col+4)*step,y+(row+4)*step
                        c.create_rectangle(a,b,a+step,b+step,fill='#171314',outline='')
        else:
            self.text(183,103,'蓝牙直连' if bluetooth else '手动配对',19,TEXT)
        baseline = 348 if n else 159
        code = data['pin']
        self.text(183,baseline,code[:3]+' '+code[3:],36,ACCENT,font='Segoe UI',weight='bold')
        if bluetooth:
            self.text(183,baseline+42,'蓝牙专用配对码',14,SUBTLE)
        else:
            self.text(183,baseline+42,data['base'],15,SUBTLE,font='Segoe UI')
        c.configure(height=p(baseline+74))
        for item in set(c.find_all())-initial:
            c.addtag_withtag('pair',item)
