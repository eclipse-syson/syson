package Architecture {
    private import Definitions::*;

    part system {
        part sensor : Sensor;
        part controller : Controller;
        part actuator : Actuator;
        connect controller to actuator;
    }
}
