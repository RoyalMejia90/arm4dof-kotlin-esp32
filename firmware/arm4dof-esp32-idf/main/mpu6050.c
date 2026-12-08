#include "mpu6050.h"
#include <math.h>
#include <string.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "esp_log.h"

#define TAG "imu"

#define MPU_ADDR        0x68
#define REG_SMPLRT_DIV  0x19
#define REG_CONFIG      0x1A
#define REG_GYRO_CFG    0x1B
#define REG_ACCEL_CFG   0x1C
#define REG_ACCEL_XOUT  0x3B
#define REG_PWR_MGMT_1  0x6B
#define REG_WHO_AM_I    0x75

#define ACCEL_LSB_PER_G   8192.0f   // +-4 g
#define GYRO_LSB_PER_DPS  65.5f     // +-500 deg/s
#define SAMPLE_MS         5         // 200 Hz
#define FILTER_ALPHA      0.98f
#define SETTLE_MS         2000      // ignore shocks right after boot / calibration
#define SHOCK_SAMPLES     2         // consecutive samples above the threshold

// ---- axis mapping: sensor axes -> arm axes (edit to match how the board is glued) ----
// arm X = forward (gripper tip direction), arm Y = left, arm Z = up
#define AX_FWD(ax, ay, az)   (ax)
#define AX_LEFT(ax, ay, az)  (ay)
#define AX_UP(ax, ay, az)    (az)

static i2c_master_dev_handle_t s_dev;
static imu_state_t S;
static float s_shock_g = 1.5f;
static void (*s_cb)(void);
static float s_gbias[3];
static float s_pitch_off, s_roll_off, s_pitch_raw, s_roll_raw;
static volatile bool s_tare_req;

imu_angles_t imu_filter_step(imu_angles_t p, float ax, float ay, float az,
                             float gx, float gy, float dt, float alpha)
{
    const float R2D = 57.29577951308232f;
    float acc_pitch = atan2f(-ax, sqrtf(ay * ay + az * az)) * R2D;
    float acc_roll  = atan2f(ay, az) * R2D;
    imu_angles_t o;
    o.pitch = alpha * (p.pitch + gy * dt) + (1.0f - alpha) * acc_pitch;   // gy = pitch rate
    o.roll  = alpha * (p.roll  + gx * dt) + (1.0f - alpha) * acc_roll;    // gx = roll rate
    return o;
}

static esp_err_t wr(uint8_t reg, uint8_t val)
{
    uint8_t b[2] = { reg, val };
    return i2c_master_transmit(s_dev, b, 2, 100);
}

static esp_err_t rd(uint8_t reg, uint8_t *out, size_t n)
{
    return i2c_master_transmit_receive(s_dev, &reg, 1, out, n, 100);
}

static bool read_sample(float a[3], float g[3])
{
    uint8_t d[14];
    if (rd(REG_ACCEL_XOUT, d, sizeof d) != ESP_OK) return false;
    int16_t v[7];
    for (int i = 0; i < 7; i++) v[i] = (int16_t)((d[2 * i] << 8) | d[2 * i + 1]);
    float ax = v[0] / ACCEL_LSB_PER_G, ay = v[1] / ACCEL_LSB_PER_G, az = v[2] / ACCEL_LSB_PER_G;
    float gx = v[4] / GYRO_LSB_PER_DPS, gy = v[5] / GYRO_LSB_PER_DPS, gz = v[6] / GYRO_LSB_PER_DPS;
    a[0] = AX_FWD(ax, ay, az); a[1] = AX_LEFT(ax, ay, az); a[2] = AX_UP(ax, ay, az);
    g[0] = gx; g[1] = gy; g[2] = gz;      // gyro uses the same axis order as the mapping above
    return true;
}

static void imu_task(void *arg)
{
    float a[3], g[3];
    imu_angles_t ang = { 0, 0 };
    int over = 0; int fails = 0;
    TickType_t last = xTaskGetTickCount();
    TickType_t t0 = last;
    bool first = true;
    while (1) {
        vTaskDelayUntil(&last, pdMS_TO_TICKS(SAMPLE_MS));
        if (!read_sample(a, g)) {
            if (++fails > 20) S.ok = false;
            continue;
        }
        fails = 0; S.ok = true;
        float gx = g[0] - s_gbias[0], gy = g[1] - s_gbias[1], gz = g[2] - s_gbias[2];
        if (first) {      // start the filter from the accelerometer reading
            ang = imu_filter_step((imu_angles_t){0, 0}, a[0], a[1], a[2], 0, 0, 0, 0.0f);
            first = false;
        } else {
            ang = imu_filter_step(ang, a[0], a[1], a[2], gx, gy, SAMPLE_MS / 1000.0f, FILTER_ALPHA);
        }
        s_pitch_raw = ang.pitch; s_roll_raw = ang.roll;
        if (s_tare_req) { s_pitch_off = ang.pitch; s_roll_off = ang.roll; s_tare_req = false; }

        float amag = sqrtf(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        S.pitch = ang.pitch - s_pitch_off; S.roll = ang.roll - s_roll_off;
        S.ax = a[0]; S.ay = a[1]; S.az = a[2];
        S.gx = gx; S.gy = gy; S.gz = gz; S.amag = amag;

        // Shock: acceleration magnitude far from 1 g for consecutive samples
        if (s_shock_g > 0.0f && (xTaskGetTickCount() - t0) > pdMS_TO_TICKS(SETTLE_MS)) {
            over = (fabsf(amag - 1.0f) > s_shock_g) ? over + 1 : 0;
            if (over >= SHOCK_SAMPLES && !S.shock) {
                S.shock = true;
                ESP_LOGW(TAG, "SHOCK detected: |a| = %.2f g", amag);
                if (s_cb) s_cb();
            }
        }
    }
}

bool imu_init(i2c_master_bus_handle_t bus)
{
    i2c_device_config_t cfg = {
        .dev_addr_length = I2C_ADDR_BIT_LEN_7,
        .device_address = MPU_ADDR,
        .scl_speed_hz = 400000,
    };
    if (i2c_master_bus_add_device(bus, &cfg, &s_dev) != ESP_OK) { ESP_LOGE(TAG, "add device failed"); return false; }

    uint8_t who = 0;
    if (rd(REG_WHO_AM_I, &who, 1) != ESP_OK) { ESP_LOGE(TAG, "MPU6050 not answering at 0x68 (check wiring / AD0)"); return false; }
    ESP_LOGI(TAG, "WHO_AM_I = 0x%02X", who);

    if (wr(REG_PWR_MGMT_1, 0x01) != ESP_OK) return false;     // wake, clock = gyro X PLL
    vTaskDelay(pdMS_TO_TICKS(100));
    wr(REG_CONFIG, 0x03);          // DLPF ~42 Hz
    wr(REG_SMPLRT_DIV, 0x04);      // 1 kHz / 5 = 200 Hz
    wr(REG_GYRO_CFG, 0x08);        // +-500 deg/s
    wr(REG_ACCEL_CFG, 0x08);       // +-4 g

    // Gyro bias: average 1 s while the arm is still (keep it still at power-up)
    float a[3], g[3], sum[3] = {0, 0, 0}; int n = 0;
    for (int i = 0; i < 200; i++) {
        if (read_sample(a, g)) { for (int k = 0; k < 3; k++) sum[k] += g[k]; n++; }
        vTaskDelay(pdMS_TO_TICKS(5));
    }
    if (n < 100) { ESP_LOGE(TAG, "could not read samples"); return false; }
    for (int k = 0; k < 3; k++) s_gbias[k] = sum[k] / n;
    ESP_LOGI(TAG, "gyro bias: %.2f %.2f %.2f deg/s", s_gbias[0], s_gbias[1], s_gbias[2]);

    S.ok = true;
    xTaskCreate(imu_task, "imu", 4096, NULL, 5, NULL);
    return true;
}

imu_state_t imu_get(void) { return S; }
void imu_tare(void) { s_tare_req = true; }
void imu_set_shock_threshold(float g) { s_shock_g = g; }
void imu_set_shock_callback(void (*cb)(void)) { s_cb = cb; }
void imu_clear_shock(void) { S.shock = false; }
