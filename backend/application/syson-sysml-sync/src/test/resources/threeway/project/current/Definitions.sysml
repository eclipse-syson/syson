package Definitions {
    private import ScalarValues::*;

    part def Sensor {
        attribute samplingRate : Real;
        attribute range : Real;
    }

    part def Controller;
    part def Actuator;
}
