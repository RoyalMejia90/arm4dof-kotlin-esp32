#include <Arduino.h>
#include <ESP32Servo.h>

#define PIN_BASE 32

Servo servoBase;

void setup() {
    Serial.begin(115200);
    servoBase.attach(PIN_BASE, 500, 2400);
    servoBase.write(90);
    delay(1000);
    Serial.println("BASE at 90deg - lock the horn now.");
}

void loop() {}