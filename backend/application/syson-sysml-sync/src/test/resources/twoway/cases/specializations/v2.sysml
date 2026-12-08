package Vehicles {
    part def Wheel;
    part def ElectricMotor;

    part def Vehicle {
        part wheels : Wheel[*];
    }

    part def Car :> Vehicle {
        part :>> wheels[4];
        part spare :> wheels[1];
    }

    part def Bicycle :> Vehicle {
        part :>> wheels[2];
    }

    part def EBike :> Bicycle {
        part motor : ElectricMotor;
    }
}
