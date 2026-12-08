package Garage {
    private import ScalarValues::*;

    part def Motor {
        attribute power : Real;
        attribute displacement : Real;
        attribute torque : Real;
    }
    part def Car {
        part engine : Motor;
    }
}
