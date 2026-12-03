package com.epaper.photoframe;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

@SuppressLint("MissingPermission")
final class FrameLink implements AutoCloseable {
    static final String NAME = "EPaper-PhotoFrame";
    static final String DUAL_NAME = "EPaper-DualFrame";
    static final String DIAG_NAME = "EPaper-270C-Diag";
    private static final UUID SERVICE = uuid("0001"), RX = uuid("0002"), TX = uuid("0003");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final int CONNECTED = 1, MTU = 2, DISCOVERED = 3, SUBSCRIBED = 4, WROTE = 5;
    private record Event(int type, int status) {}

    private final LinkedBlockingQueue<Event> operations = new LinkedBlockingQueue<>();
    private final LinkedBlockingQueue<Frame.Status> statuses = new LinkedBlockingQueue<>();
    private volatile boolean disconnected;
    private volatile int mtu = 23;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rx;

    static BluetoothDevice scan(BluetoothAdapter adapter) throws Exception {
        return scan(adapter, NAME, null, 12);
    }

    static BluetoothDevice scan(BluetoothAdapter adapter, String name, String address, int seconds) throws Exception {
        var scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) throw new IOException("请先打开手机蓝牙");
        var matches = new LinkedBlockingQueue<ScanResult>();
        var failure = new java.util.concurrent.atomic.AtomicInteger();
        var callback = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult result) {
                var record = result.getScanRecord();
                if (record != null && name.equals(record.getDeviceName())) matches.offer(result);
            }
            @Override public void onScanFailed(int error) { failure.set(error); }
        };
        var filter = new ScanFilter.Builder();
        if (address != null) filter.setDeviceAddress(address);
        scanner.startScan(address == null ? List.of() : List.of(filter.build()),
                new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                callback);
        try {
            for (int i = 0; i < seconds; i++) {
                ScanResult match = matches.poll(1, TimeUnit.SECONDS);
                if (match != null) return match.getDevice();
                if (failure.get() != 0) throw new IOException("蓝牙扫描失败 (" + failure.get() + ")");
            }
            throw new IOException("未扫描到 " + name + "，请确认固件、供电和 nRF Connect 连接状态");
        } finally {
            scanner.stopScan(callback);
        }
    }

    void connect(Context context, BluetoothDevice device) throws Exception {
        gatt = device.connectGatt(context, false, callbacks, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) throw new IOException("无法建立蓝牙连接");
        expect(CONNECTED, 12);
        if (gatt.requestMtu(247)) expect(MTU, 8);
        if (!gatt.discoverServices()) throw new IOException("无法读取相框服务");
        expect(DISCOVERED, 8);
        var service = gatt.getService(SERVICE);
        if (service == null) throw new IOException("未找到 V0.5 相框服务");
        rx = service.getCharacteristic(RX);
        var tx = service.getCharacteristic(TX);
        if (rx == null || tx == null) throw new IOException("缺少相框传输特征");
        var descriptor = tx.getDescriptor(CCCD);
        if (descriptor == null || !gatt.setCharacteristicNotification(tx, true)
                || gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                != BluetoothStatusCodes.SUCCESS) {
            throw new IOException("无法订阅相框状态");
        }
        expect(SUBSCRIBED, 8);
    }

    void send(byte[] image, IntConsumer progress) throws Exception {
        write(Frame.start(image));
        awaitStatus(status -> status.state() == 1 && status.received() == 0);
        int step = Frame.payload(mtu);
        for (int offset = 0, seq = 0; offset < image.length; seq++) {
            int count = Math.min(step, image.length - offset);
            write(Frame.data(image, seq, offset, count));
            offset += count;
            if ((seq + 1) % 8 == 0 || offset == image.length) {
                int received = offset, sequence = seq + 1;
                awaitStatus(s -> s.received() == received && s.sequence() == sequence);
                progress.accept(received);
            }
        }
        write(new byte[]{3});
        awaitStatus(status -> status.state() == 2 && status.received() == image.length);
    }

    Frame.Status query() throws Exception {
        write(new byte[]{0x10});
        return awaitStatus(status -> true, false);
    }

    void colorBars() throws Exception {
        write(new byte[]{0x11});
        awaitStatus(status -> true);
    }

    void selectedBars(boolean tri) throws Exception {
        write(new byte[]{0x11, (byte) (tri ? 2 : 1)});
        awaitStatus(status -> true);
    }

    private void write(byte[] value) throws Exception {
        if (gatt.writeCharacteristic(rx, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                != BluetoothStatusCodes.SUCCESS) throw new IOException("蓝牙写入失败");
        expect(WROTE, 5);
    }

    private Frame.Status awaitStatus(Predicate<Frame.Status> check) throws Exception {
        return awaitStatus(check, true);
    }

    private Frame.Status awaitStatus(Predicate<Frame.Status> check, boolean rejectErrors) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (System.nanoTime() < end) {
            Frame.Status status = statuses.poll(200, TimeUnit.MILLISECONDS);
            if (status != null) {
                if (rejectErrors && status.result() != 0) {
                    throw new IOException("相框返回错误 " + status.result());
                }
                if (check.test(status)) return status;
            }
            if (disconnected && statuses.isEmpty()) throw new IOException("相框在确认前断开");
        }
        throw new IOException("等待相框应答超时");
    }

    private void expect(int type, int seconds) throws Exception {
        Event event = operations.poll(seconds, TimeUnit.SECONDS);
        if (event == null) throw new IOException("蓝牙操作超时 (" + type + ")");
        if (event.type() != type || event.status() != BluetoothGatt.GATT_SUCCESS) {
            throw new IOException("蓝牙操作失败 (" + event.status() + ")");
        }
    }

    @Override public void close() {
        if (gatt != null) {
            gatt.disconnect();
            gatt.close();
            gatt = null;
        }
    }

    private static UUID uuid(String part) {
        return UUID.fromString("6e40" + part + "-b5a3-f393-e0a9-e50e24dcca9e");
    }

    private final BluetoothGattCallback callbacks = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            if (state == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                operations.offer(new Event(CONNECTED, status));
            } else if (state == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                disconnected = true;
                operations.offer(new Event(0, status));
            }
        }
        @Override public void onMtuChanged(BluetoothGatt g, int value, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = value;
            operations.offer(new Event(MTU, BluetoothGatt.GATT_SUCCESS));
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            operations.offer(new Event(DISCOVERED, status));
        }
        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            operations.offer(new Event(SUBSCRIBED, status));
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            operations.offer(new Event(WROTE, status));
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            receive(c, value);
        }
        @SuppressWarnings("deprecation")
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            receive(c, c.getValue());
        }
        private void receive(BluetoothGattCharacteristic characteristic, byte[] bytes) {
            if (!TX.equals(characteristic.getUuid()) || bytes == null) return;
            Frame.Status status = Frame.Status.parse(bytes);
            if (status != null) statuses.offer(status);
        }
    };
}
