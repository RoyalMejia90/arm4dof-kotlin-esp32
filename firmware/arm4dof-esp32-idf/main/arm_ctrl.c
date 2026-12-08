#include "arm_ctrl.h"
#include <math.h>
#include <string.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/semphr.h"
#include "esp_log.h"
#include "pca9685/pca9685.h"
#include "kinematics.h"

#define TAG "arm"

#define CH_BASE     0
#define CH_SHOULDER 4
#define CH_ELBOW    8
#define CH_GRIPPER  12

#define TICK_MS       20
#define MIN_MOVE_S    0.4f     // shortest move duration
#define IK_ACCEPT_MM  8.0f     // max residual accepted for an (X,Z) command

static SemaphoreHandle_t s_mtx;
static void (*s_rearm_hook)(void);
static struct {
    arm_joints_t cur, start, end;
    float t, dur, speed_pct;
    bool active, estop, ik_fail;
} S;

static float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

static arm_joints_t clamp_joints(arm_joints_t j)
{
    j.base     = clampf(j.base,     ARM_BASE_MIN,     ARM_BASE_MAX);
    j.shoulder = clampf(j.shoulder, ARM_SHOULDER_MIN, ARM_SHOULDER_MAX);
    j.elbow    = clampf(j.elbow,    ARM_ELBOW_MIN,    ARM_ELBOW_MAX);
    j.gripper  = clampf(j.gripper,  ARM_GRIP_OPEN,    ARM_GRIP_CLOSED);
    return j;
}

// Single place where angles reach the servos (already clamped).
static void write_servos(arm_joints_t j, bool with_gripper)
{
    j = clamp_joints(j);
    pca9685_set_angle_ex(CH_BASE,     j.base,     2500);
    pca9685_set_angle_ex(CH_SHOULDER, j.shoulder, 2500);
    pca9685_set_angle(CH_ELBOW,       j.elbow);
    if (with_gripper) pca9685_set_angle(CH_GRIPPER, j.gripper);
}

static float speed_dps(void) { return 10.0f + 0.5f * S.speed_pct; }   // 1%..100% -> ~10..60 deg/s

// caller holds the mutex
static void start_segment(arm_joints_t target)
{
    target = clamp_joints(target);
    float d = fmaxf(fmaxf(fabsf(target.base - S.cur.base), fabsf(target.shoulder - S.cur.shoulder)),
                    fmaxf(fabsf(target.elbow - S.cur.elbow), fabsf(target.gripper - S.cur.gripper)));
    if (d < 0.05f) { S.active = false; return; }
    S.start = S.cur;
    S.end = target;
    S.t = 0.0f;
    S.dur = fmaxf(d / speed_dps(), MIN_MOVE_S);
    S.active = true;
}

void arm_ctrl_tick(float dt)
{
    arm_joints_t out = {0}; bool write = false;
    xSemaphoreTake(s_mtx, portMAX_DELAY);
    if (S.active && !S.estop) {
        S.t += dt;
        float r = S.t / S.dur;
        if (r >= 1.0f) { r = 1.0f; S.active = false; }
        float k = (1.0f - cosf((float)M_PI * r)) * 0.5f;     // cosine interpolation
        S.cur.base     = S.start.base     + (S.end.base     - S.start.base)     * k;
        S.cur.shoulder = S.start.shoulder + (S.end.shoulder - S.start.shoulder) * k;
        S.cur.elbow    = S.start.elbow    + (S.end.elbow    - S.start.elbow)    * k;
        S.cur.gripper  = S.start.gripper  + (S.end.gripper  - S.start.gripper)  * k;
        out = S.cur; write = true;
    }
    xSemaphoreGive(s_mtx);
    if (write) write_servos(out, true);
}

static void ctrl_task(void *arg)
{
    TickType_t last = xTaskGetTickCount();
    while (1) {
        vTaskDelayUntil(&last, pdMS_TO_TICKS(TICK_MS));
        arm_ctrl_tick(TICK_MS / 1000.0f);
    }
}

void arm_ctrl_init(void)
{
    s_mtx = xSemaphoreCreateMutex();
    memset(&S, 0, sizeof S);
    S.speed_pct = 30.0f;
    S.cur = (arm_joints_t){ ARM_BASE_CENTER, 90.0f, 90.0f, ARM_GRIP_OPEN };   // assumed HOME at power-up
    pca9685_init();
    write_servos(S.cur, false);            // gripper is not commanded at boot
    xTaskCreate(ctrl_task, "arm_ctrl", 4096, NULL, 6, NULL);
    ESP_LOGI(TAG, "controller ready, assumed HOME (B%.0f H%.0f E%.0f)", S.cur.base, S.cur.shoulder, S.cur.elbow);
}

bool arm_ctrl_move_joints(arm_joints_t t)
{
    xSemaphoreTake(s_mtx, portMAX_DELAY);
    bool ok = !S.estop;
    if (ok) { S.ik_fail = false; start_segment(t); }
    xSemaphoreGive(s_mtx);
    return ok;
}

bool arm_ctrl_move_xz(float x, float z, float base, float gripper)
{
    xSemaphoreTake(s_mtx, portMAX_DELAY);
    arm_joints_t cur = S.cur;
    bool blocked = S.estop;
    xSemaphoreGive(s_mtx);
    if (blocked) return false;

    kin_servo_t guess = { cur.elbow, cur.shoulder }, sol;
    kin_ik((kin_point_t){ x, z }, guess, &sol, 2.0f);
    kin_point_t p = kin_fk(sol.elbow, sol.shoulder);
    bool ok = hypotf(x - p.x, z - p.z) <= IK_ACCEPT_MM;

    xSemaphoreTake(s_mtx, portMAX_DELAY);
    S.ik_fail = !ok;
    if (ok && !S.estop)
        start_segment((arm_joints_t){ base, sol.shoulder, sol.elbow, gripper });
    xSemaphoreGive(s_mtx);
    if (!ok) ESP_LOGW(TAG, "target (%.0f, %.0f) rejected, nearest (%.0f, %.0f)", x, z, p.x, p.z);
    return ok;
}

void arm_ctrl_home(void)
{
    xSemaphoreTake(s_mtx, portMAX_DELAY);
    if (!S.estop) start_segment((arm_joints_t){ ARM_BASE_CENTER, 90.0f, 90.0f, S.cur.gripper });
    xSemaphoreGive(s_mtx);
}

void arm_ctrl_set_speed(uint8_t pct)
{
    xSemaphoreTake(s_mtx, portMAX_DELAY);
    S.speed_pct = clampf((float)pct, 1.0f, 100.0f);
    xSemaphoreGive(s_mtx);
}

void arm_ctrl_estop(bool on)
{
    xSemaphoreTake(s_mtx, portMAX_DELAY);
    S.estop = on;
    if (on) S.active = false;     // freeze exactly where it is
    xSemaphoreGive(s_mtx);
    if (on) ESP_LOGW(TAG, "*** EMERGENCY STOP ***");
    else    ESP_LOGW(TAG, "e-stop released");
    if (!on && s_rearm_hook) s_rearm_hook();
}

void arm_ctrl_set_rearm_hook(void (*cb)(void)) { s_rearm_hook = cb; }

void arm_ctrl_hold(void)
{
    xSemaphoreTake(s_mtx, portMAX_DELAY);
    S.active = false;
    xSemaphoreGive(s_mtx);
}

arm_state_t arm_ctrl_get_state(void)
{
    arm_state_t s;
    xSemaphoreTake(s_mtx, portMAX_DELAY);
    s.j = S.cur; s.estop = S.estop; s.moving = S.active; s.ik_fail = S.ik_fail;
    xSemaphoreGive(s_mtx);
    kin_point_t p = kin_fk(s.j.elbow, s.j.shoulder);
    s.x = p.x; s.z = p.z;
    return s;
}