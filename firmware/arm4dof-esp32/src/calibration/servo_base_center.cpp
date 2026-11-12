#include <Arduino.h>
#include <ESP32Servo.h>

#define PIN_BASE 32

Servo servoBase;

void moveSmooth(Servo &s, int from, int to, int stepDelay = 8) {
    int step = (to > from) ? 1 : -1;
    for (int pos = from; pos != to; pos += step) {
        s.write(pos);
        delay(stepDelay);
    }
    s.write(to);
}

void setup() {
    Serial.begin(115200);
    servoBase.attach(PIN_BASE, 500, 2400);
    delay(500);

    int current = 90;
    servoBase.write(current);
    delay(500);

    for (int i = 0; i < 3; i++) {
        moveSmooth(servoBase, current, 0);
        current = 0;
        delay(300);
        moveSmooth(servoBase, current, 180);
        current = 180;
        delay(300);
    }

    moveSmooth(servoBase, current, 90);
    Serial.println("BASE at 90deg - lock the horn now.");
}

void loop() {}