# Visualizador 3D — brazo 4-DOF

Muestra el brazo en 3D a partir de los ángulos de los servos, con sliders, vista lateral,
espacio de trabajo, rastro de la pinza y la matriz homogénea 4×4 mundo→F.
Funciona **sin conexión**; opcionalmente recibe ángulos en vivo por USB, BLE o UDP.

Archivos:
- `kinematics.py`: FK con las mismas constantes que `kinematics.c` (CONTEXT.md). Ejecútalo solo para ver HOME y la matriz.
- `arm_viz.py`: la ventana.
- `live_sources.py`: fuentes en vivo (serial, BLE, UDP).

## Instalación en Windows (PowerShell)

```powershell
cd ruta\a\visualizer
py -m venv .venv
.\.venv\Scripts\Activate.ps1      # si da error de permisos: Set-ExecutionPolicy -Scope CurrentUser RemoteSigned
pip install -r requirements.txt
```

## Uso

```powershell
python arm_viz.py                  # sin conexión: mueve los sliders
python arm_viz.py --serial COM7    # en vivo por USB (cierra antes idf.py monitor: el puerto no se comparte)
python arm_viz.py --ble            # en vivo por BLE desde el ESP32 "ARM4DOF"
python arm_viz.py --udp 5005       # en vivo por UDP (p. ej. desde la app o un script)
python kinematics.py               # prueba de FK en consola
```

En la ventana: arrastra con el ratón para rotar la vista 3D, botón HOME, "Borrar rastro",
y casillas para ocultar el espacio de trabajo, el rastro o los ejes del marco F.

## Formato de los datos en vivo

**Serial y UDP**: una línea por muestra, con base, hombro, codo y pinza en grados:

```
ANG 92 90 90 106
{"b":92,"s":90,"e":90,"g":106}
```

Para el modo serial, el firmware debe imprimir esa línea. Por ejemplo, en el bucle del
controlador (`arm_ctrl.c`), cada ~50 ms:

```c
printf("ANG %.1f %.1f %.1f %.1f\n", cur[0], cur[1], cur[2], cur[3]);
```

(usa los nombres de variables reales del controlador). Las demás líneas del log se ignoran.

**BLE**: se suscribe a STATE (`a4d10003-5e1b-4c3a-9f10-2b6c8d7e0001`, 13 bytes), con el formato de
`arm_ble.c`: base, hombro, codo, pinza, X, Z como int16 little-endian × 10, más un byte de flags
(bit0 e-stop, bit1 en movimiento, bit2 IK rechazada). La ventana muestra además la X y Z que
calcula el propio ESP32, para compararlas con las del modelo de Python.
Ojo: si el teléfono ya está conectado al ESP32, puede que el PC no pueda conectarse a la vez
(NimBLE suele aceptar una sola conexión).

## Modelo y precisión

- FK por cadena de matrices 4×4: mundo → base (Rz) → A → D → C → E → F.
- HOME (B92/H90/C90): el modelo da X = 96.9 mm, Z = 56.6 mm; medido en el brazo X = 102, Z = 57.
  La diferencia está dentro del error del ajuste (RMS 4.8 mm en X) y de la oscilación de los servos.
- El espacio de trabajo dibujado combina **todos** los rangos seguros de hombro y codo, así que
  incluye poses que el mecanismo real quizá no alcanza. El rectángulo punteado es el medido.
- La base gira Rz(servo − 92°), igual que el firmware. Si en pantalla gira al revés que el brazo real,
  pon `BASE_SIGN = -1.0` en `kinematics.py`.
