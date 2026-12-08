# Firmware — ESP32-WROOM-32 (ESP-IDF v6.1)

Proyecto ESP-IDF en [`arm4dof-esp32-idf/`](arm4dof-esp32-idf/). Controla los 4 servos por un PCA9685,
calcula FK/IK, expone un servidor BLE `ARM4DOF` y una consola serie de depuración.

## Placa y pines

- ESP32-WROOM-32 (ESP32-D0WD-V3, 38 pines), USB-UART CP210x (COM7 en Windows).
- I2C compartido: **SDA GPIO21, SCL GPIO22** → PCA9685 (0x40) y MPU6050 (0x68).
- Detalle completo en [`../hardware/README.md`](../hardware/README.md).

## Archivos (`main/`)

| Archivo | Función |
|---|---|
| `arm_main.c` | Arranque, tareas de notificación BLE (10 Hz) y consola serie |
| `arm_ctrl.c/.h` | Controlador suave (interpolación coseno), mutex, paro de emergencia, HOME, velocidad |
| `arm_ble.c/.h` | Servidor GATT NimBLE (CMD, STATE, ESTOP, IMU) |
| `mpu6050.c/.h` | IMU: filtro complementario (pitch/roll), tara, detección de golpe |
| `pca9685/` | Driver del PCA9685 (I2C, 50 Hz, pulso por canal) y bus I2C compartido |
| `ik_test.c` | Programa aparte: prueba de IK por consola |
| `pca9685_test.c` | Programa aparte: verificador de poses (s siguiente, a anterior, h home, x stop, r rearmar) |
| `servo_*_calibration*.c` | Programas aparte usados para calibrar cada servo |
| `../tools/test_kinematics.c` | Prueba de la cinemática en la PC (sin ESP32) |

Los programas "aparte" tienen su propio `app_main`: en `main/CMakeLists.txt` solo debe quedar
**uno** en `SRCS` a la vez.

## Compilar y grabar (PowerShell)

```powershell
. C:\ESP32\instalacion\descargas\v6.1\esp-idf\export.ps1
cd firmware\arm4dof-esp32-idf
idf.py build
idf.py -p COM7 flash monitor      # salir con Ctrl+]
```

Ejecuta desde la carpeta del proyecto, no desde `build\`.

### sdkconfig

- Se sube **`sdkconfig.defaults`** (NimBLE, flash 4 MB y **`CONFIG_FREERTOS_HZ=1000`**).
- El `sdkconfig` generado **no** se sube: se crea solo en el primer build a partir de los defaults.
- Ojo: si ya existe un `sdkconfig` local, tiene prioridad sobre los defaults. Para aplicar un
  cambio de `sdkconfig.defaults`, borra `sdkconfig` (o usa `idf.py menuconfig`) y recompila.
- El tick a 1000 Hz es necesario: con el valor por defecto (100 Hz) un tick dura 10 ms y
  `pdMS_TO_TICKS()` de menos de 10 ms da 0, lo que rompe los retardos cortos del controlador y la consola.

## Consola serie (`idf.py monitor`)

| Comando | Acción |
|---|---|
| `x` | **Paro de emergencia** (una tecla, sin Enter) |
| `r` | Rearmar después de un paro |
| `h` | Ir a HOME (B92 H90 C90 P88) |
| `v N` | Velocidad 1–100 % |
| `j B S E G` | Mover articulaciones (base, hombro, codo, pinza) en grados |
| `g X Z B G` | Ir a la punta X, Z en mm (X desde la base, Z desde el piso) por IK |
| `z` | Tara de la IMU (con el brazo en HOME) |
| `imu` | Mostrar pitch, roll, \|a\| y giroscopio |
| `shock <g>` | Umbral de golpe en g (0 = desactivado, por defecto 1.5) |

La consola hace eco de lo que escribes y acepta borrar con Retroceso.

## Protocolo BLE

Dispositivo `ARM4DOF`, servicio `a4d10000-5e1b-4c3a-9f10-2b6c8d7e0001`.
Todas las características usan el mismo sufijo `-5e1b-4c3a-9f10-2b6c8d7e0001`.
Valores int16 little-endian = valor × 10 (grados o mm).

| Característica | Tipo | Formato |
|---|---|---|
| CMD `a4d10002` | write | `01`+base,hombro,codo,pinza (9 B) · `02`+x,z,base,pinza (9 B) · `03` HOME · `04`+velocidad uint8 1–100 |
| STATE `a4d10003` | read/notify, 13 B | base, hombro, codo, pinza, x, z + flags (bit0 e-stop, bit1 moviendo, bit2 IK rechazada) |
| ESTOP `a4d10004` | write, 1 B | `01` paro, `00` rearmar |
| IMU `a4d10005` | read/notify, 7 B | pitch×10, roll×10, \|a\|×100 + flags (bit0 ok, bit1 golpe) |

Al desconectarse el celular, el brazo mantiene su posición.

## Seguridad

- Ángulos siempre recortados a los rangos calibrados (ver README principal).
- IK con error > 8 mm se rechaza.
- Paro de emergencia por consola (`x`), por BLE (ESTOP) y por golpe detectado en la IMU.

## Problemas conocidos

- Aviso de tamaño de flash (4096k vs 2048k): inofensivo.
- El build usa `-Werror`: los formatos de `ESP_LOG*` deben ser literales.
- "USB desconocido" en Windows: cambia cable/puerto e instala el driver CP210x.
- La IMU instalada es un clon que responde `WHO_AM_I = 0x74` en lugar de `0x68` (su dirección I2C sigue siendo 0x68).
