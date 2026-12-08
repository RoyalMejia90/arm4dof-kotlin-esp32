# Project Context — arm4dof-flutter-esp32

This file summarizes all decisions, measurements and progress of the project.
Use it to onboard Claude or any team member without re-explaining everything.

> Last update: 2026-12-08 (night) — first full commit: firmware + Kotlin app + visualizer + schematic

---

## What is this project?

4-DOF robotic arm originally built with Arduino (MeArm design by Mario Youchia), cut in acrylic from a SolidWorks file. This project migrates the control to an ESP32 (PCA9685 servo driver), adds BLE control from a native Android app (Kotlin + Jetpack Compose, Android Studio), an MPU6050 IMU on the gripper, and a Python 3D visualizer.

**Deadline:** about 24 h from the afternoon of 2026-12-08.

---

## Hardware

- 4× MG90S servo motors — base, shoulder, elbow, gripper
  - **Base:** MG90S black (metal gear, 2500 µs max pulse)
  - **Shoulder:** MG90S black (same spec as base, 2500 µs) — replaced during calibration
  - **Elbow:** MG90S standard (2400 µs max pulse)
  - **Gripper:** MG90S standard (2400 µs max pulse)
- **Controller:** ESP32-WROOM-32 (ESP32-D0WD-V3, 38 pins), USB-UART **CP210x** — COM7 on Windows
  - An ESP32-S3 N16R8 port was considered on 2026-12-08 and **cancelled**: the project stays on the WROOM-32 (GPIO21/22)
- PCA9685 16-channel PWM servo driver (I2C, address 0x40)
- MPU6050 on the gripper (I2C 0x68, shares the PCA9685 bus). The module is a **clone that answers WHO_AM_I = 0x74** instead of 0x68
- External 5 V supply, ≥ 3 A, for the servos
- Acrylic structure from SolidWorks design

---

## Servo calibration — final values

| Servo    | PCA9685 CH | Center | Safe range   | Max pulse |
|----------|------------|--------|--------------|-----------|
| Base     | CH0        | 92°    | 47° – 137°   | 2500 µs   |
| Shoulder | CH4        | 90°    | 40° – 120°   | 2500 µs   |
| Elbow    | CH8        | 90°    | 35° – 140°   | 2400 µs   |
| Gripper  | CH12       | 88° (HOME) | 88° – 106° | 2400 µs |

Gripper re-calibrated mechanically: **88° = open, 106° = closed**. Power-up HOME: B92 S90 E90 G88. **Never send 0° or 180° to a servo.**

---

## Measured workspace (21 positions)

| Dimension | Range       | HOME (C90°/H90°) |
|-----------|-------------|------------------|
| Largo (X) | 40 – 149 mm | 102 mm           |
| Alto  (Z) | 23 – 77 mm  | 57 mm            |

Largo = horizontal distance from base to gripper center
Alto  = height from floor to top of gripper

---

## Wiring

| From | To |
|---|---|
| PCA9685 SDA | ESP32 GPIO21 |
| PCA9685 SCL | ESP32 GPIO22 |
| PCA9685 VCC | ESP32 3V3 |
| PCA9685 GND | common GND |
| PCA9685 OE, V+ (header) | not connected |
| PCA9685 terminal V+ / GND | external 5 V / common GND |
| MPU6050 VCC / GND | 3V3 / GND |
| MPU6050 SDA / SCL | same SDA / SCL as the PCA9685 |
| MPU6050 AD0 | GND of its own board (address 0x68) |

- GND of ESP32, PCA9685 and power supply must be common.
- Power-up order: USB first, servo supply last.

---

## Robot geometry (measured on the physical arm — replaces the generic MeArm values)

Side view, parallelogram ABCD with A = fixed pivot (about 63 mm above the floor):

| Segment | Length | Role |
|---------|--------|------|
| AB | 35 mm | driven by the shoulder servo (raises / lowers the gripper) |
| AD | 80 mm | driven by the elbow servo (moves the gripper away / closer) |
| BC ∥ AD, DC ∥ AB | 80 / 35 mm | parallelogram sides |
| C-D-E | collinear | E lies beyond D; CE = 115 mm, CE ∥ AB |
| EF | 33 mm | horizontal, F = gripper tip (gripper always horizontal) |

- θAB = angle of AB with the horizontal, from the right triangle: atan(CO / CA).
- θDAB = angle between AB and AD: **2·asin(d / 59)** (effective leg ≈ 29.5 mm, fitted; 35 mm did not close).
- θAD = θAB + θDAB. AD cannot be measured against the horizontal directly.
- Servos are not precision parts: ±3° oscillation (≈ ±8 mm at the gripper). Errors up to ~10 mm are noise.

### Servo angle → link angle (least squares on 8 measured poses)

- θAB = 108.87 − 0.5851 · shoulder_deg
- θAD = 56.676 + 0.749 · elbow_deg
- X_base = −Fx − 25.4 mm, Z_floor = Fz + 56.8 mm (F relative to pivot A)

### FK / IK

- **FK:** chain of 4×4 homogeneous matrices (world → A → D → C → E → F), base rotation about Z.
- **IK:** damped Newton in servo space with numerical Jacobian, clamped to the safe ranges every iteration, with fallback start points. Targets with error > 8 mm are rejected.
- Validation on 21 workspace points: RMS X 4.8 mm, Z 2.5 mm (max 11 / 7 mm). IK converges on 17/21; the 4 misses sit on servo limits (nearest pose returned, clamped).
- On the real arm (`g X Z` test): bias ≈ +8 mm in X and +2.7 mm in Z — within servo oscillation.
- The app must use the **same constants** as `kinematics.c` and may show the matrices on screen.

---

## Technical decisions

- **IDE:** VS Code + ESP-IDF v6.1 (firmware); Android Studio for the Kotlin app
- **FreeRTOS tick:** `CONFIG_FREERTOS_HZ=1000` in `sdkconfig.defaults` (at 100 Hz, `pdMS_TO_TICKS` below 10 ms gives 0). `sdkconfig` itself is generated and not committed.
- **Servo driver:** PCA9685 via I2C — replaces direct MCPWM on ESP32 GPIOs
- **Communication:** BLE (NimBLE GATT) between ESP32 and the phone. The computer only powers the ESP32.
- **Kinematics:** own FK/IK from the measured geometry. Arduino InverseKinematics.cpp offsets did not match this arm — not used.
- **Smooth movement:** cosine interpolation, controller task with mutex, hold on disconnect — no PID
- **Safety:** clamped joint ranges; emergency stop from console `x`, BLE ESTOP and IMU shock detection (`|a| − 1 g > 1.5 g` for 2 samples)
- **GitHub:** all code lives in this repository

---

## System architecture

```
Android app (Kotlin + Compose)
    └── BLE (NimBLE GATT, device "ARM4DOF")
        └── ESP32
            ├── arm_ctrl  (smooth controller, e-stop, hold)
            ├── kinematics (FK / IK, 4x4 matrices)
            └── I2C bus (GPIO21 / GPIO22)
                ├── PCA9685 0x40
                │   ├── CH0  → Base servo
                │   ├── CH4  → Shoulder servo
                │   ├── CH8  → Elbow servo
                │   └── CH12 → Gripper servo
                └── MPU6050 0x68 (gripper)
Python 3D visualizer (serial / BLE STATE / UDP)
```

---

## Firmware — current state

```
firmware/arm4dof-esp32-idf/
├── CMakeLists.txt
├── sdkconfig.defaults        (NimBLE, 4 MB flash, FREERTOS_HZ=1000)
└── main/
    ├── CMakeLists.txt
    ├── arm_main.c            console + startup
    ├── arm_ctrl.c/.h         smooth controller, mutex, e-stop, hold
    ├── arm_ble.c/.h          NimBLE GATT server
    ├── mpu6050.c/.h          IMU, complementary filter, shock detection
    ├── pca9685/              servo driver
    └── (kinematics)          FK / IK / matrices; host test in tools/test_kinematics.c
```

Standalone test programs (swap into `main/` one at a time): `pca9685_test.c` (pose checker: s next, a prev, h home, x stop, r re-arm) and `ik_test.c` (IK console test). Older calibration sketches: `servo_base_calibration.c`, `servo_gripper_calibration*.c`, `servo_shoulder_elbow_calibration.c`.

### Console commands (full firmware)

| Command | Action |
|---|---|
| `x` | Emergency stop (single key, always active) |
| `r` | Re-arm after a stop |
| `h` | Go to HOME (B92 S90 E90 G88) |
| `v N` | Set speed (1–100 %) |
| `j B S E G` | Move joints (base, shoulder, elbow, gripper) |
| `g X Z B G` | Cartesian move through IK |
| `z` | Tare the IMU |
| `imu` | Print IMU state |
| `shock <g>` | Set the shock threshold (0 = off, default 1.5 g) |

The console echoes typed characters and accepts Backspace; `x` acts immediately without Enter.

---

## BLE interface

Device name `ARM4DOF`. Service UUID `a4d10000-5e1b-4c3a-9f10-2b6c8d7e0001`.

| UUID suffix | Characteristic | Use |
|---|---|---|
| `a4d10002-…` | CMD (write) | `01` joints, `02` XZ, `03` HOME, `04` speed |
| `a4d10003-…` | STATE (notify) | 13 bytes of current state |
| `a4d10004-…` | ESTOP (write) | `01` = stop, `00` = re-arm |
| `a4d10005-…` | IMU (notify) | 7 bytes |

On disconnect the arm holds its position.

---

## Progress

- [x] Mechanical design (SolidWorks + acrylic cut)
- [x] Arduino base project analyzed (IK reference)
- [x] ESP32 environment setup (ESP-IDF v6.1)
- [x] PCA9685 driver (I2C, 50 Hz, per-channel pulse config)
- [x] 4 servos calibrated (base, shoulder — replaced, elbow, gripper)
- [x] Shoulder + elbow coordinated movement with physical linkage
- [x] Workspace measured — 21 positions
- [x] Arm geometry measured and kinematic model fitted (RMS 4.8 / 2.5 mm)
- [x] FK / IK module (4×4 matrices) — tested on host **and on the real arm** (`g X Z`)
- [x] Smooth controller + emergency stop
- [x] Main firmware structure (arm_main / arm_ctrl / arm_ble / mpu6050)
- [x] BLE firmware flashed, advertising as `ARM4DOF`
- [x] MPU6050 driver written and flashed (tilt + shock protection)
- [x] FreeRTOS tick fixed to 1000 Hz (sdkconfig.defaults)
- [x] MPU6050 connected (clone, WHO_AM_I 0x74)
- [x] Gripper re-calibrated mechanically (88 open / 106 closed)
- [x] Native Android app (Kotlin + Compose) with demo mode — `app/ARM4DOF`
- [x] Python 3D visualizer — `visualizer/`
- [x] KiCad-style schematic — `hardware/`
- [~] ESP32-S3 migration — cancelled, stays on WROOM-32
- [ ] BLE tested end-to-end from the app on the real arm
- [ ] Final tests + report

---

## Roadmap (remaining ~24 h)

| # | Step | Estimate |
|---|---|---|
| 1 | Test BLE with nRF Connect (STATE notify, HOME, ESTOP) | 15 min |
| 2 | Connect the MPU6050; check `IMU ready`, `z`, `imu`, shock stop | 30 min |
| 3 | Android app: BLE connection, joint sliders, X/Z entry, e-stop, live state | done |
| 4 | App: FK matrices screen (same constants as `kinematics.c`) | done |
| 5 | App: recorded movements (record and replay) | done |
| 6 | App: IMU-from-phone control | done |
| 7 | Python 3D visualizer | done |
| 8 | Final tests with the real arm and the report | 2 h |

---

## App — screens

| # | Screen | Description | Priority |
|---|---|---|---|
| 1 | Inverse kinematics | Control by joint angles or XZ position (+ FK matrices view) | Required |
| 2 | Recorded movements | Predefined sequences + record and replay | Required |
| 3 | Motion control (IMU) | Phone accelerometer + gyroscope control | Required |

---

## Key ESP-IDF commands (Windows PowerShell)

```powershell
. C:\ESP32\instalacion\descargas\v6.1\esp-idf\export.ps1
cd firmware\arm4dof-esp32-idf
idf.py build
idf.py -p COM7 flash monitor
idf.py -p COM7 monitor
idf.py fullclean
```

Run from the project folder, not from `build\`. Quit the monitor with Ctrl+].

---

## Known issues

- X bias ≈ +8 mm and Z ≈ +2.7 mm on the real arm (within servo oscillation).
- Flash-size warning (4096k vs 2048k header) is harmless.
- Build uses `-Werror`: log format strings must be literals.
- "USB desconocido" on Windows → change cable/port and install the CP210x driver.

---

## Credits / Base project

- 3D Model: [MeArm Robotic Arm — GrabCAD](https://grabcad.com/library/mearm-robotic-arm-1)
- YouTube: [@marioyouchia](https://www.youtube.com/@marioyouchia)
- GitHub: [Mario-Youchia](https://github.com/Mario-Youchia)
- Base project: [MeArm-Robotic-Arm-Control](https://github.com/Mario-Youchia/MeArm-Robotic-Arm-Control)

---

## Institution

Yachay Tech University — Urcuquí, Ecuador
Biomechanics Course — Group Project
Team members: see the co-authors of the commits.
