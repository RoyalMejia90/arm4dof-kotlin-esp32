#include <Arduino.h>
#include <ESP32Servo.h>

#define PIN_BASE 32

Servo servoBase;

void setup() {
    Serial.begin(115200);
    servoBase.attach(PIN_BASE, 500, 2400);
    delay(500);

    for (int i = 0; i < 3; i++) {
        servoBase.write(0);
        delay(1000);
        servoBase.write(180);
        delay(1000);
    }

    servoBase.write(90);
    Serial.println("BASE at 90deg - lock the horn now.");
}

void loop() {}