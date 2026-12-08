package Garage {
    private import ScalarValues::*;

    part def Engine {
        attribute power : Real;
        attribute displacement : Real;
    }
    part def Car {
        part engine : Engine;
    }
}
