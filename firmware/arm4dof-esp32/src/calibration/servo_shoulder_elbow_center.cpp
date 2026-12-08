#include <Arduino.h>
#include <ESP32Servo.h>

#define PIN_SHOULDER 33
#define PIN_ELBOW    25

Servo servoShoulder;
Servo servoElbow;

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

    servoShoulder.attach(PIN_SHOULDER, 500, 2400);
    servoElbow.attach(PIN_ELBOW, 500, 2400);
    delay(500);

    for (int i = 0; i < 3; i++) {
        moveSmooth(servoShoulder, 0, 180);
        moveSmooth(servoElbow, 0, 180);
        delay(300);
        moveSmooth(servoShoulder, 180, 0);
        moveSmooth(servoElbow, 180, 0);
        delay(300);
    }

    moveSmooth(servoShoulder, 0, 105);
    moveSmooth(servoElbow, 0, 90);

    Serial.println("SHOULDER at 105deg, ELBOW at 90deg - lock the horns now.");
}

void loop() {}