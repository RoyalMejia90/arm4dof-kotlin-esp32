#include <stdio.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "driver/mcpwm_prelude.h"
#include "driver/uart.h"

#define SERVO_PIN_GRIPPER               26
#define SERVO_MIN_PULSEWIDTH_US         500
#define SERVO_MAX_PULSEWIDTH_US         2400
#define SERVO_MAX_DEGREE                180
#define SERVO_TIMEBASE_RESOLUTION_HZ    1000000
#define SERVO_TIMEBASE_PERIOD           20000

#define GRIPPER_CLOSED_DEG              100

static mcpwm_cmpr_handle_t comparator = NULL;
static int current_angle = GRIPPER_CLOSED_DEG;

static uint32_t angle_to_pulse(int angle) {
    return SERVO_MIN_PULSEWIDTH_US +
           (angle * (SERVO_MAX_PULSEWIDTH_US - SERVO_MIN_PULSEWIDTH_US)) /
           SERVO_MAX_DEGREE;
}

static void set_angle(int angle) {
    current_angle = angle;
    mcpwm_comparator_set_compare_value(comparator, angle_to_pulse(angle));
}

static void print_status(void) {
    printf("Angle: %d deg\n", current_angle);
}

void app_main(void) {
    // --- MCPWM setup ---
    mcpwm_timer_handle_t timer = NULL;
    mcpwm_timer_config_t timer_config = {
        .group_id = 0,
        .clk_src = MCPWM_TIMER_CLK_SRC_DEFAULT,
        .resolution_hz = SERVO_TIMEBASE_RESOLUTION_HZ,
        .period_ticks = SERVO_TIMEBASE_PERIOD,
        .count_mode = MCPWM_TIMER_COUNT_MODE_UP,
    };
    mcpwm_new_timer(&timer_config, &timer);

    mcpwm_oper_handle_t oper = NULL;
    mcpwm_operator_config_t oper_config = { .group_id = 0 };
    mcpwm_new_operator(&oper_config, &oper);
    mcpwm_operator_connect_timer(oper, timer);

    mcpwm_comparator_config_t cmp_config = { .flags.update_cmp_on_tez = true };
    mcpwm_new_comparator(oper, &cmp_config, &comparator);

    mcpwm_gen_handle_t generator = NULL;
    mcpwm_generator_config_t gen_config = { .gen_gpio_num = SERVO_PIN_GRIPPER };
    mcpwm_new_generator(oper, &gen_config, &generator);

    mcpwm_generator_set_action_on_timer_event(generator,
        MCPWM_GEN_TIMER_EVENT_ACTION(MCPWM_TIMER_DIRECTION_UP,
        MCPWM_TIMER_EVENT_EMPTY, MCPWM_GEN_ACTION_HIGH));
    mcpwm_generator_set_action_on_compare_event(generator,
        MCPWM_GEN_COMPARE_EVENT_ACTION(MCPWM_TIMER_DIRECTION_UP,
        comparator, MCPWM_GEN_ACTION_LOW));

    mcpwm_timer_enable(timer);
    mcpwm_timer_start_stop(timer, MCPWM_TIMER_START_NO_STOP);

    // --- UART setup ---
    uart_config_t uart_config = {
        .baud_rate = 115200,
        .data_bits = UART_DATA_8_BITS,
        .parity    = UART_PARITY_DISABLE,
        .stop_bits = UART_STOP_BITS_1,
        .flow_ctrl = UART_HW_FLOWCTRL_DISABLE,
    };
    uart_driver_install(UART_NUM_0, 256, 0, 0, NULL, 0);
    uart_param_config(UART_NUM_0, &uart_config);

    // --- Inicio en cerrado ---
    vTaskDelay(pdMS_TO_TICKS(500));
    set_angle(GRIPPER_CLOSED_DEG);
    vTaskDelay(pdMS_TO_TICKS(500));

    printf("\n=== GRIPPER CALIBRATION 2 ===\n");
    printf("  'o' → abrir  1 grado\n");
    printf("  'O' → abrir  5 grados\n");
    printf("  'c' → cerrar 1 grado\n");
    printf("  'C' → cerrar 5 grados\n");
    printf("  (sin limites — ajuste libre)\n");
    printf("=============================\n");
    print_status();

    uint8_t cmd;
    while (1) {
        int len = uart_read_bytes(UART_NUM_0, &cmd, 1, pdMS_TO_TICKS(100));
        if (len > 0) {
            switch (cmd) {
                case 'o': set_angle(current_angle - 1); print_status(); break;
                case 'O': set_angle(current_angle - 5); print_status(); break;
                case 'c': set_angle(current_angle + 1); print_status(); break;
                case 'C': set_angle(current_angle + 5); print_status(); break;
                default: break;
            }
        }
    }
}