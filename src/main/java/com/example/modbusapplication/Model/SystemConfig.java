package com.example.modbusapplication.Model;

import java.io.Serializable;

public class SystemConfig implements Serializable {

    private String ipAddress_plc;
    private String port_plc;
    private String ipaddress_rashpi;
    private String deviceId;

    // PACKING / FLOW
    private String machineType;

    // FLOW CONTROLLER specific
    private Boolean siloEnabled;
    private Integer activeSiloCount;


    public SystemConfig(
            String ipAddress_plc,
            String port_plc,
            String ipaddress_rashpi,
            String deviceId,
            String machineType,
            Boolean siloEnabled,
            Integer activeSiloCount) {

        this.ipAddress_plc = ipAddress_plc;
        this.port_plc = port_plc;
        this.ipaddress_rashpi = ipaddress_rashpi;
        this.deviceId = deviceId;
        this.machineType = machineType;
        this.siloEnabled = siloEnabled;
        this.activeSiloCount = activeSiloCount;
    }


    public String getIpAddress_plc() {
        return ipAddress_plc;
    }

    public void setIpAddress_plc(String ipAddress_plc) {
        this.ipAddress_plc = ipAddress_plc;
    }


    public String getPort_plc() {
        return port_plc;
    }

    public void setPort_plc(String port_plc) {
        this.port_plc = port_plc;
    }


    public String getIpaddress_rashpi() {
        return ipaddress_rashpi;
    }

    public void setIpaddress_rashpi(String ipaddress_rashpi) {
        this.ipaddress_rashpi = ipaddress_rashpi;
    }


    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }


    public String getMachineType() {
        return machineType;
    }

    public void setMachineType(String machineType) {
        this.machineType = machineType;
    }


    public Boolean getSiloEnabled() {
        return siloEnabled;
    }

    public boolean isSiloEnabled() {
        return Boolean.TRUE.equals(siloEnabled);
    }

    public void setSiloEnabled(Boolean siloEnabled) {
        this.siloEnabled = siloEnabled;
    }


    public Integer getActiveSiloCount() {
        return activeSiloCount;
    }

    public void setActiveSiloCount(Integer activeSiloCount) {
        this.activeSiloCount = activeSiloCount;
    }
}