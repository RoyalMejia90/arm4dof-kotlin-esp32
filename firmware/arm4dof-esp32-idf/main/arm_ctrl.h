// Arm controller: smooth, safe motion for base / shoulder / elbow / gripper.
#pragma once
#include <stdbool.h>
#include <stdint.h>

typedef struct { float base, shoulder, elbow, gripper; } arm_joints_t;   // degrees (servo angles)

typedef struct {
    arm_joints_t j;     // current servo angles
    float x, z;         // gripper tip (mm): X from the base axis, Z from the floor
    bool  estop;        // emergency stop latched
    bool  moving;       // a move is in progress
    bool  ik_fail;      // last (X,Z) command was rejected (unreachable)
} arm_state_t;

// Safe limits (never exceeded, 0/180 are never sent)
#define ARM_BASE_MIN      47.0f
#define ARM_BASE_MAX     137.0f
#define ARM_BASE_CENTER   92.0f
#define ARM_SHOULDER_MIN  40.0f
#define ARM_SHOULDER_MAX 120.0f
#define ARM_ELBOW_MIN     35.0f
#define ARM_ELBOW_MAX    140.0f
#define ARM_GRIP_OPEN     88.0f
#define ARM_GRIP_CLOSED  106.0f

void arm_ctrl_init(void);                                   // init PCA9685, assume HOME, start control task
bool arm_ctrl_move_joints(arm_joints_t target);             // false if e-stop is latched
bool arm_ctrl_move_xz(float x, float z, float base, float gripper);  // IK; false if rejected
void arm_ctrl_home(void);
void arm_ctrl_set_speed(uint8_t percent);                   // 1..100
void arm_ctrl_estop(bool on);                               // true = stop now and block moves
void arm_ctrl_set_rearm_hook(void (*cb)(void));             // called when the e-stop is released
void arm_ctrl_hold(void);                                   // abort current move, keep position
arm_state_t arm_ctrl_get_state(void);

// One control step of dt seconds (called by the task every 20 ms; exposed for host tests).
void arm_ctrl_tick(float dt);
