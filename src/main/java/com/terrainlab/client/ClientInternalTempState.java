package com.terrainlab.client;

public class ClientInternalTempState {

    private static float internalTemp = 20.0F;
    /** Cooling from rain or water (zero or negative), added to the air temperature in the local readouts. */
    private static float wetCooling = 0.0F;
    /** Standing inside an active Shield conduit's range: the local air temperature reads 20°C. */
    private static boolean shielded = false;

    private ClientInternalTempState() {
    }

    public static float getInternalTemp() {
        return internalTemp;
    }

    public static void setInternalTemp(float temp) {
        internalTemp = temp;
    }

    public static float getWetCooling() {
        return wetCooling;
    }

    public static void setWetCooling(float cooling) {
        wetCooling = cooling;
    }

    public static boolean isShielded() {
        return shielded;
    }

    public static void setShielded(boolean value) {
        shielded = value;
    }
}
