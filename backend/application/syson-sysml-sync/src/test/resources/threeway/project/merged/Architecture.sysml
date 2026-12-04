package Architecture {
    private import Definitions::*;

    part system {
        doc /* Temperature regulation system. */
        part sensor : Sensor;
        part controller : Controller;
        part actuator : Actuator;
        connect controller to actuator;
    }
}
