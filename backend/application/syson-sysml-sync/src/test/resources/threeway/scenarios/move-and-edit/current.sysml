package Project {
    package Definitions {
        part def Sensor {
            doc /* Measures the ambient temperature. */
        }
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
