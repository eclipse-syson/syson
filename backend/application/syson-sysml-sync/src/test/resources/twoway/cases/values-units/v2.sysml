package BikeData {
    private import ScalarValues::*;
    private import ISQ::*;
    private import SI::*;

    part def Bike {
        attribute mass :> ISQ::mass = 19.8 [kg];
        attribute wheelDiameter :> ISQ::length = 700 [mm];
        attribute gears : Integer = 11;
        attribute electric : Boolean = false;
        attribute model : String = "City Pro";
        attribute maxSpeed :> ISQ::speed = 25 [km / h];
    }
}
