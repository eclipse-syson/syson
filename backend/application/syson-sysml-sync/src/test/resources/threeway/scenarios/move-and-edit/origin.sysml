package Project {
    package Definitions {
        part def Sensor;
        part def Controller;
    }

    package Architecture {
        private import Definitions::*;

        part system {
            part sensor : Sensor;
            part controller : Controller;
        }
    }
}
