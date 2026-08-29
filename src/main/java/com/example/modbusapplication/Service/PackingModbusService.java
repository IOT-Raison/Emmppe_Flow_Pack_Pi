package com.example.modbusapplication.Service;

import com.example.modbusapplication.Model.FileLock;
import com.example.modbusapplication.Model.ModbusRecord;
import com.example.modbusapplication.Model.SystemConfig;
import com.google.protobuf.ByteString;
import com.ghgande.j2mod.modbus.io.ModbusTCPTransaction;
import com.ghgande.j2mod.modbus.msg.ReadMultipleRegistersRequest;
import com.ghgande.j2mod.modbus.msg.ReadMultipleRegistersResponse;
import com.ghgande.j2mod.modbus.net.TCPMasterConnection;
import org.springframework.stereotype.Service;
import java.io.*;
import java.net.InetAddress;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
public class PackingModbusService {

    private String plcIp;
    private int plcPort;
    private String deviceId;

    private final String filePath = "packing-buffer.txt";
    private TCPMasterConnection connection;
    private double lastAccumulatedWeight = 0;
    private String currentBatchId = null;

    private long lastBagCount = -1;

    public PackingModbusService() {
        loadConfig();
    }

    private void loadConfig() {
        try {
            SystemConfig config =
                    new SystemConfigService().readFromFile();
                     System.out.println("Packing service started:)");

            plcIp = config.getIpAddress_plc();
            plcPort = Integer.parseInt(config.getPort_plc());
            deviceId = config.getDeviceId();

            System.out.println("Packing PLC IP: " + plcIp);
            System.out.println("device id:"+ deviceId);

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /* ================= Persistent Connection ================= */

    private synchronized void ensureConnection() throws Exception {

        if (connection != null && connection.isConnected()) {
            return;
        }

        InetAddress address = InetAddress.getByName(plcIp);
        connection = new TCPMasterConnection(address);
        connection.setPort(plcPort);
        connection.setTimeout(5000);
        connection.connect();

        System.out.println("Packing PLC Connected.");
    }

    private void resetConnection() {
        try {
            if (connection != null) connection.close();
        } catch (Exception ignored) {}
        connection = null;
    }

    /* ================= MAIN METHOD ================= */

    public void checkBagCountAndWrite() {

        try {

            int[] r = readPackingRegisters();
            if (r.length == 0) return;

            long currentBagCount = r[16];   // 40026

            if (lastBagCount == -1) {
                lastBagCount = currentBagCount;
                return;
            }

            // if (currentBagCount != lastBagCount) {

            //     System.out.println("Bag count changed → Writing data");

            //     writePackingData(r);
            //     lastBagCount = currentBagCount;
            // }

        long totalAccumulatedWeight = ((long) r[5] << 16) | (r[6] & 0xFFFFL);

        double currentAccumulatedWeight = totalAccumulatedWeight / 100.0;

        boolean batchEndDetected = (lastAccumulatedWeight > 0 && currentAccumulatedWeight == 0);

            if (currentBagCount != lastBagCount || batchEndDetected) {

                System.out.println("Bag change OR batch end → Writing data");

                writePackingData(r);
                lastBagCount = currentBagCount;
            }

        } catch (Exception e) {
            System.err.println("Packing Error: " + e.getMessage());
            resetConnection();
        }
    }

    /* ================= READ REGISTERS ================= */

    private int[] readPackingRegisters() throws Exception {

        ensureConnection();

        ReadMultipleRegistersRequest request =
                new ReadMultipleRegistersRequest(9, 118);  // CORRECT
        request.setUnitID(1);

        ModbusTCPTransaction tx =
                new ModbusTCPTransaction(connection);
        tx.setRequest(request);
        tx.execute();

        ReadMultipleRegistersResponse response =
                (ReadMultipleRegistersResponse) tx.getResponse();

        int[] values = new int[response.getWordCount()];

        for (int i = 0; i < response.getWordCount(); i++) {
            values[i] = response.getRegister(i).getValue();
        }

        return values;
    }

    /* ================= WRITE DATA ================= */

private void writePackingData(int[] r) throws Exception {

    List<ModbusRecord> list = new ArrayList<>();



    String time = LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

    // Index mapping (start = 40010)

    int statusWord = r[0];     // 40010
    boolean machineRun = (statusWord & 1) != 0;
    boolean bagLocked = (statusWord & (1 << 3)) != 0;

    boolean scaleADischarge = (r[2] & (1 << 6)) != 0;  // 40012
    boolean scaleBDischarge = (r[4] & (1 << 6)) != 0;  // 40013

    long totalAccumulatedWeight = ((long) r[5] << 16) | (r[6] & 0xFFFFL);
    double accumulatedWeight = totalAccumulatedWeight / 100.0;

    long cumulativeBags = r[16];  // 40026 only
    double scaleAPrevWeight = r[18] / 100.0;
    double scaleBPrevWeight = r[20] / 100.0;

    double scaleASetWeight = r[114] / 100.0;
    double scaleBSetWeight = r[116] / 100.0;

    /* ---------- BATCH START DETECTION ---------- */
    if (lastAccumulatedWeight == 0 && accumulatedWeight > 0) {
        currentBatchId = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyMMddHHmm"));
        System.out.println("New batch started: " + currentBatchId);
    }

    /* ---------- BATCH END DETECTION ---------- */
    boolean batchEnd = false;

    if (lastAccumulatedWeight > 0 && accumulatedWeight == 0) {
        batchEnd = true;
        System.out.println("Batch ended: " + currentBatchId);
    }

    lastAccumulatedWeight = accumulatedWeight;

    /* ---------- RECORD LIST ---------- */

    list.add(new ModbusRecord("datetime", time));
    list.add(new ModbusRecord("deviceId", deviceId));
    list.add(new ModbusRecord("batchId",
        currentBatchId == null ? "" : currentBatchId));
    list.add(new ModbusRecord("machineRun", String.valueOf(machineRun)));
    list.add(new ModbusRecord("bagLocked", String.valueOf(bagLocked)));
    list.add(new ModbusRecord("scaleADischarge", String.valueOf(scaleADischarge)));
    list.add(new ModbusRecord("scaleBDischarge", String.valueOf(scaleBDischarge)));
    list.add(new ModbusRecord("accumulatedWeight", String.valueOf(accumulatedWeight)));
    list.add(new ModbusRecord("bagCount", String.valueOf(cumulativeBags)));
    list.add(new ModbusRecord("scaleAPrevWeight", String.valueOf(scaleAPrevWeight)));
    list.add(new ModbusRecord("scaleBPrevWeight", String.valueOf(scaleBPrevWeight)));
    list.add(new ModbusRecord("scaleASetWeight", String.valueOf(scaleASetWeight)));
    list.add(new ModbusRecord("scaleBSetWeight", String.valueOf(scaleBSetWeight)));
    list.add(new ModbusRecord("batchEnd", String.valueOf(batchEnd)));

    ByteString byteString = toByteString(list);

    synchronized (FileLock.LOCK) {
        try (BufferedWriter writer =
                     new BufferedWriter(new FileWriter(filePath, true))) {

            writer.write(Base64.getEncoder()
                    .encodeToString(byteString.toByteArray()));
            writer.newLine();
        }
    }

    System.out.println("Packing data written successfully.");

    if (batchEnd) {
    currentBatchId = null;
}
}

    // private long combine32(int low, int high) {
    //     return ((long) high << 16) | (low & 0xFFFFL);
    // }

    public static ByteString toByteString(List<ModbusRecord> list)
            throws IOException {

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(bos)) {
            oos.writeObject(list);
        }
        return ByteString.copyFrom(bos.toByteArray());
    }

    public synchronized void stop() {

    try {

        if (connection != null &&
                connection.isConnected()) {

            System.out.println(
                    "Closing Packing PLC connection..."
            );

            connection.close();
        }

    } catch (Exception e) {

        System.err.println(
                "Error closing Packing PLC connection: "
                        + e.getMessage()
        );

    } finally {

        connection = null;
    }
}
}