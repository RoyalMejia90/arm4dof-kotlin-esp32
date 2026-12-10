"""Analysis of the ARM4DOF validation tests (grid, repeatability, IMU drift, torque).
Reads raw/ARM4DOF_test_data.xlsx and raw/arm4dof_drift_*.csv, prints the results,
writes results.json and the figures in figures/.  Requires: numpy, matplotlib, openpyxl.
Run:  python analyze_tests.py
"""
import csv,glob,math,statistics as st,json,os
import numpy as np
from openpyxl import load_workbook
HERE=os.path.dirname(os.path.abspath(__file__)); D=os.path.join(HERE,"raw")
wb=load_workbook(f"{D}/ARM4DOF_test_data.xlsx")
g=wb["1 Grid"]; rows=[]
for r in range(4,31):
    p,pt,rr,zz,dr,dz=[g.cell(r,c).value for c in range(1,7)]
    rows.append(dict(pass_=p,point=pt,r_ref=rr,z_ref=zz,dr=dr,dz=dz,e=math.hypot(dr,dz)))
e=[x["e"] for x in rows]
out={}
out["grid"]=dict(n=len(e),mean=np.mean(e),max=max(e),std=np.std(e,ddof=1),median=np.median(e),
  bias_dr=np.mean([x["dr"] for x in rows]),bias_dz=np.mean([x["dz"] for x in rows]),
  rms=math.sqrt(np.mean(np.square(e))),
  per_pass={p:np.mean([x["e"] for x in rows if x["pass_"]==p]) for p in (1,2,3)},
  per_point={f"P{k}":np.mean([x["e"] for x in rows if x["point"]==f"P{k}"]) for k in range(1,10)},
  argmax=[(x["pass_"],x["point"],x["dr"],x["dz"]) for x in rows if x["e"]==max(e)])
rp=wb["2 Repeatability"]; R=[(rp.cell(r,2).value,rp.cell(r,3).value) for r in range(4,14)]
mr=np.mean([a for a,b in R]); mz=np.mean([b for a,b in R])
l=[math.hypot(a-mr,b-mz) for a,b in R]
out["rep"]=dict(n=len(R),mean_dr=mr,mean_dz=mz,AP=math.hypot(mr,mz),lbar=np.mean(l),sigma=np.std(l,ddof=1),RP=np.mean(l)+3*np.std(l,ddof=1))
t=wb["4 Torque"]; T=[(t.cell(r,2).value,t.cell(r,3).value) for r in range(4,19)]
def s(v): return dict(n=len(v),min=min(v),max=max(v),mean=np.mean(v),std=np.std(v,ddof=1))
out["torque"]=dict(vibrates=s([w for w,k in T if k=="vibrates"]),drops=s([w for w,k in T if k=="drops"]),rows=T)
dr={}
for f in sorted(glob.glob(f"{D}/*.csv")):
    src="phone" if "phone" in f else "mpu"
    data=[ln for ln in open(f) if not ln.startswith("#")]
    rd=list(csv.DictReader(data))
    tt=np.array([float(x["t_s"]) for x in rd])
    res=dict(file=os.path.basename(f),src=src,n=len(tt),T=tt[-1],fs=len(tt)/tt[-1])
    for k in ("pitch_deg","roll_deg","gyro_only_deg"):
        vals=[x[k] for x in rd]
        if all(v=="" for v in vals): continue
        y=np.array([float(v) for v in vals])
        res[k]=dict(init=y[0],final=y[-1],delta_per_min=(y[-1]-y[0])/tt[-1]*60,slope=np.polyfit(tt,y,1)[0]*60,p2p=y.max()-y.min(),std=y.std(ddof=1))
    dr[os.path.basename(f)]=res
out["drift"]=dr
print(json.dumps(out,indent=1,default=lambda o: float(o) if hasattr(o,"__float__") else str(o)))
json.dump(out,open(os.path.join(HERE,"results.json"),"w"),indent=1,default=lambda o: float(o) if hasattr(o,"__float__") else str(o))

import sys
import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.colors import LinearSegmentedColormap
OUT=os.path.join(HERE,"figures"); os.makedirs(OUT,exist_ok=True)
C=["#257de0","#f47230","#00b894"]; MK=["o","s","^"]; TX="#191919"; T2="#666666"
plt.rcParams.update({"font.size":10,"axes.edgecolor":"#999999","axes.labelcolor":TX,"xtick.color":T2,"ytick.color":T2,
 "axes.spines.top":False,"axes.spines.right":False,"axes.grid":True,"grid.color":"#e6e6e6","grid.linewidth":0.6,"savefig.dpi":200,"font.family":"DejaVu Sans"})
seq=LinearSegmentedColormap.from_list("b",["#cce3fd","#84b9f3","#338ced","#1b64be","#0e3d7e"])
L={"en":dict(r="r command (mm)",z="z command (mm)",pas="Pass",cmd="Commanded point",
   gt="Grid test: measured tip position, 3 passes (sheet aligned at P5)",
   ht="Grid test: mean error per point over 3 passes (mm)",
   rt="Repeatability: 10 returns HOME → P5 (all arrivals coincide)",arr="10 arrivals (+3, −5) mm",
   AP="AP = 5.8 mm",RP="RP < 1 mm (below 1 mm reading resolution)",
   dpt="Phone IMU at rest, 120 s (3 runs)",dmt="Gripper MPU6050 at rest, arm at HOME, 120 s (3 runs, 0.1° steps)",
   t="Time (s)",ang="Angle change from t = 0 (°)",pitch="Pitch (filtered)",roll="Roll (filtered)",gyro="Gyro only (no fusion)",run="Run",
   tt="Torque test at X 135, Z 55: tip weight and shoulder behaviour",w="Total tip weight (g)",vib="Vibrates",drop="Drops",th="Theoretical limit 61–70 g",
   pe="Mean error per pass (mm)"),
 "es":dict(r="r comandado (mm)",z="z comandado (mm)",pas="Pasada",cmd="Punto comandado",
   gt="Prueba de grilla: posición medida de la punta, 3 pasadas (hoja alineada en P5)",
   ht="Prueba de grilla: error medio por punto en 3 pasadas (mm)",
   rt="Repetibilidad: 10 regresos HOME → P5 (todas las llegadas coinciden)",arr="10 llegadas (+3, −5) mm",
   AP="AP = 5.8 mm",RP="RP < 1 mm (bajo la resolución de lectura de 1 mm)",
   dpt="IMU del celular en reposo, 120 s (3 corridas)",dmt="MPU6050 de la pinza en reposo, brazo en HOME, 120 s (3 corridas, pasos de 0.1°)",
   t="Tiempo (s)",ang="Cambio de ángulo desde t = 0 (°)",pitch="Pitch (filtrado)",roll="Roll (filtrado)",gyro="Solo giroscopio (sin fusión)",run="Corrida",
   tt="Prueba de torque en X 135, Z 55: peso en la punta y comportamiento del hombro",w="Peso total en la punta (g)",vib="Vibra",drop="Cae",th="Límite teórico 61–70 g",
   pe="Error medio por pasada (mm)")}
wb=load_workbook(f"{D}/ARM4DOF_test_data.xlsx")
g=wb["1 Grid"]; G=[[g.cell(r,c).value for c in range(1,7)] for r in range(4,31)]
T=[(wb["4 Torque"].cell(r,2).value,wb["4 Torque"].cell(r,3).value) for r in range(4,19)]
def load(src):
    out=[]
    for f in sorted(glob.glob(f"{D}/arm4dof_drift_{src}_*.csv")):
        rd=list(csv.DictReader([l for l in open(f) if not l.startswith("#")]))
        d={k:np.array([float(x[k]) if x[k]!="" else np.nan for x in rd]) for k in rd[0]}
        out.append((os.path.basename(f)[-8:-4],d))
    return out
PH,MP=load("phone"),load("mpu")
def save(fig,name):
    fig.savefig(f"{OUT}/{name}.png",bbox_inches="tight"); fig.savefig(f"{OUT}/{name}.pdf",bbox_inches="tight"); plt.close(fig)
for lg,l in [("en",L["en"])]:
    # grid map
    fig,ax=plt.subplots(figsize=(6.4,4.2))
    pts=sorted({(x[2],x[3]) for x in G})
    ax.scatter([p[0] for p in pts],[p[1] for p in pts],marker="+",s=160,c=TX,lw=1.4,label=l["cmd"],zorder=3)
    for k,(p,pt,rr,zz,dr,dz) in enumerate(G[:9]): ax.annotate(pt,(rr,zz),xytext=(-14,6),textcoords="offset points",fontsize=8,color=T2)
    for i,p in enumerate((1,2,3)):
        S=[x for x in G if x[0]==p]
        ax.scatter([x[2]+x[4] for x in S],[x[3]+x[5] for x in S],s=46,marker=MK[i],c=C[i],edgecolors="white",linewidths=1,label=f"{l['pas']} {p}",zorder=4)
    ax.set_xlabel(l["r"]); ax.set_ylabel(l["z"]); ax.set_aspect("equal"); ax.set_xlim(76,124); ax.set_ylim(20,68)
    ax.set_title(l["gt"],fontsize=10,loc="left"); ax.legend(fontsize=8,loc="upper left",bbox_to_anchor=(1.01,1),frameon=False)
    save(fig,f"fig_grid_map_{lg}")
    # heatmap
    E=np.zeros((3,3)); rs=[85,100,115]; zs=[60,45,30]
    for (p,pt,rr,zz,dr,dz) in G: E[zs.index(zz),rs.index(rr)]+=np.hypot(dr,dz)/3
    fig,ax=plt.subplots(figsize=(4.6,3.6)); ax.grid(False)
    im=ax.imshow(E,cmap=seq,vmin=0,vmax=7.5)
    for i in range(3):
        for j in range(3):
            ax.text(j,i,f"P{3*i+j+1}\n{E[i,j]:.1f}",ha="center",va="center",fontsize=9,color="white" if E[i,j]>4 else TX)
    ax.set_xticks(range(3),rs); ax.set_yticks(range(3),zs); ax.set_xlabel(l["r"]); ax.set_ylabel(l["z"])
    for s in ax.spines.values(): s.set_visible(False)
    cb=fig.colorbar(im,ax=ax,shrink=0.85); cb.outline.set_visible(False)
    ax.set_title(l["ht"],fontsize=9.5,loc="left"); save(fig,f"fig_grid_heatmap_{lg}")
    # per pass bars
    fig,ax=plt.subplots(figsize=(4.2,2.8))
    m=[np.mean([np.hypot(x[4],x[5]) for x in G if x[0]==p]) for p in (1,2,3)]
    ax.bar([f"{l['pas']} {p}" for p in (1,2,3)],m,color=C[0],width=0.5); ax.grid(axis="x",visible=False)
    for i,v in enumerate(m): ax.text(i,v+0.1,f"{v:.1f}",ha="center",fontsize=9,color=TX)
    ax.set_ylabel("mm"); ax.set_title(l["pe"],fontsize=10,loc="left"); save(fig,f"fig_grid_passes_{lg}")
    # repeatability
    fig,ax=plt.subplots(figsize=(4.6,3.6))
    ax.scatter([100],[45],marker="+",s=200,c=TX,lw=1.5,label=l["cmd"]+" P5 (100, 45)",zorder=3)
    ax.scatter([103],[40],s=90,c=C[0],edgecolors="white",linewidths=1.5,label=l["arr"],zorder=4)
    ax.annotate("",xy=(103,40),xytext=(100,45),arrowprops=dict(arrowstyle="->",color=T2))
    ax.text(101.8,43.2,l["AP"],fontsize=9,color=TX)
    ax.add_patch(plt.Circle((103,40),1,fill=False,ls="--",ec=C[0],lw=1)); ax.text(104.3,39.2,l["RP"],fontsize=8,color=T2)
    ax.set_xlim(95,112); ax.set_ylim(35,50); ax.set_aspect("equal"); ax.set_xlabel("r (mm)"); ax.set_ylabel("z (mm)")
    ax.legend(fontsize=8,loc="upper right",frameon=False); ax.set_title(l["rt"],fontsize=9.5,loc="left"); save(fig,f"fig_repeatability_{lg}")
    # drift
    for src,data,title in (("phone",PH,l["dpt"]),("mpu",MP,l["dmt"])):
        keys=([("pitch_deg",l["pitch"]),("roll_deg",l["roll"])] if src=="phone" else [("pitch_deg","Pitch"),("roll_deg","Roll")])+([("gyro_only_deg",l["gyro"])] if src=="phone" else [])
        fig,axs=plt.subplots(1,len(keys),figsize=(3.2*len(keys),2.9),sharey=True)
        for ax,(k,name) in zip(axs,keys):
            for i,(tag,d) in enumerate(data):
                ax.plot(d["t_s"],d[k]-d[k][0],color=C[i],lw=1.4,label=f"{l['run']} {i+1}")
            ax.set_title(name,fontsize=9.5,loc="left"); ax.set_xlabel(l["t"]); ax.set_xticks([0,30,60,90,120])
        axs[0].set_ylabel(l["ang"]); axs[-1].legend(fontsize=8,frameon=False)
        lim=1.6 if src=="phone" else 0.4; axs[0].set_ylim(-lim,lim)
        fig.suptitle(title,fontsize=10,x=0.02,ha="left"); fig.tight_layout(); save(fig,f"fig_drift_{src}_{lg}")
    # torque
    fig,ax=plt.subplots(figsize=(6,2.6))
    ax.axvspan(61,70,color="#efefef",zorder=0); ax.text(65.5,1.55,l["th"],ha="center",fontsize=8,color=T2)
    for i,(k,name) in enumerate((("vibrates",l["vib"]),("drops",l["drop"]))):
        w=[a for a,b in T if b==k]; y=np.full(len(w),i)+np.linspace(-0.12,0.12,len(w))
        ax.scatter(w,y,s=46,c=C[i],marker=MK[i],edgecolors="white",linewidths=1,zorder=3)
        ax.text(max(w)+1.0,i,f"n = {len(w)}, {min(w):.1f}–{max(w):.1f} g",va="center",fontsize=8,color=TX)
    ax.set_yticks([0,1],[l["vib"],l["drop"]]); ax.set_ylim(-0.6,1.8); ax.set_xlim(58,82); ax.grid(axis="y",visible=False)
    ax.set_xlabel(l["w"]); ax.set_title(l["tt"],fontsize=9.5,loc="left"); save(fig,f"fig_torque_test_{lg}")
print("ok")
