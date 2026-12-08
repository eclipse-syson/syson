package Vehicles {
    part def Wheel;
    part def ElectricMotor;

    part def Vehicle {
        part wheels : Wheel[*];
    }

    part def Car :> Vehicle {
        part :>> wheels[4];
    }

    part def Bicycle :> Vehicle {
        part :>> wheels[2];
    }
}
