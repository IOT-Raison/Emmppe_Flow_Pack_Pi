package com.example.modbusapplication.Service;

import com.example.modbusapplication.Model.FileLock;
import com.example.modbusapplication.Model.ModbusRecord;
import com.example.modbusapplication.Model.SystemConfig;
import com.ghgande.j2mod.modbus.io.ModbusTCPTransaction;
import com.ghgande.j2mod.modbus.msg.ReadMultipleRegistersRequest;
import com.ghgande.j2mod.modbus.msg.ReadMultipleRegistersResponse;
import com.ghgande.j2mod.modbus.net.TCPMasterConnection;
import com.google.protobuf.ByteString;
import org.springframework.stereotype.Service;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;

import java.io.*;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Service
public class ModbusService {

    private String plcIp;
    private int plcPort;
    private String deviceId;
    private final String filePath = "modbus-buffer.txt";
    int m = 10;
    private int lastWrittenMinute = -1;
    private int lastTotalWeight = -1;
    private boolean ledOn = false;
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
    private ScheduledFuture<?> ledOffTask = null;
    private int lastResetFlag = 0;
    private boolean firstRead = true;


    public ModbusService() {
        loadConfig();
        turnLedOff();
    }

    private void loadConfig() {
        System.out.println("entered loadConfig");
        try {
            SystemConfigService systemConfigService = new SystemConfigService();
            SystemConfig systemConfig = systemConfigService.readFromFile();
            plcIp = systemConfig.getIpAddress_plc();
            plcPort = Integer.parseInt(systemConfig.getPort_plc());
            System.out.println("Loaded Config - IP: " + plcIp + ", Port: " + plcPort);
        } catch (Exception e) {
            System.err.println("Error loading config: " + e.getMessage());
            e.printStackTrace();
            turnLedOff();
        }
    }

    private void turnLedOn() {
        if (!ledOn) {
            try {
                System.out.println("Attempting to turn LED ON");
                Process process = Runtime.getRuntime().exec(new String[]{"/home/raison /control_led.sh", "1"});
                int exitCode = process.waitFor();
                if (exitCode == 0) {
                    System.out.println("LED turned ON successfully");
                    ledOn = true;
                } else {
                    System.err.println("Failed to turn ON LED: control_led.sh exited with code " + exitCode);
                }
            } catch (IOException | InterruptedException e) {
                System.err.println("Failed to turn ON LED: " + e.getMessage());
                e.printStackTrace();
            }
        } else {
            System.out.println("LED already ON, skipping command");
        }
    }

    private void turnLedOff() {
        if (ledOn) {
            try {
                System.out.println("Attempting to turn LED OFF");
                Process process = Runtime.getRuntime().exec(new String[]{"/home/raison/control_led.sh", "0"});
                int exitCode = process.waitFor();
                if (exitCode == 0) {
                    System.out.println("LED turned OFF successfully");
                    ledOn = false;
                } else {
                    System.err.println("Failed to turn OFF LED: control_led.sh exited with code " + exitCode);
                }
            } catch (IOException | InterruptedException e) {
                System.err.println("Failed to turn OFF LED: " + e.getMessage());
                e.printStackTrace();
            }
        } else {
            System.out.println("LED already OFF, skipping command");
        }
    }

    @EventListener(ContextClosedEvent.class)
    public void onApplicationShutdown() {
        System.out.println("Application shutting down");
        if (ledOffTask != null) {
            ledOffTask.cancel(false);
        }
        turnLedOff();
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
        System.out.println("Application shutdown complete, LED turned OFF");
    }

    // DEFAULT call (no batch start)
public void readModbusRegisters() {
    readModbusRegisters( false);
}

    public void readModbusRegisters(boolean batchEnd) {
        SystemConfigService systemConfigService = new SystemConfigService();
        SystemConfig systemConfig = systemConfigService.readFromFile();

        Boolean siloEnabled =
        systemConfig.isSiloEnabled();

        Integer activeSiloCount =
        systemConfig.getActiveSiloCount();
        TCPMasterConnection connection = null;

        while (true) {
            try {
                System.out.println("Trying to connect to PLC at IP: " + plcIp + ", Port: " + plcPort);
                connection = createConnection(plcIp);
                connection.connect();

                if (!connection.isConnected()) {
                    System.err.println("Initial connection failed, reloading config...");
                    loadConfig();
                    connection = createConnection(plcIp);
                    connection.connect();
                }

                if (!connection.isConnected()) {
                    throw new IOException("Unable to connect to PLC at IP: " + plcIp);
                }

                System.out.println("Connected to PLC at IP: " + plcIp);

                int startOffset = 400;
                int count = 65;

                ReadMultipleRegistersRequest request = new ReadMultipleRegistersRequest(startOffset, count);
                request.setUnitID(1);

                ModbusTCPTransaction transaction = new ModbusTCPTransaction(connection);
                transaction.setRequest(request);
                transaction.execute();

                ReadMultipleRegistersResponse response = (ReadMultipleRegistersResponse) transaction.getResponse();

                List<Integer> registerValues = new ArrayList<>();
                for (int i = 0; i < response.getWordCount(); i++) {
                    registerValues.add(response.getRegister(i).getValue());
                }

                    for (int i = 0; i < response.getWordCount(); i++) {
                    int value = response.getRegister(i).getValue();
                    int actualAddress = 40000 + startOffset + i;
                    System.out.println("Register[" + actualAddress + "] = " + value);
                }

                if (registerValues.isEmpty()) {
                    throw new IOException("No values read from PLC");
                }

                // // Extract and add registers 40408 and 40409
                //  int scaleFactor = 100;
                // int register408Value = registerValues.get(8)/ scaleFactor; // Register 40408
                // int register409Value = registerValues.get(9)/ scaleFactor; // Register 40409
                // int totalWeight = register408Value + register409Value;

                // // Print only the total weight
                // System.out.println("Total Weight (408 + 409) = " + totalWeight);

                for (int i = 0; i < response.getWordCount(); i++) {
                    int value = registerValues.get(i);
                    int actualAddress = 40000 + startOffset + i;
                    System.out.println("Register[" + actualAddress + "] = " + value);
                }

                byte[] byteArray = new byte[12];
                int index = 0;
                for (int i = 16; i <= 20;i++) {
                    int value = registerValues.get(i);
                    byteArray[index++] = (byte) (value & 0xFF);
                    byteArray[index++] = (byte) ((value >> 8) & 0xFF);
                }
                String batchName = new String(byteArray, StandardCharsets.UTF_8).trim();
                System.out.println("Machine Name from HMI: " + batchName);

                deviceId = systemConfig.getDeviceId();
                System.out.println("Device ID: " + deviceId);

                // ZoneId zone = ZoneId.systemDefault();
                // LocalDateTime now = LocalDateTime.now(zone);
                // String localTime = now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
                // Read datetime from registers 40423–40427
// Read PLC date/time from registers
// Read raw values from Modbus registers


// Read raw registers
int dayRaw    = registerValues.get(22); // 40422
int monthRaw  = registerValues.get(23); // 40423
int yearRaw   = registerValues.get(24); // 40424 (in BCD, e.g., 0x2025 or split in bytes)
int hourRaw   = registerValues.get(25); // 40425
int minuteRaw = registerValues.get(26); // 40426
int secondRaw = registerValues.get(27); // 40427

// Convert each from BCD
int day     = bcdToDec(dayRaw);
int month   = bcdToDec(monthRaw);

// Year unpack: high byte BCD = century, low byte BCD = year
int yearHighBCD = bcdToDec((yearRaw >> 8) & 0xFF);
int yearLowBCD  = bcdToDec(yearRaw & 0xFF);
int year = (yearHighBCD * 100) + yearLowBCD;

int hour    = bcdToDec(hourRaw);
int minute  = bcdToDec(minuteRaw);
int second  = bcdToDec(secondRaw);

String localTime;
// try {
//     LocalDateTime plcDateTime = LocalDateTime.of(year, month, day, hour, minute, second);
//     localTime = plcDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
// } catch (DateTimeException e) {
//     System.err.printf(
//         "Invalid PLC DateTime values: Y=%d M=%d D=%d H=%d Min=%d Sec=%d%n",
//         year, month, day, hour, minute, second
//     );
//     // fallback
//     localTime = LocalDateTime.now(ZoneId.systemDefault())
//             .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
// }

    LocalDateTime plcDateTime = LocalDateTime.of(year, month, day, hour, minute, second);
    System.out.println("time"+plcDateTime);
    localTime = plcDateTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

    System.out.println("formated DateTime: " + localTime);

               // Scale factor (assumed ×100) 
                int scaleFactor = 100;

                int setWeight = registerValues.get(2) / scaleFactor;
                // int presentWeight = registerValues.get(12) / scaleFactor;
                // Assuming totalWeight is in registers 40408 (low) and 40409 (high)
                int low = registerValues.get(8);   // 40408
                int high = registerValues.get(9);  // 40409
                int fullTotalWeight = (high << 16) | (low & 0xFFFF);  // 32-bit value
                int totalWeight = fullTotalWeight / 100;
                int status= registerValues.get(4);
                int flowrate= registerValues.get(21);
                //boolean isEndOfBatch = (registerValues.get(28) == 1);
         

    
                List<ModbusRecord> recodsList = new ArrayList<>(); 
                recodsList.add(new ModbusRecord("datetime", localTime));
                recodsList.add(new ModbusRecord("status", String.valueOf(status)));
                recodsList.add(new ModbusRecord("flowrate", String.valueOf(flowrate)));
                recodsList.add(new ModbusRecord("batchName", batchName));
                recodsList.add(new ModbusRecord("setWeight", String.valueOf(setWeight)));
                // recodsList.add(new ModbusRecord("presentWeight", String.valueOf(presentWeight)));
                recodsList.add(new ModbusRecord("totalWeight", String.valueOf(totalWeight)));
                recodsList.add(new ModbusRecord("deviceId", deviceId));

                if (Boolean.TRUE.equals(siloEnabled)) {

    for (int siloNo = 1;
         siloNo <= activeSiloCount;
         siloNo++) {

        int lowIndex =
                36 + ((siloNo - 1) * 2);

        int highIndex =
                lowIndex + 1;

        long siloStock =
                ((long) registerValues.get(highIndex) << 16)
                        | (registerValues.get(lowIndex) & 0xFFFF);

        System.out.println(
                "Silo " + siloNo +
                " Stock = " + siloStock
        );

        recodsList.add(
                new ModbusRecord(
                        "silo" + siloNo,
                        String.valueOf(siloStock)
                )
        );
    }

} else {

    System.out.println("Silo Disabled");

}
                recodsList.add(new ModbusRecord("endOfBatch", String.valueOf(batchEnd)));
             //   recodsList.add(new ModbusRecord("startOfBatch", String.valueOf(startBatch)));

            System.out.println("datetime: " + localTime);
            System.out.println("status: " + status);
             System.out.println("flowrate: " + flowrate);
            System.out.println("batchname: " + batchName);
            System.out.println("setweight: " + setWeight);
            // System.out.println("presentweight: " + presentWeight);
            System.out.println("totalweight: " + totalWeight);
            System.out.println("deviceid: " + deviceId);
            System.out.println("End Of Batch Flag (40428): " + batchEnd);
           // System.out.println("Batch Start: " + startBatch);
     

                ByteString byteString = toByteString(recodsList);

                synchronized (FileLock.LOCK) {
    try (BufferedWriter writer = new BufferedWriter(new FileWriter(filePath, true))) {
        writer.write(Base64.getEncoder().encodeToString(byteString.toByteArray()));
        writer.newLine();
        System.out.println("Wrote records safely to file.");
//     }
// }


//                 try (BufferedWriter writer = new BufferedWriter(new FileWriter(filePath, true))) {
//                     writer.write(Base64.getEncoder().encodeToString(byteString.toByteArray()));
//                     writer.newLine();
//                     System.out.println("Wrote records as ByteString to file.");
                    turnLedOn();
                    if (ledOffTask != null) {
                        ledOffTask.cancel(false);
                        System.out.println("Canceled previous LED OFF timer");
                    }
                    ledOffTask = scheduler.schedule(() -> {
                        turnLedOff();
                        System.out.println("Scheduled LED OFF after 1 minute");
                    }, 60, TimeUnit.SECONDS);
                    System.out.println("Scheduled new LED OFF timer for 1 minute");
                } catch (IOException e) {
                    System.err.println("Error writing to file: " + e.getMessage());
                    e.printStackTrace();
                    turnLedOff();
                    if (ledOffTask != null) {
                        ledOffTask.cancel(false);
                        System.out.println("Canceled LED OFF timer due to file write failure");
                    }
                }
            }

                break;

            } catch (Exception e) {
                System.err.println("Modbus error: " + e.getMessage());
                turnLedOff();
                if (ledOffTask != null) {
                    ledOffTask.cancel(false);
                    System.out.println("Canceled LED OFF timer due to Modbus error");
                }

                try {
                    if (connection != null) connection.close();
                    System.out.println("Retrying in 2 seconds...");
                    Thread.sleep(2000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception ignored) {}
            }
        }
    }

// Helper method to convert BCD to decimal
private static int bcdToDec(int bcd) {
    return ((bcd >> 4) * 10) + (bcd & 0x0F);
}
    public void increament() {
        System.out.println(m);
        m += 1;
    }

    private TCPMasterConnection createConnection(String ip) throws IOException {
        try {
            InetAddress address = InetAddress.getByName(ip);
            TCPMasterConnection connection = new TCPMasterConnection(address);
            connection.setPort(plcPort);
            return connection;
        } catch (Exception e) {
            System.err.println("Failed to create connection: " + e.getMessage());
            turnLedOff();
            if (ledOffTask != null) {
                ledOffTask.cancel(false);
                System.out.println("Canceled LED OFF timer due to connection failure");
            }
            throw new IOException("Failed to create connection: " + e.getMessage());
        }
    }

    public static ByteString toByteString(List<ModbusRecord> list) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(bos)) {
            oos.writeObject(list);
        }
        return ByteString.copyFrom(bos.toByteArray());
    }

    public int peekTotalWeightRegister8() {
        try {
            int[] registers = readRegistersRaw();
            if (registers.length > 9) {
                 int low = registers[8];
            int high = registers[9];
            int full = (high << 16) | (low & 0xFFFF);
            return full / 100;
            }
            return -1;
        } catch (Exception e) {
            System.err.println("Error reading total weight (registers 8 and 9): " + e.getMessage());
            turnLedOff();
            if (ledOffTask != null) {
                ledOffTask.cancel(false);
                System.out.println("Canceled LED OFF timer due to peek failure");
            }
            return -1;
        }
    }

    public int[] readRegistersRaw() {
        TCPMasterConnection connection = null;
        try {
            connection = createConnection(plcIp);
            connection.connect();

            if (!connection.isConnected()) {
                loadConfig();
                connection = createConnection(plcIp);
                connection.connect();
            }

            if (!connection.isConnected()) {
                throw new IOException("Unable to connect to PLC at IP: " + plcIp);
            }

            ReadMultipleRegistersRequest request = new ReadMultipleRegistersRequest(400, 65);
            request.setUnitID(1);

            ModbusTCPTransaction transaction = new ModbusTCPTransaction(connection);
            transaction.setRequest(request);
            transaction.execute();

            ReadMultipleRegistersResponse response = (ReadMultipleRegistersResponse) transaction.getResponse();
            int[] registers = new int[response.getWordCount()];
            for (int i = 0; i < response.getWordCount(); i++) {
                registers[i] = response.getRegister(i).getValue();
            }
            //----------------------------------------------------
            System.out.println("Registers received from PLC: " + response.getWordCount());
            for (int i = 0; i < response.getWordCount(); i++) {
    System.out.println("Raw Reg[" + i + "] = " + response.getRegister(i).getValue());
}
//-----------------------------------------------------------------

            if (registers.length == 0) {
                throw new IOException("No values read from PLC");
            }

            return registers;

        } catch (Exception e) {
            System.err.println("readRegistersRaw :: Modbus error :: " + e.getMessage());
            turnLedOff();
            if (ledOffTask != null) {
                ledOffTask.cancel(false);
                System.out.println("Canceled LED OFF timer due to readRegistersRaw error");
            }
            return new int[0];
        } finally {
            if (connection != null) {
                try {
                    connection.close();
                } catch (Exception ignored) {}
            }
        }
    }

    // public void conditionalWriteAtEveryMinute() {
    //     try {
    //         int currentWeight = peekTotalWeightRegister8();
    //         LocalDateTime now = LocalDateTime.now();

    //         // boolean isSecondZero = (now.getSecond() == 0);
    //         // boolean isNewMinute = lastWrittenTime.getMinute() != now.getMinute();

    //         // boolean isTimeToWrite = isSecondZero && isNewMinute;
    //         boolean hasWeightChanged = (currentWeight != -1 && currentWeight != lastTotalWeight);

    //         if (hasWeightChanged) {
    //             readModbusRegisters();
    //             lastWrittenTime = now;
    //             lastTotalWeight = currentWeight;
    //             System.out.println("Written to file at " + lastWrittenTime + ", Total Weight = " + currentWeight);
    //         }

    //     } catch (Exception e) {
    //         System.err.println("conditionalWriteAtEveryMinute error: " + e.getMessage());
    //         turnLedOff();
    //         if (ledOffTask != null) {
    //             ledOffTask.cancel(false);
    //             System.out.println("Canceled LED OFF timer due to conditionalWrite error");
    //         }
    //     }
    // }

//     public void conditionalWriteAtEveryMinute() {
//     try {
//         int[] registers = readRegistersRaw();

//         if (registers.length <= 28) {
//             System.out.println("Insufficient registers read");
//             return;
//         }

//         // Weight (40408 + 40409)
//         int low = registers[8];
//         int high = registers[9];
//         int currentWeight = ((high << 16) | (low & 0xFFFF)) / 100;

//         // Reset flag (register 28)
//         int resetFlag = registers[28];

//         boolean weightChanged =
//                 (currentWeight != -1 && currentWeight != lastTotalWeight);

//         boolean resetTriggered =
//                 (lastResetFlag == 0 && resetFlag == 1); // rising edge

//         if (weightChanged || resetTriggered) {
//             readModbusRegisters();   // full read + write to file
//             lastTotalWeight = currentWeight;
//             lastResetFlag = resetFlag;
//             System.out.println("Written to file at " + lastWrittenTime + ", Total Weight = " + currentWeight);

//             System.out.println(
//                 "Data written | Weight=" + currentWeight +
//                 " | Reset=" + resetFlag
//             );
//         }

//     } catch (Exception e) {
//         System.err.println("conditionalWrite error: " + e.getMessage());
//     }
// }



public void conditionalWriteAtEveryMinute() {
    try {
        int[] registers = readRegistersRaw();

        if (registers.length <= 28) {
            System.out.println("Insufficient registers read");
            return;
        }

        LocalDateTime now = LocalDateTime.now();

        /* ---------------- Weight ---------------- */
        int low = registers[8];
        int high = registers[9];
        int currentWeight = ((high << 16) | (low & 0xFFFF)) / 100;

        /* ---------------- Reset flag ---------------- */
        int resetFlag = registers[28];


        if (firstRead) {

            boolean startBatch = currentWeight > 0; // batch already running
            boolean batchEnd   = false;

            readModbusRegisters(batchEnd);

            lastWrittenMinute = now.getMinute();
            lastTotalWeight   = currentWeight;
            lastResetFlag     = resetFlag;
            firstRead         = false;

            System.out.println(
                "FIRST READ | Time=" + now +
                " | Weight=" + currentWeight +
                " | Reset=" + resetFlag +
                " | BatchStart=" + startBatch
            );
            return;
        }

        // 1️⃣ Every minute (only once)
        boolean minuteTrigger =
                now.getSecond() == 0 &&
                now.getMinute() != lastWrittenMinute;

        boolean resetTriggered =
            (lastResetFlag == 0 && resetFlag == 1); // rising edge

        boolean endOfBatch =
            lastResetFlag == 1 && lastTotalWeight > 0 && currentWeight == 0;

        // // 3️⃣ Batch START (weight 0 → >0)
        // boolean batchStartTriggered =
        //     lastTotalWeight == 0 && currentWeight > 0 || lastResetFlag == 1;


        /* ---------------- Decision ---------------- */
        if (minuteTrigger || endOfBatch || resetTriggered) {

            // boolean startBatch = batchStartTriggered ? true : false;
            boolean batchEnd = endOfBatch ? true : false;

             readModbusRegisters(batchEnd);

            lastWrittenMinute = now.getMinute();
            lastTotalWeight = currentWeight;
            lastResetFlag = resetFlag;

            System.out.println(
                "WRITE | Time=" + now +
                " | Weight=" + currentWeight +
                " | Reset=" + resetFlag +
                " | Minute=" + minuteTrigger +
                " | EndBatch=" + batchEnd 
                // " | BatchStart=" + batchStartTriggered
            );
        }

    } catch (Exception e) {
        System.err.println("conditionalWrite error: " + e.getMessage());
    }
}


}
