package Rover {
    private import ScalarValues::*;
    doc /* Planetary rover, mission 2. */
    part def Chassis {
        attribute mass : Real;
    }
    part def Wheel {
        attribute radius : Real;
    }
    package Instruments {
        part def NavigationCamera;
        part def Spectrometer;
        part def Drill;
    }
    part def Antenna;
    part def Rover {
        part chassis : Chassis;
        part wheels : Wheel [6];
        part navigationCamera : Instruments::NavigationCamera;
        part spectrometer : Instruments::Spectrometer;
        part drill : Instruments::Drill;
        part antenna : Antenna;
    }
}
