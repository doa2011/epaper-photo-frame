/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef PANEL_H
#define PANEL_H
#include <stdint.h>
#include <stdbool.h>
#define FRAME_BYTES 96000u
void bus_cmd(uint8_t c, const uint8_t *d, uint32_t n);
void bus_frame_begin(void);
void bus_frame_byte(uint8_t d);
void bus_frame_end(void);
void panel_reset(void);
bool busy_low(void);
void delay_ms(uint32_t ms);
void report(uint32_t stage);
uint8_t bar_byte(uint32_t offset);
uint32_t panel_test(void);
#endif
