/* SPDX-License-Identifier: GPL-3.0-or-later */
#include "epd_transfer.h"
#include <assert.h>
#include <stdio.h>
#include <string.h>
static uint8_t frame[EPD_FRAME_BYTES];
static void p16(uint8_t*p,uint16_t v){p[0]=(uint8_t)v;p[1]=(uint8_t)(v>>8);}
static void p32(uint8_t*p,uint32_t v){p[0]=(uint8_t)v;p[1]=(uint8_t)(v>>8);p[2]=(uint8_t)(v>>16);p[3]=(uint8_t)(v>>24);}
static void start(epd_transfer_t*t,uint32_t crc){uint8_t p[15]={1u,1u,0u,0u,0u,0u,EPD_FORMAT_2BPP_MSB};p16(&p[2],800u);p16(&p[4],480u);p32(&p[7],EPD_FRAME_BYTES);p32(&p[11],crc);assert(epd_transfer_handle(t,p,sizeof(p))==EPD_PROTO_ACK);assert(t->active);}
static void send_frame(epd_transfer_t*t){uint8_t p[EPD_NUS_MAX_PACKET];uint16_t seq=0u;uint32_t off=0u;while(off<EPD_FRAME_BYTES){uint16_t n=(uint16_t)((EPD_FRAME_BYTES-off)>241u?241u:(EPD_FRAME_BYTES-off));p[0]=2u;p16(&p[1],seq);memcpy(&p[3],&frame[off],n);epd_proto_event_t e=epd_transfer_handle(t,p,(uint16_t)(n+3u));if(((seq+1u)%8u)==0u||off+n==EPD_FRAME_BYTES)assert(e==EPD_PROTO_ACK);else assert(e==EPD_PROTO_NO_ACK);off+=n;++seq;}assert(t->received==EPD_FRAME_BYTES);}
static void test_success(void){epd_transfer_t t;uint8_t commit=3u,status[EPD_STATUS_PACKET_LEN];for(uint32_t i=0;i<EPD_FRAME_BYTES;++i)frame[i]=(uint8_t)((i*37u+11u)&255u);epd_transfer_init(&t,frame);start(&t,epd_crc32(frame,EPD_FRAME_BYTES));send_frame(&t);assert(epd_transfer_handle(&t,&commit,1u)==EPD_PROTO_FRAME_READY);assert(epd_transfer_validate(&t));epd_transfer_status_packet(&t,t.last_result,status);assert(status[0]==0x80u&&status[1]==0u&&status[2]==EPD_STATE_FRAME_READY);epd_transfer_mark_displayed(&t,true);assert(!t.frame_ready&&t.state==EPD_STATE_IDLE);}
static void test_sequence_error(void){epd_transfer_t t;uint8_t p[4]={2u,1u,0u,0x55u};epd_transfer_init(&t,frame);start(&t,0u);assert(epd_transfer_handle(&t,p,sizeof(p))==EPD_PROTO_ACK);assert(t.last_result==EPD_RESULT_BAD_SEQUENCE&&!t.active);}
static void test_bad_crc(void){epd_transfer_t t;uint8_t commit=3u;memset(frame,0xA5,sizeof(frame));epd_transfer_init(&t,frame);start(&t,epd_crc32(frame,EPD_FRAME_BYTES)^1u);send_frame(&t);assert(epd_transfer_handle(&t,&commit,1u)==EPD_PROTO_FRAME_READY);assert(!epd_transfer_validate(&t)&&!t.frame_ready&&t.last_result==EPD_RESULT_BAD_CRC);}
static void test_reject_wrong_panel(void){epd_transfer_t t;uint8_t p[15]={1u,1u,0u,0u,0u,0u,1u};epd_transfer_init(&t,frame);p16(&p[2],960u);p16(&p[4],640u);p32(&p[7],EPD_FRAME_BYTES);assert(epd_transfer_handle(&t,p,sizeof(p))==EPD_PROTO_ACK);assert(t.last_result==EPD_RESULT_BAD_FORMAT&&!t.active);}
static void test_abort_dfu(void){epd_transfer_t t;uint8_t a=4u,d=5u;epd_transfer_init(&t,frame);start(&t,0u);assert(epd_transfer_handle(&t,&a,1u)==EPD_PROTO_ACK&&!t.active);assert(epd_transfer_handle(&t,&d,1u)==EPD_PROTO_DFU_REQUEST);}
#ifdef PANEL_MULTI
static void test_tri_frame(void)
{
    epd_transfer_t t;
    uint8_t start_packet[15] = {1, 1, 0, 0, 0, 0, EPD_FORMAT_TRICOLOR_PLANES};
    uint8_t packet[EPD_NUS_MAX_PACKET] = {2};
    uint8_t commit = 3;
    const uint8_t bars[] = {0x11, EPD_FORMAT_TRICOLOR_PLANES};
    epd_transfer_init(&t, frame);
    p16(start_packet + 2, EPD_TRI_WIDTH);
    p16(start_packet + 4, EPD_TRI_HEIGHT);
    p32(start_packet + 7, EPD_TRI_FRAME_BYTES + 1);
    epd_transfer_handle(&t, start_packet, sizeof(start_packet));
    assert(!t.active && t.last_result == EPD_RESULT_BAD_LENGTH);
    p32(start_packet + 7, EPD_TRI_FRAME_BYTES);
    memset(frame, 0, EPD_TRI_FRAME_BYTES);
    p32(start_packet + 11, epd_crc32(frame, EPD_TRI_FRAME_BYTES));
    epd_transfer_handle(&t, start_packet, sizeof(start_packet));
    assert(t.active && t.format == EPD_FORMAT_TRICOLOR_PLANES);
    for (uint32_t off = 0, seq = 0; off < EPD_TRI_FRAME_BYTES; ++seq) {
        uint32_t n = EPD_TRI_FRAME_BYTES - off;
        if (n > 241u) n = 241u;
        p16(packet + 1, (uint16_t)seq);
        epd_transfer_handle(&t, packet, (uint16_t)(n + 3u));
        off += n;
    }
    assert(epd_transfer_handle(&t, &commit, 1) == EPD_PROTO_FRAME_READY);
    assert(epd_transfer_validate(&t));
    epd_transfer_mark_displayed(&t, true);
    assert(epd_transfer_handle(&t, bars, sizeof(bars)) == EPD_PROTO_TEST_REQUEST);
    assert(t.format == EPD_FORMAT_TRICOLOR_PLANES);
    assert(epd_transfer_handle(&t, bars, 1) == EPD_PROTO_ACK && t.last_result == EPD_RESULT_BAD_FORMAT);
    puts("PASS dual panel: tri-color frame, wrong length rejection and explicit test profile");
}
#endif
int main(void){test_success();test_sequence_error();test_bad_crc();test_reject_wrong_panel();test_abort_dfu();puts("PASS V0.5 BLE protocol: 5 tests");
#ifdef PANEL_MULTI
test_tri_frame();
#endif
return 0;}
