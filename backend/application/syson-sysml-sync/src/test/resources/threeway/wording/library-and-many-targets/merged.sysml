package Trace {
    private import ScalarValues::*;

    part def Sensor {
        attribute rate : ScalarValues::Real;
    }
    part def Filter;
    part def Display;
    dependency shows from Trace::Sensor, Trace::Filter to Trace::Display;
    part def Logger;
}
