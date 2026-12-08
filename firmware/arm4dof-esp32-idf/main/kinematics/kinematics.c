#include "kinematics.h"
#include <math.h>
#include <stdio.h>

// Link lengths (mm)
#define AB 35.0f
#define AD 80.0f
#define CE 115.0f
#define EF 33.0f

// Calibrated from the measured poses (see calibration notes)
#define THAB_A   108.87f   // thetaAB  = A + B * shoulder
#define THAB_B    -0.5851f
#define THAD_A    56.676f  // thetaAD  = A + B * elbow
#define THAD_B     0.749f
#define X_OFFSET  25.4f    // X_base = -Fx - X_OFFSET
#define Z_OFFSET  56.8f    // Z_floor = Fz + Z_OFFSET

static float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
static const float D2R = 0.017453292519943295f;

// ---- homogeneous transformation helpers -------------------------------------
static kin_mat4_t mat_identity(void)
{
    kin_mat4_t r = {{{1,0,0,0},{0,1,0,0},{0,0,1,0},{0,0,0,1}}};
    return r;
}

static kin_mat4_t mat_mul(const kin_mat4_t *a, const kin_mat4_t *b)
{
    kin_mat4_t r;
    for (int i = 0; i < 4; i++)
        for (int j = 0; j < 4; j++) {
            float s = 0.0f;
            for (int k = 0; k < 4; k++) s += a->m[i][k] * b->m[k][j];
            r.m[i][j] = s;
        }
    return r;
}

// Rotation in the arm plane (X forward, Z up): maps the X axis to (cos a, 0, sin a).
static kin_mat4_t mat_rot_plane(float a_deg)
{
    float a = a_deg * D2R, c = cosf(a), s = sinf(a);
    kin_mat4_t r = {{{c,0,-s,0},{0,1,0,0},{s,0,c,0},{0,0,0,1}}};
    return r;
}

static kin_mat4_t mat_rot_z(float a_deg)
{
    float a = a_deg * D2R, c = cosf(a), s = sinf(a);
    kin_mat4_t r = {{{c,-s,0,0},{s,c,0,0},{0,0,1,0},{0,0,0,1}}};
    return r;
}

static kin_mat4_t mat_trans(float x, float y, float z)
{
    kin_mat4_t r = mat_identity();
    r.m[0][3] = x; r.m[1][3] = y; r.m[2][3] = z;
    return r;
}

void kin_fk_chain(float elbow_deg, float shoulder_deg, float base_deg, kin_chain_t *o)
{
    float th_ab = THAB_A + THAB_B * shoulder_deg;   // deg, from horizontal
    float th_ad = THAD_A + THAD_B * elbow_deg;
    float phi_b = 180.0f - th_ab;                   // directions in the (forward, up) plane
    float phi_d = 180.0f - th_ad;

    kin_mat4_t rz = mat_rot_z(base_deg), ta = mat_trans(-X_OFFSET, 0.0f, Z_OFFSET);
    o->T[0] = mat_mul(&rz, &ta);                                         // world -> A
    kin_mat4_t r, t;
    r = mat_rot_plane(phi_d);          t = mat_trans(AD, 0, 0); o->T[1] = mat_mul(&r, &t);   // A -> D
    r = mat_rot_plane(phi_b - phi_d);  t = mat_trans(AB, 0, 0); o->T[2] = mat_mul(&r, &t);   // D -> C
    r = mat_rot_plane(180.0f);         t = mat_trans(CE, 0, 0); o->T[3] = mat_mul(&r, &t);   // C -> E (line C-D-E)
    r = mat_rot_plane(-(phi_b + 180.0f)); t = mat_trans(EF, 0, 0); o->T[4] = mat_mul(&r, &t); // E -> F (horizontal)

    o->W[0] = o->T[0];
    for (int i = 1; i < 5; i++) o->W[i] = mat_mul(&o->W[i - 1], &o->T[i]);
}

int kin_mat4_format(const kin_mat4_t *m, char *buf, size_t size)
{
    int n = 0;
    for (int i = 0; i < 4 && (size_t)n < size; i++)
        n += snprintf(buf + n, size - n, "[%8.3f %8.3f %8.3f %8.2f]\n",
                      m->m[i][0], m->m[i][1], m->m[i][2], m->m[i][3]);
    return n;
}

kin_point_t kin_fk(float elbow_deg, float shoulder_deg)
{
    kin_chain_t c;
    kin_fk_chain(elbow_deg, shoulder_deg, 0.0f, &c);
    kin_point_t p = { c.W[4].m[0][3], c.W[4].m[2][3] };   // X forward, Z up
    return p;
}

// Damped Newton step in servo space with numerical Jacobian, clamped every iteration.
static bool newton(kin_point_t t, kin_servo_t s, kin_servo_t *out, float tol)
{
    for (int it = 0; it < 60; it++) {
        kin_point_t p = kin_fk(s.elbow, s.shoulder);
        float ex = t.x - p.x, ez = t.z - p.z;
        if (sqrtf(ex * ex + ez * ez) < tol) { *out = s; return true; }
        const float h = 0.5f;
        kin_point_t pe = kin_fk(s.elbow + h, s.shoulder);
        kin_point_t ph = kin_fk(s.elbow, s.shoulder + h);
        float j11 = (pe.x - p.x) / h, j21 = (pe.z - p.z) / h;   // d/d elbow
        float j12 = (ph.x - p.x) / h, j22 = (ph.z - p.z) / h;   // d/d shoulder
        float lam = 0.5f;                                        // damping
        float a = j11 * j11 + j21 * j21 + lam, b = j11 * j12 + j21 * j22;
        float c = b,                         d = j12 * j12 + j22 * j22 + lam;
        float r1 = j11 * ex + j21 * ez, r2 = j12 * ex + j22 * ez;
        float det = a * d - b * c;
        if (fabsf(det) < 1e-6f) break;
        float de = (d * r1 - b * r2) / det, dh = (-c * r1 + a * r2) / det;
        // limit step to 5 deg per iteration for stability
        de = clampf(de, -5.0f, 5.0f); dh = clampf(dh, -5.0f, 5.0f);
        s.elbow    = clampf(s.elbow    + de, KIN_ELBOW_MIN,    KIN_ELBOW_MAX);
        s.shoulder = clampf(s.shoulder + dh, KIN_SHOULDER_MIN, KIN_SHOULDER_MAX);
    }
    *out = s;
    kin_point_t p = kin_fk(s.elbow, s.shoulder);
    float ex = t.x - p.x, ez = t.z - p.z;
    return sqrtf(ex * ex + ez * ez) < tol;
}

bool kin_ik(kin_point_t target, kin_servo_t guess, kin_servo_t *out, float tol_mm)
{
    guess.elbow    = clampf(guess.elbow,    KIN_ELBOW_MIN,    KIN_ELBOW_MAX);
    guess.shoulder = clampf(guess.shoulder, KIN_SHOULDER_MIN, KIN_SHOULDER_MAX);
    if (newton(target, guess, out, tol_mm)) return true;
    // Fallback: a few fixed starting points across the safe range
    static const float e0[] = { 60.0f, 90.0f, 120.0f };
    static const float h0[] = { 60.0f, 80.0f, 100.0f };
    kin_servo_t best = *out; float best_err = 1e9f;
    for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
        kin_servo_t s0 = { e0[i], h0[j] }, r;
        bool ok = newton(target, s0, &r, tol_mm);
        kin_point_t p = kin_fk(r.elbow, r.shoulder);
        float err = hypotf(target.x - p.x, target.z - p.z);
        if (ok) { *out = r; return true; }
        if (err < best_err) { best_err = err; best = r; }
    }
    *out = best;
    return false;
}
