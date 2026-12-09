# Hardware y conexiones

Esquemático estilo KiCad: [`esquematico_arm4dof.pdf`](esquematico_arm4dof.pdf)
(también en [PNG](esquematico_arm4dof.png) y [SVG](esquematico_arm4dof.svg)).
Se genera con `python draw_schematic.py esquematico_arm4dof.png` (matplotlib); no es un archivo `.kicad_sch`.

![Esquemático](esquematico_arm4dof.png)

## Componentes

- ESP32-WROOM-32 DevKit de 38 pines (USB CP210x)
- PCA9685, driver PWM de 16 canales (I2C 0x40)
- Servos: 2x MG90S metal gears (base and shoulder), 2x SG90 plastic gears (elbow and gripper)
- MPU6050 en la pinza (I2C 0x68; el módulo usado es un clon con `WHO_AM_I = 0x74`)
- Fuente externa de 5 V, al menos 3 A, para los servos
- Estructura de acrílico (diseño MeArm en SolidWorks)

## Cableado

| Desde | Hacia |
|---|---|
| ESP32 3V3 | VCC del PCA9685 y del MPU6050 |
| ESP32 GND | GND del PCA9685, del MPU6050 y de la fuente (GND común) |
| ESP32 GPIO21 | SDA del PCA9685 y del MPU6050 |
| ESP32 GPIO22 | SCL del PCA9685 y del MPU6050 |
| MPU6050 AD0 | GND (dirección 0x68) |
| Fuente +5 V / GND | Bornera V+ / GND del PCA9685 |
| PCA9685 OE y V+ del header | sin conectar |

| Canal PCA9685 | Servo |
|---|---|
| CH0 | Base |
| CH4 | Hombro |
| CH8 | Codo |
| CH12 | Pinza |

## Reglas

- Orden de encendido: **USB primero, fuente de servos al final**.
- No conectes 5 V al VCC del PCA9685 ni del MPU6050 (lógica a 3,3 V), ni el pin 5V/VIN del ESP32 a la fuente de servos.
- Sin GND común los servos tiemblan o no responden.
- La pinza se reajustó mecánicamente: **88° abierta, 106° cerrada**.
