package Cycling {
    private import ScalarValues::*;

    part def Wheel;
    part def Basket;

    part def Bike {
        part wheels : Wheel [2];
        attribute mass : Real;
    }

    action def Ride {
        action mount;
        action pedal;
        first mount then pedal;
    }
}
