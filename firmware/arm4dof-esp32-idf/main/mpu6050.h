// MPU6050 on the gripper: tilt (pitch/roll) and shock detection.
// Shares the I2C bus with the PCA9685 (MPU6050 = 0x68, PCA9685 = 0x40).
//
// Mounting / axes: edit the AXIS_* macros in mpu6050.c so that
//   pitch > 0  = gripper tip up,   roll > 0 = gripper tilts to the right,
// then press z (tare) with the arm at HOME so that HOME reads pitch 0 / roll 0.
#pragma once
#include <stdbool.h>
#include "driver/i2c_master.h"

typedef struct {
    bool  ok;                 // sensor answering
    float pitch, roll;        // degrees, relative to the tare pose
    float ax, ay, az;         // g
    float gx, gy, gz;         // deg/s (bias removed)
    float amag;               // |a| in g (1.0 at rest)
    bool  shock;              // latched until imu_clear_shock()
} imu_state_t;

bool imu_init(i2c_master_bus_handle_t bus);        // false if the sensor is not found
imu_state_t imu_get(void);
void imu_tare(void);                               // current tilt becomes 0/0
void imu_set_shock_threshold(float g);             // 0 = disabled; default 1.5 g
void imu_set_shock_callback(void (*cb)(void));     // called once when a shock is detected
void imu_clear_shock(void);

// Exposed for host tests: one complementary-filter step.
typedef struct { float pitch, roll; } imu_angles_t;
imu_angles_t imu_filter_step(imu_angles_t prev, float ax, float ay, float az,
                             float gx, float gy, float dt, float alpha);
