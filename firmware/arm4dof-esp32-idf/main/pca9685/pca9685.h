#pragma once

#include "driver/i2c_master.h"

#define PCA9685_ADDR        0x40
#define PCA9685_SDA_GPIO    21
#define PCA9685_SCL_GPIO    22
#define PCA9685_FREQ_HZ     50

#define PCA9685_MODE1       0x00
#define PCA9685_PRESCALE    0xFE
#define PCA9685_LED0_ON_L   0x06

#define SERVO_MIN_PULSEWIDTH_US      500
#define SERVO_MAX_PULSEWIDTH_US_2400 2400
#define SERVO_MAX_PULSEWIDTH_US_2500 2500
#define PWM_PERIOD_US                20000
#define PWM_RESOLUTION               4096

void pca9685_init(void);
void pca9685_set_pwm(uint8_t channel, uint16_t on, uint16_t off);
void pca9685_set_angle(uint8_t channel, float angle);
void pca9685_set_angle_ex(uint8_t channel, float angle, uint16_t max_us);
i2c_master_bus_handle_t pca9685_get_bus(void);   // shared I2C bus (MPU6050)
