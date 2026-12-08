# ARM4DOF — Brazo robótico 4 GDL con ESP32, app Android y visualizador 3D

Brazo tipo MeArm de 4 grados de libertad (base, hombro, codo, pinza) controlado por un
**ESP32-WROOM-32** con un driver **PCA9685**, una **IMU MPU6050** en la pinza, una **app Android
nativa (Kotlin + Jetpack Compose)** que se conecta por **BLE** y un **visualizador 3D en Python**.
La cinemática directa e inversa (matrices homogéneas 4×4) se obtuvo de la geometría medida del brazo
real, y firmware, app y visualizador usan exactamente las mismas constantes.

Proyecto del curso de **Biomecánica** — Ingeniería Biomédica, Universidad Yachay Tech (Urcuquí, Ecuador).

## Estructura del repositorio

| Carpeta / archivo | Contenido |
|---|---|
| [`firmware/`](firmware/README.md) | Firmware ESP-IDF v6.1: controlador suave, FK/IK, BLE (NimBLE), IMU, consola serie, pruebas de calibración |
| [`app/ARM4DOF/`](app/ARM4DOF/README.md) | App Android (Kotlin + Compose): control por articulaciones y X/Z, matrices, secuencias, control con el celular |
| [`visualizer/`](visualizer/README.md) | Visualizador 3D en Python (matplotlib), sin conexión o en vivo por USB, BLE o UDP |
| [`hardware/`](hardware/README.md) | Esquemático eléctrico (PDF/PNG/SVG) y conexiones |
| [`CONTEXT.md`](CONTEXT.md) | Bitácora técnica: decisiones, calibración, geometría medida, protocolo, pendientes |
| [`COMMANDS.md`](COMMANDS.md) | Comandos útiles de ESP-IDF y de la consola |
| `calibration_fk.py` | Ajuste por mínimos cuadrados del modelo servo → ángulo de eslabón |

## Arquitectura

```
App Android (Kotlin)  ──BLE "ARM4DOF"──►  ESP32-WROOM-32
                                           ├─ arm_ctrl   controlador suave, paro de emergencia
                                           ├─ kinematics FK / IK con matrices 4×4
                                           ├─ arm_ble    servidor GATT (NimBLE)
                                           └─ I2C (GPIO21 SDA / GPIO22 SCL)
                                               ├─ PCA9685 0x40 → CH0 base, CH4 hombro, CH8 codo, CH12 pinza
                                               └─ MPU6050 0x68 (en la pinza)
Visualizador Python ◄── USB serie / BLE STATE / UDP
```

## Inicio rápido

1. **Hardware:** cablea según [`hardware/README.md`](hardware/README.md). USB primero, fuente de 5 V de los servos al final.
2. **Firmware:** ver [`firmware/README.md`](firmware/README.md) (`idf.py build`, `idf.py -p COM7 flash monitor`).
3. **App:** abre `app/ARM4DOF` en Android Studio y ejecútala en tu celular ([instrucciones](app/ARM4DOF/README.md)).
4. **Visualizador:** `pip install -r visualizer/requirements.txt` y `python visualizer/arm_viz.py`.

## Rangos seguros de los servos

| Servo | Canal PCA9685 | Centro / HOME | Rango seguro |
|---|---|---|---|
| Base | CH0 | 92° | 47° – 137° |
| Hombro | CH4 | 90° | 40° – 120° |
| Codo | CH8 | 90° | 35° – 140° |
| Pinza | CH12 | 88° (abierta) | 88° abierta – 106° cerrada |

Nunca mandes 0° ni 180° a un servo. Todos los programas recortan los ángulos a estos rangos.

## Estado

- [x] Mecánica, calibración de los 4 servos, driver PCA9685
- [x] Modelo cinemático ajustado (RMS 4.8 mm en X, 2.5 mm en Z) y probado en el brazo real
- [x] Firmware completo: controlador suave, paro de emergencia, BLE, IMU, consola
- [x] App Android nativa con modo demo
- [x] Visualizador 3D en Python
- [ ] Pruebas finales de la app con el brazo real e informe

## Créditos

- Diseño mecánico base: [MeArm Robotic Arm (GrabCAD)](https://grabcad.com/library/mearm-robotic-arm-1)
- Proyecto de referencia: [MeArm-Robotic-Arm-Control](https://github.com/Mario-Youchia/MeArm-Robotic-Arm-Control) de Mario Youchia
- Equipo: ver los coautores de los commits.
