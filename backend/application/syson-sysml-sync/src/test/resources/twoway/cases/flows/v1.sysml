package FuelSystem {
    item def Fuel;

    port def FuelPort {
        out item fuel : Fuel;
    }

    part def Tank {
        port fuelOut : FuelPort;
    }

    part def Engine {
        port fuelIn : ~FuelPort;
    }

    part vehicle {
        part tank : Tank;
        part engine : Engine;
        flow of Fuel from tank.fuelOut.fuel to engine.fuelIn.fuel;
    }
}
