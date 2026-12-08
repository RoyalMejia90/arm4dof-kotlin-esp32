import numpy as np
import math

# All measured data
# (servo_E, servo_H, theta_AB_deg, theta_AD_deg, X_real, Z_real)
data = [
    ( 90,  90, 56.3, 108.4,  87, -4),
    (140, 120, 42.5, 132.5, 134,-38),
    (110,  75, 70.6, 134.5,  86,-19),
    ( 80,  60, 80.5, 109.5,  51,-15),
    ( 70,  75, 67.3, 100.7,  52,-26),
    ( 60,  90, 55.1,  90.2,  50,-26),
    ( 50, 100, 48.4,  83.5,  43,-31),
    ( 40,  90, 53.3,  71.4,  25,-32),
]

AD=80; AB=35; CE=115; EF=33

# FK — corregida
# AD va arriba-izquierda: contribuye -X, +Z
# AB va arriba-derecha:   contribuye +X, +Z
# CE es colineal con AD pero sentido opuesto (D→C→E baja):
#   contribuye +X, -Z (opuesto a AD)
# EF va a la izquierda: contribuye -X
def fk(tAD_deg, tAB_deg):
    tAD = math.radians(tAD_deg)
    tAB = math.radians(tAB_deg)
    # AD: arriba-izquierda
    x_AD = -AD * math.cos(math.pi - tAD)
    z_AD =  AD * math.sin(math.pi - tAD)
    # AB: arriba-derecha
    x_AB =  AB * math.cos(tAB)
    z_AB =  AB * math.sin(tAB)
    # CE: opuesto a AD (baja-derecha desde D)
    x_CE =  CE * math.cos(math.pi - tAD)
    z_CE = -CE * math.sin(math.pi - tAD)
    # EF: izquierda
    x_EF = -EF
    x = x_AD + x_AB + x_CE + x_EF
    z = z_AD + z_AB + z_CE
    return x, z

print("=== FK verification with corrected model ===")
for se, sh, tAB, tAD, xr, zr in data:
    xc, zc = fk(tAD, tAB)
    print(f"  SE={se} SH={sh}: Calc X={xc:.1f} Z={zc:.1f} | Real X={xr} Z={zr} | Err X={xc-xr:.1f} Z={zc-zr:.1f}")

# Linear fit servo -> angle
servo_H = np.array([d[1] for d in data])
servo_E = np.array([d[0] for d in data])
theta_AB = np.array([d[2] for d in data])
theta_AD = np.array([d[3] for d in data])
coeffs_H = np.polyfit(servo_H, theta_AB, 1)
coeffs_E = np.polyfit(servo_E, theta_AD, 1)

print(f"\ntheta_AB = {coeffs_H[0]:.4f} * servo_H + {coeffs_H[1]:.4f}")
print(f"theta_AD = {coeffs_E[0]:.4f} * servo_E + {coeffs_E[1]:.4f}")

with open("fk_calibration_result.txt","w") as f:
    f.write("=== FK/IK Calibration Results ===\n\n")
    f.write(f"theta_AB = {coeffs_H[0]:.6f} * servo_H + {coeffs_H[1]:.6f}\n")
    f.write(f"theta_AD = {coeffs_E[0]:.6f} * servo_E + {coeffs_E[1]:.6f}\n\n")
    f.write("FK verification:\n")
    for se, sh, tAB, tAD, xr, zr in data:
        xc, zc = fk(tAD, tAB)
        f.write(f"  SE={se} SH={sh}: Calc X={xc:.1f} Z={zc:.1f} | Real X={xr} Z={zr} | Err X={xc-xr:.1f} Z={zc-zr:.1f}\n")

print("\nSaved to fk_calibration_result.txt")