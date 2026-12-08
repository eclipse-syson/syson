package Driving {
    attribute def Command;
    attribute def Status;

    action def StartVehicle {
        in command : Command;
        out status : Status;
    }

    action def Drive {
        action unlock;
        action ignite : StartVehicle;
        action move;
        action charge;
        action park;
        first unlock then ignite;
        first ignite then move;
        first move then charge;
        first charge then park;
    }
}
