# Project Context — arm4dof-flutter-esp32

This file summarizes all decisions and context defined before starting development.
Use it to onboard Claude or any team member into the project without re-explaining everything.

---

## What is this project?

4-DOF robotic arm originally built with Arduino (MeArm design by Mario Youchia), cut in acrylic from a SolidWorks file. This project migrates the control to an ESP32 and extends it with a Flutter mobile app and a Python 3D visualizer.

---

## Hardware

- 4× MG90S servo motors (metal, blue) — one per DOF: base, shoulder, elbow, gripper
- ESP32 as main microcontroller (replaces Arduino)
- Acrylic structure from SolidWorks design

---

## Technical decisions

- **IDE:** VS Code + PlatformIO (for ESP32 firmware), Flutter and Python extensions included
- **Communication:** BLE (Bluetooth Low Energy) between ESP32 and Flutter app
- **Inverse kinematics:** Already implemented in the Arduino base project — review, adapt and improve for ESP32
- **Transformation matrices:** Review Arduino base code first; if implemented, preserve and adapt them — they are essential
- **PID:** Add PID control to smooth servo movement and improve precision — keep it simple, do not over-engineer
- **GitHub:** All code, firmware, app and visualizer live in this repository. Commits and pushes done from VS Code

---

## System architecture

```
Flutter app (Android → iOS)
    └── BLE
        └── ESP32
            ├── PWM → 4× MG90S servos (physical arm)
            └── Serial/USB → Python visualizer (PC, real-time 3D)
```

---

## Flutter app — screens

| # | Screen | Description | Priority |
|---|---|---|---|
| 1 | Inverse kinematics | Control by joint angles (0–180°) or XYZ position | Required |
| 2 | Recorded movements | Predefined demo sequences + record and replay (if time allows) | Required |
| 3 | Motion control (IMU) | Move phone in hand → accelerometer + gyroscope control the arm in real time | Required |

---

## Development phases

| # | Phase | Key tasks |
|---|---|---|
| 0 | VS Code setup | Done — PlatformIO, Flutter, Python, Git configured |
| 1 | Review Arduino base | Analyze transformation matrices, inverse kinematics — decide what to keep |
| 2 | ESP32 firmware | Migrate Arduino logic, implement BLE, PWM servo control, PID |
| 3 | Flutter app — basic | Screen 1 (kinematics), BLE pairing, send angles to ESP32 |
| 4 | Flutter app — IMU | Screen 3 — accelerometer + gyroscope mapping |
| 5 | Flutter app — sequences | Screen 2 — predefined movements + record/replay |
| 6 | Python visualizer | Receive serial data, render 3D arm in real time |
| 7 | Integration & testing | Sync app + ESP32 + Python, latency and precision tests |
| 8 | Documentation | Complete README, video demo, push everything to GitHub |

---

## Repository structure

```
arm4dof-flutter-esp32/
├── README.md
├── CONTEXT.md              ← this file
├── LICENSE
├── firmware/
│   └── esp32/              ← PlatformIO project
├── app/
│   └── flutter/            ← Flutter project
├── visualizer/
│   └── python/             ← Python 3D visualizer
└── hardware/
    └── solidworks/         ← original design files
```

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
Team members: *(to be added)*



## Sensor — MPU6050
> Added: 2026-11-12 — Hardware requirement update

- IMU 6-axis (accelerometer + gyroscope)
- Mounted on the gripper (end effector)
- Communication: I2C
- Purpose: closed-loop position verification
- The ESP32 sends a movement command to the servos and reads
  the MPU6050 to confirm the gripper reached the target position
- PID controller adjusts if there is angular error
- Real position is sent back to Flutter app via BLE
- GPIO pins for I2C (SDA/SCL) to be defined during hardware assembly

## Control architecture
> Added: 2026-11-12

Open loop (calibration phase):
ESP32 → PWM → servos

Closed loop (final firmware — Phase 2d):
Flutter → BLE → ESP32 → PWM → servos
                    ↑
              PID correction
                    ↑
            MPU6050 (I2C) ← gripper real position
                    ↓
            BLE → Flutter (position feedback)

> Note: MPU6050 and closed-loop control planned for Phase 2d.
> Calibration sketches (Phase 2a-2c) use open-loop only.

## Firmware framework
> Updated: 2026-11-12 — Migrated from Arduino framework to ESP-IDF

- Framework: ESP-IDF v6.1 (Espressif IoT Development Framework)
- IDE: VS Code + ESP-IDF extension
- Replaces: PlatformIO + Arduino framework (used only for initial
  servo calibration tests — not part of the final codebase)
- Language: C (ESP-IDF native)
- RTOS: FreeRTOS (built into ESP-IDF)
- PWM driver: MCPWM (ESP32 native motor control PWM)
- BLE stack: NimBLE or Bluedroid (to be defined in Phase 2d)

