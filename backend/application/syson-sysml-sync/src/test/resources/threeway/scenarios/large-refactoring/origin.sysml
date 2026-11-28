package Rover {
    private import ScalarValues::*;
    doc /* Planetary rover. */
    part def Chassis {
        attribute mass : Real;
    }
    part def Wheel {
        attribute radius : Real;
    }
    part def Camera;
    part def Spectrometer;
    part def Antenna;
    part def Obsolete;
    part def Rover {
        part chassis : Chassis;
        part wheels : Wheel [6];
        part camera : Camera;
        part spectrometer : Spectrometer;
        part antenna : Antenna;
    }
}
