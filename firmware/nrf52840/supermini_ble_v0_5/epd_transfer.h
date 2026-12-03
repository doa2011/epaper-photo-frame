/* SPDX-License-Identifier: GPL-3.0-or-later */
#ifndef EPD_TRANSFER_H
#define EPD_TRANSFER_H
#include <stdbool.h>
#include <stdint.h>
#define EPD_FRAME_WIDTH 800u
#define EPD_FRAME_HEIGHT 480u
#define EPD_FRAME_BYTES 96000u
#define EPD_FORMAT_2BPP_MSB 1u
#define EPD_FORMAT_TRICOLOR_PLANES 2u
#define EPD_TRI_WIDTH 176u
#define EPD_TRI_HEIGHT 264u
#define EPD_TRI_PLANE_BYTES (EPD_TRI_WIDTH * EPD_TRI_HEIGHT / 8u)
#define EPD_TRI_FRAME_BYTES (2u * EPD_TRI_PLANE_BYTES)
#define EPD_NUS_MAX_PACKET 244u
#define EPD_ACK_INTERVAL 8u
#define EPD_STATUS_PACKET_LEN 13u
typedef enum {
 EPD_RESULT_OK=0, EPD_RESULT_BAD_PACKET=1, EPD_RESULT_BUSY=2,
 EPD_RESULT_BAD_SEQUENCE=3, EPD_RESULT_BAD_LENGTH=4, EPD_RESULT_BAD_CRC=5,
 EPD_RESULT_BAD_FORMAT=6, EPD_RESULT_PANEL_FAILURE=7
} epd_result_t;
typedef enum {
 EPD_STATE_IDLE=0, EPD_STATE_RECEIVING=1, EPD_STATE_FRAME_READY=2,
 EPD_STATE_ERROR=3, EPD_STATE_REFRESHING=4
} epd_state_t;
typedef enum {
 EPD_PROTO_NO_ACK=0, EPD_PROTO_ACK, EPD_PROTO_FRAME_READY,
 EPD_PROTO_DFU_REQUEST, EPD_PROTO_TEST_REQUEST
} epd_proto_event_t;
typedef struct {
 uint8_t *frame;
 uint32_t expected_length, expected_crc32, received;
 uint16_t next_sequence;
 uint8_t state, last_result, format;
 bool active, frame_ready;
} epd_transfer_t;
void epd_transfer_init(epd_transfer_t *transfer, uint8_t *frame);
void epd_transfer_abort(epd_transfer_t *transfer);
void epd_transfer_mark_displayed(epd_transfer_t *transfer, bool success);
bool epd_transfer_validate(epd_transfer_t *transfer);
epd_proto_event_t epd_transfer_handle(epd_transfer_t *transfer,
                                      const uint8_t *packet, uint16_t length);
void epd_transfer_status_packet(const epd_transfer_t *transfer, uint8_t last_result,
                                uint8_t output[EPD_STATUS_PACKET_LEN]);
uint32_t epd_crc32(const uint8_t *data, uint32_t length);
#endif
