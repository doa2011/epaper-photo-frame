/* SPDX-License-Identifier: GPL-3.0-or-later */
#include <stdbool.h>
#include <stdint.h>
#include <string.h>
#include "app_error.h"
#include "app_scheduler.h"
#include "ble.h"
#include "ble_advdata.h"
#include "ble_advertising.h"
#include "ble_hci.h"
#include "ble_nus.h"
#include "nrf.h"
#include "nrf_ble_gatt.h"
#include "nrf_delay.h"
#include "nrf_gpio.h"
#include "nrf_sdh.h"
#include "nrf_sdh_ble.h"
#include "nrf_soc.h"
#include "epd_transfer.h"
#include "panel.h"
#define APP_BLE_CONN_CFG_TAG 1u
#define APP_BLE_OBSERVER_PRIO 3u
#ifdef PANEL_270C_DIAG
#define DEVICE_NAME "EPaper-270C-Diag"
#define DIAG_TAG "270C"
#elif defined(PANEL_397_DIAG)
#define DEVICE_NAME "EPaper-397-Diag"
#define DIAG_TAG "397F"
#elif defined(PANEL_MULTI)
#define DEVICE_NAME "EPaper-DualFrame"
#else
#define DEVICE_NAME "EPaper-PhotoFrame"
#endif

#ifdef DIAG_TAG
static uint8_t diag_stage = 1u;
static uint8_t diag_steps, diag_busy_low;
static uint8_t diag_run;
#endif
#define APP_ADV_INTERVAL 64u
#define MIN_CONN_INTERVAL MSEC_TO_UNITS(15,UNIT_1_25_MS)
#define MAX_CONN_INTERVAL MSEC_TO_UNITS(45,UNIT_1_25_MS)
#define SLAVE_LATENCY 0u
#define CONN_SUP_TIMEOUT MSEC_TO_UNITS(4000,UNIT_10_MS)
#define PIN_TRIGGER 29u
#define PIN_UART_TX 43u
#define PIN_LED_RED 26u
#define PIN_LED_GREEN 30u
#define PIN_LED_BLUE 6u
#define GPREGRET_OTA_MAGIC 0xA8u
#define BOOT_DFU_HOLD_MS 3000u
BLE_NUS_DEF(m_nus,NRF_SDH_BLE_TOTAL_LINK_COUNT);
NRF_BLE_GATT_DEF(m_gatt);
BLE_ADVERTISING_DEF(m_advertising);
static uint16_t m_conn_handle=BLE_CONN_HANDLE_INVALID;
static bool m_notify_enabled,m_status_pending,m_display_pending,m_test_pending,m_dfu_pending,m_disconnect_requested,m_adv_on;
static uint8_t m_frame[EPD_FRAME_BYTES];
static epd_transfer_t m_transfer;
static uint8_t m_status_packet[EPD_STATUS_PACKET_LEN];
static bool m_frame_validated;
#ifdef PANEL_MULTI
static uint8_t last_panel_stage;
static bool m_status_is_query;
#endif
#ifndef PANEL_MULTI
static bool m_button_latched;
#endif

static ble_uuid_t m_adv_uuids[]={{BLE_UUID_NUS_SERVICE,BLE_UUID_TYPE_VENDOR_BEGIN}};
static void ble_evt_handler(ble_evt_t const *event,void *context);
NRF_SDH_BLE_OBSERVER(m_ble_observer,APP_BLE_OBSERVER_PRIO,ble_evt_handler,NULL);
static void uart_putc(uint8_t v){nrf_gpio_pin_clear(PIN_UART_TX);nrf_delay_us(104u);for(uint8_t i=0;i<8u;++i){nrf_gpio_pin_write(PIN_UART_TX,(v&1u)!=0u);nrf_delay_us(104u);v>>=1;}nrf_gpio_pin_set(PIN_UART_TX);nrf_delay_us(104u);}
static void uart_puts(const char*s){while(*s!='\0')uart_putc((uint8_t)*s++);}
static void uart_hex(uint32_t value, unsigned digits)
{
    static const char hex[] = "0123456789ABCDEF";
    while (digits > 0u)
    {
        --digits;
        uart_putc((uint8_t)hex[(value >> (digits * 4u)) & 0xfu]);
    }
}

void report(uint32_t stage)
{
#ifdef DIAG_TAG
    if (stage == 2u)
    {
        ++diag_run;
        diag_steps = 0u;
        diag_busy_low = 0u;
    }
    diag_stage = (uint8_t)stage;
    if (stage < 8u)
    {
        diag_steps |= (uint8_t)(1u << stage);
        if (busy_low()) diag_busy_low |= (uint8_t)(1u << stage);
    }
#endif
#ifdef PANEL_MULTI
    last_panel_stage = (uint8_t)stage;
#endif
    uart_puts("EPD stage 0x");
    uart_hex(stage, 2u);
    uart_puts("\r\n");
}

static void led_rgb(bool r, bool g, bool b);

void app_error_fault_handler(uint32_t id, uint32_t pc, uint32_t info)
{
    uart_puts("FAULT id=0x");
    uart_hex(id, 8u);
    uart_puts(" pc=0x");
    uart_hex(pc, 8u);
    if (id == NRF_FAULT_ID_SDK_ERROR && info != 0u)
    {
        const error_info_t *error = (const error_info_t *)info;
        uart_puts(" code=0x");
        uart_hex(error->err_code, 8u);
        uart_puts(" line=0x");
        uart_hex(error->line_num, 4u);
    }
    uart_puts("\r\n");
    for (;;)
    {
        led_rgb(true, false, false);
        nrf_delay_ms(160u);
        led_rgb(false, false, false);
        nrf_delay_ms(160u);
        led_rgb(true, false, false);
        nrf_delay_ms(160u);
        led_rgb(false, false, false);
        nrf_delay_ms(700u);
    }
}

static void uart_init(void){nrf_gpio_cfg_output(PIN_UART_TX);nrf_gpio_pin_set(PIN_UART_TX);}
static void led_rgb(bool r,bool g,bool b){nrf_gpio_pin_write(PIN_LED_RED,r?0u:1u);nrf_gpio_pin_write(PIN_LED_GREEN,g?0u:1u);nrf_gpio_pin_write(PIN_LED_BLUE,b?0u:1u);}
static void led_init(void){nrf_gpio_cfg_output(PIN_LED_RED);nrf_gpio_cfg_output(PIN_LED_GREEN);nrf_gpio_cfg_output(PIN_LED_BLUE);led_rgb(false,false,false);}
static void led_update(void)
{
    if (m_display_pending || m_test_pending) led_rgb(true, false, true);
    else if (m_transfer.active) led_rgb(true, true, false);
    else if (m_conn_handle != BLE_CONN_HANDLE_INVALID) led_rgb(false, true, false);
    else if (m_adv_on) led_rgb(false, false, true);
}

static void led_result(bool success)
{
    led_rgb(!success, success, false);
    nrf_delay_ms(600u);
}

static void ota_reset(void)
{
    led_rgb(false, true, true);
    uart_puts("DFU: GPREGRET 0xA8, reset to factory bootloader\r\n");
    if (nrf_sdh_is_enabled())
    {
        APP_ERROR_CHECK(sd_power_gpregret_clr(0u, 0xffu));
        APP_ERROR_CHECK(sd_power_gpregret_set(0u, GPREGRET_OTA_MAGIC));
    }
    else
    {
        NRF_POWER->GPREGRET = GPREGRET_OTA_MAGIC;
    }
    __DSB();
    NVIC_SystemReset();
}

static void bootloader_request_check(void){if(nrf_gpio_pin_read(PIN_TRIGGER)==0u){for(uint32_t elapsed=0u;elapsed<BOOT_DFU_HOLD_MS;elapsed+=10u){if(nrf_gpio_pin_read(PIN_TRIGGER)!=0u)return;nrf_delay_ms(10u);}ota_reset();}}
static void gap_params_init(void){ble_gap_conn_sec_mode_t sec;ble_gap_conn_params_t params;BLE_GAP_CONN_SEC_MODE_SET_OPEN(&sec);APP_ERROR_CHECK(sd_ble_gap_device_name_set(&sec,(const uint8_t*)DEVICE_NAME,(uint16_t)strlen(DEVICE_NAME)));memset(&params,0,sizeof(params));params.min_conn_interval=MIN_CONN_INTERVAL;params.max_conn_interval=MAX_CONN_INTERVAL;params.slave_latency=SLAVE_LATENCY;params.conn_sup_timeout=CONN_SUP_TIMEOUT;APP_ERROR_CHECK(sd_ble_gap_ppcp_set(&params));}
static void ble_stack_init(void){uint32_t ram_start=0u;APP_ERROR_CHECK(nrf_sdh_enable_request());APP_ERROR_CHECK(nrf_sdh_ble_default_cfg_set(APP_BLE_CONN_CFG_TAG,&ram_start));APP_ERROR_CHECK(nrf_sdh_ble_enable(&ram_start));}
static void gatt_evt_handler(nrf_ble_gatt_t*gatt,nrf_ble_gatt_evt_t const*event){(void)gatt;if(event->evt_id==NRF_BLE_GATT_EVT_ATT_MTU_UPDATED)uart_puts("BLE MTU updated\r\n");}
static void gatt_init(void){APP_ERROR_CHECK(nrf_ble_gatt_init(&m_gatt,gatt_evt_handler));APP_ERROR_CHECK(nrf_ble_gatt_att_mtu_periph_set(&m_gatt,NRF_SDH_BLE_GATT_MAX_MTU_SIZE));}
static void nus_data_handler(ble_nus_evt_t *event)
{
    if (event->type == BLE_NUS_EVT_COMM_STARTED)
    {
        m_notify_enabled = true;
        return;
    }
    if (event->type == BLE_NUS_EVT_COMM_STOPPED)
    {
        m_notify_enabled = false;
        return;
    }
    if (event->type != BLE_NUS_EVT_RX_DATA)
    {
        return;
    }

    const uint8_t *data = event->params.rx_data.p_data;
    uint16_t length = event->params.rx_data.length;
#ifdef DIAG_TAG
    if (length != 1u || (data[0] != 0x10u && data[0] != 0x11u)) return;
#endif
    /* Keep the committed buffer and its CRC result stable until refresh. */
    if (m_display_pending || m_test_pending || m_dfu_pending)
    {
        if (length == 1u && data[0] == 0x10u)
        {
            m_status_pending = true;
        }
        return;
    }

#ifdef PANEL_MULTI
    m_status_is_query = length == 1u && data[0] == 0x10u;
#endif
    switch (epd_transfer_handle(&m_transfer, data, length))
    {
        case EPD_PROTO_FRAME_READY:
            m_display_pending = true;
            m_frame_validated = false;
            break;
        case EPD_PROTO_DFU_REQUEST:
            m_dfu_pending = true;
            break;
        case EPD_PROTO_TEST_REQUEST:
            m_test_pending = true;
            break;
        case EPD_PROTO_NO_ACK:
            return;
        default:
            break;
    }
    m_status_pending = true;
}
static void services_init(void){ble_nus_init_t init;memset(&init,0,sizeof(init));init.data_handler=nus_data_handler;APP_ERROR_CHECK(ble_nus_init(&m_nus,&init));}
static void on_adv_evt(ble_adv_evt_t event){if(event==BLE_ADV_EVT_FAST)m_adv_on=true;else if(event==BLE_ADV_EVT_IDLE)m_adv_on=false;}
static void advertising_init(void){ble_advertising_init_t init;memset(&init,0,sizeof(init));init.advdata.name_type=BLE_ADVDATA_FULL_NAME;init.advdata.include_appearance=false;init.advdata.flags=BLE_GAP_ADV_FLAGS_LE_ONLY_GENERAL_DISC_MODE;init.srdata.uuids_complete.p_uuids=m_adv_uuids;init.srdata.uuids_complete.uuid_cnt=(uint8_t)(sizeof(m_adv_uuids)/sizeof(m_adv_uuids[0]));init.config.ble_adv_on_disconnect_disabled=true;init.config.ble_adv_fast_enabled=true;init.config.ble_adv_fast_interval=APP_ADV_INTERVAL;init.config.ble_adv_fast_timeout=0u;init.evt_handler=on_adv_evt;APP_ERROR_CHECK(ble_advertising_init(&m_advertising,&init));ble_advertising_conn_cfg_tag_set(&m_advertising,APP_BLE_CONN_CFG_TAG);}
static void status_notify(void)
{
    uint16_t length = EPD_STATUS_PACKET_LEN;
    if (!m_status_pending || !m_notify_enabled || m_conn_handle == BLE_CONN_HANDLE_INVALID) return;
    epd_transfer_status_packet(&m_transfer, m_transfer.last_result, m_status_packet);
#ifdef PANEL_MULTI
    if (m_status_is_query && !m_transfer.active && !m_display_pending && !m_test_pending) {
        m_status_packet[3] = last_panel_stage;
        m_status_packet[4] = 0u;
    }
#endif
#ifdef DIAG_TAG
    /* 0x80 envelope: sequence=stage/run, received=BUSY telemetry, total=tag. */
    m_status_packet[1] = diag_stage >= 0xe0u && !m_test_pending ? EPD_RESULT_PANEL_FAILURE : EPD_RESULT_OK;
    m_status_packet[3] = diag_stage;
    m_status_packet[4] = diag_run;
    m_status_packet[5] = diag_steps;
    m_status_packet[6] = diag_busy_low;
    m_status_packet[7] = busy_low();
    m_status_packet[8] = m_test_pending;
    memcpy(m_status_packet + 9, DIAG_TAG, 4);
#endif
    uint32_t result = ble_nus_data_send(&m_nus, m_status_packet, &length, m_conn_handle);
    if (result != NRF_ERROR_RESOURCES) m_status_pending = false;
}
static void ble_evt_handler(ble_evt_t const*event,void*context){(void)context;switch(event->header.evt_id){case BLE_GAP_EVT_CONNECTED:m_adv_on=false;m_conn_handle=event->evt.gap_evt.conn_handle;m_notify_enabled=false;m_status_pending=false;m_disconnect_requested=false;uart_puts("BLE connected\r\n");break;case BLE_GAP_EVT_DISCONNECTED:m_conn_handle=BLE_CONN_HANDLE_INVALID;m_notify_enabled=false;m_disconnect_requested=false;if(m_transfer.active)epd_transfer_abort(&m_transfer);uart_puts("BLE disconnected\r\n");break;case BLE_GAP_EVT_SEC_PARAMS_REQUEST:APP_ERROR_CHECK(sd_ble_gap_sec_params_reply(m_conn_handle,BLE_GAP_SEC_STATUS_PAIRING_NOT_SUPP,NULL,NULL));break;case BLE_GATTS_EVT_SYS_ATTR_MISSING:APP_ERROR_CHECK(sd_ble_gatts_sys_attr_set(m_conn_handle,NULL,0u,0u));break;case BLE_GAP_EVT_PHY_UPDATE_REQUEST:{ble_gap_phys_t phys={BLE_GAP_PHY_AUTO,BLE_GAP_PHY_AUTO};APP_ERROR_CHECK(sd_ble_gap_phy_update(event->evt.gap_evt.conn_handle,&phys));}break;case BLE_GATTS_EVT_TIMEOUT:case BLE_GATTC_EVT_TIMEOUT:APP_ERROR_CHECK(sd_ble_gap_disconnect(m_conn_handle,BLE_HCI_REMOTE_USER_TERMINATED_CONNECTION));break;default:break;}}
#ifndef PANEL_MULTI
static void button_poll(void){bool pressed=nrf_gpio_pin_read(PIN_TRIGGER)==0u;if(!pressed)m_button_latched=false;else if(!m_button_latched){m_button_latched=true;if(!m_transfer.active&&!m_display_pending&&!m_dfu_pending)m_test_pending=true;}}
#endif
static uint32_t refresh_selected_panel(const uint8_t *frame)
{
#ifdef PANEL_MULTI
    if (m_transfer.format == EPD_FORMAT_TRICOLOR_PLANES) return panel_refresh_270c(frame);
#endif
    return frame == NULL ? panel_test() : panel_refresh_frame(frame);
}
static void process_display_request(void){if(m_display_pending&&!m_frame_validated){if(!epd_transfer_validate(&m_transfer)){m_display_pending=false;m_status_pending=true;return;}m_frame_validated=true;m_status_pending=true;}if(m_conn_handle!=BLE_CONN_HANDLE_INVALID){if(m_status_pending&&m_notify_enabled){status_notify();if(m_status_pending)return;nrf_delay_ms(120u);}if(!m_disconnect_requested){uint32_t err=sd_ble_gap_disconnect(m_conn_handle,BLE_HCI_REMOTE_USER_TERMINATED_CONNECTION);if(err==NRF_SUCCESS)m_disconnect_requested=true;}return;}if(m_adv_on){(void)sd_ble_gap_adv_stop(m_advertising.adv_handle);m_adv_on=false;}if(m_display_pending){m_transfer.state=EPD_STATE_REFRESHING;uart_puts("Image CRC verified; refreshing selected panel\r\n");led_rgb(true,false,true);uint32_t result=refresh_selected_panel(m_frame);report(result);epd_transfer_mark_displayed(&m_transfer,result==7u);led_result(result==7u);m_display_pending=false;m_frame_validated=false;}else if(m_test_pending){uart_puts("Running panel bar test\r\n");led_rgb(true,false,true);uint32_t result=refresh_selected_panel(NULL);report(result);epd_transfer_mark_displayed(&m_transfer,result==7u);led_result(result==7u);m_test_pending=false;}m_disconnect_requested=false;APP_ERROR_CHECK(ble_advertising_start(&m_advertising,BLE_ADV_MODE_FAST));m_adv_on=true;}
void assert_nrf_callback(uint16_t line,const uint8_t*file){(void)line;(void)file;app_error_fault_handler(NRF_FAULT_ID_SDK_ASSERT,0u,0u);}
int main(void)
{
    led_init();
    led_rgb(true, false, false);
    nrf_delay_ms(180u);
    led_rgb(false, true, false);
    nrf_delay_ms(180u);
    led_rgb(false, false, true);
    nrf_delay_ms(180u);
    led_rgb(true, true, false);
    uart_init();
    nrf_gpio_cfg_input(PIN_TRIGGER, NRF_GPIO_PIN_PULLUP);
#ifndef PANEL_MULTI
    m_button_latched = nrf_gpio_pin_read(PIN_TRIGGER) == 0u;
#endif
    uart_puts("\r\nE-Paper PhotoFrame V0.5 boot\r\n");
    bootloader_request_check();
    panel_bus_init();
    epd_transfer_init(&m_transfer, m_frame);
    APP_SCHED_INIT(0, 16);
    ble_stack_init();
    gap_params_init();
    gatt_init();
    services_init();
    advertising_init();
    APP_ERROR_CHECK(ble_advertising_start(&m_advertising, BLE_ADV_MODE_FAST));
    led_update();
    uart_puts("READY: BLE " DEVICE_NAME "\r\n");

    for (;;)
    {
        app_sched_execute();
        if (m_dfu_pending)
        {
            status_notify();
            nrf_delay_ms(180u);
            ota_reset();
        }
#ifndef PANEL_MULTI
        button_poll();
#endif
        if (m_display_pending || m_test_pending)
        {
            process_display_request();
        }
        else if (m_conn_handle == BLE_CONN_HANDLE_INVALID && !m_adv_on)
        {
            APP_ERROR_CHECK(ble_advertising_start(&m_advertising, BLE_ADV_MODE_FAST));
        }
        status_notify();
        led_update();
        nrf_delay_ms(10u);
        __WFE();
    }
}
