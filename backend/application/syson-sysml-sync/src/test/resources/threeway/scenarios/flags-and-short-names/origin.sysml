package Avionics {
    private import ScalarValues::*;
    part def Unit;
    part def Computer :> Unit {
        attribute load : Real;
    }
    part def Radio :> Unit;
    part def Antenna;
}
