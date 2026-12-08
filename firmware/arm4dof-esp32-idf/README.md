# arm4dof-flutter-esp32

4-DOF robotic arm controlled via ESP32, Flutter app and Python visualizer.
Biomechanics course project — Yachay Tech University, Ecuador.

---

## About

This project is an improvement of an existing Arduino-based robotic arm. It migrates the control to an **ESP32**, adds wireless Bluetooth control through a **Flutter mobile app**, and includes a **Python 3D visualizer** that shows the arm movement in real time alongside the physical arm.

---

## Hardware

- Acrylic structure based on SolidWorks design
- 4× MG90S servo motors — one per degree of freedom (base, shoulder, elbow, gripper)
- ESP32-WROOM-32 (38 pins) as main microcontroller
- USB chip: CH340

| Servo | GPIO | Initial angle | Range |
|---|---|---|---|
| Base (q0) | 32 | 90° | 0° – 180° |
| Shoulder (q2) | 33 | 105° | 25° – 180° |
| Elbow (q1) | 25 | 90° | 0° – 135° |
| Gripper | 26 | 106° (closed) | 88° – 106° |

---

## Flutter App — Control Modes

| # | Screen | Description |
|---|---|---|
| 1 | Inverse kinematics | Control by joint angles (0–180°) or XYZ position |
| 2 | Recorded movements | Predefined demo sequences; record and replay new ones |
| 3 | Motion control (IMU) | Move the phone in your hand to control the arm via accelerometer and gyroscope |

---

## Project Structure

| Module | Description |
|---|---|
| `firmware/` | ESP32 code — servo control, BLE, PID, transformation matrices |
| `app/` | Flutter app — mobile control interface |
| `visualizer/` | Python script — real-time 3D visualization |
| `hardware/` | SolidWorks files and physical design reference |

---

## Firmware — Calibration files

| File | Servo | Description |
|---|---|---|
| `servo_base_calibration.c` | Base (GPIO 32) | Range and center calibration |
| `servo_shoulder_elbow_calibration.c` | Shoulder (GPIO 33) + Elbow (GPIO 25) | Range and center calibration |
| `servo_gripper_calibration.c` | Gripper (GPIO 26) | Open/close cycle, ends closed |
| `servo_gripper_calibration2.c` | Gripper (GPIO 26) | Manual control via serial (o/O/c/C keys) |
| `servo_gripper_calibration3.c` | Gripper (GPIO 26) | 5 slow open/close cycles — final values: closed 106°, open 88° |

---

## Progress

- [x] Mechanical design (SolidWorks + acrylic cut)
- [x] Inverse kinematics (Arduino base project)
- [x] ESP32 environment setup (ESP-IDF v6.1)
- [x] Base servo calibration
- [x] Shoulder + elbow servo calibration
- [x] Gripper servo calibration (closed: 106°, open: 88°)
- [ ] Main firmware structure
- [ ] BLE stack
- [ ] PID controller
- [ ] MPU6050 integration
- [ ] Flutter app
- [ ] Python 3D visualizer

---

## Credits

Based on the MeArm robotic arm project by **Mario Youchia**:

- 3D Model: [MeArm Robotic Arm — GrabCAD](https://grabcad.com/library/mearm-robotic-arm-1)
- YouTube: [@marioyouchia](https://www.youtube.com/@marioyouchia)
- GitHub: [Mario-Youchia](https://github.com/Mario-Youchia)
- Base project: [MeArm-Robotic-Arm-Control](https://github.com/Mario-Youchia/MeArm-Robotic-Arm-Control)

---

## Institution

**Yachay Tech University** — Urcuquí, Ecuador
Biomechanics Course — Group Project

Team members: *(to be added)*

---

## License

MIT