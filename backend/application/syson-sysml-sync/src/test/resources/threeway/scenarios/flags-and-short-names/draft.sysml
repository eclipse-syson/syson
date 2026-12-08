package Avionics {
    private import ScalarValues::*;
    abstract part def Unit;
    part def Computer :> Unit {
        derived attribute load : Real;
    }
    part def <R1> Radio :> Unit;
    part def Antenna;
}
