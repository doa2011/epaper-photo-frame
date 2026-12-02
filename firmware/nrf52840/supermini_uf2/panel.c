/* SPDX-License-Identifier: GPL-3.0-or-later
 * GDEM0397F81 only. Initialization register values adapted from
 * Jean-Marc Zingg, GxEPD2 1.6.7, GxEPD2_397c_GDEM0397F81.cpp,
 * https://github.com/ZinggJM/GxEPD2/tree/1.6.7
 * Model-specific normal full update; no fast waveform override.
 */
#include "panel.h"
#define CMD(c,...) do { const uint8_t d[] = {__VA_ARGS__}; bus_cmd((c),d,sizeof d); } while(0)
static bool ready(uint32_t timeout) {
    while (busy_low()) { if (!timeout--) return false; delay_ms(1); }
    return true;
}
static bool cycle(uint32_t timeout) {
    /* Require evidence of BUSY assertion, not just a floating/high input. */
    uint32_t start=500;
    while (!busy_low()) { if (!start--) return false; delay_ms(1); }
    return ready(timeout);
}
static void window(void) { CMD(0x83,0x00,0x00,0x03,0x1f,0x00,0x00,0x01,0xdf,0x00); }
uint8_t bar_byte(uint32_t offset) {
    const uint8_t bars[4]={0x55,0x00,0xff,0xaa}; /* white, black, red, yellow */
    return bars[(offset%200u)/50u];
}
uint32_t panel_test(void) {
    report(2); panel_reset();
    if (!ready(1000)) return 0xe1;
    CMD(0x00,0x2b,0x29); CMD(0x06,0x0f,0x8b,0x93,0xc1);
    CMD(0x50,0x37); CMD(0x30,0x08); CMD(0x61,0x03,0x20,0x02,0xa8);
    CMD(0x62,0x76,0x76,0x76,0x5a,0x9d,0x8a,0x76,0x62);
    CMD(0x65,0,0,0,0); CMD(0xe0,0x10); CMD(0xe7,0xa4); CMD(0xe9,0x01);
    report(3); bus_cmd(0x04,0,0);
    if (!cycle(3000)) return 0xe2;
    report(4); window(); bus_cmd(0x10,0,0); bus_frame_begin();
    for (uint32_t i=0;i<FRAME_BYTES;i++) bus_frame_byte(bar_byte(i));
    bus_frame_end();
    report(5); window(); CMD(0x50,0x37); CMD(0x12,0x00);
    if (!cycle(60000)) return 0xe3;
    report(6); CMD(0x02,0x00);
    if (!cycle(3000)) return 0xe4;
    CMD(0x07,0xa5); return 7;
}
