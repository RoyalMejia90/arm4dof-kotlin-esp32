# Generates docs/wiring.png (ARM4DOF wiring diagram). Usage: python wiring_gen.py wiring.png
import sys, matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyBboxPatch, Circle, Polygon
OUT=sys.argv[1]
fig=plt.figure(figsize=(16,12.4),dpi=160); ax=fig.add_axes([0,0,1,1])
ax.set_xlim(0,160); ax.set_ylim(0,124); ax.axis("off"); fig.patch.set_facecolor("white")
O=22  # vertical offset of the diagram above the notes
def box(x,y,w,h,title,lines=(),fc="#EEF3FB",ec="#2B4C7E"):
    y+=O
    ax.add_patch(FancyBboxPatch((x,y),w,h,boxstyle="round,pad=0.4,rounding_size=1.2",fc=fc,ec=ec,lw=1.8,zorder=2))
    ax.text(x+w/2,y+h-1.8,title,ha="center",va="top",fontsize=11,weight="bold",color=ec,zorder=3)
    for i,l in enumerate(lines):
        ax.text(x+w/2,y+h-5.6-i*2.8,l,ha="center",va="top",fontsize=8.4,color="#222",zorder=3)
def w(pts,c,lw=2.4,ls="-"):
    xs,ys=zip(*[(a,b+O) for a,b in pts]); ax.plot(xs,ys,color=c,lw=lw,ls=ls,zorder=1,solid_capstyle="round")
def lab(x,y,s,c,fs=8.0):
    ax.text(x,y+O,s,ha="center",va="center",fontsize=fs,color=c,weight="bold",zorder=4,bbox=dict(fc="white",ec="none",pad=0.5))
def dot(x,y,c): ax.add_patch(Circle((x,y+O),0.55,color=c,zorder=5))
def gnd(x,y):
    y+=O; ax.plot([x,x],[y,y-2],color="#222",lw=1.8,zorder=1)
    ax.add_patch(Polygon([(x-1.6,y-2),(x+1.6,y-2),(x,y-3.6)],closed=True,fill=False,ec="#222",lw=1.6))
RED="#C62828"; BLK="#222222"; SDA="#1565C0"; SCL="#F9A825"; SIG="#EF6C00"; V33="#8E24AA"; BLE="#00897B"

ax.text(80,121,"ARM4DOF: wiring diagram",ha="center",fontsize=17,weight="bold",color="#1B2A41")
ax.text(80,117.6,"ESP32-WROOM-32 + PCA9685 (I2C) + 4 servos + MPU6050 on the gripper · external servo supply with common GND",ha="center",fontsize=10,color="#444")

box(3,70,30,22,"Android phone",["App ARM4DOF (Kotlin)","Sliders, X/Z IK, sequences","Phone IMU = controller","(Android rotation vector)","STOP button always visible"],fc="#E0F2F1",ec=BLE)
box(3,44,30,17,"PC (USB only)",["Powers and flashes the ESP32","Serial console: x stop,","r re-arm, h HOME"],fc="#F5F5F5",ec="#555")
box(46,40,34,40,"ESP32-WROOM-32 DevKit",["38 pins, USB CP210x","Firmware ESP-IDF (NimBLE)","BLE \"ARM4DOF\"","","GPIO21 → SDA","GPIO22 → SCL","3V3 → logic","GND → common GND"],fc="#E8EAF6",ec="#283593")
box(48,27,30,8,"C2: 10 µF between EN and GND",["helps enter download mode"],fc="#FFFDE7",ec="#9E9D24")
w([(63,35.4),(63,39.6)],"#9E9D24",1.8)
box(48,4,30,15,"MPU6050 GY-521 (0x68)",["Mounted on the gripper, AD0 → GND","Shock > 1.5 g → stop"],fc="#F3E5F5",ec="#6A1B9A")
box(98,46,30,34,"PCA9685 (I2C 0x40)",["16-channel PWM driver, 50 Hz","VCC = 3V3 (logic)","V+/GND terminal = 5 V servos","OE and header V+ not connected","","Each servo's V+ (red) and GND (brown)","go to the terminal rail"],fc="#FFF3E0",ec="#E65100")
for i,(ch,n,m) in enumerate([("CH0","Base","MG90S"),("CH4","Shoulder","MG90S"),("CH8","Elbow","SG90"),("CH12","Gripper","SG90")]):
    yc=76-i*9
    box(140,yc-3.5,18,7,n,[m],fc="#FFEBEE",ec=RED)
    w([(128.4,yc),(139.6,yc)],SIG,2); lab(134,yc+1.4,ch,SIG,fs=7.8)
ax.text(149,38+O,"3 wires per servo:\norange signal, red V+, brown GND",ha="center",fontsize=7.6,color=RED,style="italic")
box(98,4,30,14,"External 5 V supply, ≥ 3 A",["Servos only","Never from the ESP32 USB"],fc="#FFEBEE",ec=RED)
box(136,20,20,11,"C1 electrolytic",["in parallel with V+/GND","(write real µF / V)"],fc="#FFFDE7",ec="#9E9D24")
# power
w([(122,18.4),(122,45.6)],RED); lab(122,36,"+5 V",RED)
w([(122,25.5),(135.6,25.5)],RED,1.8); dot(122,25.5,RED); gnd(146,19.6)
w([(104,18.4),(104,45.6)],BLK); lab(104,36,"GND",BLK)
w([(104,40),(92,40)],BLK); dot(104,40,BLK)
# GND rail
w([(80.4,44),(92,44)],BLK); w([(92,44),(92,11),(78.4,11)],BLK,2); dot(92,44,BLK); dot(92,40,BLK)

# I2C
w([(80.4,64),(88,64),(88,68),(97.6,68)],SDA); w([(88,64),(88,15),(78.4,15)],SDA); dot(88,64,SDA)
w([(80.4,60),(86,60),(86,64.5),(97.6,64.5)],SCL); w([(86,60),(86,13),(78.4,13)],SCL); dot(86,60,SCL)
lab(92.5,69.6,"SDA (GPIO21)",SDA,fs=7.6); lab(92.5,62.6,"SCL (GPIO22)",SCL,fs=7.6)
# 3V3
w([(80.4,52),(90,52),(90,72),(97.6,72)],V33,1.8); w([(90,52),(90,17),(78.4,17)],V33,1.8); dot(90,52,V33)
lab(93.8,73.6,"3V3",V33,fs=7.6)
w([(33.4,81),(45.6,74)],BLE,2.2,"--"); lab(39.5,79.6,"BLE",BLE,fs=9.5)
w([(33.4,50),(45.6,50)],"#555",2.6); lab(39.5,51.8,"USB","#555",fs=9)

notes=["1. Common GND: the ESP32, PCA9685, MPU6050 and supply share GND. Without it the servos shake or do not respond.",
"2. Logic power (VCC of the PCA9685 and MPU6050) comes from the ESP32 3V3 pin. Never join the 5 V servo supply to the ESP32 5V/VIN pin.",
"3. Power-up order: ESP32 USB first, servo supply last. Always wire with everything unplugged.",
"4. Emergency stop: app STOP button (BLE ESTOP), shock detected by the gripper IMU, and the x key on the serial console.",
"5. No multiplexer and no IMU on the operator: the phone IMU is the controller. Safe ranges: base 47–137°, shoulder 40–120°, elbow 35–140°, gripper 88–106°."]
ax.text(4,21,"Notes",fontsize=10.5,weight="bold",color="#1B2A41",va="top")
for i,n in enumerate(notes): ax.text(4,17.2-i*3.3,n,fontsize=8.8,color="#1B2A41",va="top")
fig.savefig(OUT,dpi=160,facecolor="white")
