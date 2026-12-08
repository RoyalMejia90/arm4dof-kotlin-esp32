#include "arm_ble.h"
#include <assert.h>
#include <stdio.h>
#include <string.h>
#include "esp_log.h"
#include "nvs_flash.h"
#include "sdkconfig.h"
#include "host/ble_hs.h"
#include "host/ble_uuid.h"
#include "host/util/util.h"
#include "nimble/ble.h"
#include "nimble/nimble_port.h"
#include "nimble/nimble_port_freertos.h"
#include "services/gap/ble_svc_gap.h"
#include "services/gatt/ble_svc_gatt.h"
#include "arm_ctrl.h"
#include "mpu6050.h"

#define TAG "arm_ble"
#define DEVICE_NAME "ARM4DOF"

void ble_store_config_init(void);

/* ---- UUIDs (128-bit, little-endian byte order) ---- */
#define ARM_UUID(b0) BLE_UUID128_INIT(0x01, 0x00, 0x7e, 0x8d, 0x6c, 0x2b, 0x10, 0x9f, \
                                      0x3a, 0x4c, 0x1b, 0x5e, (b0), 0x00, 0xd1, 0xa4)
static const ble_uuid128_t svc_uuid   = ARM_UUID(0x00);
static const ble_uuid128_t cmd_uuid   = ARM_UUID(0x02);
static const ble_uuid128_t state_uuid = ARM_UUID(0x03);
static const ble_uuid128_t estop_uuid = ARM_UUID(0x04);
static const ble_uuid128_t imu_uuid   = ARM_UUID(0x05);

static uint16_t state_val_handle, imu_val_handle;
static uint16_t s_conn = BLE_HS_CONN_HANDLE_NONE;
static bool s_notify = false, s_imu_notify = false;
static uint8_t own_addr_type;

static void start_advertising(void);

/* ---- packing helpers ---- */
static int16_t rd16(const uint8_t *p) { return (int16_t)(p[0] | (p[1] << 8)); }
static void wr16s(uint8_t *p, float v, float scale)
{
    float s = v * scale;
    if (s > 32767.0f) s = 32767.0f;
    if (s < -32768.0f) s = -32768.0f;
    int16_t i = (int16_t)(s >= 0 ? s + 0.5f : s - 0.5f);
    p[0] = (uint8_t)(i & 0xFF);
    p[1] = (uint8_t)((i >> 8) & 0xFF);
}
static void wr16(uint8_t *p, float v) { wr16s(p, v, 10.0f); }

/* ---- GATT access callbacks ---- */
static int cmd_access(uint16_t conn, uint16_t attr, struct ble_gatt_access_ctxt *ctxt, void *arg)
{
    if (ctxt->op != BLE_GATT_ACCESS_OP_WRITE_CHR) return BLE_ATT_ERR_UNLIKELY;
    uint8_t buf[20];
    uint16_t len = OS_MBUF_PKTLEN(ctxt->om);
    if (len < 1 || len > sizeof buf) return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
    uint16_t got = 0;
    if (ble_hs_mbuf_to_flat(ctxt->om, buf, sizeof buf, &got) != 0) return BLE_ATT_ERR_UNLIKELY;

    switch (buf[0]) {
    case 0x01:   // JOINTS
        if (got != 9) return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
        arm_ctrl_move_joints((arm_joints_t){ rd16(buf + 1) / 10.0f, rd16(buf + 3) / 10.0f,
                                             rd16(buf + 5) / 10.0f, rd16(buf + 7) / 10.0f });
        break;
    case 0x02:   // XZ (x, z, base, gripper)
        if (got != 9) return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
        arm_ctrl_move_xz(rd16(buf + 1) / 10.0f, rd16(buf + 3) / 10.0f,
                         rd16(buf + 5) / 10.0f, rd16(buf + 7) / 10.0f);
        break;
    case 0x03:   // HOME
        arm_ctrl_home();
        break;
    case 0x04:   // SPEED
        if (got != 2) return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
        arm_ctrl_set_speed(buf[1]);
        break;
    default:
        return BLE_ATT_ERR_UNLIKELY;
    }
    return 0;
}

static int state_access(uint16_t conn, uint16_t attr, struct ble_gatt_access_ctxt *ctxt, void *arg)
{
    if (ctxt->op != BLE_GATT_ACCESS_OP_READ_CHR) return BLE_ATT_ERR_UNLIKELY;
    arm_state_t s = arm_ctrl_get_state();
    uint8_t p[13];
    wr16(p + 0, s.j.base);
    wr16(p + 2, s.j.shoulder);
    wr16(p + 4, s.j.elbow);
    wr16(p + 6, s.j.gripper);
    wr16(p + 8, s.x);
    wr16(p + 10, s.z);
    p[12] = (s.estop ? 1 : 0) | (s.moving ? 2 : 0) | (s.ik_fail ? 4 : 0);
    return os_mbuf_append(ctxt->om, p, sizeof p) == 0 ? 0 : BLE_ATT_ERR_INSUFFICIENT_RES;
}

static int imu_access(uint16_t conn, uint16_t attr, struct ble_gatt_access_ctxt *ctxt, void *arg)
{
    if (ctxt->op != BLE_GATT_ACCESS_OP_READ_CHR) return BLE_ATT_ERR_UNLIKELY;
    imu_state_t m = imu_get();
    uint8_t p[7];
    wr16s(p + 0, m.pitch, 10.0f);      // deg * 10
    wr16s(p + 2, m.roll, 10.0f);       // deg * 10
    wr16s(p + 4, m.amag, 100.0f);      // g * 100
    p[6] = (m.ok ? 1 : 0) | (m.shock ? 2 : 0);
    return os_mbuf_append(ctxt->om, p, sizeof p) == 0 ? 0 : BLE_ATT_ERR_INSUFFICIENT_RES;
}

static int estop_access(uint16_t conn, uint16_t attr, struct ble_gatt_access_ctxt *ctxt, void *arg)
{
    if (ctxt->op != BLE_GATT_ACCESS_OP_WRITE_CHR) return BLE_ATT_ERR_UNLIKELY;
    if (OS_MBUF_PKTLEN(ctxt->om) != 1) return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
    uint8_t v = 0; uint16_t got = 0;
    if (ble_hs_mbuf_to_flat(ctxt->om, &v, 1, &got) != 0) return BLE_ATT_ERR_UNLIKELY;
    arm_ctrl_estop(v != 0);
    return 0;
}

static const struct ble_gatt_svc_def gatt_svcs[] = {
    { .type = BLE_GATT_SVC_TYPE_PRIMARY,
      .uuid = &svc_uuid.u,
      .characteristics = (struct ble_gatt_chr_def[]){
          { .uuid = &cmd_uuid.u, .access_cb = cmd_access,
            .flags = BLE_GATT_CHR_F_WRITE | BLE_GATT_CHR_F_WRITE_NO_RSP },
          { .uuid = &state_uuid.u, .access_cb = state_access,
            .flags = BLE_GATT_CHR_F_READ | BLE_GATT_CHR_F_NOTIFY, .val_handle = &state_val_handle },
          { .uuid = &imu_uuid.u, .access_cb = imu_access,
            .flags = BLE_GATT_CHR_F_READ | BLE_GATT_CHR_F_NOTIFY, .val_handle = &imu_val_handle },
          { .uuid = &estop_uuid.u, .access_cb = estop_access,
            .flags = BLE_GATT_CHR_F_WRITE | BLE_GATT_CHR_F_WRITE_NO_RSP },
          { 0 } } },
    { 0 },
};

/* ---- GAP ---- */
static int gap_event(struct ble_gap_event *event, void *arg)
{
    switch (event->type) {
    case BLE_GAP_EVENT_CONNECT:
        ESP_LOGI(TAG, "connection %s; status=%d", event->connect.status == 0 ? "established" : "failed",
                 event->connect.status);
        if (event->connect.status == 0) {
            s_conn = event->connect.conn_handle;
            // Ask for a short connection interval (15-30 ms) for responsive control.
            struct ble_gap_upd_params p = { .itvl_min = 12, .itvl_max = 24, .latency = 0,
                                            .supervision_timeout = 400 };
            ble_gap_update_params(s_conn, &p);
        } else {
            start_advertising();
        }
        return 0;
    case BLE_GAP_EVENT_DISCONNECT:
        ESP_LOGW(TAG, "disconnected; reason=%d -> holding position", event->disconnect.reason);
        s_conn = BLE_HS_CONN_HANDLE_NONE;
        s_notify = false; s_imu_notify = false;
        arm_ctrl_hold();               // safety: never keep moving without a controller
        start_advertising();
        return 0;
    case BLE_GAP_EVENT_ADV_COMPLETE:
        start_advertising();
        return 0;
    case BLE_GAP_EVENT_SUBSCRIBE:
        if (event->subscribe.attr_handle == state_val_handle) {
            s_conn = event->subscribe.conn_handle;
            s_notify = event->subscribe.cur_notify;
            ESP_LOGI(TAG, "state notifications %s", s_notify ? "on" : "off");
        } else if (event->subscribe.attr_handle == imu_val_handle) {
            s_conn = event->subscribe.conn_handle;
            s_imu_notify = event->subscribe.cur_notify;
            ESP_LOGI(TAG, "imu notifications %s", s_imu_notify ? "on" : "off");
        }
        return 0;
    case BLE_GAP_EVENT_MTU:
        ESP_LOGI(TAG, "mtu=%d", event->mtu.value);
        return 0;
    default:
        return 0;
    }
}

static void start_advertising(void)
{
    struct ble_hs_adv_fields adv = {0}, rsp = {0};
    struct ble_gap_adv_params params = {0};

    adv.flags = BLE_HS_ADV_F_DISC_GEN | BLE_HS_ADV_F_BREDR_UNSUP;
    adv.name = (uint8_t *)DEVICE_NAME;
    adv.name_len = strlen(DEVICE_NAME);
    adv.name_is_complete = 1;
    int rc = ble_gap_adv_set_fields(&adv);
    if (rc != 0) { ESP_LOGE(TAG, "adv set fields rc=%d", rc); return; }

    rsp.uuids128 = (ble_uuid128_t *)&svc_uuid;     // lets the app filter by service UUID
    rsp.num_uuids128 = 1;
    rsp.uuids128_is_complete = 1;
    rc = ble_gap_adv_rsp_set_fields(&rsp);
    if (rc != 0) { ESP_LOGE(TAG, "adv rsp fields rc=%d", rc); return; }

    params.conn_mode = BLE_GAP_CONN_MODE_UND;
    params.disc_mode = BLE_GAP_DISC_MODE_GEN;
    params.itvl_min = BLE_GAP_ADV_ITVL_MS(100);
    params.itvl_max = BLE_GAP_ADV_ITVL_MS(150);
    rc = ble_gap_adv_start(own_addr_type, NULL, BLE_HS_FOREVER, &params, gap_event, NULL);
    if (rc != 0) ESP_LOGE(TAG, "adv start rc=%d", rc);
    else ESP_LOGI(TAG, "advertising as %s", DEVICE_NAME);
}

static void on_sync(void)
{
    int rc = ble_hs_util_ensure_addr(0);
    assert(rc == 0);
    rc = ble_hs_id_infer_auto(0, &own_addr_type);
    assert(rc == 0);
    start_advertising();
}

static void on_reset(int reason) { ESP_LOGW(TAG, "nimble reset, reason=%d", reason); }

static void host_task(void *param)
{
    nimble_port_run();                 // returns only when nimble_port_stop() is called
    nimble_port_freertos_deinit();
}

void arm_ble_notify_state(void)
{
    if (s_notify && s_conn != BLE_HS_CONN_HANDLE_NONE)
        ble_gatts_notify(s_conn, state_val_handle);     // value comes from state_access()
}

void arm_ble_notify_imu(void)
{
    if (s_imu_notify && s_conn != BLE_HS_CONN_HANDLE_NONE)
        ble_gatts_notify(s_conn, imu_val_handle);
}

void arm_ble_init(void)
{
    esp_err_t ret = nvs_flash_init();
    if (ret == ESP_ERR_NVS_NO_FREE_PAGES || ret == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        ret = nvs_flash_init();
    }
    ESP_ERROR_CHECK(ret);

    ESP_ERROR_CHECK(nimble_port_init());

    ble_svc_gap_init();
    ble_svc_gatt_init();
    ble_svc_gap_device_name_set(DEVICE_NAME);
    int rc = ble_gatts_count_cfg(gatt_svcs);
    assert(rc == 0);
    rc = ble_gatts_add_svcs(gatt_svcs);
    assert(rc == 0);

    ble_hs_cfg.reset_cb = on_reset;
    ble_hs_cfg.sync_cb = on_sync;
    ble_hs_cfg.store_status_cb = ble_store_util_status_rr;
    ble_store_config_init();

    nimble_port_freertos_init(host_task);
}
