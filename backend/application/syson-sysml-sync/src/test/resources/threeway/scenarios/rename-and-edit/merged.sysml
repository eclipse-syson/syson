package Garage {
    private import ScalarValues::*;

    part def Motor {
        doc /* Combustion engine. */
        attribute power : Real;
        attribute displacement : Real;
        attribute torque : Real;
    }
    part def Car {
        part engine : Motor;
    }
}
