
---

## Switch active sketch
Editar `main/CMakeLists.txt` y cambiar el archivo en `SRCS`:

```cmake
-- Base calibration:
idf_component_register(SRCS "servo_base_calibration.c"
                        INCLUDE_DIRS "."
                        PRIV_REQUIRES esp_driver_mcpwm)

-- Shoulder + Elbow calibration:
idf_component_register(SRCS "servo_shoulder_elbow_calibration.c"
                        INCLUDE_DIRS "."
                        PRIV_REQUIRES esp_driver_mcpwm)

-- Gripper calibration 1 (ciclos automáticos):
idf_component_register(SRCS "servo_gripper_calibration.c"
                        INCLUDE_DIRS "."
                        PRIV_REQUIRES esp_driver_mcpwm)

-- Gripper calibration 2 (control manual por teclado):
idf_component_register(SRCS "servo_gripper_calibration2.c"
                        INCLUDE_DIRS "."
                        PRIV_REQUIRES esp_driver_mcpwm esp_driver_uart)

-- Gripper calibration 3 (5 ciclos lentos, ángulos finales):
idf_component_register(SRCS "servo_gripper_calibration3.c"
                        INCLUDE_DIRS "."
                        PRIV_REQUIRES esp_driver_mcpwm)

-- Firmware principal:
idf_component_register(SRCS "main.c"
                        INCLUDE_DIRS "."
                        PRIV_REQUIRES esp_driver_mcpwm esp_driver_uart nvs_flash bt)
```

---

## Hardware

| Servo    | GPIO | Ángulo inicial   | Rango        |
|----------|------|------------------|--------------|
| Base     | 32   | 90°              | 0° – 180°    |
| Shoulder | 33   | 105°             | 25° – 180°   |
| Elbow    | 25   | 90°              | 0° – 135°    |
| Gripper  | 26   | 106° (cerrado)   | 88° – 106°   |

Gripper: **106° = cerrado / 88° = abierto**

---

## Git

### Internal commit (no push)
```powershell
git add .
git commit -m "message"
```

### Push to remote
```powershell
git push
```

---

## Rutas importantes

| Qué                  | Ruta                                                        |
|----------------------|-------------------------------------------------------------|
| Proyecto ESP-IDF     | `firmware\arm4dof-esp32-idf\`                               |
| Calibraciones        | `firmware\arm4dof-esp32-idf\calibration\`                   |
| CMakeLists principal | `firmware\arm4dof-esp32-idf\main\CMakeLists.txt`            |
| ESP-IDF instalación  | `C:\ESP32\instalacion\descargas\v6.1\esp-idf\`              |
| Export script        | `C:\ESP32\instalacion\descargas\v6.1\esp-idf\export.ps1`    |

---

## Drivers

### CH340 (working — ESP32 con breakout board)
Download: https://www.wch-ic.com/downloads/CH341SER_EXE.html

### CP210x (not working — ESP32 clone XXSR69)
Download: https://www.silabs.com/developers/usb-to-uart-bridge-vcp-drivers

---

## Flujo rápido de trabajo

1. Abrir VS Code → abrir carpeta `arm4dof-esp32-idf`
2. `Ctrl+Shift+P` → ESP-IDF: Open ESP-IDF Terminal
3. Editar `main/CMakeLists.txt` con el sketch deseado
4. `idf.py build`
5. `idf.py -p COM7 flash monitor`