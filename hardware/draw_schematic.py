import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import Rectangle, Circle, Polygon
import sys
OUT = sys.argv[1]

BG="#F5F4EF"; WIRE="#009600"; BODY="#840000"; FILL="#FFFFC2"; PIN="#840000"
PNAME="#006464"; PNUM="#A90000"; REF="#006464"; NC="#0000C2"; LBL="#000000"; NOTE="#0000C2"
W,H=420,297
fig=plt.figure(figsize=(W/25.4,H/25.4)); ax=fig.add_axes([0,0,1,1])
ax.set_xlim(0,W); ax.set_ylim(0,H); ax.set_aspect("equal"); ax.axis("off")
fig.patch.set_facecolor(BG)
FS=7.0
def line(pts,c=WIRE,lw=1.1,z=3):
    xs,ys=zip(*pts); ax.plot(xs,ys,color=c,lw=lw,solid_capstyle="round",zorder=z)
def wire(*pts): line(pts)
def text(x,y,s,c=LBL,fs=FS,ha="left",va="center",**k):
    ax.text(x,y,s,color=c,fontsize=fs,ha=ha,va=va,family="DejaVu Sans",zorder=6,**k)
def junction(x,y): ax.add_patch(Circle((x,y),0.9,color=WIRE,zorder=5))
def noconn(x,y):
    d=1.6; line([(x-d,y-d),(x+d,y+d)],NC,1.1,7); line([(x-d,y+d),(x+d,y-d)],NC,1.1,7)
def label(x,y,name,side="left"):
    # KiCad local label: text sits on top of the wire end
    text(x+(0.8 if side=="right" else -0.8),y+1.6,name,LBL,FS+0.5,ha="left" if side=="right" else "right",va="bottom",weight="bold")
def gnd(x,y,side="below"):
    line([(x,y),(x,y-3)],PIN,1.1); ax.add_patch(Polygon([(x-2.5,y-3),(x+2.5,y-3),(x,y-6)],closed=True,fill=False,ec=PIN,lw=1.1,zorder=4))
    if side=="below": text(x,y-8,"GND",PIN,FS-0.5,ha="center",va="top")
    else: text(x+3.5,y-4.5,"GND",PIN,FS-0.5,ha="left")
def pwr(x,y,name,d="up"):
    if d=="up":
        line([(x,y),(x,y+3)],PIN,1.1); line([(x-2.2,y+3),(x+2.2,y+3)],PIN,1.3)
        line([(x-2.2,y+3),(x,y+5.5),(x+2.2,y+3)],PIN,1.1)
        text(x,y+7,name,PIN,FS-0.5,ha="center",va="bottom")
    else: # left
        line([(x,y),(x-3,y)],PIN,1.1); line([(x-3,y-2.2),(x-3,y+2.2)],PIN,1.3)
        line([(x-3,y-2.2),(x-5.5,y),(x-3,y+2.2)],PIN,1.1)
        text(x-7,y,name,PIN,FS-0.5,ha="right")

PL=5  # pin length
def symbol(x0,y0,x1,y1,ref,val,left=(),right=(),refpos=None,valpos=None):
    ax.add_patch(Rectangle((x0,y0),x1-x0,y1-y0,fc=FILL,ec=BODY,lw=1.4,zorder=2))
    for num,name,y in left:
        line([(x0-PL,y),(x0,y)],PIN,1.1,4); text(x0+1.2,y,name,PNAME,FS-0.3)
        text(x0-PL/2,y+0.6,str(num),PNUM,FS-1.6,ha="center",va="bottom")
    for num,name,y in right:
        line([(x1,y),(x1+PL,y)],PIN,1.1,4); text(x1-1.2,y,name,PNAME,FS-0.3,ha="right")
        text(x1+PL/2,y+0.6,str(num),PNUM,FS-1.6,ha="center",va="bottom")
    rx,ry=refpos or (x0,y1+5.5); vx,vy=valpos or (x0,y1+1.8)
    text(rx,ry,ref,REF,FS+1.5,weight="bold",va="bottom"); text(vx,vy,val,REF,FS,va="bottom")

# ---------- frame ----------
ax.add_patch(Rectangle((5,5),W-10,H-10,fill=False,ec=BODY,lw=1.0))
ax.add_patch(Rectangle((10,10),W-20,H-20,fill=False,ec=BODY,lw=1.0))
for i in range(8):
    xm=10+(W-20)*(i+0.5)/8
    text(xm,7.5,str(i+1),BODY,FS-1,ha="center"); text(xm,H-7.5,str(i+1),BODY,FS-1,ha="center")
    if i: line([(10+(W-20)*i/8,5),(10+(W-20)*i/8,10)],BODY,0.8); line([(10+(W-20)*i/8,H-5),(10+(W-20)*i/8,H-10)],BODY,0.8)
for i in range(6):
    ym=H-10-(H-20)*(i+0.5)/6; ch="ABCDEF"[i]
    text(7.5,ym,ch,BODY,FS-1,ha="center"); text(W-7.5,ym,ch,BODY,FS-1,ha="center")
    if i: yy=10+(H-20)*i/6; line([(5,yy),(10,yy)],BODY,0.8); line([(W-5,yy),(W-10,yy)],BODY,0.8)

# ---------- U1 ESP32 DevKit 38 pines ----------
L=["3V3","EN","SENSOR_VP/IO36","SENSOR_VN/IO39","IO34","IO35","IO32","IO33","IO25","IO26","IO27","IO14","IO12","GND","IO13","SD2/IO9","SD3/IO10","CMD/IO11","5V (VIN)"]
R=["GND","IO23","IO22 (SCL)","TXD0/IO1","RXD0/IO3","IO21 (SDA)","GND","IO19","IO18","IO5","IO17","IO16","IO4","IO0","IO2","IO15","SD1/IO8","SD0/IO7","CLK/IO6"]
ex0,ex1=60,112; ytop=240
ly=[ytop-5*i for i in range(19)]
symbol(ex0,ly[-1]-5,ex1,ytop+5,"U1","ESP32-WROOM-32 DevKit (38 pines)",
       left=[(i+1,n,ly[i]) for i,n in enumerate(L)],
       right=[(38-i,n,ly[i]) for i,n in enumerate(R)])
# 3V3 -> +3V3
wire((55,ly[0]),(45,ly[0])); pwr(45,ly[0],"+3V3")
# GND pin14
wire((55,ly[13]),(45,ly[13])); gnd(45,ly[13])
# 5V/VIN: NO conectar
noconn(55,ly[18]); text(53,ly[18]-4.5,"NO conectar a la fuente de servos",NOTE,FS-1.3,ha="right",style="italic")
# right side
wire((117,ly[0]),(126,ly[0])); gnd(126,ly[0])          # GND pin 38
wire((117,ly[2]),(140,ly[2])); label(140,ly[2],"SCL")   # IO22
wire((117,ly[5]),(140,ly[5])); label(140,ly[5],"SDA")   # IO21
text(ex0,ly[-1]-11,"USB (micro-USB/CP210x) → PC, COM7: solo alimenta y programa",NOTE,FS-0.8,style="italic")

# ---------- U2 PCA9685 ----------
px0,px1=200,250
pl=[(1,"GND",240),(2,"OE",235),(3,"SCL",230),(4,"SDA",225),(5,"VCC",220),(6,"V+ (header)",215),
    ("T1","V+ (bornera)",195),("T2","GND (bornera)",190)]
pr=[(f"{c}","PWM%d"%c,245-5*c) for c in range(16)]
symbol(px0,165,px1,250,"U2","PCA9685 16-ch PWM  (I2C 0x40)",left=pl,right=pr)
wire((195,240),(186,240)); gnd(186,240)
noconn(195,235)
wire((195,230),(170,230)); label(170,230,"SCL")
wire((195,225),(170,225)); label(170,225,"SDA")
wire((195,220),(186,220)); pwr(186,220,"+3V3","left")
noconn(195,215)

# ---------- servos ----------
names={0:"BASE",4:"HOMBRO",8:"CODO",12:"PINZA"}
for k,(ch,nm) in enumerate(names.items()):
    y=245-5*ch
    cx0=305
    ax.add_patch(Rectangle((cx0,y-13),28,16,fc=FILL,ec=BODY,lw=1.4,zorder=2))
    for j,(pn,col) in enumerate([("SIG","naranja"),("V+","rojo"),("GND","café")]):
        yy=y-5*j
        line([(cx0-PL,yy),(cx0,yy)],PIN,1.1,4); text(cx0+1.2,yy,f"{pn} ({col})",PNAME,FS-1.2)
        text(cx0-PL/2,yy+0.6,str(j+1),PNUM,FS-1.6,ha="center",va="bottom")
    text(cx0+30,y-1,f"M{k+1}",REF,FS+1.5,weight="bold")
    text(cx0+30,y-6,f"Servo {nm}",REF,FS)
    text(cx0+30,y-10.5,"MG90S",REF,FS-0.8)
    wire((255,y),(300,y))
    wire((300,y-5),(292,y-5)); pwr(292,y-5,"+5V_SERVO","left")
    wire((300,y-10),(290,y-10),(290,y-11)); gnd(290,y-11,"right")
for c in range(16):
    if c not in names: noconn(255,245-5*c)
text(258,158,"Pines V+/GND de cada servo = riel V+ de la bornera del PCA9685",NOTE,FS-1.3,style="italic")

# ---------- U3 MPU6050 ----------
mx0,mx1=70,108
ml=[(1,"VCC",115),(2,"GND",110),(3,"SCL",105),(4,"SDA",100),(5,"XDA",95),(6,"XCL",90),(7,"AD0",85),(8,"INT",80)]
symbol(mx0,74,mx1,121,"U3","MPU6050 GY-521  (I2C 0x68)",left=ml)
wire((65,115),(50,115)); pwr(50,115,"+3V3")
wire((65,105),(50,105)); label(50,105,"SCL","left")
wire((65,100),(50,100)); label(50,100,"SDA","left")
noconn(65,95); noconn(65,90); noconn(65,80)
wire((65,110),(36,110),(36,70)); wire((65,85),(36,85)); junction(36,85); gnd(36,70)
text(mx0,69,"AD0 a GND → dirección 0x68 (montado en la pinza)",NOTE,FS-1.3,style="italic")

# ---------- J1 fuente 5 V ----------
jx0,jx1=140,165
ax.add_patch(Rectangle((jx0,90),jx1-jx0,16,fc=FILL,ec=BODY,lw=1.4,zorder=2))
for j,(pn,yy) in enumerate([("+5V",101),("GND",95)]):
    line([(jx1,yy),(jx1+PL,yy)],PIN,1.1,4); text(jx1-1.2,yy,pn,PNAME,FS-0.3,ha="right")
    text(jx1+PL/2,yy+0.6,str(j+1),PNUM,FS-1.6,ha="center",va="bottom")
text(jx0,111.5,"J1",REF,FS+1.5,weight="bold",va="bottom"); text(jx0,107.8,"Fuente externa 5 V ≥ 3 A",REF,FS,va="bottom")
# +5V -> bornera V+
wire((170,101),(178,101),(178,195),(195,195))
junction(178,140); wire((178,140),(172,140)); pwr(172,140,"+5V_SERVO","left")
# GND -> bornera GND
wire((170,95),(188,95),(188,190),(195,190))
junction(188,120); wire((188,120),(194,120),(194,116)); gnd(194,116)

# ---------- notas ----------
nx,ny=215,128
notes=["NOTAS",
 "1. Todos los símbolos GND son la misma red: GND del ESP32, PCA9685, MPU6050 y fuente",
 "    deben estar unidos (GND común). Sin él los servos tiemblan o no responden.",
 "2. Lógica a 3,3 V: VCC del PCA9685 y del MPU6050 van a +3V3 del ESP32, nunca a 5 V.",
 "3. +5V_SERVO solo alimenta servos (bornera V+). No unir con 5V/VIN del ESP32.",
 "4. Bus I2C compartido: SDA = GPIO21, SCL = GPIO22. PCA9685 0x40, MPU6050 0x68.",
 "5. Canales: CH0 base, CH4 hombro, CH8 codo, CH12 pinza. Cable café=GND, rojo=V+, naranja=SIG.",
 "6. Encendido: primero USB (ESP32), al final la fuente de 5 V. Conectar todo desenergizado."]
for i,s in enumerate(notes):
    text(nx,ny-5*i,s,NOTE,FS-0.6 if i else FS+0.5,weight="bold" if i==0 else "normal",va="top")

# ---------- title block ----------
tx0,ty0,tx1,ty1=W-10-150,10,W-10,42
ax.add_patch(Rectangle((tx0,ty0),tx1-tx0,ty1-ty0,fill=False,ec=BODY,lw=1.2))
for yy in (18,26,34): line([(tx0,yy),(tx1,yy)],BODY,0.8)
line([(tx0+75,ty0),(tx0+75,18)],BODY,0.8); line([(tx0+110,18),(tx0+110,26)],BODY,0.8)
text(tx0+2,40,"Yachay Tech — Biomecánica · Brazo robótico 4-DOF",BODY,FS-0.5,va="top")
text(tx0+2,32.5,"Título: Conexiones ESP32 / PCA9685 / MPU6050 / servos",BODY,FS+0.6,va="top",weight="bold")
text(tx0+2,24.5,"Archivo: arm4dof_conexiones.sch",BODY,FS-0.8,va="top")
text(tx0+112,24.5,"Rev: 1.0",BODY,FS-0.8,va="top")
text(tx0+2,16.5,"Tamaño: A3   Fecha: 2026-12-08",BODY,FS-0.8,va="top")
text(tx0+77,16.5,"Hoja: 1/1   Autor: R. Tuquerres",BODY,FS-0.8,va="top")

for ext in ("png","pdf","svg"):
    fig.savefig(f"{OUT}.{ext}",dpi=220,facecolor=BG)
