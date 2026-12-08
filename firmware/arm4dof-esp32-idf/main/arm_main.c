// Arm firmware entry: PCA9685 + kinematics + smooth controller + BLE + serial debug console.
//
// Serial console (monitor), one command per line unless noted:
//   x            EMERGENCY STOP (acts immediately, no Enter needed)
//   r            re-arm after a stop
//   h            go HOME
//   v <1..100>   speed percent
//   j B S E G    joints in degrees   (base shoulder elbow gripper)
//   z            tare the IMU (arm at HOME -> pitch 0, roll 0)
//   imu          print IMU values
//   shock <g>    shock-stop threshold in g (0 = off, default 1.5)
//   g X Z B G    gripper tip target (go) in mm (X from base, Z from floor), base/gripper in degrees
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "driver/uart.h"
#include "esp_log.h"
#include "esp_err.h"
#include "arm_ctrl.h"
#include "arm_ble.h"
#include "mpu6050.h"
#include "pca9685/pca9685.h"

#define TAG "main"

// Provided by pca9685.c (see LEEME): the I2C bus handle shared with the IMU.
extern i2c_master_bus_handle_t pca9685_get_bus(void);

static void on_shock(void) { arm_ctrl_estop(true); }     // IMU shock -> emergency stop

static void notify_task(void *arg)
{
    while (1) {
        arm_ble_notify_state();
        arm_ble_notify_imu();
        vTaskDelay(pdMS_TO_TICKS(100));      // 10 Hz
    }
}

static void process_line(char *line)
{
    float a, b, c, d;
    if (strcmp(line, "r") == 0) arm_ctrl_estop(false);
    else if (strcmp(line, "z") == 0) { imu_tare(); printf("imu tared (keep the arm at HOME)\n"); }
    else if (strcmp(line, "imu") == 0) {
        imu_state_t m = imu_get();
        printf("imu ok=%d pitch %.1f roll %.1f |a| %.2f g  gyro %.1f %.1f %.1f shock=%d\n",
               m.ok, m.pitch, m.roll, m.amag, m.gx, m.gy, m.gz, m.shock);
    }
    else if (sscanf(line, "shock %f", &a) == 1) { imu_set_shock_threshold(a); printf("shock threshold %.2f g (0 = off)\n", a); }
    else if (strcmp(line, "h") == 0) { arm_ctrl_home(); printf("home\n"); }
    else if (sscanf(line, "v %f", &a) == 1) arm_ctrl_set_speed((uint8_t)a);
    else if (sscanf(line, "j %f %f %f %f", &a, &b, &c, &d) == 4)
        printf("joints %s\n", arm_ctrl_move_joints((arm_joints_t){ a, b, c, d }) ? "ok" : "blocked (e-stop)");
    else if (sscanf(line, "g %f %f %f %f", &a, &b, &c, &d) == 4)
        printf("g %s\n", arm_ctrl_move_xz(a, b, c, d) ? "ok" : "rejected");
    else if (line[0]) printf("unknown command: %s\n", line);
}

static void console_task(void *arg)
{
    char line[64]; int n = 0;
    printf("console ready, type a command + Enter\n");
    while (1) {
        uint8_t ch;
        if (uart_read_bytes(UART_NUM_0, &ch, 1, pdMS_TO_TICKS(20)) != 1) continue;
        if (ch == 'x') { arm_ctrl_estop(true); printf("x\n"); n = 0; continue; }     // immediate stop
        if (ch == '\r' || ch == '\n') {
            if (n == 0) continue;                      // ignore the LF after CR
            line[n] = 0; printf("\n> %s\n", line);
            process_line(line); n = 0; continue;
        }
        if ((ch == 8 || ch == 127) && n > 0) { n--; printf("\b \b"); fflush(stdout); continue; }
        if (n < (int)sizeof line - 1) { line[n++] = (char)ch; putchar(ch); fflush(stdout); }
    }
}

void app_main(void)
{
    esp_err_t ue = uart_driver_install(UART_NUM_0, 256, 0, 0, NULL, 0);
    if (ue != ESP_OK) ESP_LOGE(TAG, "uart_driver_install failed: %s", esp_err_to_name(ue));
    arm_ctrl_init();
    if (imu_init(pca9685_get_bus())) {
        imu_set_shock_callback(on_shock);
        arm_ctrl_set_rearm_hook(imu_clear_shock);
        ESP_LOGI(TAG, "IMU ready (shock stop at 1.5 g, tare with z)");
    } else {
        ESP_LOGE(TAG, "IMU NOT available: running without tilt / shock protection");
    }
    arm_ble_init();
    xTaskCreate(notify_task, "notify", 3072, NULL, 4, NULL);
    xTaskCreate(console_task, "console", 3072, NULL, 3, NULL);
    ESP_LOGI(TAG, "ready: BLE name ARM4DOF | console: x stop, r rearm, h home, v N, j B S E G, g X Z B G");
}
