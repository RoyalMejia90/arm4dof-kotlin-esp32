"""
Visualizador 3D del brazo 4-DOF (ESP32 + PCA9685).

Uso:
  python arm_viz.py                    # sin conexión: mueve los sliders
  python arm_viz.py --serial COM7      # ángulos en vivo por USB
  python arm_viz.py --ble              # ángulos en vivo del ESP32 por BLE
  python arm_viz.py --udp 5005         # ángulos en vivo por UDP
  python arm_viz.py --no-workspace     # sin nube de espacio de trabajo
"""
import argparse

import matplotlib
import matplotlib.pyplot as plt
import numpy as np
from matplotlib.widgets import Button, CheckButtons, Slider

import kinematics as kin

np.set_printoptions(precision=1, suppress=True)

C_LINK = {"AB": "#d62728", "AD": "#1f77b4", "BC": "#ff9896", "DC": "#9467bd",
          "DE": "#2ca02c", "EF": "#ff7f0e"}


def gripper_jaws(res, pinza):
    """Dos mandíbulas en F: 106° cerrada, 88° abierta (solo visual)."""
    T = res.frames["F"]
    open_frac = (kin.LIMITS["pinza"][1] - pinza) / (kin.LIMITS["pinza"][1] - kin.LIMITS["pinza"][0])
    half = 3 + 12 * open_frac           # mm de separación a cada lado
    jaws = []
    for side in (+1, -1):
        p0 = T @ np.array([-12, side * half, 0, 1])
        p1 = T @ np.array([6, side * half, 0, 1])
        jaws.append(np.array([p0[:3], p1[:3]]))
    return jaws


class ArmViewer:
    def __init__(self, source=None, show_ws=True):
        self.source = source
        self.fig = plt.figure("Brazo 4-DOF — visualizador 3D", figsize=(13, 7.5))
        self.ax3 = self.fig.add_axes([0.0, 0.25, 0.58, 0.73], projection="3d")
        self.ax2 = self.fig.add_axes([0.64, 0.56, 0.34, 0.41])
        self.axt = self.fig.add_axes([0.62, 0.22, 0.36, 0.25]); self.axt.axis("off")

        # Espacio de trabajo
        self.ws_side, self.ws_cloud = kin.workspace()
        self.outline = kin.workspace_outline()

        self._setup_3d(show_ws)
        self._setup_2d()
        self._setup_widgets(show_ws)
        self.update()
        if source:
            self.timer = self.fig.canvas.new_timer(interval=50)
            self.timer.add_callback(self._poll_live)
            self.timer.start()

    # ---------------- ejes ----------------
    def _setup_3d(self, show_ws):
        ax = self.ax3
        ax.set_xlim(-60, 160); ax.set_ylim(-110, 110); ax.set_zlim(0, 160)
        ax.set_box_aspect((220, 220, 160))
        ax.set_xlabel("X (mm)"); ax.set_ylabel("Y (mm)"); ax.set_zlabel("Z (mm)")
        ax.view_init(elev=22, azim=-60)
        # base cilíndrica y piso
        t = np.linspace(0, 2 * np.pi, 40)
        for z in (0, 20):
            ax.plot(35 * np.cos(t), 35 * np.sin(t), z, color="0.5", lw=1)
        xx, yy = np.meshgrid([-60, 160], [-110, 110])
        ax.plot_surface(xx, yy, 0 * xx, color="0.9", alpha=0.3)
        c = self.ws_cloud
        self.ws3 = ax.scatter(c[:, 0], c[:, 1], c[:, 2], s=1, c="tab:cyan", alpha=0.25)
        self.ws3.set_visible(show_ws)
        self.lines3 = {k: ax.plot([], [], [], "-o", color=col, lw=4, ms=4)[0]
                       for k, col in C_LINK.items()}
        self.jaws3 = [ax.plot([], [], [], color="k", lw=4)[0] for _ in range(2)]
        self.trail3, = ax.plot([], [], [], color="tab:orange", lw=1, alpha=0.6)
        self.frame3 = [ax.quiver(0, 0, 0, 0, 0, 0) for _ in range(3)]
        self.trail = []

    def _setup_2d(self):
        ax = self.ax2
        ax.set_title("Vista lateral (plano del brazo)")
        ax.fill(self.outline[:, 0], self.outline[:, 1], color="tab:cyan", alpha=0.15,
                label="espacio modelo")
        ax.add_patch(plt.Rectangle((40, 23), 109, 54, fill=False, ls="--", color="0.4",
                                   label="medido 40–149 / 23–77"))
        ax.axhline(0, color="0.5", lw=1)
        self.lines2 = {k: ax.plot([], [], "-o", color=col, lw=3, ms=3)[0]
                       for k, col in C_LINK.items()}
        self.tip2, = ax.plot([], [], "*", color="k", ms=10)
        ax.set_xlim(-60, 170); ax.set_ylim(-10, 170); ax.set_aspect("equal")
        ax.set_xlabel("Largo X (mm)"); ax.set_ylabel("Alto Z (mm)")
        ax.grid(alpha=0.3); ax.legend(loc="upper right", fontsize=7)

    def _setup_widgets(self, show_ws):
        self.sliders = {}
        for i, key in enumerate(("base", "hombro", "codo", "pinza")):
            a = self.fig.add_axes([0.08, 0.17 - i * 0.04, 0.45, 0.025])
            lo, hi = kin.LIMITS[key]
            self.sliders[key] = Slider(a, key.capitalize(), lo, hi,
                                       valinit=kin.HOME[key], valstep=0.5)
            self.sliders[key].on_changed(lambda _v: self.update())
        self.btn_home = Button(self.fig.add_axes([0.62, 0.13, 0.08, 0.04]), "HOME")
        self.btn_home.on_clicked(lambda _e: self.set_angles(*[kin.HOME[k] for k in
                                                              ("base", "hombro", "codo", "pinza")]))
        self.btn_clear = Button(self.fig.add_axes([0.71, 0.13, 0.10, 0.04]), "Borrar rastro")
        self.btn_clear.on_clicked(lambda _e: (self.trail.clear(), self.update()))
        labels = ["Espacio de trabajo", "Rastro", "Marcos (ejes)"]
        self.checks = CheckButtons(self.fig.add_axes([0.83, 0.05, 0.15, 0.13]), labels,
                                   [show_ws, True, True])
        self.checks.on_clicked(lambda _l: self._on_check())
        self.live_txt = self.fig.text(0.62, 0.07, "", fontsize=8, family="monospace")

    def _on_check(self):
        ws, tr, fr = self.checks.get_status()
        self.ws3.set_visible(ws)
        self.update()

    # ---------------- lógica ----------------
    def angles(self):
        return tuple(self.sliders[k].val for k in ("base", "hombro", "codo", "pinza"))

    def set_angles(self, b, s, e, g):
        b, s, e, g = kin.clamp_servos(b, s, e, g)
        for k, v in zip(("base", "hombro", "codo", "pinza"), (b, s, e, g)):
            self.sliders[k].eventson = False
            self.sliders[k].set_val(v)
            self.sliders[k].eventson = True
        self.update()

    def update(self):
        b, s, e, g = self.angles()
        r = kin.fk(b, s, e, g)
        P = r.points
        segs = {"AB": ("A", "B"), "AD": ("A", "D"), "BC": ("B", "C"),
                "DC": ("D", "C"), "DE": ("D", "E"), "EF": ("E", "F")}
        for k, (p, q) in segs.items():
            xyz = np.array([P[p], P[q]])
            self.lines3[k].set_data_3d(xyz[:, 0], xyz[:, 1], xyz[:, 2])
            # vista lateral: distancia radial con signo, y altura
            yaw = np.radians(kin.BASE_SIGN * (b - kin.CENTER["base"]))
            u = xyz[:, 0] * np.cos(yaw) + xyz[:, 1] * np.sin(yaw)
            self.lines2[k].set_data(u, xyz[:, 2])
        self.tip2.set_data([r.X], [r.Z])
        for ln, j in zip(self.jaws3, gripper_jaws(r, g)):
            ln.set_data_3d(j[:, 0], j[:, 1], j[:, 2])

        ws, show_trail, show_frames = self.checks.get_status() if hasattr(self, "checks") \
            else (True, True, True)
        if show_trail:
            if not self.trail or np.linalg.norm(self.trail[-1] - P["F"]) > 0.5:
                self.trail.append(P["F"].copy()); self.trail = self.trail[-500:]
            t = np.array(self.trail)
            self.trail3.set_data_3d(t[:, 0], t[:, 1], t[:, 2])
        else:
            self.trail3.set_data_3d([], [], [])

        for q in self.frame3:
            q.remove()
        T = r.frames["F"]
        o = T[:3, 3]
        self.frame3 = []
        if show_frames:
            for i, col in enumerate(("r", "g", "b")):
                d = T[:3, i] * 20
                self.frame3.append(self.ax3.quiver(*o, *d, color=col, lw=1.5))

        ab = "abierta" if g < 97 else "cerrada"
        txt = (f"Servos  B={b:6.1f}  H={s:6.1f}  C={e:6.1f}  P={g:6.1f} ({ab})\n"
               f"θAB={r.theta_ab:6.2f}°   θAD={r.theta_ad:6.2f}°\n"
               f"Pinza F: X(largo)={r.X:6.1f} mm   Z(alto)={r.Z:6.1f} mm\n"
               f"         x={o[0]:6.1f}  y={o[1]:6.1f}  z={o[2]:6.1f}\n"
               f"T mundo→F =\n{np.array2string(T, precision=1, suppress_small=True)}")
        self.axt.clear(); self.axt.axis("off")
        self.axt.text(0, 1, txt, va="top", family="monospace", fontsize=8.5)
        self.fig.canvas.draw_idle()

    def _poll_live(self):
        src = self.source
        self.live_txt.set_text(f"En vivo [{src.name}]: {src.status}\n{src.raw[:60]}")
        v = src.latest
        if v is not None:
            src.latest = None
            self.set_angles(*v)
        else:
            self.fig.canvas.draw_idle()


def main():
    ap = argparse.ArgumentParser(description="Visualizador 3D brazo 4-DOF")
    g = ap.add_mutually_exclusive_group()
    g.add_argument("--serial", metavar="PUERTO", help="ej. COM7")
    g.add_argument("--ble", nargs="?", const="ARM4DOF", metavar="NOMBRE")
    g.add_argument("--udp", type=int, nargs="?", const=5005, metavar="PUERTO")
    ap.add_argument("--baud", type=int, default=115200)
    ap.add_argument("--no-workspace", action="store_true")
    a = ap.parse_args()

    src = None
    if a.serial or a.ble or a.udp:
        import live_sources as ls
        if a.serial:
            src = ls.SerialSource(a.serial, a.baud).start()
        elif a.ble:
            src = ls.BLESource(a.ble).start()
        else:
            src = ls.UDPSource(a.udp).start()

    viewer = ArmViewer(src, show_ws=not a.no_workspace)
    plt.show()
    if src:
        src.stop()


if __name__ == "__main__":
    main()
