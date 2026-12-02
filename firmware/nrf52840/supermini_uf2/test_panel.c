/* SPDX-License-Identifier: GPL-3.0-or-later */
#include "panel.h"
#include <assert.h>
#include <stdio.h>
static unsigned n,refresh,sleepcmd,command_count,mode,ticks,stage;
static uint8_t last;
void bus_cmd(uint8_t c,const uint8_t*d,uint32_t len){last=c; ticks=0;command_count++;if(c==0x61){assert(len==4 && d[0]==3 && d[1]==0x20 && d[2]==2 && d[3]==0xa8);}if(c==0x12){assert(n==96000);refresh++;}if(c==7)sleepcmd++;}
void bus_frame_begin(void){assert(last==0x10);}
void bus_frame_byte(uint8_t d){assert(d==((uint8_t[]){0x55,0,0xff,0xaa})[(n%200)/50]);n++;}
void bus_frame_end(void){assert(n==96000);}
void panel_reset(void){last=0;ticks=0;}
bool busy_low(void){if(mode==1&&last==4)return false;if(mode==2&&last==0x12)return true;return (last==4||last==0x12||last==2)&&ticks<5;}
void delay_ms(uint32_t t){ticks+=t;}
void report(uint32_t s){stage=s;}
static void reset(unsigned m){n=refresh=sleepcmd=command_count=ticks=stage=last=0;mode=m;}
int main(void){reset(0);assert(panel_test()==7);assert(n==96000&&refresh==1&&sleepcmd==1&&stage==6);puts("PASS normal frame, 96000 bytes, 4 colors, refresh and sleep");reset(1);assert(panel_test()==0xe2);assert(!n&&!refresh&&!sleepcmd);puts("PASS missing BUSY assertion prevents refresh");reset(2);assert(panel_test()==0xe3);assert(n==96000&&refresh==1&&!sleepcmd);puts("PASS stuck BUSY stops without further commands");return 0;}
