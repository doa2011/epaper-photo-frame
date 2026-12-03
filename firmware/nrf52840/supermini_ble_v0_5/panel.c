/* SPDX-License-Identifier: GPL-3.0-or-later
 * GDEM0397F81 only. Initialization adapted from GxEPD2 1.6.7:
 * GxEPD2_397c_GDEM0397F81.cpp. Full refresh waveform only.
 */
#include "panel.h"
#include "nrf_delay.h"
#include "nrf_gpio.h"
#define MOSI 47u
#define SCK 45u
#define CS 44u
#define DC 46u
#define RST 3u
#define BUSY 2u
#ifdef PANEL_MULTI
static bool bytewise_pixels;
#endif
#define CMD(c,...) do{const uint8_t d[]={__VA_ARGS__};bus_cmd((c),d,sizeof d);}while(0)
static void set(uint32_t pin, bool high)
{
    nrf_gpio_pin_write(pin, high);
}

static void out(uint32_t pin, bool high)
{
    set(pin, high);
    nrf_gpio_cfg_output(pin);
}

void delay_ms(uint32_t ms){nrf_delay_ms(ms);}
#ifndef PANEL_270C_DIAG
static bool ready(uint32_t timeout){while(busy_low()){if(timeout--==0u)return false;delay_ms(1u);}return true;}
static bool cycle(uint32_t timeout){uint32_t start=500u;while(!busy_low()){if(start--==0u)return false;delay_ms(1u);}return ready(timeout);}
#endif
void panel_bus_init(void){out(CS,true);out(DC,false);out(MOSI,false);out(SCK,false);out(RST,true);nrf_gpio_cfg_input(BUSY, NRF_GPIO_PIN_PULLUP);}
static void spi(uint8_t v){for(uint8_t b=0;b<8u;++b){set(MOSI,(v&0x80u)!=0u);nrf_delay_us(1u);set(SCK,true);nrf_delay_us(1u);set(SCK,false);v<<=1;}}
void bus_cmd(uint8_t command, const uint8_t *data, uint32_t size)
{
    set(DC, false);
    set(CS, false);
    spi(command);
    set(CS, true);
    if (size == 0u) return;
#if defined(PANEL_397_DIAG) || defined(PANEL_MULTI)
    set(DC, true);
    while (size--) {
        set(CS, false);
        spi(*data++);
        set(CS, true);
        nrf_delay_us(2u);
    }
#else
    bus_frame_begin();
    while (size--) bus_frame_byte(*data++);
    bus_frame_end();
#endif
}
void bus_frame_begin(void)
{
    set(DC, true);
#if defined(PANEL_MULTI)
    if (!bytewise_pixels) set(CS, false);
#elif !defined(PANEL_270C_DIAG)
    set(CS, false);
#endif
}
void bus_frame_byte(uint8_t value)
{
#if defined(PANEL_MULTI)
    if (bytewise_pixels) set(CS, false);
#elif defined(PANEL_270C_DIAG)
    set(CS, false);
#endif
    spi(value);
#if defined(PANEL_MULTI)
    if (bytewise_pixels) {
        set(CS, true);
        nrf_delay_us(2u);
    }
#elif defined(PANEL_270C_DIAG)
    set(CS, true);
    nrf_delay_us(2u);
#endif
}
void bus_frame_end(void){set(CS,true);}
void panel_reset(void){set(RST,true);delay_ms(100u);set(RST,false);delay_ms(10u);set(RST,true);delay_ms(30u);}
bool busy_low(void){return nrf_gpio_pin_read(BUSY) == 0u;}
#ifndef PANEL_270C_DIAG
uint8_t bar_byte(uint32_t o){const uint8_t p[4]={0x55u,0x00u,0xffu,0xaau};return p[(o%200u)/50u];}
static void window(void){CMD(0x83,0x00,0x00,0x03,0x1f,0x00,0x00,0x01,0xdf,0x00);}
static uint32_t panel_update(const uint8_t*frame){
 report(2u);panel_reset();if(!ready(1000u))return 0xe1u;
 CMD(0x00,0x2b,0x29);CMD(0x06,0x0f,0x8b,0x93,0xc1);CMD(0x50,0x37);CMD(0x30,0x08);
 CMD(0x61,0x03,0x20,0x02,0xa8);CMD(0x62,0x76,0x76,0x76,0x5a,0x9d,0x8a,0x76,0x62);
 CMD(0x65,0,0,0,0);CMD(0xe0,0x10);CMD(0xe7,0xa4);CMD(0xe9,0x01);
 report(3u);
#if defined(PANEL_397_DIAG) || defined(PANEL_MULTI)
 /* Leave a known idle interval before issuing SSD2677 Power On. */
 nrf_delay_ms(2u);
 bus_cmd(0x04, 0, 0);
 /* Distinguish missing assertion from BUSY stuck after assertion. */
 for (unsigned sample = 0; !busy_low(); ++sample) {
     if (sample == 20000u) return 0xe2u;
     nrf_delay_us(50u);
 }
 if (!ready(3000u)) return 0xe6u;
#else
 bus_cmd(0x04,0,0);if(!cycle(3000u))return 0xe2u;
#endif
 report(4u);window();bus_cmd(0x10,0,0);bus_frame_begin();
 for(uint32_t i=0;i<FRAME_BYTES;++i)bus_frame_byte(frame?frame[i]:bar_byte(i));
 bus_frame_end();
 report(5u);window();CMD(0x50,0x37);CMD(0x12,0x00);if(!cycle(60000u))return 0xe3u;
 report(6u);CMD(0x02,0x00);if(!cycle(3000u))return 0xe4u;
 CMD(0x07,0xa5);return 7u;
}
uint32_t panel_test(void){return panel_update(0);}
uint32_t panel_refresh_frame(const uint8_t*frame){if(frame==0)return 0xe5u;return panel_update(frame);}
#else
uint32_t panel_refresh_frame(const uint8_t *frame)
{
    (void)frame;
    return 0xe5u;
}
#endif

#ifdef PANEL_MULTI
uint32_t panel_270c_update(const uint8_t *frame);

uint32_t panel_refresh_270c(const uint8_t *frame)
{
    bytewise_pixels = true;
    uint32_t result = panel_270c_update(frame);
    bytewise_pixels = false;
    return result;
}
#endif
