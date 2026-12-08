#include "pca9685.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include <math.h>

static i2c_master_bus_handle_t  bus_handle;
static i2c_master_dev_handle_t  dev_handle;

static void pca9685_write(uint8_t reg, uint8_t data) {
    uint8_t buf[2] = { reg, data };
    i2c_master_transmit(dev_handle, buf, 2, pdMS_TO_TICKS(100));
}

void pca9685_init(void) {
    i2c_master_bus_config_t bus_cfg = {
        .i2c_port              = I2C_NUM_0,
        .sda_io_num            = PCA9685_SDA_GPIO,
        .scl_io_num            = PCA9685_SCL_GPIO,
        .clk_source            = I2C_CLK_SRC_DEFAULT,
        .glitch_ignore_cnt     = 7,
        .flags.enable_internal_pullup = true,
    };
    i2c_new_master_bus(&bus_cfg, &bus_handle);

    i2c_device_config_t dev_cfg = {
        .dev_addr_length = I2C_ADDR_BIT_LEN_7,
        .device_address  = PCA9685_ADDR,
        .scl_speed_hz    = 400000,
    };
    i2c_master_bus_add_device(bus_handle, &dev_cfg, &dev_handle);

    pca9685_write(PCA9685_MODE1, 0x00);
    vTaskDelay(pdMS_TO_TICKS(10));

    uint8_t prescale = (uint8_t)round(25000000.0f /
                       (PWM_RESOLUTION * PCA9685_FREQ_HZ)) - 1;

    pca9685_write(PCA9685_MODE1, 0x10);
    pca9685_write(PCA9685_PRESCALE, prescale);
    pca9685_write(PCA9685_MODE1, 0x00);
    vTaskDelay(pdMS_TO_TICKS(5));
    pca9685_write(PCA9685_MODE1, 0xA0);
}

void pca9685_set_pwm(uint8_t channel, uint16_t on, uint16_t off) {
    uint8_t reg = PCA9685_LED0_ON_L + (channel * 4);
    uint8_t buf[5] = {
        reg,
        on  & 0xFF,
        on  >> 8,
        off & 0xFF,
        off >> 8,
    };
    i2c_master_transmit(dev_handle, buf, 5, pdMS_TO_TICKS(100));
}

void pca9685_set_angle_ex(uint8_t channel, float angle, uint16_t max_us) {
    if (angle < 0)   angle = 0;
    if (angle > 180) angle = 180;

    uint32_t pulse_us = SERVO_MIN_PULSEWIDTH_US +
                        (uint32_t)(angle * (max_us - SERVO_MIN_PULSEWIDTH_US) / 180.0f);
    uint16_t off = (uint16_t)(pulse_us * PWM_RESOLUTION / PWM_PERIOD_US);
    pca9685_set_pwm(channel, 0, off);
}

void pca9685_set_angle(uint8_t channel, float angle) {
    pca9685_set_angle_ex(channel, angle, SERVO_MAX_PULSEWIDTH_US_2400);
}

// Shared I2C bus (used by the MPU6050 driver).
i2c_master_bus_handle_t pca9685_get_bus(void) {
    return bus_handle;
}
