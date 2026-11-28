package FuelSystem {
    item def Fuel;

    port def FuelPort {
        out item fuel : Fuel;
    }

    part def Tank {
        port fuelOut : FuelPort;
    }

    part def Pump {
        port fuelIn : ~FuelPort;
        port fuelOut : FuelPort;
    }

    part def Engine {
        port fuelIn : ~FuelPort;
    }

    part vehicle {
        part tank : Tank;
        part pump : Pump;
        part engine : Engine;
        flow of Fuel from tank.fuelOut.fuel to pump.fuelIn.fuel;
        flow of Fuel from pump.fuelOut.fuel to engine.fuelIn.fuel;
    }
}
