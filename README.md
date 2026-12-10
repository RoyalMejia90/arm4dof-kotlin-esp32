# ARM4DOF: 4-DOF robotic arm teleoperated from a phone

A 4-degree-of-freedom arm (base, shoulder, elbow and gripper) based on the **MeArm**, laser cut from
2.5 mm acrylic and driven by an **ESP32-WROOM-32** with a **PCA9685** servo driver. The operator controls
it from an **Android app (Kotlin + Jetpack Compose)** over **BLE**, using sliders, inverse kinematics in X/Z,
or the **phone's own IMU** as a controller. An MPU6050 on the gripper detects shocks and triggers the
emergency stop.

Project 7 (*Robotic Arm: IMU Teleoperation with Inverse Kinematics*), Biomechanics course, IIS-2026,
Biomedical Engineering, Yachay Tech University (Urcuquí, Ecuador).

**Team:** Rommel Tuquerres, Nathalia Marquez and Natasha Ipiales.

## Getting the code

```bash
git clone https://github.com/RoyalMejia90/arm4dof-kotlin-esp32.git
```

This repository was previously called `arm4dof-flutter-esp32`; GitHub redirects the old URL. The app was
first prototyped in Flutter, but the final app is the native Kotlin one in `app/ARM4DOF/`.

## Repository structure

```
arm4dof/
├── firmware/arm4dof-esp32-idf/   commented ESP-IDF firmware (control, FK/IK, BLE, IMU, console)
├── app/ARM4DOF/                  Android Studio project (Kotlin + Compose)
├── visualizer/                   Python 3D visualizer (optional)
├── hardware/                     electrical schematic (PDF/PNG/SVG) and its generator
├── cad/                          STL/DXF parts + credits and license of the original MeArm
├── docs/
│   ├── BOM.csv                   bill of materials with prices in USD
│   ├── wiring.png                wiring diagram (generated with wiring_gen.py)
│   ├── data/                     CSV files from the measurements (grid, repeatability, drift, torque)
│   ├── manual/                   Vision tab user manual (English PDF, plus a Spanish copy)
│   ├── presentation/             talk guide for the final defense (Spanish PDF)
│   └── report.pdf                final report
├── LICENSE                       licenses (see the Licenses section)
└── README.md
```

## Architecture

```
Android phone (ARM4DOF app) ──BLE "ARM4DOF"──► ESP32-WROOM-32
  · sliders, X/Z IK, sequences                 ├─ arm_ctrl    smooth controller, HOME, speed, stop
  · phone IMU as controller                    ├─ kinematics  FK / IK (parallelogram: absolute elbow angle)
  · STOP button always visible                 ├─ arm_ble     NimBLE GATT server
                                               └─ I2C (GPIO21 SDA, GPIO22 SCL)
                                                   ├─ PCA9685 0x40 → CH0 base, CH4 shoulder, CH8 elbow, CH12 gripper
                                                   └─ MPU6050 0x68 on the gripper (shock → stop)
```

## 1. Materials

The full list, with quantities and prices, is in [`docs/BOM.csv`](docs/BOM.csv).

| Joint | Servo | PCA9685 channel | HOME | Safe range |
|---|---|---|---|---|
| Base | MG90S (metal gears) | CH0 | 92° | 47° – 137° |
| Shoulder | MG90S (metal gears) | CH4 | 90° | 40° – 120° |
| Elbow | SG90 | CH8 | 90° | 35° – 140° |
| Gripper | SG90 | CH12 | 88° open | 88° – 106° (closed) |

## 2. Assembly

### Mechanics
1. Cut the parts in `cad/` from 2.5 mm acrylic. The original design is for 3 mm, so if a slot is loose,
   fix it with a little tape or glue and write it down.
2. Build the arm in the MeArm order: base, turret with the base, shoulder and elbow servos, the arm with
   its parallelogram, and finally the gripper with its servo.
3. **Before fixing the servo horns**, move the servos to HOME (B92, S90, E90, G88) from the console (`h`)
   so the arm sits in the middle of its range.

### Electronics
Follow [`docs/wiring.png`](docs/wiring.png) and the schematic in [`hardware/`](hardware/).

![Wiring](docs/wiring.png)

- Shared I2C bus: **SDA = GPIO21, SCL = GPIO22** to the PCA9685 (0x40) and the MPU6050 (0x68, AD0 to GND).
- VCC of the PCA9685 and the MPU6050 goes to the ESP32 **3V3** pin.
- The servos are powered by a **regulated switching power supply (NVVV, 110/220 V AC input, 5 V DC,
  7.5 A)** on the PCA9685 V+/GND terminal. **Never** power them from the ESP32 USB. 7.5 A covers all four
  micro servos even if they stall at the same time. We did not add a bulk capacitor on the servo rail
  because the supply already has a regulated output; the only capacitor in the circuit is the 10 µF one between
  EN and GND used for flashing.
- **Common GND** between the ESP32, PCA9685, MPU6050 and the supply.
- Power-up order: ESP32 USB first, servo supply last.

## 3. Firmware (ESP-IDF)

Tested with ESP-IDF v6.1 on Windows (PowerShell). More details in [`firmware/README.md`](firmware/README.md).

```powershell
. C:\path\to\esp-idf\export.ps1
cd firmware\arm4dof-esp32-idf
idf.py build
idf.py -p COM7 flash monitor      # replace COM7 with your port; exit with Ctrl+]
```

- `sdkconfig.defaults` is committed (NimBLE, 4 MB flash, `CONFIG_FREERTOS_HZ=1000`). The `sdkconfig`
  file is generated on the first build.
- **If the ESP32 does not enter download mode** (`Failed to connect` / `Wrong boot mode`), add a
  **10 µF capacitor between EN and GND** (negative leg to GND). Alternatively, hold BOOT, press and release
  EN, release BOOT and start flashing. If the board does not start by itself afterwards, press EN/RST.
- If Windows does not recognise the board, try another cable (it must be a data cable) and install the
  CP210x driver.

### Serial console
| Command | Action |
|---|---|
| `x` | Emergency stop (single key) |
| `r` | Re-arm |
| `h` | HOME |
| `v N` | Speed 1–100 % |
| `j B S E G` | Base, shoulder, elbow and gripper angles |
| `g X Z B G` | Tip at X, Z (mm) using IK |

## 4. Android app

More details in [`app/ARM4DOF/README.md`](app/ARM4DOF/README.md).

1. On the phone, enable *Developer options* (tap the build number 7 times) and **USB debugging**. On
   Xiaomi/POCO phones also enable **Install via USB**; otherwise the install fails with
   `INSTALL_FAILED_USER_RESTRICTED`.
2. In Android Studio: *File › Open* → `app/ARM4DOF`, wait for Gradle Sync, select the phone and press **Run**.
3. In the app: *Connection › Search ARM4DOF* and accept the nearby devices permission (location on
   Android 11 or older). Without the arm you can use **demo mode**.

| Tab | What it does |
|---|---|
| Connection | Finds and connects over BLE; demo mode with a firmware simulator |
| Control | Per-joint sliders (sent every 70 ms) or X/Z position with IK; HOME and speed |
| Matrices | Forward kinematics chain with 4×4 matrices |
| Sequences | Predefined sequences, record and replay poses |
| Motion | Move the arm by tilting the phone (phone IMU) and MPU6050 data |

## 5. Safety

- Angles are always clamped to the safe ranges, both in the app and in the firmware.
- The IK rejects points with an error > 8 mm (outside the workspace).
- **Emergency stop** in three ways: the app STOP button (BLE ESTOP characteristic), a shock > 1.5 g on the
  gripper MPU6050, and the `x` key on the console. Re-arm with RE-ARM / `r`.
- If the BLE link drops, the arm holds its last position.
- The firmware runs as FreeRTOS tasks with `vTaskDelay`, with no blocking loops.

## 6. Results

The measured data is in `docs/data/` and the analysis in `docs/report.pdf`: position error in mm on the
9-point grid, repeatability over 10 returns to the same pose, and IMU drift over 2 minutes.
Servo currents are taken from the datasheets and the torque calculation, because we could not measure
them with a multimeter (the report says so).

## 7. Licenses and credits

- **Mechanical design:** derived from the **MeArm** by Ben Gray / MeArm Robotics (Phenoptix),
  OSHWA-certified open hardware ([UK000047](https://certification.oshwa.org/uk000047.html)) under
  **CC BY-SA 4.0**. The STL files come from
  [MeArm Robotic Arm (GrabCAD)](https://grabcad.com/library/mearm-robotic-arm-1). Because of the
  *ShareAlike* clause, our files in `cad/` are also released under **CC BY-SA 4.0**.
  **Changes:** material changed to 2.5 mm laser-cut acrylic (the original is 3 mm), base and
  shoulder servos upgraded from plastic-gear SG90 to metal-gear MG90S (highest load), and an MPU6050
  mounted on the gripper.
- **Reference project:** [MeArm-Robotic-Arm-Control](https://github.com/Mario-Youchia/MeArm-Robotic-Arm-Control) by Mario Youchia.
- **Our own code** (firmware, app, visualizer): MIT.
- **Dependencies:** ESP-IDF and NimBLE (Apache 2.0), Jetpack Compose and AndroidX libraries (Apache 2.0).

## 8. AI use statement

We used **Claude (Anthropic)** as an assistant during the project to:
- generate and review parts of the firmware and app code (BLE, controller, kinematics, user interface);
- write documentation (this README, the BOM, the wiring diagram) and review the report;
- calculate and check the torque analysis and the kinematics from our measurements and the CAD.

The team made all design decisions and did the assembly, calibration and measurements. We reviewed all
generated code and tested it on the real arm, and every team member can explain it. No measured data was
generated by AI.

## 9. Status

- [x] Arm assembled and servos calibrated
- [x] Firmware: smooth control, FK/IK, BLE, HOME, limits, speed and emergency stop
- [x] Android app with joint control, IK and phone-IMU control
- [x] Final measurements (grid, repeatability, drift, torque) in `docs/data/`
- [ ] Final report
- [x] Camera vision (Vision tab): A4 sheet, reach zone and pick-and-place; manual in `docs/manual/`
