# ARM4DOF — App Android nativa (Kotlin + Jetpack Compose)

Controla el brazo 4 GDL (ESP32 + PCA9685) por **BLE**. Biomecánica — Yachay Tech.

## Correr en tu celular (sin emulador)
1. **En el celular:** Ajustes › Acerca del teléfono › toca 7 veces "Número de compilación" → se activan las *Opciones de desarrollador*. Ahí activa **Depuración USB**.
2. Conecta el celular al PC por USB y acepta "¿Permitir depuración USB?".
3. **Android Studio** → *File › Open* → elige la carpeta **ARM4DOF** (la que tiene `settings.gradle.kts`).
4. Espera a que termine *Gradle Sync* (la primera vez descarga dependencias, unos minutos).
5. Arriba, en la lista de dispositivos, elige tu celular y pulsa ▶ **Run 'app'**.
6. En el celular, al pulsar "Buscar ARM4DOF", acepta el permiso de **Dispositivos cercanos** (Android 12+) o **Ubicación** (Android 11 o menos) y enciende el Bluetooth.

Para probar sin el brazo: pestaña **Conexión › Iniciar modo demo**.

Si Android Studio ofrece actualizar el *Android Gradle Plugin*, puedes aceptar. Si pide un JDK, usa el que trae Android Studio (*Settings › Build Tools › Gradle › Gradle JDK › jbr-21*).

## Pantallas
| Pestaña | Qué hace |
|---|---|
| **Conexión** | Busca `ARM4DOF` por BLE y conecta. **Modo demo** con un simulador del firmware. |
| **Control** | Sliders por articulación (envío en vivo cada 70 ms) o **Posición X/Z** con IK local; toca la vista lateral para elegir el punto. HOME y velocidad. |
| **Matrices** | Cadena FK con matrices 4×4: T0…T4 locales o W = T0·…·Ti, posiciones de A, D, C, E, F. Ángulos en vivo o manuales. |
| **Secuencias** | Predefinidas + grabar poses y reproducir N veces (se guardan en el celular). |
| **Movimiento** | Mover el brazo inclinando el celular (mantener presionado) + datos del MPU6050 y alerta de golpe. |

Botón rojo **STOP** siempre visible (ESTOP = `01`); luego **REARMAR** (`00`).

## Protocolo BLE (igual que `arm_ble.c`)
Servicio `a4d10000-5e1b-4c3a-9f10-2b6c8d7e0001`. Little-endian, int16 = valor × 10.

| Característica | Formato |
|---|---|
| CMD `…0002` | `01`+base,hombro,codo,gripper · `02`+x,z,base,gripper · `03` HOME · `04`+velocidad% |
| STATE `…0003` (notify, 13 B) | base,hombro,codo,gripper,x,z + flags (bit0 e-stop, bit1 moviendo, bit2 IK rechazada) |
| ESTOP `…0004` | `01` paro, `00` rearmar |
| IMU `…0005` (notify, 7 B) | pitch, roll (°×10), \|a\| (g×100) + flags (bit0 ok, bit1 golpe) |

## Código
```
app/src/main/java/ec/edu/yachaytech/arm4dof/
  MainActivity.kt
  core/Kinematics.kt     port 1:1 de kinematics.c (mismas constantes, FK 4x4, IK Newton)
  core/Protocol.kt       paquetes BLE + rangos seguros
  core/BleArmLink.kt     BLE nativo (scan, GATT, notificaciones, cola de escrituras)
  core/ArmLink.kt        interfaz + simulador del firmware (modo demo)
  core/ArmViewModel.kt   estado, comandos, grabación/reproducción
  core/Sequences.kt      secuencias predefinidas
  ui/                    pantallas Compose y vista 2D del brazo
app/src/test/            tests de FK (HOME = 96.9 / 56.6 mm como el firmware) y protocolo
```

## Seguridad
- Todo ángulo se recorta a los rangos calibrados antes de enviarse: base 47–137°, hombro 40–120°, codo 35–140°, gripper 88–106°.
- La IK se verifica en la app (error > 8 mm = no se envía) y el firmware la vuelve a verificar.
- Las secuencias predefinidas no se probaron en el brazo real: pruébalas primero con velocidad baja.
