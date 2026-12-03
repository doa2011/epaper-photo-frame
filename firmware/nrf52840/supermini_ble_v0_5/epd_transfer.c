/* SPDX-License-Identifier: GPL-3.0-or-later */
#include "epd_transfer.h"
#include <stddef.h>
#include <string.h>
enum { CMD_START=0x01, CMD_DATA=0x02, CMD_COMMIT=0x03, CMD_ABORT=0x04,
       CMD_DFU=0x05, CMD_STATUS=0x10, CMD_COLOR_BARS=0x11 };
static uint16_t r16(const uint8_t *p){return (uint16_t)p[0]|((uint16_t)p[1]<<8);}
static uint32_t r32(const uint8_t *p){return (uint32_t)p[0]|((uint32_t)p[1]<<8)|((uint32_t)p[2]<<16)|((uint32_t)p[3]<<24);}
static void w16(uint8_t*p,uint16_t v){p[0]=(uint8_t)v;p[1]=(uint8_t)(v>>8);}
static void w32(uint8_t*p,uint32_t v){p[0]=(uint8_t)v;p[1]=(uint8_t)(v>>8);p[2]=(uint8_t)(v>>16);p[3]=(uint8_t)(v>>24);}
uint32_t epd_crc32(const uint8_t*d,uint32_t n){
 uint32_t c=0xFFFFFFFFu;if(d==NULL&&n!=0u)return 0u;
 for(uint32_t i=0;i<n;++i){c^=d[i];for(uint8_t b=0;b<8u;++b){uint32_t m=(uint32_t)-(int32_t)(c&1u);c=(c>>1)^(0xEDB88320u&m);}}
 return c^0xFFFFFFFFu;
}
void epd_transfer_init(epd_transfer_t*t,uint8_t*f){if(t==NULL)return;memset(t,0,sizeof(*t));t->frame=f;t->state=EPD_STATE_IDLE;t->last_result=EPD_RESULT_OK;}
void epd_transfer_abort(epd_transfer_t*t){if(t==NULL)return;t->active=false;t->frame_ready=false;t->expected_length=0u;t->expected_crc32=0u;t->received=0u;t->next_sequence=0u;t->state=EPD_STATE_IDLE;t->last_result=EPD_RESULT_OK;}
void epd_transfer_mark_displayed(epd_transfer_t*t,bool ok){if(t==NULL)return;t->active=false;t->frame_ready=false;t->state=ok?EPD_STATE_IDLE:EPD_STATE_ERROR;t->last_result=ok?EPD_RESULT_OK:EPD_RESULT_PANEL_FAILURE;}
bool epd_transfer_validate(epd_transfer_t*t){
 if(t==NULL||t->frame==NULL||!t->frame_ready||t->received!=t->expected_length){if(t!=NULL){t->last_result=EPD_RESULT_BAD_LENGTH;t->state=EPD_STATE_ERROR;}return false;}
 if(epd_crc32(t->frame,t->expected_length)!=t->expected_crc32){t->frame_ready=false;t->last_result=EPD_RESULT_BAD_CRC;t->state=EPD_STATE_ERROR;return false;}
 t->last_result=EPD_RESULT_OK;return true;
}
static epd_proto_event_t fail(epd_transfer_t*t,epd_result_t e){if(t!=NULL){t->active=false;t->frame_ready=false;t->last_result=(uint8_t)e;t->state=EPD_STATE_ERROR;}return EPD_PROTO_ACK;}
epd_proto_event_t epd_transfer_handle(epd_transfer_t*t,const uint8_t*p,uint16_t n){
 if(t==NULL||p==NULL||n==0u)return EPD_PROTO_ACK;
 switch(p[0]){
 case CMD_START:{
  if(n!=15u||t->frame==NULL)return fail(t,EPD_RESULT_BAD_PACKET);
  if(t->active||t->frame_ready)return fail(t,EPD_RESULT_BUSY);
  bool four = p[6] == EPD_FORMAT_2BPP_MSB && r16(&p[2]) == EPD_FRAME_WIDTH && r16(&p[4]) == EPD_FRAME_HEIGHT;
#ifdef PANEL_MULTI
  bool three = p[6] == EPD_FORMAT_TRICOLOR_PLANES && r16(&p[2]) == EPD_TRI_WIDTH && r16(&p[4]) == EPD_TRI_HEIGHT;
#else
  bool three = false;
#endif
  if (p[1] != 1u || (!four && !three)) return fail(t, EPD_RESULT_BAD_FORMAT);
  if (r32(&p[7]) != (three ? EPD_TRI_FRAME_BYTES : EPD_FRAME_BYTES)) return fail(t, EPD_RESULT_BAD_LENGTH);
  t->format = p[6];
  t->expected_length=r32(&p[7]);t->expected_crc32=r32(&p[11]);t->received=0u;t->next_sequence=0u;t->active=true;t->frame_ready=false;t->state=EPD_STATE_RECEIVING;t->last_result=EPD_RESULT_OK;return EPD_PROTO_ACK;
 }
 case CMD_DATA:{
  if(!t->active||t->frame==NULL)return fail(t,EPD_RESULT_BUSY);
  if(n<4u||n>EPD_NUS_MAX_PACKET)return fail(t,EPD_RESULT_BAD_PACKET);
  uint16_t seq=r16(&p[1]);uint16_t payload=(uint16_t)(n-3u);
  if(seq!=t->next_sequence)return fail(t,EPD_RESULT_BAD_SEQUENCE);
  if(t->received+payload>t->expected_length)return fail(t,EPD_RESULT_BAD_LENGTH);
  memcpy(&t->frame[t->received],&p[3],payload);t->received+=payload;t->next_sequence++;t->last_result=EPD_RESULT_OK;
  if((t->next_sequence%EPD_ACK_INTERVAL)==0u||t->received==t->expected_length)return EPD_PROTO_ACK;
  return EPD_PROTO_NO_ACK;
 }
 case CMD_COMMIT:
  if(n!=1u)return fail(t,EPD_RESULT_BAD_PACKET);
  if(!t->active||t->received!=t->expected_length)return fail(t,EPD_RESULT_BAD_LENGTH);
  t->active=false;t->frame_ready=true;t->state=EPD_STATE_FRAME_READY;t->last_result=EPD_RESULT_OK;return EPD_PROTO_FRAME_READY;
 case CMD_ABORT:if(n!=1u)return fail(t,EPD_RESULT_BAD_PACKET);epd_transfer_abort(t);return EPD_PROTO_ACK;
 case CMD_DFU:if(n!=1u)return fail(t,EPD_RESULT_BAD_PACKET);if(t->active||t->frame_ready)return fail(t,EPD_RESULT_BUSY);t->last_result=EPD_RESULT_OK;return EPD_PROTO_DFU_REQUEST;
 case CMD_STATUS:if(n!=1u)return fail(t,EPD_RESULT_BAD_PACKET);return EPD_PROTO_ACK;
 case CMD_COLOR_BARS:
#ifdef PANEL_MULTI
  if (n != 2u || (p[1] != EPD_FORMAT_2BPP_MSB && p[1] != EPD_FORMAT_TRICOLOR_PLANES)) return fail(t, EPD_RESULT_BAD_FORMAT);
#else
  if (n != 1u) return fail(t, EPD_RESULT_BAD_PACKET);
#endif
  if (t->active || t->frame_ready) return fail(t, EPD_RESULT_BUSY);
#ifdef PANEL_MULTI
  t->format = p[1];
#endif
  t->last_result = EPD_RESULT_OK;
  return EPD_PROTO_TEST_REQUEST;
 default:return fail(t,EPD_RESULT_BAD_PACKET);
 }
}
void epd_transfer_status_packet(const epd_transfer_t *t, uint8_t result,
                                uint8_t out[EPD_STATUS_PACKET_LEN])
{
 if (out == NULL)
 {
  return;
 }
 memset(out, 0, EPD_STATUS_PACKET_LEN);
 out[0] = 0x80u;
 out[1] = result;
 if(t==NULL){out[2]=EPD_STATE_ERROR;return;}
 out[2]=t->state;w16(&out[3],t->next_sequence);w32(&out[5],t->received);w32(&out[9],t->expected_length);
}
