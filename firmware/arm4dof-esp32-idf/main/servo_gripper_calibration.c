#include <stdio.h>
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "driver/mcpwm_prelude.h"

#define SERVO_PIN_GRIPPER               26
#define SERVO_MIN_PULSEWIDTH_US         500
#define SERVO_MAX_PULSEWIDTH_US         2400
#define SERVO_MAX_DEGREE                180
#define SERVO_TIMEBASE_RESOLUTION_HZ    1000000
#define SERVO_TIMEBASE_PERIOD           20000

#define GRIPPER_OPEN_DEG                55
#define GRIPPER_CLOSED_DEG              100

static mcpwm_cmpr_handle_t comparator = NULL;

static uint32_t angle_to_pulse(int angle) {
    return SERVO_MIN_PULSEWIDTH_US +
           (angle * (SERVO_MAX_PULSEWIDTH_US - SERVO_MIN_PULSEWIDTH_US)) /
           SERVO_MAX_DEGREE;
}

static void move_smooth(int from, int to, int step_ms) {
    int step = (to > from) ? 1 : -1;
    for (int pos = from; pos != to; pos += step) {
        mcpwm_comparator_set_compare_value(comparator, angle_to_pulse(pos));
        vTaskDelay(pdMS_TO_TICKS(step_ms));
    }
    mcpwm_comparator_set_compare_value(comparator, angle_to_pulse(to));
}

void app_main(void) {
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

    vTaskDelay(pdMS_TO_TICKS(500));

    for (int i = 0; i < 3; i++) {
        move_smooth(GRIPPER_CLOSED_DEG, GRIPPER_OPEN_DEG, 20);
        vTaskDelay(pdMS_TO_TICKS(800));
        move_smooth(GRIPPER_OPEN_DEG, GRIPPER_CLOSED_DEG, 20);
        vTaskDelay(pdMS_TO_TICKS(800));
    }

    move_smooth(GRIPPER_CLOSED_DEG, GRIPPER_OPEN_DEG, 20);
    vTaskDelay(pdMS_TO_TICKS(800));
    move_smooth(GRIPPER_OPEN_DEG, GRIPPER_CLOSED_DEG, 20);
    printf("GRIPPER at 100deg (closed) - lock the horn now.\n");

    while (1) {
        vTaskDelay(pdMS_TO_TICKS(1000));
    }
}