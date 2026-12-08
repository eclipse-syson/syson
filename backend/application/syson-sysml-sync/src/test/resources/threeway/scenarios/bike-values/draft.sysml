package BikeData {
    private import ScalarValues::*;
    private import ISQ::*;
    private import SI::*;

    part def Bike {
        attribute mass :> ISQ::mass = 19.8 [kg];
        attribute wheelDiameter :> ISQ::length = 0.7 [m];
        attribute gears : Integer = 11;
        attribute electric : Boolean = true;
        attribute model : String = "City";
    }
}
