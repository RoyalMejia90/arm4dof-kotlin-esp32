// Forward / inverse kinematics for the 4-DOF arm (shoulder + elbow plane).
// X is measured from the arm base to the gripper tip F, Z from the floor (mm).
#pragma once
#include <stdbool.h>

// Safe servo ranges (degrees). Never command outside these.
#define KIN_SHOULDER_MIN  40.0f
#define KIN_SHOULDER_MAX 120.0f
#define KIN_ELBOW_MIN     35.0f
#define KIN_ELBOW_MAX    140.0f

#include <stddef.h>

typedef struct { float x, z; } kin_point_t;

// 4x4 homogeneous transformation matrix (row-major, last row = 0 0 0 1).
// World frame: origin on the floor under the base axis, X forward, Y left, Z up.
typedef struct { float m[4][4]; } kin_mat4_t;

// Transformation chain  world -> A -> D -> C -> E -> F.
//   T[0] = Rz(base) * Trans(pivot A)      T[1] = Rot(phiD)  * Trans(AD)
//   T[2] = Rot(phiB - phiD) * Trans(AB)   T[3] = Rot(180)   * Trans(CE)
//   T[4] = Rot(-(phiB+180)) * Trans(EF)
// W[i] = T[0]*...*T[i] is the pose of frame i in the world; position = column 3.
// W[0]=A, W[1]=D, W[2]=C, W[3]=E, W[4]=F (gripper tip).
typedef struct { kin_mat4_t T[5]; kin_mat4_t W[5]; } kin_chain_t;

// base_deg is the base rotation relative to its center (servo angle - 92).
void kin_fk_chain(float elbow_deg, float shoulder_deg, float base_deg, kin_chain_t *out);

// Writes a matrix as 4 text lines (for logs, BLE or the app screen). Returns chars written.
int kin_mat4_format(const kin_mat4_t *m, char *buf, size_t size);
typedef struct { float elbow, shoulder; } kin_servo_t;

// Servo angles (deg) -> gripper tip position (mm).
kin_point_t kin_fk(float elbow_deg, float shoulder_deg);

// Target (mm) -> servo angles (deg). `guess` is the starting point (e.g. current pose).
// Returns true if the target is reachable within tol_mm; `out` is always clamped to safe ranges.
bool kin_ik(kin_point_t target, kin_servo_t guess, kin_servo_t *out, float tol_mm);
