"""
Cinemática directa (FK) del brazo 4-DOF — mismas constantes que kinematics.c
(según CONTEXT.md, geometría medida en el brazo real).

Vista lateral: paralelogramo ABCD, A = pivote fijo.
  AB = 35 mm  (servo hombro)      AD = 80 mm  (servo codo)
  BC ∥ AD, DC ∥ AB                C-D-E colineales, CE = 115 mm, CE ∥ AB
  EF = 33 mm horizontal (F = punta de la pinza, siempre horizontal)

Ajuste servo -> ángulo de eslabón (respecto a la horizontal, eje x del marco A):
  thetaAB = 108.87 - 0.5851 * hombro
  thetaAD = 56.676 + 0.749  * codo
  X_base  = -Fx - 25.4      Z_piso = Fz + 56.8   (F relativo a A)

Marco del mundo (3D): origen en el piso sobre el eje de la base, Z hacia arriba,
X hacia adelante cuando la base está en el centro (92°). La base gira sobre Z.
"""
from dataclasses import dataclass
import numpy as np

# ---- Constantes (idénticas a kinematics.c / CONTEXT.md) -------------------
L_AB = 35.0
L_AD = 80.0
L_CE = 115.0
L_EF = 33.0
K_AB = (108.87, -0.5851)   # thetaAB = a + b*hombro
K_AD = (56.676, 0.749)     # thetaAD = a + b*codo
X_OFF = 25.4               # X_base = -Fx - X_OFF
Z_OFF = 56.8               # Z_piso = Fz + Z_OFF

# Rangos seguros de los servos (grados) y centros
LIMITS = {
    "base":    (47.0, 137.0),
    "hombro":  (40.0, 120.0),
    "codo":    (35.0, 140.0),
    "pinza":   (88.0, 106.0),
}
CENTER = {"base": 92.0, "hombro": 90.0, "codo": 90.0, "pinza": 106.0}
HOME = {"base": 92.0, "hombro": 90.0, "codo": 90.0, "pinza": 88.0}  # HOME del firmware
BASE_SIGN = +1.0   # firmware: Rz(base_servo - 92)


def clamp_servos(base, hombro, codo, pinza):
    c = lambda v, k: float(min(max(v, LIMITS[k][0]), LIMITS[k][1]))
    return c(base, "base"), c(hombro, "hombro"), c(codo, "codo"), c(pinza, "pinza")


# ---- Matrices homogéneas 4x4 --------------------------------------------
def trans(x, y, z):
    T = np.eye(4); T[:3, 3] = (x, y, z); return T

def rot_z(deg):
    a = np.radians(deg); c, s = np.cos(a), np.sin(a)
    T = np.eye(4); T[:2, :2] = [[c, -s], [s, c]]; return T

def rot_pitch(deg):
    """Rotación que inclina el eje x hacia +z (= Ry(-deg))."""
    a = np.radians(deg); c, s = np.cos(a), np.sin(a)
    T = np.eye(4); T[0, 0], T[0, 2], T[2, 0], T[2, 2] = c, -s, s, c; return T

def link(phi_deg, length):
    """Avanza 'length' a lo largo de una dirección con elevación phi, y
    devuelve el marco de nuevo horizontal (orientación del marco A)."""
    return rot_pitch(phi_deg) @ trans(length, 0, 0) @ rot_pitch(-phi_deg)


def link_angles(hombro, codo):
    """Ángulos de los eslabones medidos desde la horizontal del marco A (grados)."""
    th_ab = K_AB[0] + K_AB[1] * hombro
    th_ad = K_AD[0] + K_AD[1] * codo
    return th_ab, th_ad


@dataclass
class FKResult:
    frames: dict          # nombre -> matriz 4x4 (mundo)
    points: dict          # nombre -> xyz (mundo, mm)
    theta_ab: float
    theta_ad: float
    X: float              # distancia horizontal base->pinza (mm), "Largo"
    Z: float              # altura sobre el piso (mm), "Alto"


def fk(base, hombro, codo, pinza=106.0):
    th_ab, th_ad = link_angles(hombro, codo)
    # En el marco A del firmware, "adelante" es -x. Aquí usamos +x adelante,
    # así que la elevación vista desde adelante es phi = 180 - theta.
    phi_ab = 180.0 - th_ab
    phi_ad = 180.0 - th_ad
    yaw = BASE_SIGN * (base - CENTER["base"])

    T_W = np.eye(4)
    T_base = rot_z(yaw)
    T_A = T_base @ trans(-X_OFF, 0, Z_OFF)          # pivote A
    T_B = T_A @ link(phi_ab, L_AB)                    # extremo del eslabón del hombro
    T_D = T_A @ link(phi_ad, L_AD)                    # extremo del eslabón del codo
    T_C = T_D @ link(phi_ab, L_AB)                    # cierra el paralelogramo
    T_E = T_C @ link(phi_ab, -L_CE)                   # C-D-E colineales, E más allá de D
    T_F = T_E @ trans(L_EF, 0, 0)                     # pinza horizontal

    frames = {"W": T_W, "Base": T_base, "A": T_A, "B": T_B, "C": T_C,
              "D": T_D, "E": T_E, "F": T_F}
    pts = {k: T[:3, 3].copy() for k, T in frames.items()}
    F = pts["F"]
    return FKResult(frames, pts, th_ab, th_ad, X=float(np.hypot(F[0], F[1])), Z=float(F[2]))


def fk_xz(hombro, codo):
    """Solo el plano lateral: devuelve (X, Z) en mm como el firmware."""
    r = fk(CENTER["base"], hombro, codo)
    return r.points["F"][0], r.points["F"][2]


def workspace(n_sh=25, n_el=25, n_base=19):
    """Nube de puntos alcanzables (mm) muestreando los rangos seguros."""
    sh = np.linspace(*LIMITS["hombro"], n_sh)
    el = np.linspace(*LIMITS["codo"], n_el)
    bs = np.linspace(*LIMITS["base"], n_base)
    side = np.array([fk_xz(s, e) for s in sh for e in el])     # (N, 2): X, Z
    pts = []
    for b in bs:
        yaw = np.radians(BASE_SIGN * (b - CENTER["base"]))
        pts.append(np.c_[side[:, 0] * np.cos(yaw), side[:, 0] * np.sin(yaw), side[:, 1]])
    return side, np.vstack(pts)


def workspace_outline(n=60):
    """Contorno del espacio de trabajo en el plano X-Z (bordes de los rangos)."""
    s0, s1 = LIMITS["hombro"]; e0, e1 = LIMITS["codo"]
    edge = []
    for s in np.linspace(s0, s1, n): edge.append(fk_xz(s, e0))
    for e in np.linspace(e0, e1, n): edge.append(fk_xz(s1, e))
    for s in np.linspace(s1, s0, n): edge.append(fk_xz(s, e1))
    for e in np.linspace(e1, e0, n): edge.append(fk_xz(s0, e))
    return np.array(edge)


if __name__ == "__main__":
    np.set_printoptions(precision=2, suppress=True)
    r = fk(**HOME)
    print(f"HOME: thetaAB={r.theta_ab:.2f}°  thetaAD={r.theta_ad:.2f}°")
    print(f"HOME: X={r.X:.1f} mm  Z={r.Z:.1f} mm   (medido en el brazo: X=102, Z=57)")
    print("T_world_F =\n", r.frames["F"])
    side, _ = workspace()
    print(f"Espacio de trabajo modelo: X {side[:,0].min():.0f}-{side[:,0].max():.0f} mm, "
          f"Z {side[:,1].min():.0f}-{side[:,1].max():.0f} mm  (medido: X 40-149, Z 23-77)")
