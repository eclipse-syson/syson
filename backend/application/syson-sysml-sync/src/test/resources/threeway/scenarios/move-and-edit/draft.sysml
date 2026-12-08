package Project {
    package Definitions {
        part def Controller;
    }

    package Sensing {
        part def Sensor;
    }

    package Architecture {
        private import Definitions::*;
        private import Sensing::*;

        part system {
            part sensor : Sensor;
            part controller : Controller;
        }
    }
}
