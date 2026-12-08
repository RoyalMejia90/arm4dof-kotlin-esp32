idf_component_register(
    SRCS "arm_main.c" "arm_ctrl.c" "arm_ble.c" "mpu6050.c"
         "pca9685/pca9685.c" "kinematics/kinematics.c"
    INCLUDE_DIRS "." "kinematics"
    PRIV_REQUIRES esp_driver_i2c esp_driver_uart bt nvs_flash)
