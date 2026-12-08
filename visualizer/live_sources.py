"""
Fuentes de ángulos en vivo para el visualizador. Cada fuente corre en un hilo
y deja el último valor en `self.latest` = (base, hombro, codo, pinza) o None.

  SerialSource  -> líneas de texto por USB (COMx)
  BLESource     -> notificaciones STATE del ESP32 por BLE (bleak)
  UDPSource     -> líneas de texto por UDP (otra app / script / el teléfono)

Formato de texto aceptado (serial y UDP), una línea por muestra:
  ANG 92 90 90 106          (base hombro codo pinza)
  {"b":92,"s":90,"e":90,"g":106}
"""
import json
import re
import socket
import struct
import threading
import time

_NUM = r"(-?\d+(?:\.\d+)?)"
_ANG_RE = re.compile(r"ANG\s+" + r"\s+".join([_NUM] * 4), re.I)


def parse_text_line(line: str):
    line = line.strip()
    if not line:
        return None
    if line.startswith("{"):
        try:
            d = json.loads(line)
            return tuple(float(d[k]) for k in ("b", "s", "e", "g"))
        except Exception:
            return None
    m = _ANG_RE.search(line)
    if m:
        return tuple(float(v) for v in m.groups())
    return None


class _Source:
    name = "?"

    def __init__(self):
        self.latest = None
        self.status = "iniciando"
        self.raw = ""
        self._stop = threading.Event()
        self._t = threading.Thread(target=self._run_safe, daemon=True)

    def start(self):
        self._t.start()
        return self

    def stop(self):
        self._stop.set()

    def _run_safe(self):
        while not self._stop.is_set():
            try:
                self._run()
            except Exception as ex:          # reintenta tras un error
                self.status = f"error: {ex}"
                time.sleep(2)


class SerialSource(_Source):
    name = "serial"

    def __init__(self, port, baud=115200):
        super().__init__()
        self.port, self.baud = port, baud

    def _run(self):
        import serial  # pyserial
        with serial.Serial(self.port, self.baud, timeout=0.5) as ser:
            self.status = f"conectado {self.port}"
            while not self._stop.is_set():
                line = ser.readline().decode(errors="ignore")
                v = parse_text_line(line)
                if v:
                    self.latest, self.raw = v, line.strip()


class UDPSource(_Source):
    name = "udp"

    def __init__(self, port=5005):
        super().__init__()
        self.port = port

    def _run(self):
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.bind(("0.0.0.0", self.port))
        s.settimeout(0.5)
        self.status = f"escuchando UDP :{self.port}"
        try:
            while not self._stop.is_set():
                try:
                    data, _ = s.recvfrom(1024)
                except socket.timeout:
                    continue
                for line in data.decode(errors="ignore").splitlines():
                    v = parse_text_line(line)
                    if v:
                        self.latest, self.raw = v, line.strip()
        finally:
            s.close()


# ---------------------------------------------------------------------------
# BLE
# ---------------------------------------------------------------------------
BLE_NAME = "ARM4DOF"
STATE_UUID = "a4d10003-5e1b-4c3a-9f10-2b6c8d7e0001"

# STATE = 13 bytes, según arm_ble.c (firmware):
#   base, hombro, codo, pinza, X, Z  -> int16 little-endian, valor × 10 (grados / mm)
#   flags (uint8): bit0 e-stop, bit1 en movimiento, bit2 IK rechazada
STATE_FMT = "<6hB"
STATE_SCALE = 0.1
STATE_IDX = (0, 1, 2, 3)   # posiciones de base, hombro, codo, pinza en la tupla


def decode_state_full(data: bytes):
    b, s, e, g, x, z, flags = struct.unpack_from(STATE_FMT, data)
    return {"angles": (b / 10, s / 10, e / 10, g / 10), "x": x / 10, "z": z / 10,
            "estop": bool(flags & 1), "moving": bool(flags & 2), "ik_rejected": bool(flags & 4)}


def decode_state(data: bytes):
    vals = struct.unpack_from(STATE_FMT, data)
    return tuple(vals[i] * STATE_SCALE for i in STATE_IDX)


class BLESource(_Source):
    name = "ble"

    def __init__(self, device_name=BLE_NAME, address=None):
        super().__init__()
        self.device_name, self.address = device_name, address

    def _run(self):
        import asyncio
        asyncio.run(self._main())

    async def _main(self):
        from bleak import BleakClient, BleakScanner
        addr = self.address
        if not addr:
            self.status = f"buscando {self.device_name}…"
            dev = await BleakScanner.find_device_by_name(self.device_name, timeout=10)
            if dev is None:
                self.status = f"no se encontró {self.device_name}"
                return
            addr = dev.address

        def on_state(_, data: bytearray):
            try:
                st = decode_state_full(bytes(data))
                fl = "".join(n for n, on in (("ESTOP ", st["estop"]), ("mov ", st["moving"]),
                                               ("IK-rechazada", st["ik_rejected"])) if on)
                self.raw = f"ESP32 X={st['x']:.1f} Z={st['z']:.1f} {fl}"
            except struct.error:
                self.raw = bytes(data).hex(" ")
            try:
                self.latest = decode_state(bytes(data))
            except struct.error:
                pass

        import asyncio
        async with BleakClient(addr) as client:
            self.status = f"BLE conectado {addr}"
            await client.start_notify(STATE_UUID, on_state)
            while not self._stop.is_set() and client.is_connected:
                await asyncio.sleep(0.2)
        self.status = "BLE desconectado"
