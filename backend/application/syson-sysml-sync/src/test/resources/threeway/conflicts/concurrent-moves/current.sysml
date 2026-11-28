package Project {
    package Definitions {
        part def Controller;
    }

    package Sensing {
    }

    package Devices {
        part def Sensor;
    }

    package Architecture {
        private import Definitions::*;
        private import Sensing::*;
        private import Devices::*;

        part system {
            part sensor : Sensor;
        }
    }
}
