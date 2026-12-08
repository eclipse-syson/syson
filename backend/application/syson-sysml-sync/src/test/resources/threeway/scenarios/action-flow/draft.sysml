package Driving {
    attribute def Command;

    action def StartVehicle {
        in command : Command;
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
