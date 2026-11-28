package Project {
    package Definitions {
        part def Sensor;
        part def Controller;
    }

    package Architecture {
        private import Definitions::*;
        alias Ctrl for Definitions::Controller;

        part system {
            part sensor : Sensor;
            part controller : Ctrl;
        }
    }
}
