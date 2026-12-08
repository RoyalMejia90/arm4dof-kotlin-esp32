// IK / FK test on the real arm (no BLE, no IMU yet).
// Console commands (type + Enter), except x which acts immediately:
//   g X Z       move the gripper tip to X (mm from the base) / Z (mm from the floor) using IK
//   j E H       move elbow E and shoulder H directly (degrees)
//   b B         base angle (47..137, center 92)
//   h           go HOME (E90 H90 B92)
//   p           print current angles and the FK position
//   r           re-arm after a stop
//   x           EMERGENCY STOP (immediate)
// After every move the program prints the FK position: measure X and Z with a ruler and compare.
#include <stdio.h>
#include <stdbool.h>
#include <string.h>
#include <math.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "driver/uart.h"
#include "pca9685/pca9685.h"
#include "kinematics.h"

#define CH_BASE     0
#define CH_SHOULDER 4
#define CH_ELBOW    8

#define BASE_MIN     47.0f
#define BASE_MAX     137.0f
#define BASE_CENTER  92.0f

#define STEP_MS      20
#define SPEED_DPS    25.0f     // gentle: about 25 deg/s
#define MIN_MOVE_S   1.0f
#define IK_ACCEPT_MM 8.0f

static float cur_e = 90.0f, cur_h = 90.0f, cur_b = BASE_CENTER;
static bool estop = false;

static float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
static float lim_e(float a) { return clampf(a, KIN_ELBOW_MIN, KIN_ELBOW_MAX); }
static float lim_h(float a) { return clampf(a, KIN_SHOULDER_MIN, KIN_SHOULDER_MAX); }
static float lim_b(float a) { return clampf(a, BASE_MIN, BASE_MAX); }

static void write_servos(void)
{
    pca9685_set_angle_ex(CH_BASE, lim_b(cur_b), 2500);
    pca9685_set_angle_ex(CH_SHOULDER, lim_h(cur_h), 2500);
    pca9685_set_angle(CH_ELBOW, lim_e(cur_e));
}

// Reads the UART without blocking; handles the immediate stop key.
static int poll_key(void)
{
    uint8_t c;
    if (uart_read_bytes(UART_NUM_0, &c, 1, 0) != 1) return -1;
    if (c == 'x') { estop = true; return 'x'; }
    return c;
}

static void print_pos(const char *tag)
{
    kin_point_t p = kin_fk(cur_e, cur_h);
    printf("%s: E%.1f H%.1f B%.1f  ->  FK X=%.0f mm  Z=%.0f mm\n", tag, cur_e, cur_h, cur_b, p.x, p.z);
}

// Cosine-interpolated move of all three joints; x stops it instantly.
static void move_to(float te, float th, float tb)
{
    te = lim_e(te); th = lim_h(th); tb = lim_b(tb);
    float e0 = cur_e, h0 = cur_h, b0 = cur_b;
    float d = fmaxf(fabsf(te - e0), fmaxf(fabsf(th - h0), fabsf(tb - b0)));
    if (d < 0.05f) return;
    float dur = fmaxf(d / SPEED_DPS, MIN_MOVE_S);
    int steps = (int)(dur * 1000.0f / STEP_MS);
    for (int i = 1; i <= steps; i++) {
        if (poll_key() == 'x') { printf("\n*** EMERGENCY STOP ***\n"); print_pos("stopped at"); return; }
        float k = (1.0f - cosf((float)M_PI * i / steps)) * 0.5f;
        cur_e = e0 + (te - e0) * k;
        cur_h = h0 + (th - h0) * k;
        cur_b = b0 + (tb - b0) * k;
        write_servos();
        vTaskDelay(pdMS_TO_TICKS(STEP_MS));
    }
    cur_e = te; cur_h = th; cur_b = tb;
    print_pos("reached");
}

static void process_line(char *line)
{
    float a, b;
    if (strcmp(line, "r") == 0) { estop = false; printf("re-armed\n"); return; }
    if (strcmp(line, "p") == 0) { print_pos("now"); return; }
    if (estop) { printf("blocked: e-stop is active (press r)\n"); return; }

    if (strcmp(line, "h") == 0) { move_to(90.0f, 90.0f, BASE_CENTER); }
    else if (sscanf(line, "b %f", &a) == 1) { move_to(cur_e, cur_h, a); }
    else if (sscanf(line, "j %f %f", &a, &b) == 2) { move_to(a, b, cur_b); }
    else if (sscanf(line, "g %f %f", &a, &b) == 2) {
        kin_servo_t guess = { cur_e, cur_h }, sol;
        kin_ik((kin_point_t){ a, b }, guess, &sol, 2.0f);
        kin_point_t p = kin_fk(sol.elbow, sol.shoulder);
        float err = hypotf(a - p.x, b - p.z);
        printf("IK: target (%.0f, %.0f) -> E%.1f H%.1f  (model gives X=%.0f Z=%.0f, error %.1f mm)\n",
               a, b, sol.elbow, sol.shoulder, p.x, p.z, err);
        if (err > IK_ACCEPT_MM) { printf("rejected: target not reachable inside the safe range\n"); return; }
        move_to(sol.elbow, sol.shoulder, cur_b);
    }
    else if (line[0]) printf("unknown command: %s\n", line);
}

void app_main(void)
{
    uart_driver_install(UART_NUM_0, 256, 0, 0, NULL, 0);
    pca9685_init();
    write_servos();                       // assumes HOME at power-up
    vTaskDelay(pdMS_TO_TICKS(500));
    printf("IK test. Commands: g X Z | j E H | b B | h | p | r | x (stop)\n");
    print_pos("start (assumed HOME)");

    char line[48]; int n = 0;
    while (1) {
        int c = poll_key();
        if (c < 0) { vTaskDelay(pdMS_TO_TICKS(10)); continue; }
        if (c == 'x') { printf("*** EMERGENCY STOP (press r to re-arm) ***\n"); n = 0; continue; }
        if (c == '\r' || c == '\n') { line[n] = 0; process_line(line); n = 0; continue; }
        if (n < (int)sizeof line - 1) line[n++] = (char)c;
    }
}