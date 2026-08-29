package com.example.modbusapplication.Config;

import com.example.modbusapplication.Model.SystemConfig;
import com.example.modbusapplication.Service.FlowModbusService;
import com.example.modbusapplication.Service.FlowUploaderService;
import com.example.modbusapplication.Service.PackingModbusService;
import com.example.modbusapplication.Service.PackingUploaderService;
import com.example.modbusapplication.Service.SystemConfigService;

import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

@Component
public class ThreadStarter {

    private final FlowUploaderService flowUploaderService;
    private final PackingUploaderService packingUploaderService;

    private final FlowModbusService flowModbusService;
    private final PackingModbusService packingModbusService;

    private final SystemConfigService systemConfigService;

    private Thread modbusThread;
    private Thread uploadThread;


    public ThreadStarter(
            FlowUploaderService flowUploaderService,
            PackingUploaderService packingUploaderService,
            FlowModbusService flowModbusService,
            PackingModbusService packingModbusService,
            SystemConfigService systemConfigService) {

        this.flowUploaderService = flowUploaderService;
        this.packingUploaderService = packingUploaderService;
        this.flowModbusService = flowModbusService;
        this.packingModbusService = packingModbusService;
        this.systemConfigService = systemConfigService;
    }


    // =====================================================
    // APPLICATION START
    // =====================================================

    @PostConstruct
    public void startApplication() {

        System.out.println("Application started.");

        startSelectedMachine();
    }


    // =====================================================
    // START SELECTED MACHINE
    // =====================================================

    public synchronized void startSelectedMachine() {

        // First stop everything
        stopSelectedMachine();

        SystemConfig config =
                systemConfigService.readFromFile();

        String machineType =
                config.getMachineType();

        if (machineType == null ||
                machineType.isBlank()) {

            System.out.println(
                    "No machine type configured."
            );

            return;
        }


        // =================================================
        // PACKING
        // =================================================

        if ("PACKING".equalsIgnoreCase(machineType)) {

            System.out.println(
                    "================================"
            );

            System.out.println(
                    "Starting PACKING machine"
            );

            System.out.println(
                    "================================"
            );

            startPackingModbus();
            startPackingUploader();

            return;
        }


        // =================================================
        // FLOW
        // =================================================

        if ("FLOW".equalsIgnoreCase(machineType)) {

            System.out.println(
                    "================================"
            );

            System.out.println(
                    "Starting FLOW machine"
            );

            System.out.println(
                    "================================"
            );

            startFlowModbus();
            startFlowUploader();

            return;
        }


        // =================================================
        // INVALID
        // =================================================

        System.out.println(
                "Invalid machine type: " + machineType
        );

        System.out.println(
                "Expected PACKING or FLOW."
        );
    }


    // =====================================================
    // PACKING MODBUS
    // =====================================================

    private void startPackingModbus() {

        modbusThread = new Thread(() -> {

            while (!Thread.currentThread().isInterrupted()) {

                try {

                    packingModbusService
                            .checkBagCountAndWrite();

                    Thread.sleep(500);

                } catch (InterruptedException e) {

                    Thread.currentThread()
                            .interrupt();

                    System.out.println(
                            "Packing Modbus stopped."
                    );

                    break;

                } catch (Exception e) {

                    System.err.println(
                            "Packing Modbus error: "
                                    + e.getMessage()
                    );
                }
            }

        }, "Packing-Modbus-Thread");

        modbusThread.start();

        System.out.println(
                "Packing Modbus started."
        );
    }


    // =====================================================
    // PACKING UPLOADER
    // =====================================================

    private void startPackingUploader() {

        uploadThread = new Thread(() -> {

            while (!Thread.currentThread().isInterrupted()) {

                try {

                    packingUploaderService
                            .uploadData();

                    Thread.sleep(5000);

                } catch (InterruptedException e) {

                    Thread.currentThread()
                            .interrupt();

                    System.out.println(
                            "Packing uploader stopped."
                    );

                    break;

                } catch (Exception e) {

                    System.err.println(
                            "Packing uploader error: "
                                    + e.getMessage()
                    );
                }
            }

        }, "Packing-Uploader-Thread");

        uploadThread.start();

        System.out.println(
                "Packing uploader started."
        );
    }


    // =====================================================
    // FLOW MODBUS
    // =====================================================

    private void startFlowModbus() {

        modbusThread = new Thread(() -> {

            while (!Thread.currentThread().isInterrupted()) {

                try {

                    flowModbusService
                            .conditionalWriteAtEveryMinute();

                    Thread.sleep(500);

                } catch (InterruptedException e) {

                    Thread.currentThread()
                            .interrupt();

                    System.out.println(
                            "Flow Modbus stopped."
                    );

                    break;

                } catch (Exception e) {

                    System.err.println(
                            "Flow Modbus error: "
                                    + e.getMessage()
                    );
                }
            }

        }, "Flow-Modbus-Thread");

        modbusThread.start();

        System.out.println(
                "Flow Modbus started."
        );
    }


    // =====================================================
    // FLOW UPLOADER
    // =====================================================

    private void startFlowUploader() {

        uploadThread = new Thread(() -> {

            while (!Thread.currentThread().isInterrupted()) {

                try {

                    flowUploaderService
                            .uploadData();

                    Thread.sleep(5000);

                } catch (InterruptedException e) {

                    Thread.currentThread()
                            .interrupt();

                    System.out.println(
                            "Flow uploader stopped."
                    );

                    break;

                } catch (Exception e) {

                    System.err.println(
                            "Flow uploader error: "
                                    + e.getMessage()
                    );
                }
            }

        }, "Flow-Uploader-Thread");

        uploadThread.start();

        System.out.println(
                "Flow uploader started."
        );
    }


    // =====================================================
    // STOP EVERYTHING
    // =====================================================

    public synchronized void stopSelectedMachine() {

        System.out.println(
                "Stopping current machine..."
        );


        // -------------------------------------------------
        // STOP MODBUS THREAD
        // -------------------------------------------------

        if (modbusThread != null &&
                modbusThread.isAlive()) {

            modbusThread.interrupt();

            try {

                modbusThread.join(2000);

            } catch (InterruptedException e) {

                Thread.currentThread()
                        .interrupt();
            }
        }


        // -------------------------------------------------
        // CLOSE PACKING PLC
        // -------------------------------------------------

        try {

            packingModbusService.stop();

        } catch (Exception e) {

            System.err.println(
                    "Packing stop error: "
                            + e.getMessage()
            );
        }


        // -------------------------------------------------
        // CLOSE FLOW PLC
        // -------------------------------------------------

        try {

            flowModbusService.stop();

        } catch (Exception e) {

            System.err.println(
                    "Flow stop error: "
                            + e.getMessage()
            );
        }


        // -------------------------------------------------
        // STOP UPLOADER THREAD
        // -------------------------------------------------

        if (uploadThread != null &&
                uploadThread.isAlive()) {

            uploadThread.interrupt();

            try {

                uploadThread.join(2000);

            } catch (InterruptedException e) {

                Thread.currentThread()
                        .interrupt();
            }
        }


        // -------------------------------------------------
        // CLEAR THREAD REFERENCES
        // -------------------------------------------------

        if (modbusThread == null ||
                !modbusThread.isAlive()) {

            modbusThread = null;
        }

        if (uploadThread == null ||
                !uploadThread.isAlive()) {

            uploadThread = null;
        }

        System.out.println(
                "Current machine stopped."
        );
    }


    // =====================================================
    // STOP ENDPOINT
    // =====================================================

    public synchronized void stopModbusThread() {

        stopSelectedMachine();
    }


    // =====================================================
    // START ENDPOINT
    // =====================================================

    public synchronized void startModbusThread() {

        startSelectedMachine();
    }
}