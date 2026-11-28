package Avionics {
    private import ScalarValues::*;
    part def Unit;
    part def <FC> Computer :> Unit {
        attribute load : Real;
    }
    part def Radio :> Unit;
    private part def Antenna;
}
