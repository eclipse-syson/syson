package Rover {
    private import ScalarValues::*;
    doc /* Planetary rover. */
    part def Chassis {
        doc /* Aluminium frame. */
        attribute mass : Real;
    }
    part def Wheel {
        attribute radius : Real;
        attribute width : Real;
    }
    part def Camera;
    part def Spectrometer;
    part def HighGainAntenna;
    part def Obsolete;
    part def Rover {
        part chassis : Chassis;
        part wheels : Wheel [6];
        part camera : Camera;
        part spectrometer : Spectrometer;
        part antenna : HighGainAntenna;
    }
}
