package Cycling {
    private import ScalarValues::*;

    part def Wheel;
    part def Basket;

    part def Bike {
        part wheels : Wheel [2];
        attribute mass : Real;
    }

    part def RacingBike specializes Bike {
        part frontWheel subsets wheels;
        attribute redefines mass;
    }

    action def Ride {
        action mount;
        action pedal;
        action brake;
        first mount then pedal;
        first pedal then brake;
    }
}
