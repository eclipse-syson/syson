package Avionics {
    private import ScalarValues::*;
    abstract part def Unit;
    part def <FC> Computer :> Unit {
        derived attribute load : Real;
    }
    part def <R1> Radio :> Unit;
    private part def Antenna;
}
