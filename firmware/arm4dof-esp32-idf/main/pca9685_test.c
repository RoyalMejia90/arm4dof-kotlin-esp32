// Pose checker: moves Elbow/Shoulder to known calibration poses so they can be measured.
// Keys: s = next pose, a = previous pose, h = HOME, x = EMERGENCY STOP, r = re-arm after stop,
//       j = base left 5 deg, l = base right 5 deg, c = base to center (92 deg),
//       o = gripper open (88), p = gripper close (106).
#include <stdio.h>
#include <stdbool.h>
#include <math.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "driver/uart.h"
#include "pca9685/pca9685.h"

#define CH_BASE     0
#define CH_GRIPPER  12
#define CH_SHOULDER 4
#define CH_ELBOW    8

#define BASE_MIN     47.0f
#define BASE_MAX     137.0f
#define BASE_CENTER  92.0f
#define GRIP_OPEN    88.0f
#define GRIP_CLOSED  106.0f
#define SHOULDER_MIN 10.0f
#define SHOULDER_MAX 170.0f
#define ELBOW_MIN    35.0f
#define ELBOW_MAX    140.0f

#define STEPS   100
#define STEP_MS 30

typedef struct { const char *name; float elbow; float shoulder; } pose_t;

static const pose_t POSES[] = {
    {"HOME  E90  H90",  90.0f,  90.0f},
    {"MAX   E140 H120", 140.0f, 120.0f},
    {"MID   E110 H75",  110.0f, 75.0f},
    {"      E80  H60",  80.0f,  60.0f},
    {"      E70  H75",  70.0f,  75.0f},
    {"      E60  H90",  60.0f,  90.0f},
    {"      E50  H100", 50.0f,  100.0f},
    {"      E40  H90",  40.0f,  90.0f},
};
#define N_POSES (sizeof(POSES) / sizeof(POSES[0]))

static float cur_e = 90.0f, cur_h = 90.0f, cur_b = BASE_CENTER, cur_g = GRIP_OPEN;
static bool estop = false;

static float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

// Adapt these two lines if your driver signature differs.
static void set_base(float a)     { pca9685_set_angle_ex(CH_BASE, clampf(a, BASE_MIN, BASE_MAX), 2500); }
static void set_gripper(float a)  { pca9685_set_angle(CH_GRIPPER, clampf(a, GRIP_OPEN, GRIP_CLOSED)); }
static void set_elbow(float a)    { pca9685_set_angle(CH_ELBOW, clampf(a, ELBOW_MIN, ELBOW_MAX)); }
static void set_shoulder(float a) { pca9685_set_angle_ex(CH_SHOULDER, clampf(a, SHOULDER_MIN, SHOULDER_MAX), 2500); }

static int read_key(void)
{
    uint8_t c;
    return uart_read_bytes(UART_NUM_0, &c, 1, 0) == 1 ? (int)c : -1;
}

// Cosine-interpolated move; checks for 'x' every step.
static void move_to(float te, float th)
{
    te = clampf(te, ELBOW_MIN, ELBOW_MAX);
    th = clampf(th, SHOULDER_MIN, SHOULDER_MAX);
    float e0 = cur_e, h0 = cur_h;
    for (int i = 1; i <= STEPS; i++) {
        if (read_key() == 'x') {
            estop = true;
            printf("\n*** EMERGENCY STOP at E=%.1f H=%.1f (press r to re-arm) ***\n", cur_e, cur_h);
            return;
        }
        float t = (1.0f - cosf((float)M_PI * i / STEPS)) * 0.5f;
        cur_e = e0 + (te - e0) * t;
        cur_h = h0 + (th - h0) * t;
        set_elbow(cur_e);
        set_shoulder(cur_h);
        vTaskDelay(pdMS_TO_TICKS(STEP_MS));
    }
    cur_e = te;
    cur_h = th;
}

// Smooth base move (independent of the shoulder/elbow poses).
static void move_base(float tb)
{
    tb = clampf(tb, BASE_MIN, BASE_MAX);
    float b0 = cur_b;
    for (int i = 1; i <= STEPS; i++) {
        if (read_key() == 'x') {
            estop = true;
            printf("\n*** EMERGENCY STOP at B=%.1f (press r to re-arm) ***\n", cur_b);
            return;
        }
        float t = (1.0f - cosf((float)M_PI * i / STEPS)) * 0.5f;
        cur_b = b0 + (tb - b0) * t;
        set_base(cur_b);
        vTaskDelay(pdMS_TO_TICKS(STEP_MS));
    }
    cur_b = tb;
    if (!estop) printf("   base = %.1f deg (relative to center: %+.1f)\n", cur_b, cur_b - BASE_CENTER);
}

// Smooth gripper move. At boot the gripper is NOT commanded: it is assumed open (88)
// until the first o/p key, so the first move starts from that assumption.
static void move_gripper(float tg)
{
    tg = clampf(tg, GRIP_OPEN, GRIP_CLOSED);
    float g0 = cur_g;
    for (int i = 1; i <= STEPS; i++) {
        if (read_key() == 'x') {
            estop = true;
            printf("\n*** EMERGENCY STOP at G=%.1f (press r to re-arm) ***\n", cur_g);
            return;
        }
        float t = (1.0f - cosf((float)M_PI * i / STEPS)) * 0.5f;
        cur_g = g0 + (tg - g0) * t;
        set_gripper(cur_g);
        vTaskDelay(pdMS_TO_TICKS(STEP_MS));
    }
    cur_g = tg;
    if (!estop) printf("   gripper = %.0f deg (%s)\n", cur_g, cur_g <= GRIP_OPEN + 0.5f ? "open" : "closed");
}

static void go(int idx)
{
    printf("-> [%d/%d] %s\n", idx + 1, (int)N_POSES, POSES[idx].name);
    move_to(POSES[idx].elbow, POSES[idx].shoulder);
    if (!estop) printf("   reached. Measure X and Z now.\n");
}

void app_main(void)
{
    uart_driver_install(UART_NUM_0, 256, 0, 0, NULL, 0);
    pca9685_init();

    // Start from where the servos are assumed to be, then go HOME slowly.
    set_base(cur_b);
    set_elbow(cur_e);
    set_shoulder(cur_h);
    vTaskDelay(pdMS_TO_TICKS(500));

    int idx = 0;
    printf("Keys: s next | a prev | h home | j/l base left/right | c base center | o open / p close gripper | x STOP | r re-arm\n");
    go(idx);

    while (1) {
        int k = read_key();
        if (k == 'x') {
            estop = true;
            printf("*** EMERGENCY STOP (press r to re-arm) ***\n");
        } else if (k == 'r') {
            estop = false;
            printf("re-armed\n");
        } else if (!estop && k == 's') {
            idx = (idx + 1) % N_POSES;
            go(idx);
        } else if (!estop && k == 'a') {
            idx = (idx + N_POSES - 1) % N_POSES;
            go(idx);
        } else if (!estop && k == 'j') {
            move_base(cur_b - 5.0f);
        } else if (!estop && k == 'l') {
            move_base(cur_b + 5.0f);
        } else if (!estop && k == 'c') {
            move_base(BASE_CENTER);
        } else if (!estop && k == 'o') {
            move_gripper(GRIP_OPEN);
        } else if (!estop && k == 'p') {
            move_gripper(GRIP_CLOSED);
        } else if (!estop && k == 'h') {
            idx = 0;
            go(idx);
        }
        vTaskDelay(pdMS_TO_TICKS(20));
    }
}