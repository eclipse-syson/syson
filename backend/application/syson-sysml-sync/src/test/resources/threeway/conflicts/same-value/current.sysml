package BikeData {
    private import ISQ::*;
    private import SI::*;

    part def Wheel;

    part def Bike {
        attribute mass :> ISQ::mass = 20.4 [kg];
        part wheels : Wheel[2];
    }
}
