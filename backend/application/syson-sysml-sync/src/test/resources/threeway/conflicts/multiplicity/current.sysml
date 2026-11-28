package BikeData {
    private import ISQ::*;
    private import SI::*;

    part def Wheel;

    part def Bike {
        attribute mass :> ISQ::mass = 21.5 [kg];
        part wheels : Wheel[1..2];
    }
}
