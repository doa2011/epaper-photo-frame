/* SPDX-License-Identifier: GPL-3.0-or-later */
#include "panel.h"
#include <assert.h>
#include <stdio.h>

static uint8_t command;
static unsigned ticks, bytes, planes, refreshes, mode, sleeps;

void bus_cmd(uint8_t c, const uint8_t *d, uint32_t n)
{
    command = c;
    ticks = 0;
    if (c == 0x61) assert(n == 4 && d[0] == 0 && d[1] == 176 && d[2] == 1 && d[3] == 8);
    if (c >= 0x20 && c <= 0x24) assert(n == (c == 0x20 ? 44u : 42u));
    if (c == 0x12) { assert(planes == 2); ++refreshes; }
    if (c == 0x07) { assert(n == 1 && d[0] == 0xa5); ++sleeps; }
}
void bus_frame_begin(void) { assert(command == (planes == 0 ? 0x10 : 0x13)); bytes = 0; }
void bus_frame_byte(uint8_t value)
{
    unsigned col = bytes++ % 22;
    bool ink = planes == 0 ? col >= 7 && col < 14 : col >= 14;
    assert(value == (ink ? 255 : 0));
}
void bus_frame_end(void) { assert(bytes == 5808); ++planes; }
void panel_reset(void) { command = 0; }
bool busy_low(void)
{
    if (mode == 1 && command == 0x04) return false;
    if (mode == 2 && command == 0x12) return true;
    return (command == 0x04 || command == 0x12 || command == 0x02) && ticks < 5;
}
void delay_ms(uint32_t ms) { ticks += ms; }
void report(uint32_t stage) { (void)stage; }

int main(void)
{
    assert(panel_test() == 7 && planes == 2 && refreshes == 1 && sleeps == 1);
    mode = 1; planes = refreshes = sleeps = 0;
    assert(panel_test() == 0xe2 && planes == 0 && sleeps == 0);
    mode = 2;
    assert(panel_test() == 0xe3 && planes == 2 && refreshes == 1 && sleeps == 0);
    puts("PASS 270c: LUT sizes, full 176x264 planes, color pattern, BUSY failures");
    return 0;
}
