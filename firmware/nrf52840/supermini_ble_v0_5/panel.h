/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef PANEL_H
#define PANEL_H
#include <stdbool.h>
#include <stdint.h>
#define FRAME_BYTES 96000u
void panel_bus_init(void);
void bus_cmd(uint8_t command,const uint8_t *data,uint32_t length);
void bus_frame_begin(void);
void bus_frame_byte(uint8_t value);
void bus_frame_end(void);
void panel_reset(void);
bool busy_low(void);
void delay_ms(uint32_t ms);
void report(uint32_t stage);
uint8_t bar_byte(uint32_t offset);
uint32_t panel_test(void);
uint32_t panel_refresh_frame(const uint8_t *frame);
#ifdef PANEL_MULTI
uint32_t panel_refresh_270c(const uint8_t *frame);
#endif
#endif
