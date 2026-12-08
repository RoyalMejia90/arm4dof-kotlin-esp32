// BLE (NimBLE) GATT server for the arm.
//
// Service  a4d10000-5e1b-4c3a-9f10-2b6c8d7e0001
//   CMD    a4d10002-5e1b-4c3a-9f10-2b6c8d7e0001  write / write-without-response
//   STATE  a4d10003-5e1b-4c3a-9f10-2b6c8d7e0001  read + notify (13 bytes)
//   ESTOP  a4d10004-5e1b-4c3a-9f10-2b6c8d7e0001  write: 0x01 = STOP, 0x00 = re-arm
//   IMU    a4d10005-5e1b-4c3a-9f10-2b6c8d7e0001  read + notify (7 bytes)
//
// All values little-endian. Angles/positions are int16 = value * 10 (0.1 deg / 0.1 mm).
//
// CMD packets (first byte = type):
//   0x01 JOINTS  len 9 : base, shoulder, elbow, gripper   (int16 x4, degrees*10)
//   0x02 XZ      len 9 : x, z, base, gripper              (int16 x4, x/z mm*10, base/gripper deg*10)
//   0x03 HOME    len 1
//   0x04 SPEED   len 2 : percent 1..100 (uint8)
//
// IMU packet (7 bytes): int16 pitch (deg*10), int16 roll (deg*10), int16 |a| (g*100), uint8 flags
//   flags: bit0 = sensor ok, bit1 = shock latched
//
// STATE packet (13 bytes):
//   int16 base, shoulder, elbow, gripper (deg*10), int16 x, z (mm*10), uint8 flags
//   flags: bit0 = e-stop latched, bit1 = moving, bit2 = last XZ target rejected
#pragma once
void arm_ble_init(void);          // call after arm_ctrl_init()
void arm_ble_notify_state(void);  // push the current state to the subscribed phone (call at ~10 Hz)
void arm_ble_notify_imu(void);    // push IMU data (call at ~10 Hz)
