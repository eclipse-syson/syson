package Project {
    package Definitions {
        part def Controller;
        part def Actuator;
    }

    package Sensing {
        part def Sensor;
    }

    package Architecture {
        private import Definitions::*;
        private import Sensing::*;
        alias Ctrl for Definitions::Controller;

        part system {
            part sensor : Sensor;
            part controller : Ctrl;
            part actuator : Actuator;
        }
    }
}
