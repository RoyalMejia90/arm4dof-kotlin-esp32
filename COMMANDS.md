# Commands Reference — arm4dof-flutter-esp32

## ESP-IDF

### Build
```powershell
idf.py build
```

### Flash
```powershell
idf.py -p COM7 flash
```

### Flash + Monitor
```powershell
idf.py -p COM7 flash monitor
```

### Serial Monitor
```powershell
idf.py -p COM7 monitor
```

### Switch active sketch
Edit `main/CMakeLists.txt` and change the file name in `SRCS`:
```cmake
idf_component_register(SRCS "servo_base_calibration.c"
                        INCLUDE_DIRS "."
                        PRIV_REQUIRES esp_driver_mcpwm)
```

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

## Drivers

### CH340 (working — ESP32 with breakout board)
Download: https://www.wch-ic.com/downloads/CH341SER_EXE.html

### CP210x (not working — ESP32 clone XXSR69)
Download: https://www.silabs.com/developers/usb-to-uart-bridge-vcp-drivers