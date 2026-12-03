/* SPDX-License-Identifier: GPL-3.0-or-later */
#include "panel.h"
#define REG(a) (*(volatile uint32_t *)(uintptr_t)(a))
#define GPIO(p) (0x50000000u+((p)>>5)*0x300u)
#define BIT(p) (1u<<((p)&31u))
#define MOSI 47u
#define SCK 45u
#define CS 44u
#define DC 46u
#define RST 3u
#define BUSY 2u
#define TRIGGER 29u
#define TX 43u
#define LED_RED 26u
#define LED_GREEN 30u
#define LED_BLUE 6u
#define SCSR REG(0xe000e010u)
#define SRVR REG(0xe000e014u)
#define SCVR REG(0xe000e018u)
volatile uint32_t diag_stage __attribute__((section(".diag"),used));
static void set(uint32_t p,bool high){REG(GPIO(p)+(high?0x508u:0x50cu))=BIT(p);}
static bool get(uint32_t p){return (REG(GPIO(p)+0x510u)&BIT(p))!=0;}
static void out(uint32_t p,bool value){set(p,value); REG(GPIO(p)+0x700u+4u*(p&31u))=3u;}
static void led_rgb(bool r, bool g, bool b)
{
    set(LED_RED, !r);
    set(LED_GREEN, !g);
    set(LED_BLUE, !b);
}
static void in(uint32_t p,uint32_t pull){REG(GPIO(p)+0x700u+4u*(p&31u))=pull<<2;}
static void us(uint32_t n){SCSR=0; SRVR=64u*n-1u; SCVR=0; SCSR=5; while(!(SCSR&(1u<<16))){} SCSR=0;}
void delay_ms(uint32_t n){while(n--)us(1000);}
/* Optional 9600 8N1 TX-only, with conservative software timing. */
static void uart(uint8_t b){set(TX,0);us(102);for(unsigned i=0;i<8;i++){set(TX,b&1u);us(102);b>>=1;}set(TX,1);us(102);}
static void str(const char *p){while(*p)uart((uint8_t)*p++);}
void report(uint32_t s){diag_stage=s; const char h[]="0123456789ABCDEF";str("EPD stage 0x");uart(h[(s>>4)&15]);uart(h[s&15]);str("\r\n");}
static void spi(uint8_t d){for(unsigned i=0;i<8;i++){set(MOSI,d&0x80);us(1);set(SCK,1);us(1);set(SCK,0);d<<=1;}}
void bus_cmd(uint8_t c,const uint8_t*d,uint32_t n){set(DC,0);set(CS,0);spi(c);set(CS,1);if(n){set(DC,1);set(CS,0);while(n--)spi(*d++);set(CS,1);}}
void bus_frame_begin(void){set(DC,1);set(CS,0);}
void bus_frame_byte(uint8_t d){spi(d);}
void bus_frame_end(void){set(CS,1);}
void panel_reset(void){set(RST,1);delay_ms(100);set(RST,0);delay_ms(10);set(RST,1);delay_ms(30);}
bool busy_low(void){return !get(BUSY);}
extern uint32_t __stack_top;
extern const uintptr_t vectors[64];
/* Adafruit compatible bootloader, SoftDevice not started: OTA reset 0xA8. */
static void ota_reset(void){
    REG(0x4000051cu)=0xa8u;
    __asm volatile("dsb" ::: "memory");
    REG(0xe000ed0cu)=0x05fa0004u;
    __asm volatile("dsb" ::: "memory");
    for(;;)__asm volatile("wfe");
}
void Reset_Handler(void);
static void trap(void){for(;;){__asm volatile("wfe");}}
__attribute__((section(".vectors"),used)) const uintptr_t vectors[64]={ (uintptr_t)&__stack_top,(uintptr_t)Reset_Handler,[2 ... 63]=(uintptr_t)trap };
void Reset_Handler(void){
    __asm volatile("cpsid i"); REG(0xe000ed08u)=(uint32_t)(uintptr_t)vectors;
    __asm volatile("dsb\n\tisb" ::: "memory");
    out(LED_RED, true);
    out(LED_GREEN, true);
    out(LED_BLUE, true);
    led_rgb(true, false, false); delay_ms(180);
    led_rgb(false, true, false); delay_ms(180);
    led_rgb(false, false, true); delay_ms(180);
    led_rgb(true, true, false);
    /* Keep screen signals disconnected until the explicit test trigger. */
    in(CS,0);in(DC,0);in(MOSI,0);in(SCK,0);in(RST,0);in(BUSY,0);in(TRIGGER,3);out(TX,1);
    /* A continuous low on P0.29 during the first 3 s after app entry
       requests bootloader BLE DFU, never panel refresh. */
    if(!get(TRIGGER)) {
        unsigned ticks=0;
        while(ticks<150 && !get(TRIGGER)){delay_ms(20);ticks++;}
        if(ticks==150 && !get(TRIGGER)) {str("DFU: reset to bootloader OTA\r\n");ota_reset();}
    }
#ifdef PANEL_270C
    str("WFT0190CZ22 / 2.7B V1 diagnostic\r\n");
#endif
    led_rgb(false, false, true);
    report(1);str("READY: momentarily ground P0.29 to start one refresh\r\n");
    while(!get(TRIGGER))delay_ms(20); /* require released first */
    for(;;){if(!get(TRIGGER)){delay_ms(50);if(!get(TRIGGER))break;}delay_ms(20);}
    out(CS,1);out(DC,0);out(MOSI,0);out(SCK,0);out(RST,1);in(BUSY,0);
#ifdef PANEL_270C
    in(BUSY,3);
#endif
    led_rgb(true, false, true);
    uint32_t result=panel_test();report(result);
    led_rgb(result != 7u, result == 7u, false);
    if(result==7)str("DONE: inspect physical colors\r\n");else str("FAIL: stop, check wiring and power; do not retry automatically\r\n");
    for(;;)__asm volatile("wfe");
}
