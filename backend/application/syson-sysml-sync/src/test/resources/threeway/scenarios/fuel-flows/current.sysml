package FuelSystem {
    private import ScalarValues::*;

    item def Fuel;

    port def FuelPort {
        out item fuel : Fuel;
    }

    part def Tank {
        port fuelOut : FuelPort;
        attribute capacity : Real;
    }

    part def Engine {
        port fuelIn : ~FuelPort;
    }

    part vehicle {
        doc /* Fuel path from the tank to the engine. */
        part tank : Tank;
        part engine : Engine;
        flow of Fuel from tank.fuelOut.fuel to engine.fuelIn.fuel;
    }
}
